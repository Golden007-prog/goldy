package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.app.KeyguardManager
import android.media.AudioManager
import android.os.SystemClock
import `in`.goldenskaraoke.sankalp.brain.CallMicLease
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

/** Each answered call has a bounded lifetime independent of the blocking network request. */
object GoldyClonedCallAutopilot {

    private const val PREFS = "goldy_v4_call_autopilot"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile var isAutopilotEnabled: Boolean = false
    @Volatile var defaultMode: String = "give_minute" // give_minute | busy_converse
    @Volatile var clonedVoiceId: String = ""
    @Volatile var activeCallSource: String = ""
    @Volatile var activeCallerName: String = ""
    @Volatile var isMicBlockedByGoldy: Boolean = false
    @Volatile var isCallTakeoverActive: Boolean = false
    @Volatile var awaitingPickup: Boolean = false
        private set
    @Volatile var lastSpokenLine: String = ""
    private var lastCallTriggeredAtMs: Long = -1800L
    private const val CALL_DEBOUNCE_MS = 1800L
    private const val TAKEOVER_TIMEOUT_MS = 60_000L
    @Volatile private var session: Long = 0
    internal fun activeSession(): Long? = session.takeIf { isCallTakeoverActive }
    private var turn: Job? = null
    private var timeout: Job? = null
    private var lease: CallMicLease? = null
    private var notificationKey: String? = null
    private var accountSlot: String? = null
    private var pendingAnswer: (() -> Unit)? = null

    // Only a call provider which owns its audio stream may supply this route.
    // Playing a WAV through a phone speaker is never treated as a call uplink.
    fun interface CallAudioRoute {
        fun sendToCaller(base64Wav: String): Boolean
    }
    private var callAudio: CallAudioRoute? = null

    @Synchronized
    fun loadConfig(context: Context) {
        val slot = VoiceIdentityVerifier.accountSlot(context)
        if (slot != accountSlot || slot == null) {
            stop(context)
            accountSlot = slot
            isAutopilotEnabled = false
            defaultMode = "give_minute"
            clonedVoiceId = ""
            lastCallTriggeredAtMs = -CALL_DEBOUNCE_MS
        }
        if (slot == null) return
        val sp = context.getSharedPreferences(PREFS + slot, Context.MODE_PRIVATE)
        isAutopilotEnabled = sp.getBoolean("enabled", false)
        defaultMode = sp.getString("mode", "give_minute") ?: "give_minute"
        clonedVoiceId = sp.getString("voice_id", "").orEmpty()
    }

    @Synchronized
    fun saveConfig(context: Context, enabled: Boolean, mode: String, voiceId: String) {
        loadConfig(context)
        val slot = accountSlot ?: return
        if (!enabled) stop(context)
        isAutopilotEnabled = enabled
        defaultMode = mode.ifBlank { "give_minute" }
        clonedVoiceId = voiceId
        context.getSharedPreferences(PREFS + slot, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", isAutopilotEnabled)
            .putString("mode", defaultMode)
            .putString("voice_id", clonedVoiceId)
            .apply()
    }

    @Synchronized
    fun handleIncomingCall(
        context: Context,
        source: String, // "SIM Call" | "WhatsApp Voice"
        callerName: String,
        callerSampleSpeech: String = "",
        locale: String = "hi-IN",
        simulateOnly: Boolean = false,
        callKey: String? = null,
        audioRoute: CallAudioRoute? = null,
        answer: (() -> Unit)? = null
    ) {
        loadConfig(context)
        val owner = accountSlot ?: return
        if (isCallTakeoverActive || lease != null) return
        if (!simulateOnly) {
            if (!isAutopilotEnabled || callKey == null || answer == null || SkydiveOverlayService.instance == null ||
                !VoiceIdentityVerifier.isReadyForHandsFree(context)) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastCallTriggeredAtMs < CALL_DEBOUNCE_MS) return
            lastCallTriggeredAtMs = now
        }

        val app = context.applicationContext
        GoldyCursor.clear()
        AndroidAudioCoordinator.invalidateCapturedAudio()
        val id = ++session
        activeCallSource = source
        activeCallerName = CommandSafety.redactOtp(callerName).first.ifBlank { "Caller" }
        notificationKey = callKey
        isCallTakeoverActive = true
        try {
            timeout = scope.launch {
                delay(TAKEOVER_TIMEOUT_MS)
                synchronized(this@GoldyClonedCallAutopilot) {
                    if (id == session) stop(app)
                }
            }
            if (!simulateOnly && audioRoute == null) {
                // Stock SIM and WhatsApp notifications cannot route local playback to the caller.
                pendingAnswer = answer
                awaitingPickup = true
                SkydiveOverlayService.instance?.presentClonedCallTakeover(
                    source, activeCallerName, "Still ringing. Say “Start talking” to answer yourself."
                )
                return
            }
            if (!simulateOnly) {
                check(context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false)
                callAudio = checkNotNull(audioRoute)
                val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val owned = CallMicLease({ am.isMicrophoneMute }, { am.isMicrophoneMute = it })
                lease = owned
                check(owned.acquire())
                isMicBlockedByGoldy = true
                // Acquire the mute before answering, exactly once, after debounce.
                check(VoiceIdentityVerifier.accountSlot(app) == owner)
                checkNotNull(answer).invoke()
            }
            speak(app, callerSampleSpeech, locale, defaultMode)
        } catch (_: Exception) {
            stop(app)
        }
    }

