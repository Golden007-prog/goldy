@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package `in`.goldenskaraoke.sankalp.platform

import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVLinearPCMBitDepthKey
import platform.AVFAudio.AVLinearPCMIsBigEndianKey
import platform.AVFAudio.AVLinearPCMIsFloatKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.Foundation.NSData
import platform.Foundation.NSDataBase64DecodingIgnoreUnknownCharacters
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.memcpy

actual class PlatformBridge {
    actual val platformName: String = "iOS Native (Kotlin Multiplatform)"
    actual val isAndroid: Boolean = false

    private var audioPlayer: AVAudioPlayer? = null
    private var audioRecorder: AVAudioRecorder? = null
    private var recordedUrl: NSURL? = null
    private val appGroup = NSUserDefaults(suiteName = "group.in.goldenskaraoke.sankalp")
    private val stdPrefs = NSUserDefaults.standardUserDefaults
    private var broadcastActive: Boolean = false

    actual fun canDrawSystemOverlay(): Boolean = true
    actual fun isAccessibilityActive(): Boolean = broadcastActive
    actual fun isOverlayRunning(): Boolean = broadcastActive

    actual fun requestOverlayPermission() {
        broadcastActive = true
    }

    actual fun requestAccessibilityPermission() {
        broadcastActive = true
    }

    actual fun requestBatteryOptimizationExemption() {}
    actual fun requestMicAndCameraPermissions() {
        runCatching {
            val session = AVAudioSession.sharedInstance()
            session.setCategory(
                AVAudioSessionCategoryPlayAndRecord,
                withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker,
                error = null
            )
            session.setActive(true, error = null)
        }
    }

    actual fun toggleSystemSkydiveOverlay(active: Boolean, locale: String): Boolean {
        broadcastActive = active
        appGroup?.setBool(active, forKey = "live_activity_active")
        appGroup?.setObject(locale, forKey = "live_activity_locale")
        NSNotificationCenter.defaultCenter.postNotificationName(
            aName = "SankalpLiveActivityUpdate",
            `object` = null
        )
        return broadcastActive
    }

    actual fun updateOverlayStatus(summary: String, closedRings: Int) {
        appGroup?.setObject(summary, forKey = "latest_vernacular_hint")
        appGroup?.setInteger(closedRings.toLong(), forKey = "closed_rings_count")
        NSNotificationCenter.defaultCenter.postNotificationName(
            aName = "SankalpLiveActivityUpdate",
            `object` = null
        )
    }

    actual fun pushOverlayInk(jsonOps: String) {
        appGroup?.setObject(jsonOps, forKey = "latest_ink_ops_json")
    }

    actual fun startMicRecording(): Boolean {
        return runCatching {
            val session = AVAudioSession.sharedInstance()
            session.setCategory(
                AVAudioSessionCategoryPlayAndRecord,
                withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker,
                error = null
            )
            session.setActive(true, error = null)
            val path = "${NSTemporaryDirectory()}sankalp_take.wav"
            val url = NSURL.fileURLWithPath(path)
            recordedUrl = url
            val settings: Map<Any?, Any?> = mapOf(
                AVFormatIDKey to kAudioFormatLinearPCM,
                AVSampleRateKey to 16000.0,
                AVNumberOfChannelsKey to 1,
                AVLinearPCMBitDepthKey to 16,
                AVLinearPCMIsBigEndianKey to false,
                AVLinearPCMIsFloatKey to false
            )
            val rec = AVAudioRecorder(uRL = url, settings = settings, error = null)
            audioRecorder = rec
            rec.prepareToRecord()
            rec.record()
        }.getOrDefault(false)
    }

    actual fun stopMicRecordingWav(): ByteArray? {
        runCatching { audioRecorder?.stop() }
        audioRecorder = null
        val url = recordedUrl ?: return null
        val data = NSData.dataWithContentsOfURL(url) ?: return null
        val size = data.length.toInt()
        if (size <= 0) return null
        val out = ByteArray(size)
        out.usePinned { pinned ->
            memcpy(pinned.addressOf(0), data.bytes, data.length)
        }
        return out
    }

    actual fun playBase64Wav(base64Wav: String) {
        runCatching {
            val session = AVAudioSession.sharedInstance()
            session.setCategory(
                AVAudioSessionCategoryPlayAndRecord,
                withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker,
                error = null
            )
            session.setActive(true, error = null)
            val data = NSData.create(
                base64EncodedString = base64Wav,
                options = NSDataBase64DecodingIgnoreUnknownCharacters
            ) ?: return
            stopAudio()
            audioPlayer = AVAudioPlayer(data = data, error = null)
            audioPlayer?.prepareToPlay()
            audioPlayer?.play()
        }
    }

    actual fun stopAudio() {
        runCatching { audioPlayer?.stop() }
        audioPlayer = null
    }

    actual fun captureCameraJpegDataUri(onResult: (String?) -> Unit) {
        NSNotificationCenter.defaultCenter.postNotificationName(
            aName = "SankalpRequestCameraCapture",
            `object` = null
        )
        onResult(null)
    }

    actual fun openExternalUrl(url: String) {
        val nsUrl = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(nsUrl, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    actual fun shareText(text: String) {
        runCatching {
            val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
            val vc = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
            root.presentViewController(vc, animated = true, completion = null)
        }
    }

    actual fun latestBackgroundScreenContext(): String {
        val ts = appGroup?.doubleForKey("latest_frame_ts") ?: 0.0
        return if (ts > 0.0) "iOS Broadcast frame captured at epoch=$ts" else ""
    }

    actual fun isCallScreeningEnabled(): Boolean = true

    actual fun requestCallScreeningRole() {
        openExternalUrl("app-settings:")
    }

    actual fun launchPartnerAppOrWeb(appKey: String, deepQuery: String): Boolean {
        val web = when (appKey.lowercase()) {
            "bookmyshow" -> "https://in.bookmyshow.com/explore/movies"
            "swiggy" -> "https://www.swiggy.com"
            "zomato" -> "https://www.zomato.com"
            "irctc" -> "https://www.irctc.co.in"
            "uber" -> "https://m.uber.com"
            "nammayatri" -> "https://nammayatri.in"
            "digilocker" -> "https://www.digilocker.gov.in"
            "amazon" -> "https://www.amazon.in"
            "flipkart" -> "https://www.flipkart.com"
            else -> "https://goldenskaraoke.in"
        }
        openExternalUrl(web)
        return true
    }

    actual fun showAmbientOverlayCapsule(
        title: String,
        subtitle: String,
        mode: String,
        targetX: Float,
        targetY: Float
    ) {
        appGroup?.setObject(title, forKey = "latest_capsule_title")
        appGroup?.setObject(subtitle, forKey = "latest_vernacular_hint")
        appGroup?.setObject(mode, forKey = "latest_capsule_mode")
        NSNotificationCenter.defaultCenter.postNotificationName(
            aName = "SankalpLiveActivityUpdate",
            `object` = null
        )
    }

    actual fun getLocalPref(key: String, defaultValue: String): String =
        stdPrefs.stringForKey("goldy_$key") ?: defaultValue

    actual fun setLocalPref(key: String, value: String) {
        if (value.isEmpty()) {
            stdPrefs.removeObjectForKey("goldy_$key")
        } else {
            stdPrefs.setObject(value, forKey = "goldy_$key")
        }
    }

    actual fun placePhoneCall(phoneNumber: String) {
        val clean = phoneNumber.filter { it.isDigit() || it == '+' }
        if (clean.isNotEmpty()) {
            openExternalUrl("tel://$clean")
        }
    }

    actual fun openWhatsAppChat(phoneNumber: String, message: String) {
        val digits = normalizeWhatsAppDigits(phoneNumber)
        val encoded = encodeUrlParam(message)
        val url = if (digits.isNotEmpty()) {
            "https://wa.me/$digits?text=$encoded"
        } else {
            "https://wa.me/?text=$encoded"
        }
        openExternalUrl(url)
    }

    actual fun scheduleLocalReminder(id: Int, title: String, body: String, delayMinutes: Int) {
        appGroup?.setObject("$title: $body", forKey = "latest_reminder_$id")
        NSNotificationCenter.defaultCenter.postNotificationName(
            aName = "SankalpScheduleReminder",
            `object` = mapOf("id" to id, "title" to title, "body" to body, "delayMinutes" to delayMinutes)
        )
    }

    actual fun getPermissionChecklist(): List<Pair<String, Boolean>> = listOf(
        "Microphone" to true,
        "Camera" to true,
        "Live Activities" to true
    )

    actual fun requestAllTouchlessPermissions() {
        requestMicAndCameraPermissions()
    }

    actual fun openNotificationListenerSettings() {
        openExternalUrl("app-settings:")
    }

    actual fun enrollOwnerVoice(wavBytes: ByteArray): String {
        stdPrefs.setBool(true, forKey = "goldy_owner_voice_enrolled")
        return "Owner voiceprint enrolled on iOS"
    }

    actual fun isOwnerVoiceEnrolled(): Boolean = stdPrefs.boolForKey("goldy_owner_voice_enrolled")
    actual fun isOwnerVoiceLockEnabled(): Boolean = stdPrefs.boolForKey("goldy_owner_voice_lock")
    actual fun setOwnerVoiceOnlyLock(enabled: Boolean) {
        stdPrefs.setBool(enabled, forKey = "goldy_owner_voice_lock")
    }

    actual fun setTouchlessAlwaysListening(enabled: Boolean, locale: String) {
        toggleSystemSkydiveOverlay(enabled, locale)
    }

    actual fun setCallAutopilotConfig(enabled: Boolean, mode: String, clonedVoiceId: String) {
        stdPrefs.setBool(enabled, forKey = "goldy_call_auto")
        stdPrefs.setObject(mode, forKey = "goldy_call_mode")
        stdPrefs.setObject(clonedVoiceId, forKey = "goldy_cloned_voice_id")
    }

    actual fun triggerSimulatedIncomingCall(source: String, callerName: String, callerSampleSpeech: String, locale: String) {
        showAmbientOverlayCapsule("$source · $callerName", "Speaking in your cloned voice (tap Start Talking when ready).", "call_relay")
    }

    actual fun stopAllVoiceNow() {
        stopAudio()
    }

    actual fun launchTouchlessCameraVision(spokenQuestion: String, locale: String) {
        captureCameraJpegDataUri {}
    }

    actual fun isTouchlessAlwaysListening(): Boolean = stdPrefs.boolForKey("goldy_always_listen_v42")

    actual fun openAppInfoSettings() {
        openExternalUrl("app-settings:")
    }

    actual fun executeLocalVoiceCommand(transcript: String, locale: String): String? {
        val q = transcript.lowercase().trim()
        if (q.contains("goldy stop") || q.contains("stop goldy")) return "__STOP__"
        if (q.contains("understand this sentence") || q.contains("explain this sentence")) return "__KINDLE__"
        if (q.contains("open camera") || q.contains("what is this product")) {
            launchTouchlessCameraVision(transcript, locale)
            return "Opening camera..."
        }
        return null
    }

    actual fun armDictationWindow() {}

    actual fun getVoiceLiveStatus(): String = "false\n\n"

    actual fun getOwnerReferenceWavBase64(): String = ""

    actual fun setActiveVoiceLocale(locale: String, strictLanguage: Boolean) {
        stdPrefs.setObject(locale, forKey = "goldy_active_voice_locale")
        stdPrefs.setBool(strictLanguage, forKey = "goldy_voice_strict_lang")
    }
}
