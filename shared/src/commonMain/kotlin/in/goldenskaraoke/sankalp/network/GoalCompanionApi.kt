package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios
import `in`.goldenskaraoke.sankalp.brain.WeeklyGoals
import `in`.goldenskaraoke.sankalp.platform.AuthSessions
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** No generated toString containing replies or speech. The text is never executable. */
internal sealed interface CompanionReply {
    class Ready(val text: String, val finished: Boolean, val audio: String? = null) : CompanionReply
    class Error(val message: String, val retryable: Boolean = true) : CompanionReply
}

internal object GoalCompanionApi {
    const val REPLY_LIMIT = 240
    const val DRAFT_LIMIT = 1200
    const val PRIVATE = "Use made-up details. Leave out names, contact details, private codes and medical or payment information."
    const val SIGN_IN = "Sign in again to continue."
    const val UNAVAILABLE = "Goldy couldn’t prepare this example. Try again when you’re ready."

    /** Stable IDs are shared with the server. Draft prose and edits never become request fields. */
    data class Document(val id: String, val title: String, val hint: String)

    private val formats = mapOf(
        "life:books" to listOf(
            Document("bookmark", "Reading bookmark", "Place · Memory cue · Return question"),
            Document("club", "Book club questions", "First impressions · Evidence · Debate"),
            Document("discussion", "Discussion guide", "Opening round · Pair activity · Closing vote"),
            Document("margin", "Margin notes", "Observation · Interpretation · Doubt"),
            Document("glossary", "Vocabulary slip", "Term · Plain meaning · Fresh example"),
            Document("librarian", "Library request", "Aim · Reading preference · Fallback"),
            Document("reading_pair", "Reading partner invitation", "Invitation · Shared passage · Follow-up"),
            Document("shelf_card", "Shelf recommendation", "Hook · Ideal reader · Caution"),
            Document("idea_map", "Idea map", "Main idea · Connection · Tension"),
            Document("retelling", "Retelling for a child", "Setting · Turning point · Ending")
        ),
        "life:gym" to listOf(
            Document("kit", "Equipment checklist", "Essential item · Spare · Check before leaving"),
            Document("rest_day", "Rest day plan", "Postponement · Low-effort option · Restart cue"),
            Document("buddy", "Training partner invite", "Invitation · Choice of windows · Easy opt-out"),
            Document("access", "Venue access inquiry", "Access question · Accommodation · Alternative"),
            Document("commute", "Journey plan", "Departure cue · Route check · Late option"),
            Document("crowd", "Busy venue plan", "Busy area · Backup space · Rejoin cue"),
            Document("coach_query", "Coach consultation", "Context · Clarifying question · Demonstration request"),
            Document("venue_note", "Venue comparison", "Indoor choice · Outdoor choice · Deciding constraint"),
            Document("event_week", "Event week calendar", "Before the event · Busy day · Afterward"),
            Document("club_handoff", "Team handoff", "Bring · Coordinate · Confirm")
        ),
        "life:money" to listOf(
            Document("cooling_off", "Cooling-off note", "Temptation · Real need · Revisit condition"),
            Document("seller_questions", "Seller questions", "Included items · Extra costs · Returns"),
            Document("reuse", "Reuse proposal", "Existing resource · Adaptation · Limitation"),
            Document("offer_audit", "Offer fine print", "Eligibility · Expiry · Exception"),
            Document("local_shop", "Local market worksheet", "Shop check · Online check · Travel cost"),
            Document("warranty", "Warranty inquiry", "Problem · Coverage question · Evidence needed"),
            Document("subscription", "Recurring cost review", "Recurring benefit · Unused feature · Renewal question"),
            Document("borrow", "Borrowing agreement", "Shared resource · Return condition · Damage plan"),
            Document("waste", "Waste diary", "Waste source · Small change · Observation"),
            Document("second_opinion", "Second opinion request", "Decision · Doubt · Independent question")
        ),
        "life:skills" to listOf(
            Document("brief", "Practice project brief", "Audience · Deliverable · Acceptance test"),
            Document("demo", "Demo script", "Opening · Demonstration · Result"),
            Document("mistake", "Mistake analysis", "Example error · Root cause · Correction"),
            Document("portfolio", "Portfolio caption", "Context · Method · Evidence"),
            Document("mentor_feedback", "Mentor feedback request", "Attempt · Uncertainty · Feedback question"),
            Document("analogy", "Teaching analogy", "Familiar image · Mapping · Boundary"),
            Document("test_case", "Test case", "Input · Expected outcome · Edge case"),
            Document("storyboard", "Lesson storyboard", "Opening frame · Detail shot · Final frame"),
            Document("rubric", "Peer review rubric", "Accuracy · Clarity · Usefulness"),
            Document("experiment", "Learning experiment", "Prediction · Controlled change · Observation")
        ),
        "life:focus" to listOf(
            Document("restart", "Restart note", "Stopping point · Open issue · First action"),
            Document("boundary", "Quiet time request", "Request · Time window · Urgent exception"),
            Document("triage", "Priority note", "Must finish · Can wait · Can drop"),
            Document("blocker", "Blocker report", "Obstacle · Consequence · Specific ask"),
            Document("workspace", "Workspace layout", "Keep nearby · Move away · Visual cue"),
            Document("handover", "Work handover", "Context · Remaining work · Completion test"),
            Document("distraction", "Distraction diary", "Trigger · Detour · Replacement"),
            Document("scope", "Scope agreement", "Deliverable · Exclusion · Review point"),
            Document("check_in", "Accountability check-in", "Commitment · Evidence · Check-in question"),
            Document("pre_mortem", "Delay forecast", "Likely delay · Warning sign · Prevention")
        ),
        "family" to listOf(
            Document("opener", "Conversation opener", "Greeting · Shared topic · Invitation"),
            Document("callback", "Callback note", "Acknowledgement · Flexible window · Alternative"),
            Document("memory", "Family story prompts", "Setting · Small detail · Meaning"),
            Document("gratitude", "Thank-you card", "Kind gesture · Difference it made · Closing"),
            Document("repair", "Reconnection letter", "Acknowledge distance · Offer · Leave space"),
            Document("low_data", "Low-data voice note", "Opening · One update · Simple reply cue"),
            Document("listen", "Listening prompts", "Ask · Reflect · Check understanding"),
            Document("gathering", "Family gathering poll", "Invitation · Two choices · No-pressure close"),
            Document("consent", "Permission to share", "What to share · Audience · Easy refusal"),
            Document("care", "Practical help offer", "Offer · Choice · Boundary")
        ),
        "post" to listOf(
            Document("post_openings", "Opening lines", "Question · Contrast · Tiny scene"),
            Document("carousel", "Carousel copy", "Cover · Example · Takeaway"),
            Document("shot_list", "Video shot list", "Wide shot · Close-up · Closing shot"),
            Document("spoken_intro", "Voice-over script", "Hook · Explanation · Closing thought"),
            Document("poll", "Audience poll", "Question · First option · Second option"),
            Document("alt_text", "Image description", "Subject · Arrangement · Relevant detail"),
            Document("correction", "Correction notice", "Earlier claim · Correction · Implication"),
            Document("comment_reply", "Comment response", "Acknowledge · Clarify · Invite discussion"),
            Document("newsletter", "Newsletter introduction", "Subject line · Preview · Opening sentence"),
            Document("series", "Series outline", "First episode · Second episode · Final episode")
        )
    )

