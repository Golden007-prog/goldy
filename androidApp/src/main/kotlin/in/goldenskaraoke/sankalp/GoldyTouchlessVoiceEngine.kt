package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.SpeechBacklog
import `in`.goldenskaraoke.sankalp.brain.SpeechSegmenter
import `in`.goldenskaraoke.sankalp.brain.VoiceTurn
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
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

/** One recorder per active listener. Local owner matching precedes every transcription. */
class GoldyTouchlessVoiceEngine(
    private val context: Context,
    private val onCommand: (String) -> Unit,
    private val onEmergencyStop: () -> Unit,
    private val onPauseSpeechOnly: (() -> Unit)? = null,
    private val onWakeListening: (() -> Unit)? = null,
    private val onOverlap: (() -> Unit)? = null,
    private val onDictationText: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "GoldyVadEngine"
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = SpeechSegmenter.FRAME
        @Volatile private var cameraWindow: VoiceTurn? = null

        /** Called by the preview only after an approved answer has finished playing. */
        @Synchronized
        fun armCameraFollowUp(context: Context, owner: String) {
            cameraWindow = null
            if (owner.isBlank() || owner != ReminderReceiver.currentOwner(context) ||
                GoldyClonedCallAutopilot.activeSession() != null ||
                !VoiceIdentityVerifier.isReadyForHandsFree(context) ||
                !context.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE)
                    .getBoolean("always_listen_v43", false) || !UniversalCameraHudController.previewActive()) return
            val start = SystemClock.elapsedRealtime() + HandsFreePolicy.COOLDOWN_MS
            cameraWindow = VoiceTurn(owner, start, start + 6_000L)
        }

        @Synchronized
        fun clearCameraFollowUp() {
            cameraWindow = null
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var desiredActive = false
    @Volatile private var pausedTemporarily = false
    @Volatile private var loopRunning = false
    @Volatile private var transcribing = false
    private var localWakeBusy = false
    private class Capture(
        val wav: ByteArray, val owner: String, val generation: Long, val capturedAt: Long, val stopOnly: Boolean,
        val endedAt: Long, val callSession: Long?, val dictation: VoiceTurn?, val camera: VoiceTurn?,
        val reference: String, val earlyWake: Boolean, val privateAtOnset: Boolean,
        val silentFrames: Int
    )
    @Volatile private var generation = 0L
    @Volatile private var activeOwner: String? = null
    @Volatile private var inFlight: HttpURLConnection? = null
    private val pending = SpeechBacklog<Capture>({ it.endedAt }, { it.stopOnly }, { it.wav.fill(0) })
    @Volatile private var followUp: VoiceTurn? = null
    @Volatile private var dictation: VoiceTurn? = null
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

    fun armWakeFollowUp(): Boolean = armWakeFollowUp(SystemClock.elapsedRealtime())

    private fun armWakeFollowUp(fromMs: Long): Boolean {
        val owner = activeOwner ?: return false
        if (!desiredActive || pausedTemporarily || !armed() || owner != ReminderReceiver.currentOwner(context) ||
            GoldyClonedCallAutopilot.activeSession() != null) return false
        val now = SystemClock.elapsedRealtime()
        val duration = if (prefs.getString("voice_long_pauses", "false") == "true") 15_000L else 10_000L
        dictation = null
        clearCameraFollowUp()
        followUp = VoiceTurn(owner, maxOf(fromMs, now - 3500L), now + duration)
        return true
    }

    fun armDictationWindow(durationMs: Long = 15_000L) {
        val owner = activeOwner ?: return
        if (!desiredActive || pausedTemporarily || !armed() || owner != ReminderReceiver.currentOwner(context) ||
            GoldyClonedCallAutopilot.activeSession() != null) return
        val now = SystemClock.elapsedRealtime()
        followUp = null
        clearCameraFollowUp()
        dictation = VoiceTurn(owner, now, now + durationMs.coerceIn(1L, 15_000L))
        AndroidAudioCoordinator.lastActionSummary = "Typing mode ready — speak now!"
    }

    private fun clearTurns() {
        followUp = null
        dictation = null
        clearCameraFollowUp()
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
        // Load once after permission and enrollment checks, off the UI and microphone threads.
        if (SpeakerEncoder.activeThreads == 0) scope.launch {
            if (desiredActive && activeOwner == owner && !pausedTemporarily) SpeakerEncoder.prepare(context.applicationContext)
        }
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
            pending.clear()
            clearTurns()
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

        var ownerAtOnset: String? = null
        var ownerPrintAtOnset = ""
        var privateAtOnset = false
        var registeredWake: String? = null
        var matcher: WakeTemplate? = null
        var epoch = 0L
        var callSession: Long? = null
        var dictationAtOnset: VoiceTurn? = null
        var cameraAtOnset: VoiceTurn? = null
        lateinit var stream: SpeechSegmenter
        stream = SpeechSegmenter { onset ->
            val owner = activeOwner.orEmpty()
            ownerAtOnset = owner
            privateAtOnset = prefs.getString("wake_first_$owner", "") == "yes"
            val sample = prefs.getString("wake_template_v1_$owner", null)
            if (sample != registeredWake) {
                registeredWake = sample
                matcher = sample?.takeIf(WakeTemplate::isPaired)?.let(WakeTemplate::parse)
            }
            stream.earlyWakeEnabled = matcher != null
            stream.wakeFirst = privateAtOnset && followUp?.covers(owner, onset) != true
            ownerPrintAtOnset = VoiceIdentityVerifier.getOwnerPrintJson(context)
            epoch = generation
            callSession = GoldyClonedCallAutopilot.activeSession()
            dictationAtOnset = dictation?.takeIf { it.covers(owner, onset) }
            cameraAtOnset = cameraWindow?.takeIf { it.covers(owner, onset) && UniversalCameraHudController.previewActive() }
            HandsFreePolicy.endSilenceFrames(
                prefs.getString("voice_long_pauses", "false") == "true",
                followUp?.covers(owner, onset) == true || dictationAtOnset != null || cameraAtOnset != null
            )
        }
        stream.earlyWakeMatch = early@{ pcm ->
            val match = matcher ?: return@early false
            if (callSession != null || dictationAtOnset != null || cameraAtOnset != null ||
                AndroidAudioCoordinator.isPlayingAudio) return@early false
            val wave = AndroidAudioCoordinator.wrapPcmAsWav(pcm, SAMPLE_RATE, 1, 16)
            try { match.matches(wave) } finally { wave.fill(0) }
        }
        try {
            rec.startRecording()
            check(rec.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            AndroidAudioCoordinator.isBackgroundVadRunning = true
            Log.i(TAG, "Opened steady AudioRecord stream.")
            while (loopRunning && desiredActive && !pausedTemporarily) {
                val startedReading = SystemClock.elapsedRealtime()
                val wallStart = System.currentTimeMillis()
                val wasPlaying = AndroidAudioCoordinator.isPlayingAudio
                val read = runCatching {
                    rec.read(stream.writeFrame, stream.offset, stream.remaining)
                }.getOrDefault(-1)
                if (read < 0 || !loopRunning || !desiredActive || pausedTemporarily) break
                if (read == 0) continue

                val manual = AndroidAudioCoordinator.isManualRecording
                val muted = manual || wallStart < AndroidAudioCoordinator.muteVadUntilMs
                val segment = stream.accept(
                    read, startedReading, playing = wasPlaying || AndroidAudioCoordinator.isPlayingAudio,
                    cooling = wallStart - AndroidAudioCoordinator.lastPlaybackEndedAtMs < HandsFreePolicy.COOLDOWN_MS,
                    muted = muted
                )
                if (!manual && stream.offset == 0) {
                    if (muted || stream.level == 0.0) VoiceLevel.reset() else VoiceLevel.sample(stream.level)
                }
                lastSpeechAt = stream.lastSpeechAt
                if (segment != null) {
                    val pcm = segment.pcm
                    val wav = try { AndroidAudioCoordinator.wrapPcmAsWav(pcm, SAMPLE_RATE, 1, 16) }
                        finally { pcm.fill(0) }
                    dispatchUtterance(Capture(wav, ownerAtOnset.orEmpty(), epoch, segment.onsetMs,
                        segment.stopOnly, SystemClock.elapsedRealtime(), callSession, dictationAtOnset,
                        cameraAtOnset, ownerPrintAtOnset, segment.earlyWake, privateAtOnset, segment.silentFrames))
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

    private fun current(clip: Capture): Boolean =
        desiredActive && !pausedTemporarily && clip.generation == generation && activeOwner == clip.owner &&
            clip.owner == ReminderReceiver.currentOwner(context) && armed() &&
            clip.reference.isNotBlank() && clip.reference == VoiceIdentityVerifier.getOwnerPrintJson(context)

    @Synchronized
    private fun dispatchUtterance(first: Capture) {
        if (!current(first)) {
            first.wav.fill(0)
            return
        }
        if (transcribing) {
            val priority = HandsFreePolicy.priorityWake(
                first.earlyWake, inFlight != null, localWakeBusy,
                first.dictation != null || first.camera != null || followUp?.covers(first.owner, first.capturedAt) == true,
                first.stopOnly, first.callSession != null, AndroidAudioCoordinator.isPlayingAudio
            )
            if (!priority) {
                pending.add(first)
                return
            }
            // One outstanding local check at most. Never cancel a potential stop
            // transcript. The UI discards superseded commands after a verified wake.
            localWakeBusy = true
            scope.launch {
                try {
                    processSingleWav(first)
                } catch (_: Exception) {
                    Log.w(TAG, "Local wake check unavailable.")
                } finally {
                    first.wav.fill(0)
                    synchronized(this@GoldyTouchlessVoiceEngine) { localWakeBusy = false }
                }
            }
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
                } finally {
                    clip.wav.fill(0)
                }
                clip = synchronized(this@GoldyTouchlessVoiceEngine) {
                    val next = pending.take(SystemClock.elapsedRealtime())
                    if (next == null) transcribing = false
                    next
                }
            }
        }
    }

    private fun acknowledgeWake(clip: Capture) {
        if (!armWakeFollowUp(clip.endedAt)) return
        // A late chime would erase a follow-up already arriving in the recorder.
        if (HandsFreePolicy.canChime(clip.capturedAt, lastSpeechAt, AndroidAudioCoordinator.isPlayingAudio)) {
            AndroidAudioCoordinator.playWakeAckTone()
        }
        AndroidAudioCoordinator.lastActionSummary = "Listening for your command…"
        onWakeListening?.invoke()
    }

    private fun superseded(clip: Capture): Boolean =
        clip.capturedAt < (dictation?.fromMs ?: 0L) ||
            clip.capturedAt < (followUp?.fromMs ?: 0L) ||
            clip.capturedAt < (cameraWindow?.fromMs ?: 0L)

    private suspend fun processSingleWav(clip: Capture) {
        if (!current(clip)) return
        val key = "wake_template_v1_" + clip.owner
        val template = if (clip.wav.size <= WakeTemplate.MAX_WAKE_BYTES) prefs.getString(key, null) else null
        fun dictationActive(): Boolean {
            val active = dictation
            return clip.dictation != null || (active != null && clip.capturedAt < active.untilMs)
        }
        fun callActive() = clip.callSession != null || GoldyClonedCallAutopilot.activeSession() != null
        fun permitsTranscription(): Boolean {
            if (!clip.stopOnly && superseded(clip)) return false
            val ownerTurn = followUp?.covers(clip.owner, clip.capturedAt) == true ||
                (clip.dictation != null && clip.dictation === dictation) ||
                (clip.camera != null && clip.camera === cameraWindow && UniversalCameraHudController.previewActive())
            return HandsFreePolicy.allowTranscription(
                clip.earlyWake, clip.privateAtOnset, prefs.getString("wake_first_" + clip.owner, "") == "yes",
                ownerTurn, clip.stopOnly, callActive()
            )
        }
        // A separately enrolled stop pattern is local, including while a reply is playing.
        if (clip.wav.size <= WakeTemplate.MAX_WAKE_BYTES &&
            (clip.privateAtOnset || prefs.getString("wake_first_" + clip.owner, "") == "yes" ||
                prefs.getString("stop_template_v1_" + clip.owner, null) != null)) {
            val stopKey = "stop_template_v1_" + clip.owner
            val pattern = prefs.getString(stopKey, null)
            if (pattern != null && WakeTemplate.isPaired(pattern) &&
                WakeTemplate.parse(pattern)?.matches(clip.wav) == true &&
                VoiceIdentityVerifier.verifyStopOnly(context, clip.wav)) {
                mainHandler.postAtFrontOfQueue {
                    if (current(clip) && pattern == prefs.getString(stopKey, null)) emergencyStop()
                }
                return
            }
        }
        var overlapped = false
        val destination = HandsFreePolicy.destination(
            eligibleForWake = !template.isNullOrBlank() && !clip.stopOnly && !dictationActive() &&
                !callActive() && !AndroidAudioCoordinator.isPlayingAudio,
            paired = WakeTemplate.isPaired(template.orEmpty()),
            matches = { template?.let { WakeTemplate.parse(it) }?.matches(clip.wav) == true },
            verifyWakeOnly = { VoiceIdentityVerifier.verifyWakeOnly(context, clip.wav) },
            verifyCommand = {
                permitsTranscription() && VoiceIdentityVerifier.verifyIsOwner(context, clip.wav) {
                    overlapped = true
                }.first
            }
        )
        if (!current(clip)) return
        if (destination == HandsFreePolicy.Destination.DROP) {
            // A different person speaking ends the turn. Never upload their clip.
            // Revoke the old turn before the next queued clip can reach transcription.
            withContext(Dispatchers.Main.immediate) {
                if (!current(clip)) return@withContext
                if (followUp?.covers(clip.owner, clip.capturedAt) == true) {
                    followUp = null
                    if (overlapped && !callActive() && !AndroidAudioCoordinator.isPlayingAudio) onOverlap?.invoke()
                }
                if (dictation === clip.dictation) dictation = null
                if (clip.camera != null && cameraWindow === clip.camera) clearCameraFollowUp()
            }
            return
        }
        if (destination == HandsFreePolicy.Destination.ACKNOWLEDGE) {
            // Re-check consent, speaker profile and recording mode on the UI thread.
            // A changed context discards the result and cannot fall through to STT.
            withContext(Dispatchers.Main.immediate) {
                if (!current(clip)) return@withContext
                if (superseded(clip) || SystemClock.elapsedRealtime() - clip.endedAt !in 0L..3500L) return@withContext
                val route = HandsFreePolicy.localWakeRoute(
                    verified = destination == HandsFreePolicy.Destination.ACKNOWLEDGE,
                    stopOnly = clip.stopOnly, dictating = dictationActive(),
                    callActive = callActive(), playing = AndroidAudioCoordinator.isPlayingAudio
                ) { template != null && template == prefs.getString(key, null) }
                if (route == HandsFreePolicy.Route.WAKE) {
                    AndroidAudioCoordinator.lastHeardTranscript = ""
                    acknowledgeWake(clip)
                }
            }
            return
        }
        val verified = destination == HandsFreePolicy.Destination.TRANSCRIBE
        if (!verified || !permitsTranscription() || clip.callSession != GoldyClonedCallAutopilot.activeSession()) return
        val transcript = callSaarasTranscribe(clip, localeTag, strictLanguage, ::permitsTranscription)
        if (transcript.isBlank() || !current(clip)) return
        if (BasicActions90kEngine.isEmergencyStop(transcript)) {
            // A verified stop supersedes queued requests, including late network results.
            synchronized(this) { if (current(clip)) pending.clear() }
            mainHandler.postAtFrontOfQueue {
                if (current(clip)) emergencyStop()
            }
            return
        }
        withContext(Dispatchers.Main.immediate) {
            if (!current(clip)) return@withContext
            val now = SystemClock.elapsedRealtime()
            if (superseded(clip) || now - clip.endedAt !in 0L..8000L) return@withContext
            // Never reinterpret a previously recorded dictation as a command, or the reverse.
            if (clip.dictation != null && clip.dictation !== dictation) return@withContext
            val camera = clip.camera != null && cameraWindow?.acceptsCamera(
                clip.camera, clip.owner, clip.capturedAt, now, UniversalCameraHudController.isSceneFollowUp(transcript)
            ) == true
            val route = HandsFreePolicy.route(
                transcript, verified = verified, stopOnly = clip.stopOnly,
                dictating = onDictationText != null && clip.dictation != null,
                followUp = if (clip.camera != null) camera else followUp?.covers(clip.owner, clip.capturedAt) == true,
                callActive = clip.callSession != null
            )
            if (route == HandsFreePolicy.Route.IGNORE) return@withContext
            if (route == HandsFreePolicy.Route.STOP) {
                emergencyStop()
                return@withContext
            }
            // A delayed transcript cannot answer a different call or a newly arrived call.
            if (clip.callSession != GoldyClonedCallAutopilot.activeSession()) return@withContext
            AndroidAudioCoordinator.lastHeardTranscript =
                if (CommandSafety.blocksCommand(transcript) || CommandSafety.isSensitiveField(transcript)) "Private command"
                else CommandSafety.redactOtp(transcript).first
            when (route) {
                HandsFreePolicy.Route.DICTATE -> {
                    clearTurns()
                    onDictationText?.invoke(transcript)
                }
                HandsFreePolicy.Route.WAKE -> acknowledgeWake(clip)
                HandsFreePolicy.Route.CALL -> when (HandsFreePolicy.callCommand(transcript)) {
                    HandsFreePolicy.CallCommand.TALK -> GoldyClonedCallAutopilot.confirmStartTalking(context)
                    HandsFreePolicy.CallCommand.GIVE_MINUTE -> GoldyClonedCallAutopilot.switchModeAndSpeak(context, "give_minute", localeTag)
                    HandsFreePolicy.CallCommand.BUSY -> GoldyClonedCallAutopilot.switchModeAndSpeak(context, "busy_converse", localeTag)
                    null -> Unit
                }
                HandsFreePolicy.Route.COMMAND -> {
                    clearTurns()
                    onCommand(transcript)
                }
                else -> Unit
            }
        }
    }

    private fun emergencyStop() {
        context.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE).edit()
            .putBoolean("always_listen_v43", false).apply()
        stop()
        GoldyClonedCallAutopilot.stop(context)
        AndroidAudioCoordinator.stopAudio()
        AndroidAudioCoordinator.lastHeardTranscript = ""
        AndroidAudioCoordinator.lastActionSummary = "Listening paused."
        VoiceLevel.stops.tryEmit(Unit)
        onEmergencyStop()
    }

    private fun callSaarasTranscribe(clip: Capture, locale: String, strict: Boolean, allowed: () -> Boolean): String {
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
            // Keep 300 ms of trailing context while reducing silent upload bytes. Verification
            // above always sees the complete original clip, including pauses between speakers.
            val reduced = VoiceUpload.prepare(clip.wav, clip.silentFrames)
            val encoded = try { Base64.encodeToString(reduced, Base64.NO_WRAP) }
                finally { if (reduced !== clip.wav) reduced.fill(0) }
            val payload = buildJsonObject {
                put("action", "saaras_transcribe")
                put("audioBase64", encoded)
                put("locale", locale)
                put("strictLanguage", strict)
            }.toString().toByteArray()
            conn.setFixedLengthStreamingMode(payload.size)
            inFlight = conn
            val raw = try {
                if (!current(clip) || !allowed()) return ""
                conn.outputStream.use {
                    if (!current(clip) || !allowed()) return ""
                    it.write(payload)
                }
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                payload.fill(0)
                inFlight = null
                conn.disconnect()
            }
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["transcript"]?.jsonPrimitive?.content?.trim().orEmpty()
        }.getOrDefault("")
    }
}
