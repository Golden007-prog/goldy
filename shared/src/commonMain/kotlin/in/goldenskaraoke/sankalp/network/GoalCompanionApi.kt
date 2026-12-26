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
        routineId: Int, talk: Boolean, locale: String, reply: String? = null, previous: String? = null
    ): JsonObject? {
        if (routineId !in EverydayScenarios.routines.indices) return null
        val language = language(locale) ?: return null
        if (reply != null || previous != null) {
            if (!talk || reply == null || previous == null ||
                !safe(reply, REPLY_LIMIT) || !safe(previous, 400)) return null
        }
        return buildJsonObject {
            put("routineId", routineId)
            put("mode", if (talk) "talk" else "draft")
            put("locale", language)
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
        val audio = if (talk) data.string("audioBase64")?.takeIf(::supportedWav) else null
        return CompanionReply.Ready(text, finished, audio)
    }

    suspend fun request(
        bridge: PlatformBridge, repo: ConsumerRepository, owner: String, routineId: Int, talk: Boolean,
        locale: String, reply: String? = null, previous: String? = null
    ): CompanionReply {
        val signIn = CompanionReply.Error(SIGN_IN, false)
        val payload = body(routineId, talk, locale, reply, previous) ?: return CompanionReply.Error(PRIVATE, false)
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