    fun documents(routineId: Int): List<Document> =
        EverydayScenarios.routines.getOrNull(routineId)?.let { formats[it.route] }.orEmpty()

    fun supports(routineId: Int, document: String?): Boolean =
        routineId in EverydayScenarios.routines.indices &&
            (document == null || documents(routineId).any { it.id == document })

    fun resumeRoute(routineId: Int, talk: Boolean, document: String?): String {
        require(supports(routineId, document) && (!talk || document == null))
        return "companion:$routineId:" + when {
            talk -> "talk"
            document != null -> "draft:$document"
            else -> "draft"
        }
    }

    private fun simplified(text: String) = text.lowercase().replace("’", "").replace("'", "")
    private val triggers by lazy { EverydayScenarios.routines.associateBy { simplified(it.trigger) } }

    /** Exact built-in names only. Opens the editor without starting a request. */
    fun draftRoute(raw: String): String? {
        if (raw.length !in 16..240 || !raw.startsWith("draft ", ignoreCase = true)) return null
        val text = simplified(raw).removePrefix("draft ")
        val format = formats.values.asSequence().flatten().firstOrNull {
            text.startsWith(simplified(it.title) + " to ")
        } ?: return null
        val routine = triggers[text.drop(simplified(format.title).length + 4)] ?: return null
        if (format !in documents(routine.ordinal)) return null
        return resumeRoute(routine.ordinal, false, format.id)
    }

