package `in`.goldenskaraoke.sankalp.platform

/**
 * Platform bridge implemented natively on Android (Overlay, Accessibility, CameraX,
 * AudioRecord, MediaPlayer, Credential Manager) and iOS (ReplayKit, Dynamic Island
 * ActivityKit, AVAudioRecorder, AVAudioPlayer, UIActivityViewController).
 */
expect class PlatformBridge {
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
    fun startMicRecording(): Boolean
    fun stopMicRecordingWav(): ByteArray?
    fun playBase64Wav(base64Wav: String)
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
}
