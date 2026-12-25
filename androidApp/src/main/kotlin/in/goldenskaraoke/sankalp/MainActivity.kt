package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder
import `in`.goldenskaraoke.sankalp.platform.AndroidNativeHost
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.ui.GoldenSankalpApp
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

class MainActivity : ComponentActivity(), AndroidNativeHost {

    private var pendingCameraCallback: ((String?) -> Unit)? = null
    private lateinit var bridge: PlatformBridge
    private var fallbackVoiceEngine: GoldyTouchlessVoiceEngine? = null

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions handled gracefully inside bridge */ }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* Role result inspected dynamically via RoleManager */ }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        val cb = pendingCameraCallback
        pendingCameraCallback = null
        if (bitmap == null) {
            cb?.invoke(null)
            return@registerForActivityResult
        }
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)
        val b64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        cb?.invoke("data:image/jpeg;base64,$b64")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AndroidAudioCoordinator.initContext(applicationContext)
        // Recover cleanly if a previous call test left the system microphone muted
        runCatching { (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.isMicrophoneMute = false }
        bridge = PlatformBridge()
        AndroidBridgeHolder.host = this
        intent?.dataString?.let { AndroidBridgeHolder.onOAuthDeepLink?.invoke(it) }
        ensureHandsFreeListenerActive("en-IN")

        setContent {
            GoldenSankalpApp(
                bridge = bridge,
                onRequestNativeGoogleSignIn = { callback -> launchGoogleCredentialManager(callback) }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        ensureHandsFreeListenerActive("en-IN")
    }

    override fun onPause() {
        fallbackVoiceEngine?.stop()
        super.onPause()
    }

    private fun readSavedVoiceLocale(): Pair<String, Boolean> {
        val prefs = getSharedPreferences("goldy_v3_prefs", MODE_PRIVATE)
        val loc = prefs.getString("active_voice_locale", "en-IN").orEmpty().ifBlank { "en-IN" }
        val strict = prefs.getString("voice_strict_lang", "true") != "false"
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
                    onCommand = { cmd ->
                        val res = executeLocalVoiceCommand(cmd, locale)
                        if (res != null && !res.startsWith("__")) {
                            AndroidAudioCoordinator.lastActionSummary = res
                            AndroidAudioCoordinator.speakQuickLocal(res)
                        }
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
            AndroidAudioCoordinator.onEmergencyStopAll = { fallbackVoiceEngine?.stop() }
            AndroidAudioCoordinator.onArmDictationWindow = { ms -> fallbackVoiceEngine?.armDictationWindow(ms) }
            AndroidAudioCoordinator.onUpdateVoiceLocale = { loc, st -> fallbackVoiceEngine?.updateLocale(loc, st) }
            fallbackVoiceEngine?.start(locale, strictLang)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { AndroidBridgeHolder.onOAuthDeepLink?.invoke(it) }
    }

    private fun launchGoogleCredentialManager(callback: (String?) -> Unit) {
        val webClientId = BuildConfig.GCP_WEB_CLIENT_ID
        if (webClientId.isBlank()) {
            callback(null) // Falls back gracefully to OAuth PKCE browser bounce
            return
        }
        lifecycleScope.launch {
            runCatching {
                val cm = CredentialManager.create(this@MainActivity)
                val opt = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val req = GetCredentialRequest.Builder().addCredentialOption(opt).build()
                val result = cm.getCredential(this@MainActivity, req)
                val idToken = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
                callback(idToken)
            }.onFailure {
                callback(null)
            }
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
            // Re-arm Always Listen whenever user explicitly turns Hands-Free Screen Mode ON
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

    override fun requestMicAndCameraPermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.ANSWER_PHONE_CALLS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionsLauncher.launch(perms.toTypedArray())
    }

    override fun launchCameraCapture(onResult: (String?) -> Unit) {
        pendingCameraCallback = onResult
        runCatching { cameraLauncher.launch(null) }.onFailure {
            pendingCameraCallback = null
            onResult(null)
        }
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

    override fun postReminderNotification(id: Int, title: String, body: String) {
        NotificationHelper.postReminder(this, id, title, body)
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
            "Microphone (Hey Goldy & Voice Clone)" to granted(Manifest.permission.RECORD_AUDIO),
            "Camera (Auto-Scan Products & Labels)" to granted(Manifest.permission.CAMERA),
            "Phone & Auto-Answer SIM Calls" to (granted(Manifest.permission.READ_PHONE_STATE) && granted(Manifest.permission.ANSWER_PHONE_CALLS)),
            "Call Assistant Role (Busy Replies)" to isCallScreeningEnabled(),
            "WhatsApp Call Detection" to notifListenerEnabled,
            "Display Over Other Apps" to Settings.canDrawOverlays(this),
            "Touchless Screen Control" to accEnabled
        )
    }

    override fun requestAllTouchlessPermissions() {
        requestMicAndCameraPermissions()
        if (!Settings.canDrawOverlays(this)) {
            bridge.requestOverlayPermission()
        } else if (SankalpAccessibilityService.instance == null) {
            bridge.requestAccessibilityPermission()
        } else if (!isCallScreeningEnabled()) {
            requestCallScreeningRole()
        } else {
            openNotificationListenerSettings()
        }
    }

    override fun openNotificationListenerSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun enrollOwnerVoice(wavBytes: ByteArray): String {
        val vec = VoiceIdentityVerifier.enrollFromWavBytes(this, wavBytes)
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        VoiceIdentityVerifier.saveReferenceWavBase64(this, b64)
        return if (vec != null) "Voice ready · Locked to your voice"
        else "Please speak loudly for 8-12 seconds and try again."
    }

    override fun isOwnerVoiceEnrolled(): Boolean = VoiceIdentityVerifier.isEnrolled(this)
    override fun isOwnerVoiceLockEnabled(): Boolean = VoiceIdentityVerifier.isOwnerLockEnabled(this)
    override fun setOwnerVoiceOnlyLock(enabled: Boolean) {
        VoiceIdentityVerifier.setOwnerLockEnabled(this, enabled)
    }

    override fun setTouchlessAlwaysListening(enabled: Boolean, locale: String) {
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
        getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).getBoolean("always_listen_v43", true)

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
                launchTouchlessCameraVision(out.question, locale)
                "Opening hands-free camera..."
            }
            is PhoneVoiceController.CommandOutcome.HandledLocally -> {
                AndroidAudioCoordinator.lastActionSummary = out.message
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
        val camIntent = Intent(this, TouchlessCameraVisionActivity::class.java).apply {
            putExtra(TouchlessCameraVisionActivity.EXTRA_QUESTION, spokenQuestion)
            putExtra(TouchlessCameraVisionActivity.EXTRA_LOCALE, locale)
        }
        runCatching { startActivity(camIntent) }
    }

    override fun onDestroy() {
        fallbackVoiceEngine?.stop()
        fallbackVoiceEngine = null
        if (AndroidBridgeHolder.host === this) AndroidBridgeHolder.host = null
        super.onDestroy()
    }
}