    private fun speak(app: Context, sample: String, locale: String, mode: String) {
        val owner = checkNotNull(accountSlot)
        check(VoiceIdentityVerifier.accountSlot(app) == owner)
        turn?.cancel()
        val id = session
        val name = activeCallerName
        val voice = clonedVoiceId
        val micLabel = if (isMicBlockedByGoldy) "Mic muted for up to one minute" else "Preview"
        SkydiveOverlayService.instance?.presentClonedCallTakeover(
            source = activeCallSource,
            caller = name,
            statusLine = "$micLabel · Preparing your voice…"
        )
        turn = scope.launch {
            try {
                val ref = if (voice.startsWith("svc-")) "" else VoiceIdentityVerifier.getReferenceWavBase64(app)
                ensureActive()
                check(VoiceIdentityVerifier.accountSlot(app) == owner)
                val reply = requestClonedTurn(
                    callerName = name,
                    callerSpeech = CommandSafety.redactOtp(sample).first,
                    mode = mode,
                    userLocale = locale,
                    voiceId = voice,
                    refAudioBase64 = ref
                )
                synchronized(this@GoldyClonedCallAutopilot) {
                    ensureActive()
                    if (id != session) return@launch
                    check(VoiceIdentityVerifier.accountSlot(app) == owner)
                    val wav = checkNotNull(reply.second)
                    // Never play audio when its accompanying transcript contains a code.
                    check(!CommandSafety.redactOtp(reply.first).second && wav.length >= 100)
                    lastSpokenLine = reply.first
                    SkydiveOverlayService.instance?.presentClonedCallTakeover(
                        source = activeCallSource, caller = name, statusLine = "$micLabel · ${reply.first}"
                    )
                    if (isMicBlockedByGoldy) {
                        check(callAudio?.sendToCaller(wav) == true)
                        return@launch
                    }
                    val speaking = coroutineContext[Job]
                    AndroidAudioCoordinator.playBase64Wav(wav) {
                        // Do not acquire the call lock while inside the audio coordinator.
                        scope.launch {
                            synchronized(this@GoldyClonedCallAutopilot) {
                                if (id == session && turn === speaking) stop(app)
                            }
                        }
                    }
                    check(AndroidAudioCoordinator.isPlayingAudio)
                }
            } catch (_: Exception) {
                synchronized(this@GoldyClonedCallAutopilot) {
                    if (id == session && coroutineContext[Job] === turn) stop(app)
                }
            }
        }
    }

    @Synchronized
    fun onCallEnded(context: Context, key: String) {
        if (key == notificationKey) stop(context)
    }

