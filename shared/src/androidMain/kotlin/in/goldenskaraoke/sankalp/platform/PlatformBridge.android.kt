package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID

interface AndroidNativeHost {
    fun getContext(): Context
    fun isOverlayServiceRunning(): Boolean
    fun getAccessibilityScreenSummary(): String
    fun isAccessibilityConnected(): Boolean
    fun toggleOverlayService(active: Boolean, locale: String): Boolean
    fun updateOverlayNotification(summary: String, closedRings: Int)
    fun pushInkToOverlay(jsonOps: String)
    fun requestMicAndCameraPermissions()
    fun launchCameraCapture(onResult: (String?) -> Unit)
    fun isCallScreeningEnabled(): Boolean
    fun requestCallScreeningRole()
    fun launchPartnerAppOrWeb(appKey: String, deepQuery: String): Boolean
    fun showAmbientCapsule(title: String, subtitle: String, mode: String, targetX: Float, targetY: Float)
    fun cancelGoalReminder(id: Int)
    fun scheduleGoalReminder(id: Int, title: String, body: String, dueAtMillis: Long, route: String): Boolean
    fun requestFeaturePermission(feature: String)
    fun scheduleReminder(id: Int, title: String, body: String, delayMinutes: Int)
    fun getPermissionChecklist(): List<Pair<String, Boolean>>
    fun requestAllTouchlessPermissions()
    fun openNotificationListenerSettings()
    fun enrollOwnerVoice(wavBytes: ByteArray, keepReference: Boolean): Boolean
    fun verifyCommandVoice(wav: ByteArray): Boolean
    fun isOwnerVoiceEnrolled(): Boolean
    fun isOwnerVoiceLockEnabled(): Boolean
    fun setOwnerVoiceOnlyLock(enabled: Boolean)
    fun setTouchlessAlwaysListening(enabled: Boolean, locale: String)
    fun isTouchlessAlwaysListening(): Boolean
    fun openAppInfoSettings()
    fun executeLocalVoiceCommand(transcript: String, locale: String): String?
    fun armDictationWindow()
    fun getVoiceLiveStatus(): String
    fun getOwnerReferenceWavBase64(): String
    fun setActiveVoiceLocale(locale: String, strictLanguage: Boolean)
    fun setCallAutopilotConfig(enabled: Boolean, mode: String, clonedVoiceId: String)
    fun triggerSimulatedIncomingCall(source: String, callerName: String, callerSampleSpeech: String, locale: String)
    fun launchTouchlessCameraVision(spokenQuestion: String, locale: String)
}

object AndroidBridgeHolder {
    @Volatile
    var host: AndroidNativeHost? = null
        set(value) {
            field = value
            if (value != null) {
                AndroidAudioCoordinator.initContext(value.getContext())
            }
        }

    @Volatile
    var onOAuthDeepLink: ((String) -> Unit)? = null
}

/**
 * Process-wide singleton audio coordinator so MainActivity, SkydiveOverlayService,
 * TouchlessCameraVisionActivity, and GoldyClonedCallAutopilot share ONE MediaPlayer
 * and ONE manual AudioRecord — preventing cross-instance audio leaks, mic contention,
 * and silent failures when MainActivity is backgrounded.
 */
object AndroidAudioCoordinator {
    @Volatile
    var appContext: Context? = null

    @Volatile
    var isPlayingAudio: Boolean = false

    @Volatile
    var isManualRecording: Boolean = false

    @Volatile
    var lastPlaybackEndedAtMs: Long = 0L

    @Volatile
    var muteVadUntilMs: Long = 0L

    @Volatile
    var isBackgroundVadRunning: Boolean = false

    @Volatile
    var lastHeardTranscript: String = ""

    @Volatile
    var lastActionSummary: String = ""

    @Volatile
    var onPauseBackgroundVoice: (() -> Unit)? = null

    @Volatile
    var onResumeBackgroundVoice: (() -> Unit)? = null

    @Volatile
    var onEmergencyStopAll: (() -> Unit)? = null

    @Volatile
    var onArmDictationWindow: ((Long) -> Unit)? = null

    @Volatile
    var onUpdateVoiceLocale: ((String, Boolean) -> Unit)? = null

