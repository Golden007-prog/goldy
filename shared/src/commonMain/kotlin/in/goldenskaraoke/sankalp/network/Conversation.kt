package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher
import `in`.goldenskaraoke.sankalp.model.AssistantChatResult
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A single, short-lived turn shared by microphone, keyboard and hands-free questions. */
internal class FollowUpMemory(private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private data class Turn(val owner: String, val question: String, val answer: String, val time: Long)
    private val turn = MutableStateFlow<Turn?>(null)
    private val followUp = Regex(
        """(?:^(?:why|how so|give (?:me )?(?:an |another |one )?example|tell me more|go on|continue|what about|and what|make (?:it|that)|explain (?:that|it|more)|say (?:it|that)|simplify|repeat|shorter|in (?:hindi|english|bengali)|aur batao|phir se|samjhao)\b|\b(?:that|those|these|it|its|them|this idea)\b|^(?:और बताओ|समझाओ|इसे|इसका|क्यों|उदाहरण|আরও|আরো|কেন|এটা|এর মানে|সহজ করে|উদাহরণ))""",
        RegexOption.IGNORE_CASE
    )
    private val identifying = Regex("""(?:@|://|\p{Nd}(?:[ .-]*\p{Nd}){3}|\b(?:phone number|address|account|my name|medical|private|screen|clipboard|password|contact)\b|__NAV__)""", RegexOption.IGNORE_CASE)

    private fun permitted(s: String) = s.isNotBlank() && !identifying.containsMatchIn(s) &&
        !CommandSafety.isSensitiveLabel(s) && !CommandSafety.redactOtp(s).second && !CommandSafety.blocksCommand(s)

    fun clear() { turn.value = null }
    fun remember(owner: String, question: String, response: AssistantChatResult) {
        turn.value = if (owner.isNotBlank() && response.ok && !response.safetyPause &&
            question.length <= 360 && response.replyText.length <= 800 && permitted(question) && permitted(response.replyText))
            Turn(owner, question, response.replyText, now()) else null
    }

    fun previous(owner: String, query: String): JsonObject? {
        val last = turn.value ?: return null
        if (last.owner != owner || now() - last.time !in 0L..120_000L || !permitted(query) || !followUp.containsMatchIn(query)) {
            turn.compareAndSet(last, null)
            return null
        }
        return buildJsonObject {
            put("question", last.question)
            put("answer", last.answer)
        }
    }
}

object Conversation {
    // Deliver to a running app only. Nothing is queued for a future sign-in.
    data class Spoken(val owner: String, val answer: AssistantChatResult)
    val responses = MutableSharedFlow<Spoken>(extraBufferCapacity = 2)
    val foregroundRequests = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 1)
    private val memory = FollowUpMemory()
    private val screenRequest = Regex("""\b(?:explain|summari[sz]e|describe|read|translate) (?:this|my|the) screen\b|इस स्क्रीन|এই স্ক্রিন""", RegexOption.IGNORE_CASE)
    fun clear() = memory.clear()
    fun local(text: String) = AssistantChatResult(ok = true, replyText = text, nativeSpokenText = text,
        targetRoute = "goldy", suggestedQuickAction = "")

    suspend fun answer(repo: ConsumerRepository, bridge: PlatformBridge, raw: String, locale: String, reading: Boolean): AssistantChatResult {
        val owner = bridge.getLocalPref("auth_user_id")
        val question = WakeWordMatcher.commandPayload(raw).ifBlank { raw.trim() }
        val speaker = bridge.getLocalPref("selected_voice_id")
        val model = bridge.getLocalPref("selected_voice_model")
        val voice = if (speaker == "cloned_owner") bridge.getLocalPref("cloned_voice_id") else ""
        val pace = bridge.getLocalPref("voice_pace").toFloatOrNull()?.coerceIn(0.5f, 2f) ?: 1f
        val ref = if (speaker == "cloned_owner" && !voice.startsWith("svc-"))
            withContext(Dispatchers.Default) { bridge.getOwnerReferenceWavBase64() } else ""
        if (owner.isBlank() || owner != bridge.getLocalPref("auth_user_id")) return AssistantChatResult(replyText = "Sign in again to ask Goldy.")
        if (reading) {
            clear()
            val (meaning, words, audio) = repo.explainKindleSentence(question, "", locale, speaker, model, voice, ref, pace)
            currentCoroutineContext().ensureActive()
            return AssistantChatResult(
                ok = true, replyText = listOf(meaning, words).filter { it.isNotBlank() }.joinToString("\n\n"),
                nativeSpokenText = meaning, suggestedQuickAction = "Open Books", targetRoute = "life:books", audioBase64 = audio
            )
        }
        val requested = screenRequest.containsMatchIn(question)
        val screen = if (!requested) "" else bridge.latestBackgroundScreenContext().takeIf {
            !CommandSafety.redactOtp(it).second && !CommandSafety.isSensitiveLabel(it)
        }.orEmpty()
        if (requested) clear()
        val reply = repo.askGoldyAssistant(
            userQuery = question, profileContext = "", screenText = screen, locale = locale, wantTts = true,
            speakerId = speaker, ttsModel = model, voiceId = voice, refAudioBase64 = ref, pace = pace,
            autoLanguage = bridge.getLocalPref("voice_strict_lang", "false") != "true",
            previousTurn = if (requested) null else memory.previous(owner, question)
        )
        currentCoroutineContext().ensureActive()
        if (!requested && owner == bridge.getLocalPref("auth_user_id")) memory.remember(owner, question, reply)
        return reply
    }
}
