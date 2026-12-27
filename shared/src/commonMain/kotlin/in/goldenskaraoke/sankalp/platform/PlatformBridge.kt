package `in`.goldenskaraoke.sankalp.platform

/**
 * Pure-Kotlin URL query encoder (commonMain safe for Android JVM + iOS ARM64).
 */
fun encodeUrlParam(value: String): String {
    val safe = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~"
    val bytes = value.encodeToByteArray()
    val sb = StringBuilder(bytes.size * 2)
    for (b in bytes) {
        val code = b.toInt() and 0xFF
        val ch = code.toChar()
        if (code < 128 && safe.indexOf(ch) >= 0) {
            sb.append(ch)
        } else {
            val hex = code.toString(16).uppercase().padStart(2, '0')
            sb.append('%').append(hex)
        }
    }
    return sb.toString()
}

/**
 * Normalizes Indian / international phone numbers for WhatsApp `wa.me/` links.
 */
fun normalizeWhatsAppDigits(rawPhone: String): String {
    val digits = rawPhone.filter { it.isDigit() }
    return when {
        digits.length == 10 -> "91$digits"
        digits.startsWith("0") && digits.length == 11 -> "91${digits.drop(1)}"
        else -> digits
    }
}

/**
 * Platform bridge implemented natively on Android (Overlay, Accessibility, CameraX,
 * AudioRecord, MediaPlayer, Credential Manager, Dialer, WhatsApp, Notifications) and iOS
 * (ReplayKit, Dynamic Island ActivityKit, AVAudioRecorder, AVAudioPlayer, NSUserDefaults, UIApplication).
 */
expect class PlatformBridge() {
    val platformName: String
    val isAndroid: Boolean
    fun canDrawSystemOverlay(): Boolean
    fun isAccessibilityActive(): Boolean
    fun isOverlayRunning(): Boolean
    fun requestOverlayPermission()
    fun requestAccessibilityPermission()
    fun requestBatteryOptimizationExemption()
    fun requestMicAndCameraPermissions()
    fun toggleSystemSkydiveOverlay(active: Boolean, locale: String): Boolean
    fun updateOverlayStatus(summary: String, closedRings: Int)
    fun pushOverlayInk(jsonOps: String)
    fun canUseManualCommand(): Boolean
    fun voiceInterruptionEpoch(): Long
    fun startMicRecording(): Boolean
    fun stopMicRecordingWav(): ByteArray?
    fun playBase64Wav(base64Wav: String)
    fun speakLocalAnswer(text: String)
    fun isAnswerPlaying(): Boolean
    fun stopAudio()
    fun captureCameraJpegDataUri(onResult: (String?) -> Unit)
    fun openExternalUrl(url: String)
    fun shareText(text: String)
    fun latestBackgroundScreenContext(): String
    fun isCallScreeningEnabled(): Boolean
    fun requestCallScreeningRole()
    fun launchPartnerAppOrWeb(appKey: String, deepQuery: String = ""): Boolean
    fun showAmbientOverlayCapsule(
        title: String,
        subtitle: String,
        mode: String = "idle",
        targetX: Float = 0.5f,
        targetY: Float = 0.45f
    )
    fun getLocalPref(key: String, defaultValue: String = ""): String
    fun setLocalPref(key: String, value: String)
    fun placePhoneCall(phoneNumber: String)
    fun openWhatsAppChat(phoneNumber: String, message: String)
    fun cancelGoalReminder(id: Int)
    fun scheduleGoalReminder(id: Int, title: String, body: String, dueAtMillis: Long, route: String): Boolean
    fun requestFeaturePermission(feature: String)
    fun scheduleLocalReminder(id: Int, title: String, body: String, delayMinutes: Int)
    // Goldy v4.0 Touchless Voice, Permissions, Cloned-Voice Call Autopilot & Auto-Snap CameraX
    fun getPermissionChecklist(): List<Pair<String, Boolean>>
    fun requestAllTouchlessPermissions()
    fun openNotificationListenerSettings()
    fun enrollOwnerVoice(wavBytes: ByteArray, keepReference: Boolean): Boolean
    fun canRefreshOwnerVoice(): Boolean
    fun refreshOwnerVoice(): Boolean
    fun verifyWakeSample(wav: ByteArray): Boolean
    fun verifyCommandVoice(wav: ByteArray): Boolean
    fun isOwnerVoiceEnrolled(): Boolean
    fun isOwnerVoiceLockEnabled(): Boolean
    fun setOwnerVoiceOnlyLock(enabled: Boolean)
    fun setTouchlessAlwaysListening(enabled: Boolean, locale: String)
    fun setCallAutopilotConfig(enabled: Boolean, mode: String, clonedVoiceId: String)
    fun triggerSimulatedIncomingCall(source: String, callerName: String, callerSampleSpeech: String, locale: String)
    fun stopAllVoiceNow()
    fun launchTouchlessCameraVision(spokenQuestion: String, locale: String)
    fun isTouchlessAlwaysListening(): Boolean
    fun openAppInfoSettings()
    fun executeLocalVoiceCommand(transcript: String, locale: String): String?
    fun armDictationWindow()
    fun getVoiceLiveStatus(): String
    fun getOwnerReferenceWavBase64(): String
    fun setActiveVoiceLocale(locale: String, strictLanguage: Boolean)
}

internal expect fun privateRandomBytes(count: Int): ByteArray

internal expect fun startPrivateVoiceTrial(): `in`.goldenskaraoke.sankalp.brain.VoiceTrial.Recording?