    private var mediaPlayer: MediaPlayer? = null
    private var localTts: TextToSpeech? = null
    private var localTtsReady: Boolean = false
    private var pendingQuickSpeech: String? = null
    private var recorder: AudioRecord? = null
    private var recordingThread: Thread? = null
    private var pcmBuffer = ByteArrayOutputStream()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun initContext(ctx: Context) {
        appContext = ctx.applicationContext
    }

    fun playWakeAckTone() {
        val wasPlaying = isPlayingAudio
        val now = System.currentTimeMillis()
        muteVadUntilMs = now + 420L
        if (!wasPlaying) isPlayingAudio = true
        Thread {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
                tg.startTone(ToneGenerator.TONE_PROP_ACK, 90)
                Thread.sleep(150)
                tg.release()
            }
            lastPlaybackEndedAtMs = System.currentTimeMillis()
            if (!wasPlaying && mediaPlayer == null) {
                isPlayingAudio = false
            }
        }.apply { isDaemon = true; name = "GoldyAckTone" }.start()
    }

    fun speakQuickLocal(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || clean.length > 220) return
        val ctx = resolveContext() ?: return
        mainHandler.post {
            if (localTts == null) {
                pendingQuickSpeech = clean
                runCatching {
                    localTts = TextToSpeech(ctx.applicationContext) { status ->
                        localTtsReady = status == TextToSpeech.SUCCESS
                        if (localTtsReady) {
                            localTts?.language = Locale("en", "IN")
                            localTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {
                                    isPlayingAudio = true
                                }
                                override fun onDone(utteranceId: String?) {
                                    lastPlaybackEndedAtMs = System.currentTimeMillis()
                                    if (mediaPlayer == null) isPlayingAudio = false
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    lastPlaybackEndedAtMs = System.currentTimeMillis()
                                    if (mediaPlayer == null) isPlayingAudio = false
                                }
                            })
                            pendingQuickSpeech?.let { msg ->
                                pendingQuickSpeech = null
                                speakQuickInternal(msg)
                            }
                        }
                    }
                }
            } else if (localTtsReady) {
                speakQuickInternal(clean)
            } else {
                pendingQuickSpeech = clean
            }
        }
    }

    private fun speakQuickInternal(text: String) {
        runCatching {
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            }
            isPlayingAudio = true
            localTts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "goldy_${UUID.randomUUID()}")
        }.onFailure {
            if (mediaPlayer == null) isPlayingAudio = false
        }
    }

    fun resolveContext(): Context? = AndroidBridgeHolder.host?.getContext() ?: appContext

    @Synchronized
    fun playBase64Wav(base64Wav: String, onError: () -> Unit = {}) {
        val ctx = resolveContext() ?: return onError()
        if (base64Wav.length < 100 || base64Wav == "null") return onError()
        fun playbackFailed(failed: MediaPlayer) {
            val current = synchronized(this@AndroidAudioCoordinator) {
                (mediaPlayer === failed).also { ownsPlayer ->
                    if (ownsPlayer) {
                        mediaPlayer = null
                        isPlayingAudio = false
                        lastPlaybackEndedAtMs = System.currentTimeMillis()
                    }
                }
            }
            runCatching { failed.release() }
            if (current) onError()
        }
        runCatching {
            stopAudioInternal()
            val bytes = Base64.decode(base64Wav, Base64.DEFAULT)
            val tmp = File(ctx.cacheDir, "goldy_voice.wav")
            FileOutputStream(tmp).use { it.write(bytes) }
            val mp = MediaPlayer().apply {
                mediaPlayer = this
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(tmp.absolutePath)
                setOnPreparedListener { ready ->
                    synchronized(this@AndroidAudioCoordinator) {
                        if (mediaPlayer !== ready) return@setOnPreparedListener
                        runCatching { ready.start() }.onFailure { playbackFailed(ready) }
                    }
                }
                setOnCompletionListener {
                    synchronized(this@AndroidAudioCoordinator) {
                        if (mediaPlayer === it) {
                            mediaPlayer = null
                            isPlayingAudio = false
                            lastPlaybackEndedAtMs = System.currentTimeMillis()
                        }
                    }
                    runCatching { it.release() }
                }
                setOnErrorListener { failed, _, _ ->
                    playbackFailed(failed)
                    true
                }
                prepareAsync()
            }
            isPlayingAudio = mediaPlayer === mp
        }.onFailure {
            mediaPlayer?.let { playbackFailed(it) } ?: run {
                isPlayingAudio = false
                onError()
            }
        }
    }

    @Synchronized
    fun stopAudio() {
        stopAudioInternal()
    }

    private fun stopAudioInternal() {
        val mp = mediaPlayer
        mediaPlayer = null
        pendingQuickSpeech = null
        runCatching { localTts?.stop() }
        isPlayingAudio = false
        lastPlaybackEndedAtMs = System.currentTimeMillis()
        if (mp != null) {
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
    }

    /**
     * Stops active spoken output & TTS WITHOUT turning off Always Listen ("Hey Goldy").
     */
    fun pauseActiveSpeechOnly() {
        stopAudio()
        lastActionSummary = "Stopped speaking — still ready for 'Hey Goldy'."
    }

    @Suppress("MissingPermission")
    @Synchronized
    fun startManualRecording(): Boolean {
        if (isManualRecording) return false
        val ctx = resolveContext() ?: return false
        // Never override mute set by a call, the device owner or the user.
        if ((ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.isMicrophoneMute == true) return false
        return runCatching {
            stopAudioInternal()
            // Release continuous background VAD mic synchronously so there is zero hardware contention
            onPauseBackgroundVoice?.invoke()

            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                onResumeBackgroundVoice?.invoke()
                return false
            }
            val rec = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                onResumeBackgroundVoice?.invoke()
                return false
            }
            val sink = ByteArrayOutputStream()
            pcmBuffer = sink
            recorder = rec
            isManualRecording = true
            rec.startRecording()
            recordingThread = Thread {
                val buf = ByteArray(minBuf)
                while (isManualRecording) {
                    val read = runCatching { rec.read(buf, 0, buf.size) }.getOrDefault(-1)
                    if (read > 0) {
                        VoiceLevel.pcm16(buf, read)
                        sink.write(buf, 0, read)
                    } else if (read < 0) {
                        break
                    }
                }
            }.apply { name = "GoldyManualMic" }.also { it.start() }
            true
        }.getOrElse {
            stopManualRecordingInternal()
            onResumeBackgroundVoice?.invoke()
            false
        }
    }

    @Synchronized
    fun stopManualRecordingWav(): ByteArray? {
        val pcm = stopManualRecordingInternal()
        onResumeBackgroundVoice?.invoke()
        if (pcm.isEmpty()) return null
        return wrapPcmAsWav(pcm, sampleRate = 16000, channels = 1, bitsPerSample = 16)
    }

    private fun stopManualRecordingInternal(): ByteArray {
        isManualRecording = false
        val t = recordingThread
        recordingThread = null
        val rec = recorder
        recorder = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { t?.join(450) }
            runCatching { rec.release() }
        }
        VoiceLevel.reset()
        val out = pcmBuffer.toByteArray()
        pcmBuffer = ByteArrayOutputStream()
        return out
    }

    fun stopAllVoiceNow() {
        VoiceLevel.stops.tryEmit(Unit)
        stopAudio()
        synchronized(this) {
            if (isManualRecording) {
                stopManualRecordingInternal()
            }
        }
        resolveContext()?.let { ctx ->
            ctx.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("always_listen_v43", false)
                .putBoolean("always_listen_v42", false)
                .putBoolean("always_listen_v41", false)
                .putBoolean("always_listen", false)
                .apply()
            lastActionSummary = "Stopped immediately."
        }
        // NEVER start SkydiveOverlayService from a Stop button!
        onEmergencyStopAll?.invoke()
    }

    fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1.toShort())
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray())
        header.putInt(pcm.size)
        return header.array() + pcm
    }
}