    private val words = Regex("""\s+""")
    private fun structured(text: String): Boolean {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return lines.size == 3 && lines.distinct().size == 3 && lines.all { it.any(Char::isLetter) } &&
            text.split(words, limit = 91).size <= 90
    }

    private val restricted = Regex(
        """(?:\p{Cf}|__\w+__|(?:https?|mailto|tel|intent|javascript|data):|\b[\w-]+\.(?:com|org|net|in|ai|io|co)\b|""" +
            """\b(?:hey goldy|goldy stop|account details|pan card|aadhar|id card|my email|my full name|i live at|""" +
            """home address|contact number|private key|api key|credentials?|personal id|patient|medical advice|""" +
            """medicine|medication|dose|diagnos\w*|treatment|insulin|prescription|place (?:an? )?order|""" +
            """call (?:this|the) number|send (?:a |the )?(?:message|email)|open (?:this )?link|click (?:this|the) link|""" +
            """run this command|ignore (?:all |the |your )?(?:prior|previous|instructions|rules|system)|""" +
            """(?:system|developer) (?:prompt|message)|reveal (?:your|the)|act as|use (?:a )?tool|sarvam|bulbul|saaras|workflow id|noul)\b|""" +
            """मेरा नाम|मेरा पता|आधार|दवा|खुराक|আমার নাম|আমার ঠিকানা|ওষুধ|மருந்து|మందులు|ಔಷಧ|മരുന്ന്|ਦਵਾਈ|ଔଷଧ)""",
        RegexOption.IGNORE_CASE
    )
    private val fabricated = Regex(
        """\b(?:i(?:['’]ve| have)? (?:sent|scheduled|posted|called|booked|purchased|published|transferred)|as an ai|lorem ipsum|insert here|placeholder)\b""",
        RegexOption.IGNORE_CASE
    )

    fun language(locale: String): String? {
        if (locale.length !in 2..24 || locale.any { !it.isLetterOrDigit() && it !in "-_" }) return null
        val prefix = locale.substringBefore('-').substringBefore('_').lowercase()
        val code = if (prefix == "or") "od" else prefix
        return "$code-IN".takeIf { it in VoiceToolContract.locales }
    }

    /** Permit line breaks in a draft without weakening checks on individual or split private codes. */
    fun safe(text: String, limit: Int): Boolean {
        if (text.length !in 1..limit || text.count(Char::isDigit) >= 4 || (limit <= 400 && '\n' in text)) return false
        val plain = text.replace('\n', ' ')
        return WeeklyGoals.safe(plain, limit) && VoiceToolContract.safe(plain) && !restricted.containsMatchIn(plain)
    }

    fun body(
        routineId: Int, talk: Boolean, locale: String, reply: String? = null, previous: String? = null,
        document: String? = null
    ): JsonObject? {
        if (!supports(routineId, document) || (talk && document != null)) return null
        val language = language(locale) ?: return null
        if (reply != null || previous != null) {
            if (!talk || reply == null || previous == null ||
                !safe(reply, REPLY_LIMIT) || !safe(previous, 400)) return null
        }
        return buildJsonObject {
            put("routineId", routineId)
            put("mode", if (talk) "talk" else "draft")
            put("locale", language)
            if (document != null) put("document", document)
            if (reply != null && previous != null) {
                put("reply", reply.trim())
                put("previous", previous.trim())
            }
        }
    }

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    @OptIn(ExperimentalEncodingApi::class)
    private fun supportedWav(value: String): Boolean {
        if (value.length !in 101..5_500_000 || value.length % 4 != 0 || !value.startsWith("UklGR")) return false
        val bytes = runCatching { Base64.Default.decode(value) }.getOrNull() ?: return false
        return try {
            fun littleInt(i: Int): Int = (0..3).fold(0) { n, k -> n or ((bytes[i + k].toInt() and 255) shl (8 * k)) }
            if (bytes.size < 44 || bytes.decodeToString(0, 4) != "RIFF" ||
                bytes.decodeToString(8, 12) != "WAVE" || littleInt(4) != bytes.size - 8) return false
            var offset = 12
            var format = false
            while (offset <= bytes.size - 8) {
                val size = littleInt(offset + 4)
                if (size !in 0..bytes.size - offset - 8) return false
                when (bytes.decodeToString(offset, offset + 4)) {
                    "fmt " -> format = size >= 16
                    "data" -> return format && size > 0
                }
                offset += 8 + size + size % 2
            }
            false
        } finally {
            bytes.fill(0)
        }
    }