    /** Only invoked by the explicit takeover button or a verified background voice command. */
    @Synchronized
    fun confirmStartTalking(context: Context) {
        if (!awaitingPickup) {
            onUserStartTalking(context)
            return
        }
        val answer = pendingAnswer
        val canAnswer = accountSlot != null && VoiceIdentityVerifier.accountSlot(context) == accountSlot &&
            VoiceIdentityVerifier.isReadyForHandsFree(context) && isAutopilotEnabled &&
            context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
        stop(context)
        if (!canAnswer || answer == null || runCatching { answer.invoke() }.isFailure) {
            SkydiveOverlayService.instance?.showAmbientCapsule(
                "Check your call", "Unlock your phone and answer in the calling app.", "call_relay"
            )
        }
    }

    @Synchronized
    fun onUserStartTalking(context: Context) {
        if (!isCallTakeoverActive) AndroidAudioCoordinator.stopAudio()
        stop(context, showMicLive = isMicBlockedByGoldy)
    }

    @Synchronized
    fun stop(context: Context, showMicLive: Boolean = false) {
        if (!isCallTakeoverActive && lease == null) return
        GoldyCursor.clear()
        AndroidAudioCoordinator.invalidateCapturedAudio()
        val id = ++session
        isCallTakeoverActive = false
        awaitingPickup = false
        pendingAnswer = null
        callAudio = null
        notificationKey = null
        turn?.cancel()
        turn = null
        timeout?.cancel()
        timeout = null
        if (lease?.release() != false) lease = null
        isMicBlockedByGoldy = lease != null
        if (isMicBlockedByGoldy) {
            val app = context.applicationContext
            scope.launch {
                repeat(3) {
                    delay(250)
                    synchronized(this@GoldyClonedCallAutopilot) {
                        if (session != id || lease == null) return@launch
                        if (lease?.release() == true) {
                            lease = null
                            isMicBlockedByGoldy = false
                            return@launch
                        }
                    }
                }
                android.os.Handler(app.mainLooper).post {
                    if (session == id && isMicBlockedByGoldy) {
                        android.widget.Toast.makeText(app, "Check the microphone mute in your call controls.", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        activeCallSource = ""
        activeCallerName = ""
        lastSpokenLine = ""
        runCatching { AndroidAudioCoordinator.stopAudio() }
        SkydiveOverlayService.instance?.dismissCallTakeover(showMicLive && !isMicBlockedByGoldy)
    }

    @Synchronized
    fun switchModeAndSpeak(context: Context, newMode: String, locale: String = "hi-IN") {
        if (!isCallTakeoverActive) return
        if (awaitingPickup) {
            val draft = if (newMode == "give_minute") "Give me a minute." else "I’m busy. I’ll call back."
            SkydiveOverlayService.instance?.presentClonedCallTakeover(
                activeCallSource, activeCallerName, "Suggested reply · “$draft” No audio sent. Say “Start talking” to answer."
            )
            return
        }
        try {
            speak(context.applicationContext, "Can you talk right now?", locale, newMode)
        } catch (_: Exception) {
            stop(context)
        }
    }

    private fun requestClonedTurn(
        callerName: String,
        callerSpeech: String,
        mode: String,
        userLocale: String,
        voiceId: String,
        refAudioBase64: String
    ): Triple<String, String?, Boolean> {
        return runCatching {
            val url = URL("https://rxtwlaxkkmbhjfrldchi.supabase.co/functions/v1/skydive-router")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${`in`.goldenskaraoke.sankalp.network.SankalpConfig.SUPABASE_REALTIME_JWT}")
            }
            val payload = buildJsonObject {
                put("action", "cloned_call_agent_turn")
                put("callerName", callerName)
                put("callerSpeech", callerSpeech)
                put("mode", mode)
                put("userLocale", userLocale)
                if (voiceId.isNotBlank()) put("voiceId", voiceId)
                if (refAudioBase64.isNotBlank()) put("refAudioBase64", refAudioBase64)
            }.toString()
            val text = try {
                conn.outputStream.use { it.write(payload.toByteArray()) }
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
            val obj = json.parseToJsonElement(text).jsonObject
            val spoken = obj["spokenToCaller"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: error("No transcript for call audio")
            val audio = obj["audioBase64"]?.jsonPrimitive?.content
            val usedClone = obj["usedClonedVoice"]?.jsonPrimitive?.booleanOrNull == true
            Triple(spoken, audio, usedClone)
        }.getOrElse {
            Triple("Just give me a minute, I am picking up right now.", null, false)
        }
    }
}
