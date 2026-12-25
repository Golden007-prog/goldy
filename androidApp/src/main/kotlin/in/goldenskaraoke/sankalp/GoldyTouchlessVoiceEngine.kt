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
 * Goldy v4.0.1 Steady Continuous AudioRecord VAD Engine.
 *
 * Replaces Android's cyclic SpeechRecognizer restart loop (which caused the Samsung One UI
 * green mic indicator to flash ON/OFF every ~2s, steal audio focus, and fight MediaPlayer).
 *
 * Opens a SINGLE AudioRecord stream (VOICE_RECOGNITION with MIC fallback) while Always Listen
 * is explicitly armed by the user, runs local RMS voice-activity detection with a 500ms pre-roll
 * ring buffer, and sends only real spoken utterances to Sarvam Saaras v4 (`/speech-to-text`).
 */
class GoldyTouchlessVoiceEngine(
    private val context: Context,
    private val onCommand: (String) -> Unit,
    private val onEmergencyStop: () -> Unit,
    private val onWakeListening: (() -> Unit)? = null
) {
    companion object {
        private const val TAG = "GoldyVadEngine"
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = 1600 // 100 ms per frame
        private const val PRE_ROLL_FRAMES = 5  // 500 ms pre-roll
        private const val MAX_UTTERANCE_FRAMES = 65 // 6.5 s max utterance
        private const val MIN_VOICED_FRAMES = 4     // 400 ms min speech
        private const val TRAILING_SILENCE_FRAMES = 7 // 700 ms silence ends utterance
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var desiredActive = false
    @Volatile private var pausedTemporarily = false
    @Volatile private var loopRunning = false
    @Volatile private var transcribing = false
    @Volatile private var followUpWindowUntilMs = 0L
    @Volatile private var localeTag = "en-IN"

    private var workerThread: Thread? = null
    private var activeRecorder: AudioRecord? = null

    fun isActive(): Boolean = desiredActive

    fun start(locale: String) {
        localeTag = locale.ifBlank { "en-IN" }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "RECORD_AUDIO not granted — skipping background listener.")
            desiredActive = false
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
        mainHandler.removeCallbacksAndMessages(null)
        stopWorkerAndRelease()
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
        if (loopRunning || !desiredActive || pausedTemporarily) return
        if (AndroidAudioCoordinator.isManualRecording) return
        loopRunning = true
        workerThread = Thread({ runContinuousVadLoop() }, "GoldyContinuousVAD").also {
            it.isDaemon = true
            it.start()
        }
    }

    @Synchronized
    private fun stopWorkerAndRelease() {
        loopRunning = false
        val rec = activeRecorder
        activeRecorder = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        val t = workerThread
        workerThread = null
        if (t != null && t !== Thread.currentThread()) {
            runCatching { t.join(450) }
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

        val sources = listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufBytes)
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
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
            return
        }
        activeRecorder = rec
        Log.i(TAG, "Opened single steady AudioRecord stream (zero cycling).")

        val frame = ShortArray(FRAME_SAMPLES)
        val preRoll = ArrayDeque<ShortArray>(PRE_ROLL_FRAMES + 1)
        val uttFrames = mutableListOf<ShortArray>()
        var noiseFloor = 160.0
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
                val threshold = max(noiseFloor * 2.6, 460.0)
                val isVoice = rms > threshold

                if (!inSpeech) {
                    if (!isVoice) {
                        noiseFloor = (noiseFloor * 0.94) + (rms * 0.06)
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

                        if (hadEnoughSpeech && !transcribing) {
                            val wav = framesToWav(captured)
                            dispatchUtterance(wav)
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "VAD loop ended: ${t.message}")
        } finally {
            Log.i(TAG, "Closed steady AudioRecord stream.")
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
                val transcript = callSaarasTranscribe(wavBytes, localeTag)
                if (transcript.isBlank()) return@launch
                val lower = transcript.lowercase()

                // Fail-safe emergency stop ALWAYS bypasses owner voiceprint lock
                if (PhoneVoiceController.isEmergencyStop(lower)) {
                    followUpWindowUntilMs = 0L
                    mainHandler.post { onEmergencyStop() }
                    return@launch
                }

                // Owner-only voice lock (when explicitly enrolled & enabled)
                if (VoiceIdentityVerifier.isOwnerLockEnabled(context) && VoiceIdentityVerifier.isEnrolled(context)) {
                    val (isOwner, _) = VoiceIdentityVerifier.verifyIsOwner(context, wavBytes, minSimilarity = 0.72f)
                    if (!isOwner) return@launch
                }

                val now = System.currentTimeMillis()
                val inFollowUp = now < followUpWindowUntilMs
                val callTakeoverCommand = GoldyClonedCallAutopilot.isCallTakeoverActive &&
                    (lower.contains("start talking") || lower.contains("unmute my mic"))

                if (lower.contains("goldy") || inFollowUp || callTakeoverCommand) {
                    val stripped = lower
                        .replace("hey goldy", "")
                        .replace("hi goldy", "")
                        .replace("ok goldy", "")
                        .replace("goldy", "")
                        .trim()
                        .removePrefix(",")
                        .trim()
                    if (stripped.isEmpty()) {
                        followUpWindowUntilMs = now + 7000L
                        mainHandler.post { onWakeListening?.invoke() }
                    } else {
                        followUpWindowUntilMs = 0L
                        mainHandler.post { onCommand(transcript) }
                    }
                }
            } finally {
                transcribing = false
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