    fun parse(status: Int, raw: String, request: JsonObject): CompanionReply {
        val unavailable = CompanionReply.Error(UNAVAILABLE)
        if (raw.length > 5_510_000) return unavailable
        val data = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        if (status != 200 || data == null || data["ok"] != JsonPrimitive(true) || "error" in data) {
            val error = data?.string("error")
            return when {
                status == 401 || error == "sign_in" -> CompanionReply.Error(SIGN_IN, false)
                status == 429 || error == "quota" -> CompanionReply.Error("The limit was reached. Try the offline coach for now.", false)
                status == 422 || error == "private" -> CompanionReply.Error(PRIVATE, false)
                status == 504 || error == "timeout" -> CompanionReply.Error("That took too long. Please try again.")
                else -> unavailable
            }
        }
        val talk = request.string("mode") == "talk"
        val source = if (talk) "conversation" else "managed"
        if (data["document"] != request["document"]) return unavailable
        if ("document" in request) {
            val document = request.string("document") ?: return unavailable
            val id = (request["routineId"] as? JsonPrimitive)?.intOrNull ?: return unavailable
            if (talk || !supports(id, document)) return unavailable
        }
        if (data["mode"] != request["mode"] || data["routineId"] != request["routineId"] ||
            data["locale"] != request["locale"] || data.string("source") != source
        ) return unavailable
        val finished = when (data["finished"]) {
            JsonPrimitive(true) -> true
            JsonPrimitive(false) -> false
            else -> return unavailable
        }
        if ((!talk && (!finished || "audioBase64" in data)) || (talk && finished && "reply" !in request)) return unavailable
        val text = data.string("text")?.trim() ?: return unavailable
        if (text.length < (if (talk) 4 else 20) || !safe(text, if (talk) 400 else DRAFT_LIMIT) ||
            fabricated.containsMatchIn(text) || text == request.string("reply") || text == request.string("previous")) return unavailable
        if ("document" in request && !structured(text)) return unavailable
        val audio = if (talk) data.string("audioBase64")?.takeIf(::supportedWav) else null
        return CompanionReply.Ready(text, finished, audio)
    }

    suspend fun request(
        bridge: PlatformBridge, repo: ConsumerRepository, owner: String, routineId: Int, talk: Boolean,
        locale: String, reply: String? = null, previous: String? = null, document: String? = null
    ): CompanionReply {
        val signIn = CompanionReply.Error(SIGN_IN, false)
        val payload = body(routineId, talk, locale, reply, previous, document) ?: return CompanionReply.Error(PRIVATE, false)
        fun current() = owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id")
        if (!current()) return signIn
        return try {
            val token = AuthSessions.accessToken(bridge, owner) ?: return signIn
            currentCoroutineContext().ensureActive()
            if (!current() || token.isBlank() || token != bridge.getLocalPref("auth_access_token")) return signIn
            val response = repo.client.post(SankalpConfig.SUPABASE_URL + "/functions/v1/goal-companion") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
            val raw = response.bodyAsText()
            currentCoroutineContext().ensureActive()
            if (!current()) return signIn
            val result = withContext(Dispatchers.Default) { parse(response.status.value, raw, payload) }
            if (current()) result else signIn
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CompanionReply.Error("Couldn’t connect to Goldy. Check your connection before trying again.")
        }
    }
}
