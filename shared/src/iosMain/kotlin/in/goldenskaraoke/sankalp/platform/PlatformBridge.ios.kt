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
        // iOS camera picker integrates via SwiftUI bridge notification when invoked on device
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
        return if (ts > 0.0) "iOS ReplayKit Broadcast frame captured at epoch=$ts" else ""
    }

    actual fun isCallScreeningEnabled(): Boolean = true

    actual fun requestCallScreeningRole() {
        // iOS Call Directory / Live Voicemail extension routes through Settings -> Phone -> Call Blocking & Identification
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
}
