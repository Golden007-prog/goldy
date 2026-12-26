package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.VoiceFrameBuffer
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlin.math.sqrt

/** One recorder per active listener. Local owner matching precedes every transcription. */
class GoldyTouchlessVoiceEngine(
    private val context: Context,
    private val onCommand: (String) -> Unit,
    private val onEmergencyStop: () -> Unit,
    private val onPauseSpeechOnly: (() -> Unit)? = null,
    private val onWakeListening: (() -> Unit)? = null,
    private val onDictationText: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "GoldyVadEngine"
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = 1600 // 100 ms per frame
        private const val PRE_ROLL_FRAMES = 6  // 600 ms pre-roll
        private const val MAX_UTTERANCE_FRAMES = 130 // 13 s including pre-roll and natural pauses
        private const val MIN_VOICED_FRAMES = 2     // 200 ms min speech for crisp "Hey Goldy"

    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var desiredActive = false
    @Volatile private var pausedTemporarily = false
    @Volatile private var loopRunning = false
    @Volatile private var transcribing = false
    private data class Capture(
        val wav: ByteArray, val owner: String, val generation: Long, val capturedAt: Long, val stopOnly: Boolean,
        val callSession: Long?
    )
    @Volatile private var generation = 0L
    @Volatile private var activeOwner: String? = null
    @Volatile private var inFlight: HttpURLConnection? = null
    private var pending: Capture? = null
    @Volatile private var followUpWindowUntilMs = 0L
    @Volatile private var dictationWindowUntilMs = 0L
    @Volatile private var localeTag = "en-IN"
    @Volatile private var strictLanguage = false
    @Volatile private var lastSpeechAt = 0L
    private val prefs = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)

    private var workerThread: Thread? = null
    private var activeRecorder: AudioRecord? = null

    fun isActive(): Boolean = desiredActive

    fun updateLocale(newLocale: String, strict: Boolean) {
        localeTag = newLocale.ifBlank { "en-IN" }
        strictLanguage = strict
        Log.i(TAG, "Updated STT locale=$localeTag strict=$strictLanguage")
    }

    fun armWakeFollowUp(): Boolean {
        if (!desiredActive || pausedTemporarily || !armed() || GoldyClonedCallAutopilot.activeSession() != null) return false
        dictationWindowUntilMs = 0L
        followUpWindowUntilMs = SystemClock.elapsedRealtime() +
            if (prefs.getString("voice_long_pauses", "false") == "true") 15_000L else 10_000L
        return true
    }

    fun armDictationWindow(durationMs: Long = 15_000L) {
        dictationWindowUntilMs = SystemClock.elapsedRealtime() + durationMs
        followUpWindowUntilMs = dictationWindowUntilMs
        AndroidAudioCoordinator.lastActionSummary = "Typing mode ready — speak now!"
    }

    private fun armed(): Boolean = context.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE)
        .getBoolean("always_listen_v43", false) && VoiceIdentityVerifier.isReadyForHandsFree(context)

    fun start(locale: String, strict: Boolean = strictLanguage) {
        val owner = ReminderReceiver.currentOwner(context)
        if (owner == null || !armed()) {
            stop()
            AndroidAudioCoordinator.lastActionSummary = "Set up your voice and enable hands-free listening first."
            return
        }
        if (owner != activeOwner) stop()
        activeOwner = owner
        localeTag = locale.ifBlank { "en-IN" }
        strictLanguage = strict
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "RECORD_AUDIO not granted — skipping background listener.")
            stop()
            return
        }
        desiredActive = true
        pausedTemporarily = false
        startWorkerIfNeeded()
    }

    fun stop() {
        desiredActive = false
        pausedTemporarily = false
        activeOwner = null
        abandonCommands()
        stopWorkerAndRelease()
        AndroidAudioCoordinator.isBackgroundVadRunning = false
    }

    private fun abandonCommands() {
        synchronized(this) {
            generation++
            pending = null
            followUpWindowUntilMs = 0L
            dictationWindowUntilMs = 0L
        }
        inFlight?.let { connection -> scope.launch { runCatching { connection.disconnect() } } }
        mainHandler.removeCallbacksAndMessages(null)
    }

    fun pauseTemporarily() {
        if (!desiredActive) return
        pausedTemporarily = true
        abandonCommands()
        stopWorkerAndRelease()
    }

    fun resumeIfActive() {
        if (!desiredActive || !pausedTemporarily) return
        pausedTemporarily = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (desiredActive && !pausedTemporarily && !AndroidAudioCoordinator.isManualRecording) {
                startWorkerIfNeeded()
            }
        }, 350L)
    }

    @Synchronized
    private fun startWorkerIfNeeded() {
        if (loopRunning || activeRecorder != null || workerThread?.isAlive == true || !desiredActive || pausedTemporarily) return
        if (AndroidAudioCoordinator.isManualRecording || !armed() || activeOwner != ReminderReceiver.currentOwner(context)) return
        loopRunning = true
        workerThread = Thread({ runContinuousVadLoop() }, "GoldyContinuousVAD").also {
            it.isDaemon = true
            it.start()
        }
    }

    private fun stopWorkerAndRelease() {
        val rec: AudioRecord?
        val t: Thread?
        synchronized(this) {
            loopRunning = false
            rec = activeRecorder
            t = workerThread
        }
        if (rec != null) {
            runCatching { rec.stop() }
        }
        if (t != null && t !== Thread.currentThread()) {
            runCatching { t.join(300) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openSingleRecorder(): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 4)
        val bufBytes = max(minBuf * 2, FRAME_SAMPLES * 6)

        val sources = listOf(MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION)
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufBytes)
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                Log.i(TAG, "Initialized AudioRecord using source=$src locale=$localeTag strict=$strictLanguage")
                return rec
            }
            rec?.release()
        }
        return null
    }

    private fun runContinuousVadLoop() {
        val rec = openSingleRecorder()
        if (rec == null) {
            Log.e(TAG, "AudioRecord failed to initialize.")
            loopRunning = false
            AndroidAudioCoordinator.isBackgroundVadRunning = false
            if (desiredActive && !pausedTemporarily) {
                mainHandler.postDelayed({
                    if (desiredActive && !pausedTemporarily && !AndroidAudioCoordinator.isManualRecording) {
                        startWorkerIfNeeded()
                    }
                }, 1800L)
            }
            return
        }
        synchronized(this) {
            if (!loopRunning || !desiredActive || pausedTemporarily || AndroidAudioCoordinator.isManualRecording) {
                rec.release()
                loopRunning = false
                return
            }
            activeRecorder = rec
        }
        val echo = runCatching {
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId) else null
        }.getOrNull()
        runCatching { echo?.setEnabled(true) }

        val buffer = VoiceFrameBuffer(FRAME_SAMPLES, MAX_UTTERANCE_FRAMES)
        var noiseFloor = 120.0
        var inSpeech = false
        var consecutiveSpeech = 0
        var trailingSilence = 0
        var voicedFrames = 0
        var silenceLimit = 6
        var startedAt = 0L

        var stopOnly = false
        var callSession: Long? = null
        try {
            rec.startRecording()
            check(rec.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            AndroidAudioCoordinator.isBackgroundVadRunning = true
            Log.i(TAG, "Opened steady AudioRecord stream.")
            while (loopRunning && desiredActive && !pausedTemporarily) {
                val frame = buffer.writeFrame
                val read = runCatching { rec.read(frame, 0, FRAME_SAMPLES) }.getOrDefault(-1)
                if (read <= 0) {
                    if (read < 0) break
                    continue
                }

                val nowMs = System.currentTimeMillis()
                val playing = AndroidAudioCoordinator.isPlayingAudio
                // Audio overlapping a spoken reply may only cancel it. Never run commands from echo.
                if (AndroidAudioCoordinator.isManualRecording ||
                    nowMs < AndroidAudioCoordinator.muteVadUntilMs ||
                    (!playing && nowMs - AndroidAudioCoordinator.lastPlaybackEndedAtMs < HandsFreePolicy.COOLDOWN_MS && !stopOnly)
                ) {
                    stopOnly = false
                    if (!AndroidAudioCoordinator.isManualRecording) VoiceLevel.reset()
                    inSpeech = false
                    consecutiveSpeech = 0
                    trailingSilence = 0
                    voicedFrames = 0
                    buffer.clear()
                    continue
                }

                if (playing && !inSpeech) buffer.clear()
                if (inSpeech && playing) stopOnly = true
                val rms = computeRms(frame, read)
                VoiceLevel.sample(rms)
                val threshold = HandsFreePolicy.voiceThreshold(noiseFloor, inSpeech)
                val isVoice = rms > threshold

                if (!inSpeech) {
                    if (!isVoice) {
                        noiseFloor = ((noiseFloor * 0.94) + (rms * 0.06)).coerceIn(65.0, 480.0)
                    }
                    buffer.commit(read, PRE_ROLL_FRAMES)

                    if (isVoice) {
                        if (consecutiveSpeech == 0) lastSpeechAt = SystemClock.elapsedRealtime()
                        consecutiveSpeech++
                        if (consecutiveSpeech >= 2 || rms > threshold * 1.4) {
                            inSpeech = true
                            startedAt = lastSpeechAt
                            silenceLimit = HandsFreePolicy.endSilenceFrames(
                                prefs.getString("voice_long_pauses", "false") == "true",
                                startedAt < followUpWindowUntilMs
                            )
                            stopOnly = playing
                            callSession = GoldyClonedCallAutopilot.activeSession()
                            trailingSilence = 0
                            voicedFrames = consecutiveSpeech
                        }
                    } else {
                        consecutiveSpeech = 0
                    }
                } else {
                    buffer.commit(read, MAX_UTTERANCE_FRAMES)
                    if (isVoice) {
                        voicedFrames++
                        trailingSilence = 0
                    } else {
                        trailingSilence++
                    }

                    val finished = trailingSilence >= silenceLimit || buffer.size >= MAX_UTTERANCE_FRAMES
                    if (finished) {
                        val hadEnoughSpeech = voicedFrames >= MIN_VOICED_FRAMES
                        inSpeech = false
                        consecutiveSpeech = 0
                        trailingSilence = 0
                        voicedFrames = 0

                        if (hadEnoughSpeech) {
                            val owner = activeOwner ?: break
                            val epoch = generation
                            val wav = AndroidAudioCoordinator.wrapPcmAsWav(buffer.pcm16(), SAMPLE_RATE, 1, 16)
                            dispatchUtterance(Capture(wav, owner, epoch, startedAt, stopOnly, callSession))
                        }
                        buffer.clear()
                        stopOnly = false
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "VAD loop ended: ${t.message}")
        } finally {
            runCatching { echo?.release() }
            if (!AndroidAudioCoordinator.isManualRecording) VoiceLevel.reset()
            Log.i(TAG, "Closed steady AudioRecord stream.")
            AndroidAudioCoordinator.isBackgroundVadRunning = false
            synchronized(this) {
                if (activeRecorder === rec) activeRecorder = null
                loopRunning = false
            }
            runCatching { rec.stop() }
            runCatching { rec.release() }
            // Auto-heal if Android briefly interrupted AudioRecord while Always Listen is still armed
            if (desiredActive && !pausedTemporarily && !AndroidAudioCoordinator.isManualRecording) {
                mainHandler.postDelayed({
                    if (desiredActive && !pausedTemporarily && !AndroidAudioCoordinator.isManualRecording) {
                        Log.i(TAG, "Auto-healing steady AudioRecord stream...")
                        startWorkerIfNeeded()
                    }
                }, 1500L)
            }
        }
    }

    private fun computeRms(pcm: ShortArray, count: Int): Double {
        var sum = 0.0
        for (i in 0 until count) {
            val s = pcm[i].toDouble()
            sum += s * s
        }
        return sqrt(sum / count.coerceAtLeast(1))
    }

    private fun current(clip: Capture): Boolean =
        desiredActive && !pausedTemporarily && clip.generation == generation && activeOwner == clip.owner &&
            clip.owner == ReminderReceiver.currentOwner(context) && armed()

    @Synchronized
    private fun dispatchUtterance(first: Capture) {
        if (!current(first)) return
        if (transcribing) {
            pending = first
            return
        }
        transcribing = true
        scope.launch {
            var clip: Capture? = first
            while (clip != null) {
                try {
                    processSingleWav(clip)
                } catch (_: Exception) {
                    Log.w(TAG, "Ignored unavailable voice input.")
                }
                clip = synchronized(this@GoldyTouchlessVoiceEngine) {
                    val next = pending
                    pending = null
                    if (next == null) transcribing = false
                    next
                }
            }
        }
    }

    private fun processSingleWav(clip: Capture) {
        if (!current(clip)) return
        val reference = VoiceIdentityVerifier.getOwnerPrintJson(context)
        if (!VoiceIdentityVerifier.verifyIsOwner(context, clip.wav).first || !current(clip)) return
        // An optional local template can acknowledge a *bare* wake phrase only. Every
        // command still needs an owner check, a transcript and the normal safety router.
        val template = if (!clip.stopOnly && clip.callSession == null && clip.capturedAt >= dictationWindowUntilMs &&
            clip.wav.size <= 128_044) prefs.getString("wake_template_v1_" + clip.owner, null) else null
        val localWake = template?.takeIf { it.isNotBlank() }?.let { WakeTemplate.parse(it)?.matches(clip.wav) } == true
        val transcript = if (localWake) "Hey Goldy" else callSaarasTranscribe(clip, localeTag, strictLanguage)
        if (transcript.isBlank() || !current(clip)) return
        mainHandler.post {
            if (!current(clip) || reference != VoiceIdentityVerifier.getOwnerPrintJson(context)) return@post
            val route = HandsFreePolicy.route(
                transcript, verified = true, stopOnly = clip.stopOnly,
                dictating = onDictationText != null && clip.capturedAt < dictationWindowUntilMs,
                followUp = clip.capturedAt < followUpWindowUntilMs,
                callActive = clip.callSession != null
            )
            if (localWake && (route != HandsFreePolicy.Route.WAKE ||
                    template != prefs.getString("wake_template_v1_" + clip.owner, null))) return@post
            if (route == HandsFreePolicy.Route.IGNORE) return@post
            if (route == HandsFreePolicy.Route.STOP) {
                context.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE).edit()
                    .putBoolean("always_listen_v43", false).apply()
                stop()
                GoldyClonedCallAutopilot.stop(context)
                AndroidAudioCoordinator.stopAudio()
                AndroidAudioCoordinator.lastHeardTranscript = ""
                AndroidAudioCoordinator.lastActionSummary = "Listening paused."
                VoiceLevel.stops.tryEmit(Unit)
                onEmergencyStop()
                return@post
            }
            // A delayed transcript cannot answer a different call or a newly arrived call.
            if (clip.callSession != GoldyClonedCallAutopilot.activeSession()) return@post
            AndroidAudioCoordinator.lastHeardTranscript =
                if (CommandSafety.blocksCommand(transcript) || CommandSafety.isSensitiveField(transcript)) "Private command"
                else CommandSafety.redactOtp(transcript).first
            val now = SystemClock.elapsedRealtime()
            when (route) {
                HandsFreePolicy.Route.DICTATE -> {
                    dictationWindowUntilMs = 0L
                    followUpWindowUntilMs = now + 6_000L
                    onDictationText?.invoke(transcript)
                }
                HandsFreePolicy.Route.WAKE -> {
                    // A late chime would erase a follow-up already arriving in the recorder.
                    if (HandsFreePolicy.canChime(clip.capturedAt, lastSpeechAt, AndroidAudioCoordinator.isPlayingAudio)) {
                        AndroidAudioCoordinator.playWakeAckTone()
                    }
                    if (!armWakeFollowUp()) return@post
                    AndroidAudioCoordinator.lastActionSummary = "Listening for your command…"
                    onWakeListening?.invoke()
                }
                HandsFreePolicy.Route.CALL -> when (HandsFreePolicy.callCommand(transcript)) {
                    HandsFreePolicy.CallCommand.TALK -> GoldyClonedCallAutopilot.confirmStartTalking(context)
                    HandsFreePolicy.CallCommand.GIVE_MINUTE -> GoldyClonedCallAutopilot.switchModeAndSpeak(context, "give_minute", localeTag)
                    HandsFreePolicy.CallCommand.BUSY -> GoldyClonedCallAutopilot.switchModeAndSpeak(context, "busy_converse", localeTag)
                    null -> Unit
                }
                HandsFreePolicy.Route.COMMAND -> {
                    followUpWindowUntilMs = now + 6_000L
                    onCommand(transcript)
                }
                else -> Unit
            }
        }
    }

    private fun callSaarasTranscribe(clip: Capture, locale: String, strict: Boolean): String {
        return runCatching {
            val conn = (URL("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 18_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${SankalpConfig.SUPABASE_REALTIME_JWT}")
            }
            val payload = buildJsonObject {
                put("action", "saaras_transcribe")
                put("audioBase64", Base64.encodeToString(clip.wav, Base64.NO_WRAP))
                put("locale", locale)
                put("strictLanguage", strict)
            }.toString().toByteArray()
            conn.setFixedLengthStreamingMode(payload.size)
            inFlight = conn
            val raw = try {
                if (!current(clip)) return ""
                conn.outputStream.use { it.write(payload) }
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                inFlight = null
                conn.disconnect()
            }
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["transcript"]?.jsonPrimitive?.content?.trim().orEmpty()
        }.getOrDefault("")
    }
}
