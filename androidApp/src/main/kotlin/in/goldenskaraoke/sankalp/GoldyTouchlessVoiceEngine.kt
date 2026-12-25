package `in`.goldenskaraoke.sankalp

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher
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
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Goldy v4.1.0 High-Sensitivity Steady AudioRecord VAD Engine.
 *
 * - Prefers MediaRecorder.AudioSource.MIC (AGC enabled on Samsung Galaxy A23) with VOICE_RECOGNITION fallback
 * - Adaptive RMS threshold clamped safely (noiseFloor 70..550, floor 250.0)
 * - 600ms pre-roll + single-slot pendingWav queue so rapid commands aren't dropped
 * - WakeWordMatcher supporting English/Roman phonetic & Indic script variants
 * - 15s live dictation window + 10s bare-wake / 6s post-action follow-up windows
 * - Updates AndroidAudioCoordinator live status & plays instant ACK tone
 */
class GoldyTouchlessVoiceEngine(
    private val context: Context,
    private val onCommand: (String) -> Unit,
    private val onEmergencyStop: () -> Unit,
    private val onWakeListening: (() -> Unit)? = null,
    private val onDictationText: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "GoldyVadEngine"
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = 1600 // 100 ms per frame
        private const val PRE_ROLL_FRAMES = 6  // 600 ms pre-roll
        private const val MAX_UTTERANCE_FRAMES = 70 // 7.0 s max utterance
        private const val MIN_VOICED_FRAMES = 3     // 300 ms min speech
        private const val TRAILING_SILENCE_FRAMES = 6 // 600 ms silence ends utterance
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var desiredActive = false
    @Volatile private var pausedTemporarily = false
    @Volatile private var loopRunning = false
    @Volatile private var transcribing = false
    @Volatile private var pendingWav: ByteArray? = null
    @Volatile private var followUpWindowUntilMs = 0L
    @Volatile private var dictationWindowUntilMs = 0L
    @Volatile private var localeTag = "en-IN"

    private var workerThread: Thread? = null
    private var activeRecorder: AudioRecord? = null

    fun isActive(): Boolean = desiredActive

    fun armDictationWindow(durationMs: Long = 15_000L) {
        dictationWindowUntilMs = System.currentTimeMillis() + durationMs
        followUpWindowUntilMs = dictationWindowUntilMs
        AndroidAudioCoordinator.lastActionSummary = "Typing mode ready — speak now!"
    }

    fun start(locale: String) {
        localeTag = locale.ifBlank { "en-IN" }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "RECORD_AUDIO not granted — skipping background listener.")
            desiredActive = false
            AndroidAudioCoordinator.isBackgroundVadRunning = false
            return
        }
        desiredActive = true
        pausedTemporarily = false
        startWorkerIfNeeded()
    }

    fun stop() {
        desiredActive = false
        pausedTemporarily = false
        followUpWindowUntilMs = 0L
        dictationWindowUntilMs = 0L
        pendingWav = null
        mainHandler.removeCallbacksAndMessages(null)
        stopWorkerAndRelease()
        AndroidAudioCoordinator.isBackgroundVadRunning = false
    }

    fun pauseTemporarily() {
        if (!desiredActive) return
        pausedTemporarily = true
        mainHandler.removeCallbacksAndMessages(null)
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
        if (loopRunning || activeRecorder != null || !desiredActive || pausedTemporarily) return
        if (AndroidAudioCoordinator.isManualRecording) return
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
            activeRecorder = null
            t = workerThread
            workerThread = null
        }
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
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

        // Prefer MIC first on Galaxy A23 for full AGC gain; fallback to VOICE_RECOGNITION
        val sources = listOf(MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION)
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufBytes)
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                Log.i(TAG, "Initialized AudioRecord using source=$src")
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
            return
        }
        activeRecorder = rec
        AndroidAudioCoordinator.isBackgroundVadRunning = true
        Log.i(TAG, "Opened single steady AudioRecord stream (zero cycling).")

        val frame = ShortArray(FRAME_SAMPLES)
        val preRoll = ArrayDeque<ShortArray>(PRE_ROLL_FRAMES + 1)
        val uttFrames = mutableListOf<ShortArray>()
        var noiseFloor = 140.0
        var inSpeech = false
        var consecutiveSpeech = 0
        var trailingSilence = 0
        var voicedFrames = 0

        try {
            rec.startRecording()
            while (loopRunning && desiredActive && !pausedTemporarily) {
                val read = runCatching { rec.read(frame, 0, FRAME_SAMPLES) }.getOrDefault(-1)
                if (read <= 0) {
                    if (read < 0) break
                    continue
                }

                // Never self-trigger while Goldy is speaking or manual Mic FAB is recording
                if (AndroidAudioCoordinator.isPlayingAudio || AndroidAudioCoordinator.isManualRecording) {
                    inSpeech = false
                    consecutiveSpeech = 0
                    trailingSilence = 0
                    voicedFrames = 0
                    uttFrames.clear()
                    preRoll.clear()
                    continue
                }

                val rms = computeRms(frame, read)
                val threshold = max(noiseFloor * 2.1, 250.0)
                val isVoice = rms > threshold

                if (!inSpeech) {
                    if (!isVoice) {
                        noiseFloor = ((noiseFloor * 0.94) + (rms * 0.06)).coerceIn(70.0, 550.0)
                    }
                    val copy = frame.copyOf(read)
                    preRoll.addLast(copy)
                    while (preRoll.size > PRE_ROLL_FRAMES) preRoll.removeFirst()

                    if (isVoice) {
                        consecutiveSpeech++
                        if (consecutiveSpeech >= 2) {
                            inSpeech = true
                            trailingSilence = 0
                            voicedFrames = consecutiveSpeech
                            uttFrames.clear()
                            uttFrames.addAll(preRoll)
                            preRoll.clear()
                        }
                    } else {
                        consecutiveSpeech = 0
                    }
                } else {
                    uttFrames.add(frame.copyOf(read))
                    if (isVoice) {
                        voicedFrames++
                        trailingSilence = 0
                    } else {
                        trailingSilence++
                    }

                    val finished = trailingSilence >= TRAILING_SILENCE_FRAMES || uttFrames.size >= MAX_UTTERANCE_FRAMES
                    if (finished) {
                        val captured = uttFrames.toList()
                        val hadEnoughSpeech = voicedFrames >= MIN_VOICED_FRAMES
                        inSpeech = false
                        consecutiveSpeech = 0
                        trailingSilence = 0
                        voicedFrames = 0
                        uttFrames.clear()

                        if (hadEnoughSpeech) {
                            val wav = framesToWav(captured)
                            if (transcribing) {
                                // Single-slot queue so consecutive utterance right after "Hey Goldy" is preserved
                                pendingWav = wav
                            } else {
                                dispatchUtterance(wav)
                            }
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "VAD loop ended: ${t.message}")
        } finally {
            Log.i(TAG, "Closed steady AudioRecord stream.")
            AndroidAudioCoordinator.isBackgroundVadRunning = false
            synchronized(this) {
                if (activeRecorder === rec) activeRecorder = null
                loopRunning = false
            }
            runCatching { rec.stop() }
            runCatching { rec.release() }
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

    private fun framesToWav(frames: List<ShortArray>): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in frames) {
            for (s in f) {
                buf.clear()
                buf.putShort(s)
                out.write(buf.array())
            }
        }
        return AndroidAudioCoordinator.wrapPcmAsWav(out.toByteArray(), SAMPLE_RATE, 1, 16)
    }

    private fun dispatchUtterance(wavBytes: ByteArray) {
        transcribing = true
        scope.launch {
            try {
                var currentWav: ByteArray? = wavBytes
                while (currentWav != null) {
                    processSingleWav(currentWav)
                    currentWav = pendingWav
                    pendingWav = null
                }
            } finally {
                transcribing = false
            }
        }
    }

    private fun processSingleWav(wavBytes: ByteArray) {
        val transcript = callSaarasTranscribe(wavBytes, localeTag)
        if (transcript.isBlank()) return
        Log.i(TAG, "Heard: $transcript")
        AndroidAudioCoordinator.lastHeardTranscript = transcript

        // Fail-safe emergency stop ALWAYS bypasses owner voiceprint lock & dictation mode
        if (PhoneVoiceController.isEmergencyStop(transcript)) {
            followUpWindowUntilMs = 0L
            dictationWindowUntilMs = 0L
            mainHandler.post { onEmergencyStop() }
            return
        }

        // Owner-only voice lock (when explicitly enrolled & enabled)
        if (VoiceIdentityVerifier.isOwnerLockEnabled(context) && VoiceIdentityVerifier.isEnrolled(context)) {
            val (isOwner, _) = VoiceIdentityVerifier.verifyIsOwner(context, wavBytes, minSimilarity = 0.72f)
            if (!isOwner) return
        }

        val now = System.currentTimeMillis()
        // If inside live dictation typing window, type directly into active box!
        if (now < dictationWindowUntilMs && onDictationText != null) {
            dictationWindowUntilMs = 0L
            followUpWindowUntilMs = now + 6_000L
            mainHandler.post { onDictationText.invoke(transcript) }
            return
        }

        val (wakeMatched, afterWake) = WakeWordMatcher.extractAfterWake(transcript)
        val inFollowUp = now < followUpWindowUntilMs
        val callTakeoverCommand = GoldyClonedCallAutopilot.isCallTakeoverActive &&
            (transcript.lowercase().contains("start talking") || transcript.lowercase().contains("unmute my mic"))

        if (wakeMatched || inFollowUp || callTakeoverCommand) {
            if (wakeMatched && afterWake.isBlank()) {
                AndroidAudioCoordinator.playWakeAckTone()
                followUpWindowUntilMs = now + 10_000L
                AndroidAudioCoordinator.lastActionSummary = "Listening for your command..."
                mainHandler.post { onWakeListening?.invoke() }
            } else {
                if (wakeMatched) AndroidAudioCoordinator.playWakeAckTone()
                followUpWindowUntilMs = now + 6_000L
                mainHandler.post { onCommand(transcript) }
            }
        }
    }

    private fun callSaarasTranscribe(wavBytes: ByteArray, locale: String): String {
        return runCatching {
            val conn = (URL("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 18_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${SankalpConfig.SUPABASE_REALTIME_JWT}")
            }
            val payload = buildJsonObject {
                put("action", "saaras_transcribe")
                put("audioBase64", Base64.encodeToString(wavBytes, Base64.NO_WRAP))
                put("locale", locale)
            }.toString()
            conn.outputStream.use { it.write(payload.toByteArray()) }
            val raw = conn.inputStream.bufferedReader().readText()
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["transcript"]?.jsonPrimitive?.content?.trim().orEmpty()
        }.getOrDefault("")
    }
}
