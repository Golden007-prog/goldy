package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.brain.VoiceTrial
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaDataSource
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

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
    fun canRefreshOwnerVoice(): Boolean
    fun refreshOwnerVoice(): Boolean
    fun verifyWakeSample(wav: ByteArray): Boolean
    fun verifyCommandVoice(wav: ByteArray): Boolean
    fun verifyTrialCommand(wav: ByteArray, onOverlap: () -> Unit): Boolean
    fun manualCaptureAllowed(): Boolean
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
        private set

    // All increments are made under this coordinator's monitor. An interruption
    // invalidates pending audio even if it ends before the next state snapshot.
    @Volatile
    var interruptionEpoch: Long = 0
        private set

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
    // Speech engine discovery and voice selection can block on Binder. Keep them off the UI thread.
    private val speechHandler by lazy {
        Handler(HandlerThread("GoldySpeech").apply { start() }.looper)
    }
    private class LocalReply(val id: String, val text: String, var onComplete: (() -> Unit)?)
    @Volatile private var localReply: LocalReply? = null
    @Volatile private var localTts: TextToSpeech? = null
    private var replySequence = 0L
    private var engineGeneration = 0L
    private var localTtsReady: Boolean = false
    private var queuedId: String? = null
    private var speechTimeout: Runnable? = null
    private var activeTones = 0
    private var recorder: AudioRecord? = null
    private var recordingThread: Thread? = null
    private var capture: ManualCapture? = null

    fun initContext(ctx: Context) {
        appContext = ctx.applicationContext
    }

    @Synchronized
    fun playWakeAckTone() {
        if (isManualRecording) return
        interruptionEpoch++
        val now = System.currentTimeMillis()
        muteVadUntilMs = now + 420L
        activeTones++
        isPlayingAudio = true
        Thread {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
                tg.startTone(ToneGenerator.TONE_PROP_ACK, 90)
                Thread.sleep(150)
                tg.release()
            }
            synchronized(this@AndroidAudioCoordinator) {
                activeTones--
                lastPlaybackEndedAtMs = System.currentTimeMillis()
                isPlayingAudio = activeTones > 0 || answerIsPlaying()
            }
        }.apply { isDaemon = true; name = "GoldyAckTone" }.start()
    }

    @Synchronized
    fun answerIsPlaying(): Boolean = mediaPlayer != null || localReply != null

    fun speakQuickLocal(text: String) = speakLocal(text, null)

    @Synchronized
    private fun speakLocal(text: String, onComplete: (() -> Unit)?) {
        if (text.isBlank() || isManualRecording || mediaPlayer != null) return
        val ctx = resolveContext()?.applicationContext ?: return
        interruptionEpoch++
        cancelLocalReply()
        val id = "goldy_" + ++replySequence
        localReply = LocalReply(id, text, onComplete)
        // Gate echo while the engine starts, including the gap before its onStart callback.
        isPlayingAudio = true
        if (!speechHandler.post { prepareSpeech(ctx, id) }) finishLocalReply(id)
    }

    // Only speak device voices. Neither a screen read nor a local answer should cause a network lookup.
    private fun speechText(raw: String): String {
        // Check before shortening: the privacy keyword can occur after the sensitive digits.
        if (raw.length > 16_384 || raw.contains("[BLOCKED_OTP]") || raw.contains("PAYMENT_GUARD_STOP") ||
            CommandSafety.isSensitiveField(raw) || CommandSafety.redactOtp(raw).second || CommandSafety.blocksCommand(raw)
        ) return "Please check your screen and handle private details yourself."
        val clean = raw.trim()
        val limit = minOf(1200, TextToSpeech.getMaxSpeechInputLength())
        if (clean.length <= limit) return clean
        val prefix = clean.take(limit)
        val sentence = prefix.indexOfLast { it in ".!?।॥؟\n" }
        if (sentence >= limit / 2) return prefix.take(sentence + 1).trimEnd()
        val space = prefix.indexOfLast { it.isWhitespace() }
        return if (space > 0) prefix.take(space) else prefix.dropLastWhile { it.isHighSurrogate() }
    }

    private fun answerLocale(text: String, preferred: Locale): Locale {
        // Select by the actual answer script, because many device confirmations are in English.
        val counts = mutableMapOf<String, Int>()
        for (c in text) {
            if (!c.isLetter()) continue
            val language = when (c.code) {
                in 0x0900..0x097f -> when (preferred.language) {
                    "mr", "ne", "sa", "kok", "doi" -> preferred.language
                    else -> "hi"
                }
                in 0x0980..0x09ff -> if (preferred.language == "as") "as" else "bn"
                in 0x0a00..0x0a7f -> "pa"
                in 0x0a80..0x0aff -> "gu"
                in 0x0b00..0x0b7f -> "or"
                in 0x0b80..0x0bff -> "ta"
                in 0x0c00..0x0c7f -> "te"
                in 0x0c80..0x0cff -> "kn"
                in 0x0d00..0x0d7f -> "ml"
                in 0x0600..0x06ff -> if (preferred.language == "ar") "ar" else "ur"
                in 0x0041..0x007a -> "en"
                else -> preferred.language
            }
            counts[language] = (counts[language] ?: 0) + 1
        }
        val language = counts.maxByOrNull { it.value }?.key ?: preferred.language
        return if (preferred.language == language) preferred else Locale(language, "IN")
    }

    private fun Voice.installedOffline(): Boolean =
        !isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features.orEmpty()

    // Samsung voices may expose ISO-639-2 (eng) while the requested language uses ISO-639-1 (en).
    private fun sameLanguage(a: Locale, b: Locale): Boolean =
        a.language.equals(b.language, true) ||
            runCatching { a.getISO3Language().equals(b.getISO3Language(), true) }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun chooseVoice(engine: TextToSpeech, locale: Locale): Boolean {
        // Reuse the engine's installed regional variant instead of requiring en-IN on a UK/US phone.
        val current = runCatching { engine.voice }.getOrNull()
        if (current != null && sameLanguage(current.locale, locale) && current.installedOffline()) return true
        val best = runCatching { engine.voices }.getOrNull().orEmpty().asSequence()
            .filter { sameLanguage(it.locale, locale) && it.installedOffline() }
            .maxByOrNull { it.quality + (if (it.locale.country == locale.country) 1000 else 0) }
        if (best != null && engine.setVoice(best) == TextToSpeech.SUCCESS) return true
        // Some preinstalled engines expose embedded synthesis without a complete Voice catalogue.
        val variants = if (locale.language == "en") listOf(locale, Locale.UK, Locale.US) else listOf(locale)
        return variants.any { candidate ->
            val features = runCatching { engine.getFeatures(candidate) }.getOrNull().orEmpty()
            TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS in features &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features &&
                engine.setLanguage(candidate) >= TextToSpeech.LANG_AVAILABLE &&
                engine.voice?.isNetworkConnectionRequired != true
        }
    }

    private val publicClock = Regex("""(?:It’s [0-9]{1,2}:[0-9]{2} (?:AM|PM)\.|Abhi [0-9]{1,2}:[0-9]{2} (?:AM|PM) hai\.)""")

    private val speechEvents = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) { android.util.Log.d("GoldySpeech", "Playback started") }
        override fun onDone(utteranceId: String?) {
            android.util.Log.d("GoldySpeech", "Playback completed")
            val completed = synchronized(this@AndroidAudioCoordinator) {
                val callback = localReply?.takeIf { it.id == utteranceId }?.onComplete
                finishLocalReply(utteranceId)
                callback
            }
            completed?.invoke()
        }
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finishLocalReply(utteranceId)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finishLocalReply(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = finishLocalReply(utteranceId)
    }

    private fun prepareSpeech(ctx: Context, id: String) {
        if (localReply?.id != id) return
        if (localTtsReady) return speakPending(ctx)
        if (localTts != null) return // The pending engine callback will take the newest reply.
        val generation = ++engineGeneration
        try {
            localTts = TextToSpeech(ctx) { status ->
                // Some engines invoke onInit before the constructor returns.
                speechHandler.post {
                    if (generation != engineGeneration) return@post
                    val attached = status == TextToSpeech.SUCCESS && runCatching {
                        localTts?.setOnUtteranceProgressListener(speechEvents) == TextToSpeech.SUCCESS
                    }.getOrDefault(false)
                    if (!attached) return@post discardEngine()
                    localTtsReady = true
                    speakPending(ctx)
                }
            }
            speechHandler.postDelayed({
                if (generation == engineGeneration && !localTtsReady) discardEngine()
            }, 8_000L)
        } catch (_: Exception) {
            discardEngine()
        }
    }

    private fun discardEngine() {
        engineGeneration++
        localTtsReady = false
        val failed = localTts
        localTts = null
        finishLocalReply(localReply?.id)
        runCatching { failed?.shutdown() }
    }

    private fun speakPending(ctx: Context) {
        val engine = localTts ?: return
        val reply = localReply ?: return
        val id = reply.id
        if (queuedId == id) return
        queuedId = id
        try {
            val prefs = ctx.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            val selected = Locale.forLanguageTag(prefs.getString("active_voice_locale", "en-IN").orEmpty().replace('_', '-'))
            val preferred = selected.takeIf { it.language.isNotBlank() } ?: Locale("en", "IN")
            var text = speechText(reply.text)
            val target = answerLocale(text, preferred)
            if (!chooseVoice(engine, target)) {
                // Only a fixed, non-personal clock readout can use the system language fallback.
                // Never use an unknown network voice for screen text, clipboard or personal replies.
                if (publicClock.matches(text)) {
                    val ready = listOf(Locale.UK, Locale.US, Locale.ENGLISH).any {
                        engine.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE
                    }
                    if (!ready || engine.voice?.isNetworkConnectionRequired == true) {
                        android.util.Log.w("GoldySpeech", "No installed clock voice")
                        return finishLocalReply(id)
                    }
                } else {
                    if (target.language == "en" || !chooseVoice(engine, Locale("en", "IN"))) {
                        android.util.Log.w("GoldySpeech", "No installed voice")
                        return finishLocalReply(id)
                    }
                    text = "Please read the answer on your screen. This language voice is unavailable."
                }
            }
            val pace = prefs.getString("voice_pace", null)?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 1f
            engine.setSpeechRate(pace.coerceIn(0.65f, 1.5f))
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                @Suppress("DEPRECATION")
                putString(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS, "true")
            }
            synchronized(this) {
                // Stop, account change or a new media reply may have arrived during voice discovery.
                if (localReply !== reply) return
                if (text != reply.text.trim()) reply.onComplete = null
                if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, id) != TextToSpeech.SUCCESS) {
                    return finishLocalReply(id)
                }
                val timeout = Runnable {
                    synchronized(this) {
                        if (localReply?.id == id) {
                            finishLocalReply(id)
                            runCatching { engine.stop() }
                        }
                    }
                }
                speechTimeout = timeout
                speechHandler.postDelayed(timeout, 10_000L + text.length * 180L)
            }
        } catch (failure: Exception) {
            android.util.Log.w("GoldySpeech", "Local playback unavailable: " + failure.javaClass.simpleName)
            finishLocalReply(id)
        }
    }

    @Synchronized
    private fun finishLocalReply(id: String?) {
        if (id == null || localReply?.id != id) return
        localReply = null
        speechTimeout?.let { speechHandler.removeCallbacks(it) }
        speechTimeout = null
        lastPlaybackEndedAtMs = System.currentTimeMillis()
        isPlayingAudio = mediaPlayer != null || activeTones > 0
    }

    private fun cancelLocalReply() {
        val id = localReply?.id ?: return
        finishLocalReply(id)
        runCatching { localTts?.stop() }
    }

    fun resolveContext(): Context? = AndroidBridgeHolder.host?.getContext() ?: appContext

    fun playBase64Wav(base64Wav: String, onError: () -> Unit = {}) =
        playWav(base64Wav, onError, null)

    /** Only the current answer's natural completion can open the camera follow-up window. */
    fun playCameraAnswer(audio: String?, text: String, onComplete: () -> Unit) {
        if (audio.isNullOrBlank()) speakLocal(text, onComplete)
        else playWav(audio, { speakLocal(text, onComplete) }, onComplete)
    }

    private class InMemoryAnswer(private val data: ByteArray) : MediaDataSource() {
        override fun getSize() = data.size.toLong()
        @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (position < 0 || position >= data.size) return -1
            val from = position.toInt()
            val count = minOf(size, data.size - from)
            data.copyInto(buffer, offset, from, from + count)
            return count
        }
        @Synchronized override fun close() { data.fill(0) }
    }

    @Synchronized
    private fun playWav(base64Wav: String, onError: () -> Unit, onComplete: (() -> Unit)?) {
        val ctx = resolveContext() ?: return onError()
        if (base64Wav.length < 100 || base64Wav == "null") return onError()
        interruptionEpoch++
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
            val mp = MediaPlayer().apply {
                mediaPlayer = this
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                if (onComplete != null) setDataSource(InMemoryAnswer(bytes))
                else {
                    val tmp = File(ctx.cacheDir, "goldy_voice.wav")
                    FileOutputStream(tmp).use { it.write(bytes) }
                    setDataSource(tmp.absolutePath)
                }
                setOnPreparedListener { ready ->
                    synchronized(this@AndroidAudioCoordinator) {
                        if (mediaPlayer !== ready) return@setOnPreparedListener
                        runCatching { ready.start() }.onFailure { playbackFailed(ready) }
                    }
                }
                setOnCompletionListener {
                    val finished = synchronized(this@AndroidAudioCoordinator) {
                        if (mediaPlayer === it) {
                            mediaPlayer = null
                            isPlayingAudio = false
                            lastPlaybackEndedAtMs = System.currentTimeMillis()
                            true
                        } else false
                    }
                    runCatching { it.release() }
                    if (finished) onComplete?.invoke()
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
        cancelLocalReply()
        isPlayingAudio = activeTones > 0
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

    @Synchronized
    fun invalidateCapturedAudio() { interruptionEpoch++ }

    internal fun canUseManualCommand() = !isManualRecording && !isPlayingAudio &&
        resolveContext()?.let(::canCapture) == true

    private fun canCapture(ctx: Context): Boolean = runCatching {
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return false
        ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !audio.isMicrophoneMute && audio.mode == AudioManager.MODE_NORMAL &&
            AndroidBridgeHolder.host?.manualCaptureAllowed() == true
    }.getOrDefault(false)

    fun startManualRecording(): Boolean = beginRecording(null) != null

    /** Separate from normal manual stops, including after cancellation or a later retry. */
    @Synchronized
    internal fun startPrivateTrial(): VoiceTrial.Recording? {
        val host = AndroidBridgeHolder.host ?: return null
        if (host.isTouchlessAlwaysListening() || isBackgroundVadRunning || isPlayingAudio ||
            !host.isOwnerVoiceLockEnabled() || !host.isOwnerVoiceEnrolled()) return null
        val token = Any()
        val active = beginRecording(token) ?: return null
        return VoiceTrial.Recording(
            current = {
                !active.failed && active.epoch == interruptionEpoch && AndroidBridgeHolder.host === host &&
                    !isBackgroundVadRunning && !isPlayingAudio && canCapture(host.getContext())
            },
            finish = { endRecording(token, keep = true) },
            cancel = { endRecording(token, keep = false) },
            matchWake = host::verifyWakeSample,
            matchCommand = host::verifyTrialCommand
        )
    }

    @Suppress("MissingPermission")
    @Synchronized
    private fun beginRecording(token: Any?): ManualCapture? {
        if (isManualRecording || activeTones > 0) return null
        val ctx = resolveContext() ?: return null
        if (!canCapture(ctx)) return null
        val sink = ManualCapture(token, ++interruptionEpoch)
        capture = sink
        isManualRecording = true
        return try {
            stopAudioInternal()
            onPauseBackgroundVoice?.invoke()
            check(!isBackgroundVadRunning)
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            check(minBuf > 0)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, minBuf * 2
            )
            recorder = rec
            check(rec.state == AudioRecord.STATE_INITIALIZED)
            rec.startRecording()
            check(rec.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            recordingThread = Thread {
                val buf = ByteArray(minBuf)
                var nextCheck = 0L
                try {
                    while (sink.reading) {
                        val read = runCatching { rec.read(buf, 0, buf.size) }.getOrDefault(-1)
                        if (!sink.reading) break
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now >= nextCheck) {
                            if (!canCapture(ctx)) break
                            nextCheck = now + 100L
                        }
                        if (sink.epoch != interruptionEpoch || !sink.append(buf, read)) break
                        VoiceLevel.pcm16(buf, read)
                    }
                } finally {
                    buf.fill(0)
                    if (sink.reading) sink.interrupt()
                    runCatching { rec.stop() }
                }
            }.apply { name = "GoldyManualMic" }.also { it.start() }
            sink
        } catch (_: Exception) {
            endRecording(token, keep = false)
            null
        }
    }

    fun stopManualRecordingWav(): ByteArray? = endRecording(null, keep = true)

    @Synchronized
    private fun endRecording(token: Any?, keep: Boolean): ByteArray? {
        val sink = capture?.takeIf { it.belongsTo(token) } ?: return null
        val pcm = releaseRecording(sink, token, keep)
        return try {
            if (token == null) onResumeBackgroundVoice?.invoke()
            pcm?.let { wrapPcmAsWav(it, sampleRate = 16000, channels = 1, bitsPerSample = 16) }
        } finally {
            pcm?.fill(0)
        }
    }

    private fun releaseRecording(sink: ManualCapture, token: Any?, keep: Boolean): ByteArray? {
        sink.stopReading()
        val t = recordingThread
        recordingThread = null
        val rec = recorder
        recorder = null
        capture = null
        runCatching { rec?.stop() }
        runCatching { t?.join(450) }
        runCatching { rec?.release() }
        isManualRecording = false
        VoiceLevel.reset()
        val complete = keep && t != null && !t.isAlive && !isPlayingAudio && resolveContext()?.let(::canCapture) == true
        return sink.finish(token, interruptionEpoch, complete)
    }

    /** Service Stop must abort any manual lease before telling UI owners to drop their flags. */
    @Synchronized
    fun abortCapture() {
        interruptionEpoch++
        capture?.let { sink ->
            sink.interrupt()
            releaseRecording(sink, token = null, keep = false)
        }
    }

    fun stopAllVoiceNow() {
        abortCapture()
        VoiceLevel.stops.tryEmit(Unit)
        stopAudio()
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

    actual fun canUseManualCommand() = AndroidAudioCoordinator.canUseManualCommand()
    actual fun voiceInterruptionEpoch(): Long = AndroidAudioCoordinator.interruptionEpoch

    actual fun startMicRecording(): Boolean = AndroidAudioCoordinator.startManualRecording()

    actual fun stopMicRecordingWav(): ByteArray? = AndroidAudioCoordinator.stopManualRecordingWav()

    actual fun playBase64Wav(base64Wav: String) {
        AndroidAudioCoordinator.playBase64Wav(base64Wav)
    }

    actual fun speakLocalAnswer(text: String) {
        AndroidAudioCoordinator.speakQuickLocal(text)
    }

    actual fun isAnswerPlaying(): Boolean = AndroidAudioCoordinator.answerIsPlaying()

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

    actual fun canRefreshOwnerVoice(): Boolean = AndroidBridgeHolder.host?.canRefreshOwnerVoice() == true

    actual fun refreshOwnerVoice(): Boolean = AndroidBridgeHolder.host?.refreshOwnerVoice() == true

    actual fun verifyWakeSample(wav: ByteArray): Boolean = AndroidBridgeHolder.host?.verifyWakeSample(wav) == true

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

internal actual fun startPrivateVoiceTrial(): VoiceTrial.Recording? = AndroidAudioCoordinator.startPrivateTrial()
