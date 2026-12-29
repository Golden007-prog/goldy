package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.CursorOptions
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import `in`.goldenskaraoke.sankalp.network.GoogleAssertion
import `in`.goldenskaraoke.sankalp.platform.GoogleBrowser
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder
import `in`.goldenskaraoke.sankalp.platform.AndroidNativeHost
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.ui.GoldenSankalpApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), AndroidNativeHost {

    private lateinit var bridge: PlatformBridge
    private var fallbackVoiceEngine: GoldyTouchlessVoiceEngine? = null
    private val themePrefListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == null || key == "auth_user_id" || key.startsWith(CursorOptions.PREFIX) ||
            (key == "auth_access_token" && sp.getString(key, null).isNullOrBlank())) GoldyCursor.clear()
        if (key == "auth_user_id" || key == null) {
            NotificationHelper.dismissReminders(applicationContext)
            fallbackVoiceEngine?.stop()
            fallbackVoiceEngine = null
            GoldyClonedCallAutopilot.loadConfig(applicationContext)
        }
        if (key == "auth_access_token" && sp.getString(key, null).isNullOrBlank()) {
            GoldyClonedCallAutopilot.loadConfig(applicationContext)
        }
        if (key == "ui_monochrome_light") {
            val isLight = sp.getString("ui_monochrome_light", "false") == "true"
            runOnUiThread { applySystemBarAppearance(isLight) }
        }
    }

    private fun applySystemBarAppearance(isLight: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = isLight
            isAppearanceLightNavigationBars = isLight
        }
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* Role result inspected dynamically via RoleManager */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val v3Prefs = getSharedPreferences("goldy_v3_prefs", MODE_PRIVATE)
        if (!v3Prefs.contains("voice_legacy_owner")) {
            v3Prefs.edit().putString("voice_legacy_owner", ReminderReceiver.currentOwner(this).orEmpty()).apply()
        }
        GoldyClonedCallAutopilot.loadConfig(applicationContext)
        applySystemBarAppearance(v3Prefs.getString("ui_monochrome_light", "false") == "true")
        v3Prefs.registerOnSharedPreferenceChangeListener(themePrefListener)
        AndroidAudioCoordinator.initContext(applicationContext)
        bridge = PlatformBridge()
        AndroidBridgeHolder.host = this
        `in`.goldenskaraoke.sankalp.brain.PracticeRuntime.install(GoldyRust::dispatch)
        if (!receiveGoogle(intent)) deliverGoal(intent)
        ensureHandsFreeListenerActive("en-IN")
        ReminderReceiver.restoreAsync(applicationContext)

        setContent {
            GoldenSankalpApp(
                bridge = bridge,
                onRequestNativeGoogleSignIn = if (BuildConfig.BUILD_TYPE != "review" && BuildConfig.GCP_WEB_CLIENT_ID.isNotBlank())
                    ::launchGoogleCredentialManager else null
            )
        }
    }

    override fun onResume() {
        super.onResume()
        GoldyCursor.clear()
        SkydiveOverlayService.appForeground = true
        ensureHandsFreeListenerActive("en-IN")
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) GoldyCursor.clear()
        return super.dispatchTouchEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) GoldyCursor.clear()
    }

    override fun onPause() {
        GoldyCursor.clear()
        SkydiveOverlayService.appForeground = false
        fallbackVoiceEngine?.stop()
        super.onPause()
    }

    private fun readSavedVoiceLocale(): Pair<String, Boolean> {
        val prefs = getSharedPreferences("goldy_v3_prefs", MODE_PRIVATE)
        val loc = prefs.getString("active_voice_locale", "en-IN").orEmpty().ifBlank { "en-IN" }
        val strict = prefs.getString("voice_strict_lang", "false") == "true"
        return loc to strict
    }

    private fun ensureHandsFreeListenerActive(defaultLocale: String) {
        val (savedLocale, strictLang) = readSavedVoiceLocale()
        val locale = savedLocale.ifBlank { defaultLocale }
        val wantsListen = isTouchlessAlwaysListening()
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!wantsListen || !hasMic) {
            fallbackVoiceEngine?.stop()
            return
        }
        if (Settings.canDrawOverlays(this)) {
            fallbackVoiceEngine?.stop()
            if (!SkydiveOverlayService.isRunning) {
                runCatching { toggleOverlayService(true, locale) }
            } else {
                SkydiveOverlayService.instance?.ensureListeningIfArmed(locale, strictLang)
            }
        } else if (!SkydiveOverlayService.isRunning) {
            if (fallbackVoiceEngine == null) {
                fallbackVoiceEngine = GoldyTouchlessVoiceEngine(
                    context = applicationContext,
                    onCommand = foreground@{ cmd ->
                        val owner = ReminderReceiver.currentOwner(this@MainActivity) ?: return@foreground
                        if (GoldyCursor.recognizes(cmd)) {
                            // Complete the owner-checked cursor action before the engine decides
                            // whether to arm a short cursor-only follow-up. Never queue a tap.
                            val result = executeLocalVoiceCommand(cmd, locale)
                            if (result?.startsWith(CursorControls.FEEDBACK) == true && GoldyCursor.speak(this))
                                AndroidAudioCoordinator.speakQuickLocal(result.removePrefix(CursorControls.FEEDBACK))
                            else if (result == "__STOP__") AndroidAudioCoordinator.stopAllVoiceNow()
                            return@foreground
                        }
                        if (hasWindowFocus()) `in`.goldenskaraoke.sankalp.network.Conversation.foregroundRequests.tryEmit(
                            `in`.goldenskaraoke.sankalp.network.Conversation.ForegroundRequest(
                                owner, cmd, AndroidAudioCoordinator.interruptionEpoch
                            )
                        )
                    },
                    onEmergencyStop = { AndroidAudioCoordinator.stopAllVoiceNow() },
                    onPauseSpeechOnly = { GoldyClonedCallAutopilot.onUserStartTalking(this) },
                    onWakeListening = {
                        AndroidAudioCoordinator.lastActionSummary = "Listening for your command..."
                    },
                    onDictationText = { spoken ->
                        val res = PhoneVoiceController.executeDictatedPayload(this, spoken)
                        AndroidAudioCoordinator.lastActionSummary = res
                    }
                )
            }
            AndroidAudioCoordinator.onPauseBackgroundVoice = { fallbackVoiceEngine?.pauseTemporarily() }
            AndroidAudioCoordinator.onResumeBackgroundVoice = { fallbackVoiceEngine?.resumeIfActive() }
            AndroidAudioCoordinator.onEmergencyStopAll = {
                GoldyCursor.clear()
                fallbackVoiceEngine?.stop()
                GoldyClonedCallAutopilot.stop(applicationContext)
            }
            AndroidAudioCoordinator.onArmDictationWindow = { ms -> fallbackVoiceEngine?.armDictationWindow(ms) }
            AndroidAudioCoordinator.onUpdateVoiceLocale = { loc, st -> fallbackVoiceEngine?.updateLocale(loc, st) }
            fallbackVoiceEngine?.start(locale, strictLang)
        }
    }

    private fun deliverGoal(source: Intent?) {
        if (ReminderReceiver.currentOwner(this) == null || source == null) return
        if (source.action == CursorTileService.ACTION) {
            source.action = null
            LocalCommands.pendingNavigation.value = "${LocalCommands.NAV}voice:cursor|"
            return
        }
        val route = `in`.goldenskaraoke.sankalp.brain.ReminderPolicy.destination(source.getStringExtra(ReminderReceiver.ROUTE)) ?: return
        source.removeExtra(ReminderReceiver.ROUTE)
        LocalCommands.pendingNavigation.value = "${LocalCommands.NAV}$route|"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!receiveGoogle(intent)) deliverGoal(intent)
    }

    private fun receiveGoogle(source: Intent?): Boolean {
        if (source?.action != Intent.ACTION_VIEW) return false
        val url = source.dataString ?: return false
        if (!GoogleBrowser.receive(url)) return false
        // Do not replay the result on activity recreation or process it as a goal.
        source.data = null
        return true
    }

    private fun launchGoogleCredentialManager(callback: (GoogleAssertion?) -> Unit) {
        val webClientId = BuildConfig.GCP_WEB_CLIENT_ID
        if (webClientId.isBlank()) return callback(null)
        lifecycleScope.launch {
            val assertion = try {
                fun ByteArray.hex() = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
                val nonce = ByteArray(32).also(java.security.SecureRandom()::nextBytes).hex()
                val challenge = java.security.MessageDigest.getInstance("SHA-256").digest(nonce.encodeToByteArray()).hex()
                val option = GetSignInWithGoogleOption.Builder(webClientId).setNonce(challenge).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val credential = CredentialManager.create(this@MainActivity)
                    .getCredential(this@MainActivity, request).credential
                check(credential is androidx.credentials.CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                GoogleAssertion(token, nonce)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            callback(assertion)
        }
    }

    override fun getContext(): Context = this
    override fun isOverlayServiceRunning(): Boolean = SkydiveOverlayService.isRunning
    override fun isAccessibilityConnected(): Boolean = SankalpAccessibilityService.instance != null
    override fun getAccessibilityScreenSummary(): String =
        SankalpAccessibilityService.instance?.dumpActiveScreenSummary().orEmpty()

    override fun toggleOverlayService(active: Boolean, locale: String): Boolean {
        val intent = Intent(this, SkydiveOverlayService::class.java)
        return if (active) {
            if (!VoiceIdentityVerifier.isReadyForHandsFree(this) ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
                !Settings.canDrawOverlays(this)) return false
            getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).edit()
                .putBoolean("always_listen_v43", true)
                .apply()
            val (savedLoc, _) = readSavedVoiceLocale()
            intent.putExtra(SkydiveOverlayService.EXTRA_LOCALE, savedLoc.ifBlank { locale })
            ContextCompat.startForegroundService(this, intent)
            true
        } else {
            stopService(intent)
            false
        }
    }

    override fun updateOverlayNotification(summary: String, closedRings: Int) {
        SkydiveOverlayService.instance?.updateNotificationText(summary, closedRings)
    }

    override fun pushInkToOverlay(jsonOps: String) {
        SkydiveOverlayService.instance?.updateInkFromJson(jsonOps)
    }

    override fun requestMicAndCameraPermissions() = requestFeaturePermission("microphone")

    override fun requestFeaturePermission(feature: String) {
        if (feature == "precise reminders" && Build.VERSION.SDK_INT >= 31) {
            runCatching {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            }.onFailure { openAppInfoSettings() }
            return
        }
        val requests = when (feature) {
            "microphone" -> listOf(Manifest.permission.RECORD_AUDIO)
            "camera" -> listOf(Manifest.permission.CAMERA)
            "calls" -> listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS)
            "contacts" -> listOf(Manifest.permission.READ_CONTACTS)
            "reminders" -> if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
            else -> emptyList()
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (requests.isNotEmpty()) permissionsLauncher.launch(requests.toTypedArray())
        else if (feature == "reminders" && !NotificationHelper.canPostReminder(this)) openAppInfoSettings()
    }

    override fun launchCameraCapture(onResult: (String?) -> Unit) {
        // Legacy callers may open the camera but never receive a thumbnail for automatic upload.
        SystemCamera.open(this)
        onResult(null)
    }

    override fun isCallScreeningEnabled(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            rm?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
        } else {
            false
        }
    }

    override fun requestCallScreeningRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && !rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                }
            }
        }
    }

    override fun launchPartnerAppOrWeb(appKey: String, deepQuery: String): Boolean =
        CrossAppActionAgent.launchPartner(this, appKey)

    override fun showAmbientCapsule(title: String, subtitle: String, mode: String, targetX: Float, targetY: Float) {
        if (!SkydiveOverlayService.isRunning && android.provider.Settings.canDrawOverlays(this)) {
            toggleOverlayService(true, "hi-IN")
        }
        SkydiveOverlayService.instance?.showAmbientCapsule(title, subtitle, mode, targetX, targetY)
    }

    override fun cancelGoalReminder(id: Int) {
        ReminderReceiver.cancel(applicationContext, id)
    }

    override fun scheduleGoalReminder(id: Int, title: String, body: String, dueAtMillis: Long, route: String): Boolean =
        ReminderReceiver.scheduleAt(applicationContext, id, title, body, dueAtMillis, route)

    override fun scheduleReminder(id: Int, title: String, body: String, delayMinutes: Int) {
        if (!ReminderReceiver.schedule(applicationContext, id, title, body, delayMinutes)) {
            runOnUiThread {
                android.widget.Toast.makeText(applicationContext, "Couldn’t set this reminder. Check notifications and try again.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun getPermissionChecklist(): List<Pair<String, Boolean>> {
        fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
        val notifListenerEnabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            .orEmpty()
            .contains(packageName)
        val accEnabled = SankalpAccessibilityService.instance != null ||
            Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty()
                .contains(packageName)
        return listOf(
            "Microphone" to granted(Manifest.permission.RECORD_AUDIO),
            "Camera" to granted(Manifest.permission.CAMERA),
            "Reminders" to NotificationHelper.canPostReminder(this),
            "Precise reminders" to ReminderReceiver.preciseTiming(this),
            "Contacts" to granted(Manifest.permission.READ_CONTACTS),
            "Phone calls" to (granted(Manifest.permission.READ_PHONE_STATE) && granted(Manifest.permission.ANSWER_PHONE_CALLS)),
            "Call assistant" to isCallScreeningEnabled(),
            "WhatsApp alerts" to notifListenerEnabled,
            "Hands-free overlay" to Settings.canDrawOverlays(this),
            "Screen control" to accEnabled
        )
    }

    override fun requestAllTouchlessPermissions() {
        when (val label = getPermissionChecklist().firstOrNull { !it.second }?.first) {
            "Hands-free overlay" -> bridge.requestOverlayPermission()
            "Screen control" -> bridge.requestAccessibilityPermission()
            "Call assistant" -> requestCallScreeningRole()
            "WhatsApp alerts" -> openNotificationListenerSettings()
            "Phone calls" -> requestFeaturePermission("calls")
            null -> Unit
            else -> requestFeaturePermission(label.lowercase())
        }
    }

    override fun openNotificationListenerSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun enrollOwnerVoice(wavBytes: ByteArray, keepReference: Boolean): Boolean {
        val vec = VoiceIdentityVerifier.enrollFromWavBytes(this, wavBytes, keepReference)
        return vec != null
    }

    override fun canRefreshOwnerVoice() = VoiceIdentityVerifier.canRefresh(applicationContext)
    override fun refreshOwnerVoice() = VoiceIdentityVerifier.refresh(applicationContext)

    override fun verifyWakeSample(wav: ByteArray): Boolean =
        VoiceIdentityVerifier.verifyWakeOnly(applicationContext, wav)

    override fun verifyCommandVoice(wav: ByteArray): Boolean =
        VoiceIdentityVerifier.verifyIsOwner(applicationContext, wav)

    override fun verifyTrialCommand(wav: ByteArray, onOverlap: () -> Unit): Boolean =
        VoiceIdentityVerifier.verifyIsOwner(applicationContext, wav, onOverlap)

    override fun manualCaptureAllowed(): Boolean = GoldyClonedCallAutopilot.activeSession() == null

    override fun isOwnerVoiceEnrolled(): Boolean = VoiceIdentityVerifier.isEnrolled(this)
    override fun isOwnerVoiceLockEnabled(): Boolean = VoiceIdentityVerifier.isOwnerLockEnabled(this)
    override fun setOwnerVoiceOnlyLock(enabled: Boolean) {
        VoiceIdentityVerifier.setOwnerLockEnabled(this, enabled)
        if (!enabled) setTouchlessAlwaysListening(false, readSavedVoiceLocale().first)
    }

    override fun setTouchlessAlwaysListening(enabled: Boolean, locale: String) {
        if (!enabled) GoldyCursor.clear()
        if (enabled && (!VoiceIdentityVerifier.isReadyForHandsFree(this) ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)) return
        getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).edit()
            .putBoolean("always_listen_v43", enabled)
            .putBoolean("always_listen_v42", enabled)
            .putBoolean("always_listen_v41", enabled)
            .putBoolean("always_listen", enabled)
            .apply()
        val (savedLoc, strict) = readSavedVoiceLocale()
        val effectiveLoc = locale.ifBlank { savedLoc }
        if (enabled && !SkydiveOverlayService.isRunning && Settings.canDrawOverlays(this)) {
            fallbackVoiceEngine?.stop()
            toggleOverlayService(true, effectiveLoc)
        } else if (enabled && !SkydiveOverlayService.isRunning) {
            ensureHandsFreeListenerActive(effectiveLoc)
        } else if (!enabled) {
            fallbackVoiceEngine?.stop()
        }
        SkydiveOverlayService.instance?.setAlwaysListeningEnabled(enabled, effectiveLoc, strict)
    }

    override fun isTouchlessAlwaysListening(): Boolean =
        VoiceIdentityVerifier.isReadyForHandsFree(this) &&
            getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).getBoolean("always_listen_v43", false)

    override fun openAppInfoSettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    override fun executeLocalVoiceCommand(transcript: String, locale: String): String? {
        return when (val out = PhoneVoiceController.executeLocalOrRoute(this, transcript)) {
            is PhoneVoiceController.CommandOutcome.EmergencyStop -> "__STOP__"
            is PhoneVoiceController.CommandOutcome.ArmDictationMode -> {
                armDictationWindow()
                AndroidAudioCoordinator.lastActionSummary = "Typing mode ready — speak now!"
                AndroidAudioCoordinator.speakQuickLocal("Go ahead, I am typing what you say.")
                "Typing mode ready for 15 seconds — speak now!"
            }
            is PhoneVoiceController.CommandOutcome.NeedsKindleExplain -> "__KINDLE__"
            is PhoneVoiceController.CommandOutcome.NeedsCameraVision -> {
                UniversalCameraHudController.ask(this, out.question, locale)
            }
            is PhoneVoiceController.CommandOutcome.CursorFeedback -> {
                AndroidAudioCoordinator.lastActionSummary = out.message
                CursorControls.FEEDBACK + out.message
            }
            is PhoneVoiceController.CommandOutcome.HandledLocally -> {
                AndroidAudioCoordinator.lastActionSummary = out.message.substringAfter("|")
                out.message
            }
            is PhoneVoiceController.CommandOutcome.NeedsAssistant -> null
        }
    }

    override fun armDictationWindow() {
        val svc = SkydiveOverlayService.instance
        if (svc != null) {
            svc.armDictationWindow(15_000L)
        } else {
            fallbackVoiceEngine?.armDictationWindow(15_000L)
            AndroidAudioCoordinator.onArmDictationWindow?.invoke(15_000L)
        }
    }

    override fun getVoiceLiveStatus(): String {
        val running = AndroidAudioCoordinator.isBackgroundVadRunning || AndroidAudioCoordinator.isManualRecording
        val heard = AndroidAudioCoordinator.lastHeardTranscript.replace("\n", " ").take(120)
        val act = AndroidAudioCoordinator.lastActionSummary.replace("\n", " ").take(140)
        return "$running\n$heard\n$act"
    }

    override fun getOwnerReferenceWavBase64(): String =
        VoiceIdentityVerifier.getReferenceWavBase64(this)

    override fun setActiveVoiceLocale(locale: String, strictLanguage: Boolean) {
        fallbackVoiceEngine?.updateLocale(locale, strictLanguage)
        SkydiveOverlayService.instance?.updateVoiceLocale(locale, strictLanguage)
    }

    override fun setCallAutopilotConfig(enabled: Boolean, mode: String, clonedVoiceId: String) {
        GoldyClonedCallAutopilot.saveConfig(this, enabled, mode, clonedVoiceId)
    }

    override fun triggerSimulatedIncomingCall(source: String, callerName: String, callerSampleSpeech: String, locale: String) {
        if (!SkydiveOverlayService.isRunning && Settings.canDrawOverlays(this)) {
            toggleOverlayService(true, locale)
        }
        GoldyClonedCallAutopilot.handleIncomingCall(
            context = this,
            source = source,
            callerName = callerName,
            callerSampleSpeech = callerSampleSpeech,
            locale = locale,
            simulateOnly = true
        )
    }

    override fun launchTouchlessCameraVision(spokenQuestion: String, locale: String) {
        if (spokenQuestion.isEmpty()) {
            if (!SystemCamera.open(this)) android.widget.Toast.makeText(this, "Camera unavailable", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val camIntent = Intent(this, TouchlessCameraVisionActivity::class.java).apply {
            putExtra(TouchlessCameraVisionActivity.EXTRA_QUESTION, if (spokenQuestion == "__LIVE_VIEW__") "" else spokenQuestion)
            putExtra(TouchlessCameraVisionActivity.EXTRA_LOCALE, locale)
        }
        runCatching { startActivity(camIntent) }
    }

    override fun onDestroy() {
        GoldyClonedCallAutopilot.stop(this)
        runCatching {
            getSharedPreferences("goldy_v3_prefs", MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(themePrefListener)
        }
        fallbackVoiceEngine?.stop()
        fallbackVoiceEngine = null
        if (AndroidBridgeHolder.host === this) AndroidBridgeHolder.host = null
        super.onDestroy()
    }
}