actual class PlatformBridge actual constructor() {
    actual val platformName: String = "Android ${Build.VERSION.RELEASE}"
    actual val isAndroid: Boolean = true

    actual fun canDrawSystemOverlay(): Boolean {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return false
        return Settings.canDrawOverlays(ctx)
    }

    actual fun isAccessibilityActive(): Boolean =
        AndroidBridgeHolder.host?.isAccessibilityConnected() == true

    actual fun isOverlayRunning(): Boolean =
        AndroidBridgeHolder.host?.isOverlayServiceRunning() == true

    actual fun requestOverlayPermission() {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${ctx.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        }
    }

    actual fun requestAccessibilityPermission() {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return
        runCatching {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        }
    }

    actual fun requestBatteryOptimizationExemption() {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            }
        }
    }

    actual fun requestMicAndCameraPermissions() {
        AndroidBridgeHolder.host?.requestMicAndCameraPermissions()
    }

    actual fun toggleSystemSkydiveOverlay(active: Boolean, locale: String): Boolean =
        AndroidBridgeHolder.host?.toggleOverlayService(active, locale) ?: false

    actual fun updateOverlayStatus(summary: String, closedRings: Int) {
        AndroidBridgeHolder.host?.updateOverlayNotification(summary, closedRings)
    }

    actual fun pushOverlayInk(jsonOps: String) {
        AndroidBridgeHolder.host?.pushInkToOverlay(jsonOps)
    }

    actual fun startMicRecording(): Boolean = AndroidAudioCoordinator.startManualRecording()

    actual fun stopMicRecordingWav(): ByteArray? = AndroidAudioCoordinator.stopManualRecordingWav()

    actual fun playBase64Wav(base64Wav: String) {
        AndroidAudioCoordinator.playBase64Wav(base64Wav)
    }

    actual fun stopAudio() {
        AndroidAudioCoordinator.stopAudio()
    }

    actual fun captureCameraJpegDataUri(onResult: (String?) -> Unit) {
        val host = AndroidBridgeHolder.host
        if (host == null) {
            onResult(null)
            return
        }
        host.launchCameraCapture(onResult)
    }

    actual fun openExternalUrl(url: String) {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        }
    }

    actual fun shareText(text: String) {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(send, "Share with Goldy")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        }
    }

    actual fun latestBackgroundScreenContext(): String =
        AndroidBridgeHolder.host?.getAccessibilityScreenSummary() ?: ""

    actual fun isCallScreeningEnabled(): Boolean =
        AndroidBridgeHolder.host?.isCallScreeningEnabled() ?: false

    actual fun requestCallScreeningRole() {
        AndroidBridgeHolder.host?.requestCallScreeningRole()
    }

    actual fun launchPartnerAppOrWeb(appKey: String, deepQuery: String): Boolean =
        AndroidBridgeHolder.host?.launchPartnerAppOrWeb(appKey, deepQuery) ?: false

    actual fun showAmbientOverlayCapsule(
        title: String,
        subtitle: String,
        mode: String,
        targetX: Float,
        targetY: Float
    ) {
        AndroidBridgeHolder.host?.showAmbientCapsule(title, subtitle, mode, targetX, targetY)
    }

    actual fun getLocalPref(key: String, defaultValue: String): String {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return defaultValue
        val prefs = ctx.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        return prefs.getString(key, defaultValue) ?: defaultValue
    }

    actual fun setLocalPref(key: String, value: String) = updateLocalPref(key, value) {}

    // Commit account, session and voice preferences together. No mixed-account interval.
    internal fun updateLocalPref(key: String, value: String, extra: android.content.SharedPreferences.Editor.() -> Unit) {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return
        val prefs = ctx.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val previous = if (key == "auth_user_id") prefs.getString(key, "").orEmpty() else value
        if (previous != value) {
            if (previous.isNotBlank()) AndroidAudioCoordinator.stopAllVoiceNow()
            AndroidAudioCoordinator.lastHeardTranscript = ""
            AndroidAudioCoordinator.lastActionSummary = ""
            if (!prefs.contains("voice_legacy_owner")) editor.putString("voice_legacy_owner", previous)
            // Overlay readers use the active keys. Swap them atomically with the account ID.
            for (field in listOf("cloned_voice_id", "clone_lang_code", "selected_voice_id", "selected_voice_model",
                "voice_pace", "call_autopilot", "call_mode")) {
                val old = prefs.getString(field, null)
                val outgoing = "voice_account:$previous:$field"
                if (old == null) editor.remove(outgoing) else editor.putString(outgoing, old)
                val incoming = if (value.isBlank()) null else prefs.getString("voice_account:$value:$field", null)
                if (incoming == null) editor.remove(field) else editor.putString(field, incoming)
            }
        }
        editor.apply {
            if (value.isEmpty()) remove(key) else putString(key, value)
            extra()
        }.apply()
    }

    actual fun placePhoneCall(phoneNumber: String) {
        val ctx = AndroidAudioCoordinator.resolveContext() ?: return
        val clean = phoneNumber.filter { it.isDigit() || it == '+' }
        if (clean.isEmpty()) return
        runCatching {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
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

    actual fun cancelGoalReminder(id: Int) { AndroidBridgeHolder.host?.cancelGoalReminder(id) }

    actual fun scheduleGoalReminder(id: Int, title: String, body: String, dueAtMillis: Long, route: String): Boolean =
        AndroidBridgeHolder.host?.scheduleGoalReminder(id, title, body, dueAtMillis, route) ?: false

    actual fun requestFeaturePermission(feature: String) {
        AndroidBridgeHolder.host?.requestFeaturePermission(feature)
    }

    actual fun scheduleLocalReminder(id: Int, title: String, body: String, delayMinutes: Int) {
        AndroidBridgeHolder.host?.scheduleReminder(id, title, body, delayMinutes)
    }

    actual fun getPermissionChecklist(): List<Pair<String, Boolean>> =
        AndroidBridgeHolder.host?.getPermissionChecklist() ?: emptyList()

    actual fun requestAllTouchlessPermissions() {
        AndroidBridgeHolder.host?.requestAllTouchlessPermissions()
    }

    actual fun openNotificationListenerSettings() {
        AndroidBridgeHolder.host?.openNotificationListenerSettings()
    }

    actual fun enrollOwnerVoice(wavBytes: ByteArray, keepReference: Boolean): Boolean =
        AndroidBridgeHolder.host?.enrollOwnerVoice(wavBytes, keepReference) == true

    actual fun verifyCommandVoice(wav: ByteArray): Boolean = AndroidBridgeHolder.host?.verifyCommandVoice(wav) == true

    actual fun isOwnerVoiceEnrolled(): Boolean =
        AndroidBridgeHolder.host?.isOwnerVoiceEnrolled() ?: false

    actual fun isOwnerVoiceLockEnabled(): Boolean =
        AndroidBridgeHolder.host?.isOwnerVoiceLockEnabled() ?: false

    actual fun setOwnerVoiceOnlyLock(enabled: Boolean) {
        AndroidBridgeHolder.host?.setOwnerVoiceOnlyLock(enabled)
    }

    actual fun setTouchlessAlwaysListening(enabled: Boolean, locale: String) {
        AndroidBridgeHolder.host?.setTouchlessAlwaysListening(enabled, locale)
    }

    actual fun isTouchlessAlwaysListening(): Boolean =
        AndroidBridgeHolder.host?.isTouchlessAlwaysListening() ?: false

    actual fun openAppInfoSettings() {
        AndroidBridgeHolder.host?.openAppInfoSettings()
    }

    actual fun executeLocalVoiceCommand(transcript: String, locale: String): String? =
        AndroidBridgeHolder.host?.executeLocalVoiceCommand(transcript, locale)

    actual fun armDictationWindow() {
        AndroidBridgeHolder.host?.armDictationWindow()
    }

    actual fun getVoiceLiveStatus(): String =
        AndroidBridgeHolder.host?.getVoiceLiveStatus() ?: "false\n\n"

    actual fun getOwnerReferenceWavBase64(): String =
        AndroidBridgeHolder.host?.getOwnerReferenceWavBase64().orEmpty()

    actual fun setActiveVoiceLocale(locale: String, strictLanguage: Boolean) {
        setLocalPref("active_voice_locale", locale)
        setLocalPref("voice_strict_lang", strictLanguage.toString())
        AndroidAudioCoordinator.onUpdateVoiceLocale?.invoke(locale, strictLanguage)
        AndroidBridgeHolder.host?.setActiveVoiceLocale(locale, strictLanguage)
    }

    actual fun setCallAutopilotConfig(enabled: Boolean, mode: String, clonedVoiceId: String) {
        AndroidBridgeHolder.host?.setCallAutopilotConfig(enabled, mode, clonedVoiceId)
    }

    actual fun triggerSimulatedIncomingCall(source: String, callerName: String, callerSampleSpeech: String, locale: String) {
        AndroidBridgeHolder.host?.triggerSimulatedIncomingCall(source, callerName, callerSampleSpeech, locale)
    }

    actual fun stopAllVoiceNow() {
        AndroidAudioCoordinator.stopAllVoiceNow()
    }

    actual fun launchTouchlessCameraVision(spokenQuestion: String, locale: String) {
        AndroidBridgeHolder.host?.launchTouchlessCameraVision(spokenQuestion, locale)
    }
}

internal actual fun privateRandomBytes(count: Int): ByteArray = ByteArray(count).also(java.security.SecureRandom()::nextBytes)
