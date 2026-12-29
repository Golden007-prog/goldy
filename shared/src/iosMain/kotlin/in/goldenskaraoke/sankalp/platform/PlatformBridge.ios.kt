@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.DialTargets
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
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

actual class PlatformBridge actual constructor() {
    actual val platformName: String = "iOS Native (Kotlin Multiplatform)"
    actual val isAndroid: Boolean = false

    private var audioPlayer: AVAudioPlayer? = null
    private val localVoice by lazy { platform.AVFAudio.AVSpeechSynthesizer() }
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

    actual fun canUseManualCommand(): Boolean = true
    actual fun voiceInterruptionEpoch(): Long = 0L

    actual fun startMicRecording(): Boolean {
        if (audioRecorder != null) return false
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
        }.getOrDefault(false).also { started ->
            if (!started) {
                audioRecorder = null
                recordedUrl?.let { platform.Foundation.NSFileManager.defaultManager.removeItemAtURL(it, error = null) }
                recordedUrl = null
            }
        }
    }

    actual fun stopMicRecordingWav(): ByteArray? {
        runCatching { audioRecorder?.stop() }
        audioRecorder = null
        val url = recordedUrl ?: return null
        recordedUrl = null
        val data = try { NSData.dataWithContentsOfURL(url) } finally {
            platform.Foundation.NSFileManager.defaultManager.removeItemAtURL(url, error = null)
        } ?: return null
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

    actual fun speakLocalAnswer(text: String) {
        if (text.isBlank() || text.length > 1200) return
        stopAudio()
        val line = platform.AVFAudio.AVSpeechUtterance.speechUtteranceWithString(text)
        localVoice.speakUtterance(line)
    }

    actual fun isAnswerPlaying(): Boolean = audioPlayer?.playing == true || localVoice.speaking

    actual fun stopAudio() {
        if (localVoice.speaking) localVoice.stopSpeakingAtBoundary(platform.AVFAudio.AVSpeechBoundary.AVSpeechBoundaryImmediate)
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

    actual fun getLocalPref(key: String, defaultValue: String): String {
        if (key == "auth_access_token") {
            val owner = stdPrefs.stringForKey("goldy_auth_user_id").orEmpty()
            if (owner.isBlank()) return defaultValue
            AuthSessions.read(owner)?.let { return it.access }
            // Read-only compatibility for the old, access-only iOS session.
            return stdPrefs.stringForKey("goldy_auth_access_token")
                ?.takeIf { Renewal.status(it, owner, 0L) != Renewal.Status.INVALID } ?: defaultValue
        }
        return stdPrefs.stringForKey("goldy_$key") ?: defaultValue
    }

    actual fun setLocalPref(key: String, value: String) {
        if (key == "auth_access_token" || key == "auth_refresh_token") {
            stdPrefs.removeObjectForKey("goldy_$key")
            return
        }
        if (key == "auth_user_id") {
            val previous = getLocalPref(key, "")
            if (previous != value) {
                if (previous.isNotBlank()) stopAllVoiceNow()
                // Never expose partially swapped voice settings under a signed-in account.
                stdPrefs.removeObjectForKey("goldy_auth_user_id")
                for (field in listOf("cloned_voice_id", "clone_lang_code", "selected_voice_id", "selected_voice_model",
                    "voice_pace", "call_autopilot", "call_mode", "call_auto", "owner_voice_enrolled", "owner_voice_lock")) {
                    val activeKey = "goldy_$field"
                    val outgoing = "goldy_voice_account:$previous:$field"
                    val old = stdPrefs.objectForKey(activeKey)
                    if (old == null) stdPrefs.removeObjectForKey(outgoing) else stdPrefs.setObject(old, forKey = outgoing)
                    val incoming = if (value.isBlank()) null else stdPrefs.objectForKey("goldy_voice_account:$value:$field")
                    if (incoming == null) stdPrefs.removeObjectForKey(activeKey) else stdPrefs.setObject(incoming, forKey = activeKey)
                }
                stdPrefs.removeObjectForKey("goldy_always_listen_v42")
                for (field in listOf("latest_capsule_title", "latest_vernacular_hint", "latest_capsule_mode", "latest_ink_ops_json")) {
                    appGroup?.removeObjectForKey(field)
                }
            }
        }
        if (value.isEmpty()) {
            stdPrefs.removeObjectForKey("goldy_$key")
        } else {
            stdPrefs.setObject(value, forKey = "goldy_$key")
        }
    }

    actual fun placePhoneCall(phoneNumber: String) {
        val clean = DialTargets.number(phoneNumber) ?: return
        openExternalUrl("tel:$clean")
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

    // There is no notification delegate in this target yet. Never report an unscheduled alert as saved.
    actual fun cancelGoalReminder(id: Int) = Unit

    actual fun scheduleGoalReminder(id: Int, title: String, body: String, dueAtMillis: Long, route: String): Boolean = false

    actual fun requestFeaturePermission(feature: String) {
        if (feature == "microphone" || feature == "camera") requestMicAndCameraPermissions() else openAppInfoSettings()
    }

    actual fun scheduleLocalReminder(id: Int, title: String, body: String, delayMinutes: Int) {
        // No native reminder scheduler is connected. Do not persist an undeliverable notification.
        LocalCommands.pendingNavigation.value =
            "${LocalCommands.NAV}|Use Reminders on your iPhone to set this alert."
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

    actual fun enrollOwnerVoice(wavBytes: ByteArray, keepReference: Boolean): Boolean {
        return false
    }

    actual fun canRefreshOwnerVoice(): Boolean = false
    actual fun refreshOwnerVoice(): Boolean = false
    actual fun verifyWakeSample(wav: ByteArray): Boolean = false
    actual fun verifyCommandVoice(wav: ByteArray): Boolean = false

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
        PrivateLevelCheck.stop()
        runCatching { audioRecorder?.stop() }
        audioRecorder = null
        recordedUrl?.let { platform.Foundation.NSFileManager.defaultManager.removeItemAtURL(it, error = null) }
        recordedUrl = null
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
        `in`.goldenskaraoke.sankalp.brain.GoalStarter.route(transcript, getLocalPref("auth_user_id", ""))?.let { return it }
        val rust = `in`.goldenskaraoke.sankalp.rustLocal ?: return "Restart Goldy to restore local controls."
        rust(transcript, locale)?.let { return it }
        val spoken = `in`.goldenskaraoke.sankalp.brain.EverydaySpeech.canonical(transcript)
        val result = LocalCommands.handleChecked(spoken, unavailable = { intent ->
            manualControl(intent)?.let { "Nothing changed. $it" }
        }) { step ->
            val instruction = manualControl(step)
            val answer = if (instruction == null) executeIntent(step, transcript, locale) else null
            if (answer == null) LocalCommands.Step.Halt(instruction ?: LocalCommands.UNSUPPORTED)
            else LocalCommands.Step.Done(answer)
        }
        if (result != null) return result
        if (`in`.goldenskaraoke.sankalp.brain.CursorControls.recognizes(transcript))
            return "Goldy Cursor is available on Android. Tap the control yourself on iPhone."
        val intent = BasicActions90kEngine.parseBasicIntent(spoken) ?: return null
        return executeIntent(intent, transcript, locale)
    }

    private fun manualControl(intent: BasicVoiceIntent): String? = when (intent) {
        is BasicVoiceIntent.SetAlarmOrTimer -> "Use Clock on your iPhone to set a timer or alarm."
        is BasicVoiceIntent.AudioMediaControl -> "Use the sound controls on your iPhone."
        is BasicVoiceIntent.OpenSettingsPanel -> if (intent.panel.startsWith("dnd"))
            "Turn on Do Not Disturb in Control Center under Focus." else "Open Settings on your iPhone."
        else -> null
    }

    private fun executeIntent(intent: BasicVoiceIntent, transcript: String, locale: String): String? {
        return when (intent) {
            is BasicVoiceIntent.EmergencyStop -> "__STOP__"
            is BasicVoiceIntent.InstantMathOrConvert -> intent.answerText
            is BasicVoiceIntent.InAppControl -> "__NAV__:${intent.routeOrOp}|${intent.confirmation}"
            is BasicVoiceIntent.ScreenReadOrExplain -> if (intent.mode == "explain_sentence") "__KINDLE__" else null
            is BasicVoiceIntent.HardwareCameraTorch -> if (intent.op in setOf("native_camera", "goldy_vision", "qr_scanner")) {
                launchTouchlessCameraVision(transcript, locale)
                "Opening camera..."
            } else null
            is BasicVoiceIntent.OpenApp -> {
                val url = intent.fallbackWebUrl ?: return "Open ${intent.cleanAppName} from your Home Screen."
                openExternalUrl(url)
                "Opening ${intent.cleanAppName}."
            }
            is BasicVoiceIntent.YouTubeSearchOrPlay -> {
                val url = when {
                    intent.shortsOnly -> "https://m.youtube.com/shorts"
                    intent.query.isNotBlank() -> "https://www.youtube.com/results?search_query=${encodeUrlParam(intent.query)}"
                    else -> "https://m.youtube.com"
                }
                openExternalUrl(url)
                "Opening YouTube."
            }
            is BasicVoiceIntent.WebOrStoreSearch -> {
                val enc = encodeUrlParam(intent.query)
                openExternalUrl("https://www.google.com/search?q=$enc")
                "Searching for ${intent.query}."
            }
            is BasicVoiceIntent.NavigateMaps -> {
                openExternalUrl("https://maps.google.com/?q=${encodeUrlParam(intent.destination)}")
                "Opening directions to ${intent.destination}."
            }
            is BasicVoiceIntent.SetAlarmOrTimer, is BasicVoiceIntent.AudioMediaControl,
            is BasicVoiceIntent.OpenSettingsPanel -> manualControl(intent)
            is BasicVoiceIntent.PlaceCall -> {
                val phone = DialTargets.number(intent.target) ?: return "Choose the contact in Phone or say the full number."
                placePhoneCall(phone)
                "Opening your phone app."
            }
            is BasicVoiceIntent.SendMessage -> {
                if (intent.channel != "whatsapp") return "Use Messages on your iPhone to send this."
                val phone = DialTargets.number(intent.recipient) ?: return "Use a full phone number for the draft."
                openWhatsAppChat(phone, intent.message)
                "Opening message draft for ${intent.recipient}."
            }
            is BasicVoiceIntent.CreateReminderOrNote -> {
                when {
                    intent.isCalendar -> "Use Calendar on your iPhone to schedule this event."
                    intent.delayMinutes == 0 -> "Use Notes on your iPhone to save this."
                    else -> "Use Reminders on your iPhone to set this alert."
                }
            }
            is BasicVoiceIntent.ClickOnScreen -> if (intent.paymentBlocked) {
                "Paused safely before '${intent.targetLabel}'. Please confirm personally."
            } else null
            else -> null
        }
    }

    actual fun armDictationWindow() {}

    actual fun getVoiceLiveStatus(): String = "false\n\n"

    actual fun getOwnerReferenceWavBase64(): String = ""

    actual fun setActiveVoiceLocale(locale: String, strictLanguage: Boolean) {
        stdPrefs.setObject(locale, forKey = "goldy_active_voice_locale")
        stdPrefs.setBool(strictLanguage, forKey = "goldy_voice_strict_lang")
    }
}

internal actual fun privateRandomBytes(count: Int): ByteArray = ByteArray(count).also { bytes ->
    bytes.usePinned { pinned ->
        check(platform.Security.SecRandomCopyBytes(platform.Security.kSecRandomDefault, count.toULong(), pinned.addressOf(0)) == 0)
    }
}

internal actual fun startPrivateVoiceTrial(): `in`.goldenskaraoke.sankalp.brain.VoiceTrial.Recording? = null
