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

private fun String.wordAt(i: Int): Boolean = getOrNull(i)?.let { it.isLetterOrDigit() || it == '_' } == true

private fun String.hasWord(word: String): Boolean {
    var at = indexOf(word)
    while (at >= 0) {
        if (!wordAt(at - 1) && !wordAt(at + word.length)) return true
        at = indexOf(word, at + 1)
    }
    return false
}

/** A single, short-lived turn shared by microphone, keyboard and hands-free questions. */
internal class FollowUpMemory(private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private data class Turn(val owner: String, val question: String, val answer: String, val time: Long, val locale: String?)
    private val turn = MutableStateFlow<Turn?>(null)
    // Keep the privacy and follow-up checks independent of platform regex
    // character classes. A failure here would also break ordinary local answers.
    private fun identifying(text: String): Boolean {
        var digits = 0
        for (c in text) {
            // Char.category cannot classify supplementary digits or format
            // marks as a single code point. Do not persist an unknown pair.
            if (c.category == CharCategory.FORMAT || c.isSurrogate() || c == '@') return true
            if (c.isDigit()) {
                if (++digits >= 4) return true
            } else if (c !in " .-") digits = 0
        }
        val lower = text.lowercase()
        return "://" in lower || "__nav__" in lower || privateTerms.any { it in lower } ||
            privateWords.any { lower.hasWord(it) }
    }

    private fun follows(text: String): Boolean {
        val lower = text.lowercase()
        return followPrefixes.any { lower.startsWith(it) && !lower.wordAt(it.length) } ||
            followWords.any { lower.hasWord(it) } || indicPrefixes.any { lower.startsWith(it) }
    }

    private companion object {
        val privateWords = listOf("phone number", "address", "account", "my name", "medical", "private",
            "screen", "clipboard", "password", "contact")
        val privateTerms = listOf("स्क्रीन", "क्लिपबोर्ड", "पासकोड", "स्क्रिन", "স্ক্রিন", "স্ক্রীন",
            "ক্লিপবোর্ড", "পাসওয়ার্ড", "পাসওয়ার্ড", "পাসকোড")
        val followPrefixes = buildList {
            addAll(listOf("why", "how so", "tell me more", "go on", "continue", "what about", "and what",
                "make it", "make that", "explain that", "explain it", "explain more", "say it", "say that",
                "simplify", "repeat", "shorter", "aur batao", "phir se", "samjhao"))
            for (prefix in listOf("give ", "give me ")) for (article in listOf("", "an ", "another ", "one "))
                add(prefix + article + "example")
        }
        val followWords = listOf("that", "those", "these", "it", "its", "them", "this idea")
        val indicPrefixes = listOf("और बताओ", "समझाओ", "इसे", "इसका", "क्यों", "उदाहरण", "আরও", "আরো",
            "কেন", "এটা", "এর মানে", "সহজ করে", "উদাহরণ")
    }

    private fun permitted(s: String) = s.isNotBlank() && !identifying(s) &&
        !CommandSafety.isSensitiveLabel(s) && !CommandSafety.redactOtp(s).second && !CommandSafety.blocksCommand(s)

    fun clear() { turn.value = null }
    fun remember(owner: String, question: String, response: AssistantChatResult, request: AnswerRequest? = null) {
        turn.value = if (owner.isNotBlank() && response.ok && !response.safetyPause &&
            question.length <= 360 && response.replyText.length <= 800 && permitted(question) && permitted(response.replyText))
            Turn(owner, question, response.replyText, now(), ReplyLanguage.priorLocale(response.replyText, request)) else null
    }

    private fun previous(owner: String, query: String, cue: ReplyLanguage.Cue): Turn? {
        val last = turn.value ?: return null
        if (last.owner != owner || now() - last.time !in 0L..120_000L || !permitted(query) ||
            (!cue.follows && !follows(query))) {
            turn.compareAndSet(last, null)
            return null
        }
        return last
    }

    private fun Turn.fields() = buildJsonObject {
        put("question", question)
        put("answer", answer)
    }

    fun previous(owner: String, query: String): JsonObject? =
        previous(owner, query, ReplyLanguage.inspect(query))?.fields()

    fun request(owner: String, query: String, locale: String, automatic: Boolean, screen: Boolean): AnswerRequest {
        val cue = ReplyLanguage.inspect(query)
        if (screen) clear()
        val last = if (screen) null else previous(owner, query, cue)
        val target = when {
            cue.target != null -> if (locale.substringBefore('-') == cue.target) locale else "${cue.target}-IN"
            !automatic -> locale
            cue.ambiguous -> last?.locale ?: locale
            else -> null // Let the router recognize the new language, including Hinglish.
        }
        return AnswerRequest(target ?: locale, target == null, last?.fields())
    }
}

object Conversation {
    // Deliver to a running app only. Nothing is queued for a future sign-in.
    data class Spoken(val owner: String, val answer: AssistantChatResult)
    val responses = MutableSharedFlow<Spoken>(extraBufferCapacity = 2)
    class ForegroundRequest(val owner: String, val question: String, private val epoch: Long) {
        private val created = kotlin.time.TimeSource.Monotonic.markNow()
        private val consumed = MutableStateFlow(false)
        fun consume(bridge: PlatformBridge) = consumed.compareAndSet(false, true) &&
            created.elapsedNow().inWholeMilliseconds in 0L..750L &&
            owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id") &&
            epoch == bridge.voiceInterruptionEpoch() && bridge.isTouchlessAlwaysListening() &&
            bridge.canUseManualCommand() && bridge.isOwnerVoiceLockEnabled() && bridge.isOwnerVoiceEnrolled()
    }
    val foregroundRequests = MutableSharedFlow<ForegroundRequest>(extraBufferCapacity = 1)
    private val memory = FollowUpMemory()
    private val screenRequests = listOf("explain", "summarise", "summarize", "describe", "read", "translate")
        .flatMap { verb -> listOf("this", "my", "the").map { "$verb $it screen" } }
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
        val lower = question.lowercase()
        val requested = "इस स्क्रीन" in lower || "এই স্ক্রিন" in lower || screenRequests.any { lower.hasWord(it) }
        val screen = if (!requested) "" else bridge.latestBackgroundScreenContext().takeIf {
            !CommandSafety.redactOtp(it).second && !CommandSafety.isSensitiveLabel(it)
        }.orEmpty()
        val request = memory.request(owner, question, locale,
            automatic = bridge.getLocalPref("voice_strict_lang", "false") != "true", screen = requested)
        val reply = repo.askGoldyAssistant(
            userQuery = question, profileContext = "", screenText = screen, locale = request.locale, wantTts = true,
            speakerId = speaker, ttsModel = model, voiceId = voice, refAudioBase64 = ref, pace = pace,
            autoLanguage = request.autoLanguage, previousTurn = request.previousTurn
        )
        currentCoroutineContext().ensureActive()
        if (!requested && owner == bridge.getLocalPref("auth_user_id")) memory.remember(owner, question, reply, request)
        return reply
    }
}
