package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal enum class VoiceTool(val label: String, val action: String) {
    Translate("Translate", "karaoke_prepare"),
    Plan("Plan", "cowork_execute"),
    Dictate("Dictate", "dictate_clean")
}

internal data class ToolDraft(val text: String, val pronunciation: String? = null)

/** Only verified user input goes to the existing worker. Returned text never enters the command router. */
internal object VoiceToolContract {
    const val INPUT_LIMIT = 950
    private val digits = Regex("""\p{Nd}(?:[ .\-‐‑–—]*\p{Nd}){3}""")
    private val noise = Regex("""[\p{Cf}\s]+""")
    private val dualScript = setOf("hi-IN", "bn-IN", "gu-IN", "kn-IN", "ml-IN", "mr-IN", "od-IN", "pa-IN", "ta-IN", "te-IN")
    val locales = listOf("en-IN", "hi-IN", "bn-IN", "ta-IN", "te-IN", "gu-IN", "kn-IN", "ml-IN",
        "mr-IN", "pa-IN", "od-IN", "as-IN", "ur-IN", "ne-IN", "kok-IN", "ks-IN", "sd-IN", "sa-IN",
        "sat-IN", "mni-IN", "brx-IN", "mai-IN", "doi-IN")
    fun language(locale: String) = locale.take(5).replace("or-IN", "od-IN").takeIf { it in locales } ?: "en-IN"

    fun safe(text: String): Boolean {
        if (text.isBlank() || text.length > 6000) return false
        val plain = text.replace(noise, " ")
        return !digits.containsMatchIn(plain) && !CommandSafety.isSensitiveLabel(plain) &&
            !CommandSafety.blocksCommand(plain) && !CommandSafety.redactOtp(plain).second
    }

    fun textBody(mode: VoiceTool, locale: String, input: String): JsonObject? {
        if (mode == VoiceTool.Dictate || input.length > INPUT_LIMIT || !safe(input) || locale !in locales) return null
        return buildJsonObject {
            put("action", mode.action)
            put("locale", locale)
            if (mode == VoiceTool.Plan) put("taskTitle", input)
            else {
                put("text", input)
                put("withAudio", false)
            }
        }
    }

    fun audioBody(locale: String, wav: ByteArray, verify: (ByteArray) -> Boolean): JsonObject? {
        if (locale !in locales || wav.size !in 16_044..640_044 || !verify(wav)) return null
        return buildJsonObject {
            put("action", VoiceTool.Dictate.action)
            put("locale", locale)
            put("audioBase64", bytesToBase64(wav))
        }
    }

    private fun JsonObject.text(key: String) =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()

    fun parse(mode: VoiceTool, locale: String, input: String, raw: String): ToolDraft? {
        if (raw.length !in 2..32000) return null
        val response = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        if ("error" in response) return null
        val ok = (response["ok"] as? JsonPrimitive)?.booleanOrNull
        if (ok == false || (mode != VoiceTool.Translate && ok != true)) return null
        return when (mode) {
            VoiceTool.Translate -> {
                val translated = response.text("indicScript")
                // On upstream failures the worker echoes the input as both translation and pronunciation.
                if (translated.equals(input.trim(), true) || !safe(translated)) return null
                val roman = response.text("romanPhonetic").takeIf {
                    locale in dualScript && !it.equals(input.trim(), true) && !it.equals(translated, true) &&
                        safe(it) && it.any { c -> c in 'a'..'z' || c in 'A'..'Z' }
                }
                ToolDraft(translated, roman)
            }
            VoiceTool.Dictate -> {
                val transcript = response.text("transcript")
                if (transcript.isNotBlank() && !safe(transcript)) return null
                val text = response.text("text").ifBlank { transcript }
                if (safe(text)) ToolDraft(text) else null
            }
            VoiceTool.Plan -> {
                val steps = response["steps"] as? JsonArray ?: return null
                if (steps.size !in 2..8) return null
                val seen = mutableSetOf<String>()
                val lines = steps.mapIndexed { index, value ->
                    val step = value as? JsonObject ?: return null
                    val title = step.text("title")
                    if (!safe(title) || title.none(Char::isLetter) || !seen.add(title.lowercase())) return null
                    val duration = step.text("duration")
                    val outcome = step.text("artifact")
                    buildString {
                        append("${index + 1}. $title")
                        if (duration.isNotBlank()) append(" · $duration")
                        if (outcome.isNotBlank() && outcome != title) append("\n$outcome")
                    }
                }
                val text = lines.joinToString("\n\n")
                if (safe(text)) ToolDraft(text) else null
            }
        }
    }
}

internal class VoiceToolWorker {
    private val client = HttpClient {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 45_000
            socketTimeoutMillis = 45_000
        }
    }

    suspend fun submit(token: String, payload: JsonObject, current: () -> Boolean): String? {
        if (token.isBlank()) return null
        val response = client.post("${SankalpConfig.SUPABASE_URL}/functions/v1/media-doc-worker") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
            check(current())
        }
        return if (response.status.value in 200..299) response.bodyAsText() else null
    }

    fun close() = client.close()
}
