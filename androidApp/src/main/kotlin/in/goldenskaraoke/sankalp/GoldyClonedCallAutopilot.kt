package `in`.goldenskaraoke.sankalp

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.telecom.TelecomManager
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

/**
 * Goldy v4.0 Cloned-Voice SIM & WhatsApp Call Autopilot.
 * Flow:
 *   1. Incoming SIM or WhatsApp call detected -> auto-answers (when armed).
 *   2. Immediately blocks user's microphone (`isMicrophoneMute = true`) so room noise never leaks.
 *   3. Calls `skydive-router` v4 `cloned_call_agent_turn` to speak in the user's own cloned voice
 *      in the caller's native language ("Just give me a minute" or full busy assistant).
 *   4. Floats the prominent Call Takeover card with emerald "Start Talking" button.
 *   5. Tapping "Start Talking" halts AI audio in 0ms and unmutes the user's mic live!
 */
object GoldyClonedCallAutopilot {

    private const val PREFS = "goldy_v4_call_autopilot"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile var isAutopilotEnabled: Boolean = true
    @Volatile var defaultMode: String = "give_minute" // give_minute | busy_converse
    @Volatile var clonedVoiceId: String = ""
    @Volatile var activeCallSource: String = ""
    @Volatile var activeCallerName: String = ""
    @Volatile var isMicBlockedByGoldy: Boolean = false
    @Volatile var isCallTakeoverActive: Boolean = false
    @Volatile var lastSpokenLine: String = ""

    fun loadConfig(context: Context) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        isAutopilotEnabled = sp.getBoolean("enabled", true)
        defaultMode = sp.getString("mode", "give_minute") ?: "give_minute"
        clonedVoiceId = sp.getString("voice_id", "").orEmpty()
    }

    fun saveConfig(context: Context, enabled: Boolean, mode: String, voiceId: String) {
        isAutopilotEnabled = enabled
        defaultMode = mode.ifBlank { "give_minute" }
        if (voiceId.isNotBlank()) clonedVoiceId = voiceId
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", isAutopilotEnabled)
            .putString("mode", defaultMode)
            .putString("voice_id", clonedVoiceId)
            .apply()
    }

    @SuppressLint("MissingPermission")
    fun handleIncomingCall(
        context: Context,
        source: String, // "SIM Call" | "WhatsApp Voice"
        callerName: String,
        callerSampleSpeech: String = "",
        locale: String = "hi-IN",
        simulateOnly: Boolean = false
    ) {
        loadConfig(context)
        if (!simulateOnly && !isAutopilotEnabled) return

        activeCallSource = source
        activeCallerName = callerName.ifBlank { "Caller" }

        // 1. Auto-answer real SIM call if permission granted
        if (!simulateOnly && source.startsWith("SIM")) {
            runCatching {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                tm.acceptRingingCall()
            }
        } else if (!simulateOnly && source.startsWith("WhatsApp")) {
            SankalpAccessibilityService.instance?.let { a11y ->
                PhoneVoiceController.clickNodeByLabel(a11y.rootInActiveWindow, "Answer")
            }
        }

        // 2. Mute hardware mic ONLY on real calls (never leave user's mic muted after simulated UI tests!)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        isCallTakeoverActive = true
        if (!simulateOnly) {
            runCatching {
                am.isMicrophoneMute = true
                isMicBlockedByGoldy = true
            }
        } else {
            runCatching {
                am.isMicrophoneMute = false
                isMicBlockedByGoldy = false
            }
        }

        val micLabel = if (!simulateOnly) "Mic blocked" else "Preview mode (mic safe)"
        val modeLabel = if (defaultMode == "busy_converse") "Busy Assistant" else "Give Me 1 Minute"
        SkydiveOverlayService.instance?.presentClonedCallTakeover(
            source = source,
            caller = activeCallerName,
            statusLine = "$micLabel · Preparing your voice ($modeLabel)..."
        )

        // 3. Call skydive-router v4 cloned_call_agent_turn
        scope.launch {
            val refB64 = VoiceIdentityVerifier.getReferenceWavBase64(context)
            val reply = requestClonedTurn(
                callerName = activeCallerName,
                callerSpeech = callerSampleSpeech,
                mode = defaultMode,
                userLocale = locale,
                voiceId = clonedVoiceId,
                refAudioBase64 = if (clonedVoiceId.startsWith("svc-")) "" else refB64
            )
            lastSpokenLine = reply.first
            val usedCloneTag = if (reply.third) "Your Cloned Voice" else "Goldy Voice"
            if (isCallTakeoverActive) {
                SkydiveOverlayService.instance?.presentClonedCallTakeover(
                    source = source,
                    caller = activeCallerName,
                    statusLine = "$micLabel · Speaking in $usedCloneTag:\n\"${reply.first}\""
                )
                reply.second?.let { wav ->
                    AndroidAudioCoordinator.playBase64Wav(wav)
                }
            }
        }
    }

    fun onUserStartTalking(context: Context) {
        val wasActive = isCallTakeoverActive
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            am.isMicrophoneMute = false
            isMicBlockedByGoldy = false
            isCallTakeoverActive = false
        }
        AndroidAudioCoordinator.stopAudio()
        if (wasActive) {
            SkydiveOverlayService.instance?.dismissCallTakeover()
        }
    }

    fun switchModeAndSpeak(context: Context, newMode: String, locale: String = "hi-IN") {
        defaultMode = newMode
        handleIncomingCall(
            context = context,
            source = activeCallSource.ifBlank { "WhatsApp Voice" },
            callerName = activeCallerName.ifBlank { "Caller" },
            callerSampleSpeech = "Can you talk right now?",
            locale = locale,
            simulateOnly = true
        )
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
            conn.outputStream.use { it.write(payload.toByteArray()) }
            val text = conn.inputStream.bufferedReader().readText()
            val obj = json.parseToJsonElement(text).jsonObject
            val spoken = obj["spokenToCaller"]?.jsonPrimitive?.content ?: "Just give me a minute, I am coming on the line."
            val audio = obj["audioBase64"]?.jsonPrimitive?.content
            val usedClone = obj["usedClonedVoice"]?.jsonPrimitive?.booleanOrNull == true
            Triple(spoken, audio, usedClone)
        }.getOrElse {
            Triple("Just give me a minute, I am picking up right now.", null, false)
        }
    }
}
