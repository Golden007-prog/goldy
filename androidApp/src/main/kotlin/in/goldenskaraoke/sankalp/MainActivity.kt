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

        setContent {
            GoldenSankalpApp(
                bridge = bridge,
                onRequestNativeGoogleSignIn = { callback -> launchGoogleCredentialManager(callback) }
            )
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
            intent.putExtra(SkydiveOverlayService.EXTRA_LOCALE, locale)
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
            .putBoolean("always_listen_v41", enabled)
            .putBoolean("always_listen", enabled)
            .apply()
        if (enabled && !SkydiveOverlayService.isRunning && Settings.canDrawOverlays(this)) {
            toggleOverlayService(true, locale)
        }
        SkydiveOverlayService.instance?.setAlwaysListeningEnabled(enabled, locale)
    }

    override fun isTouchlessAlwaysListening(): Boolean =
        getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).getBoolean("always_listen_v41", false)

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
            is PhoneVoiceController.CommandOutcome.NeedsKindleExplain -> "__KINDLE__"
            is PhoneVoiceController.CommandOutcome.NeedsCameraVision -> {
                launchTouchlessCameraVision(out.question, locale)
                "Opening hands-free camera..."
            }
            is PhoneVoiceController.CommandOutcome.HandledLocally -> out.message
            is PhoneVoiceController.CommandOutcome.NeedsAssistant -> null
        }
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
        if (AndroidBridgeHolder.host === this) AndroidBridgeHolder.host = null
        super.onDestroy()
    }
}
