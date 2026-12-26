package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.brain.GoalArea
import `in`.goldenskaraoke.sankalp.brain.GoalPlan
import `in`.goldenskaraoke.sankalp.brain.WeeklyGoals
import `in`.goldenskaraoke.sankalp.platform.AuthSessions
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*

internal sealed interface GoalReply {
    data class Draft(val plan: GoalPlan) : GoalReply
    data class Error(val message: String) : GoalReply
}

internal object GoalStarterApi {
    const val PRIVATE = "Leave out private details, codes and financial instructions."
    const val SIGN_IN = "Sign in again to use AI, or choose a starter plan on this phone."
    const val NO_PLAN = "I couldn’t build a reliable week. Try a shorter goal or choose a starter plan."

    fun body(text: String, locale: String, preferred: GoalArea?): JsonObject? {
        val prompt = text.trim().replace(Regex("""\s+"""), " ")
        if (prompt.length !in 3..500 || !WeeklyGoals.safe(prompt)) return null
        return buildJsonObject {
            put("description", prompt)
            put("locale", VoiceToolContract.language(locale))
            if (preferred != null) put("preferredGoal", preferred.id)
        }
    }

    fun parse(code: Int, raw: String, requested: GoalArea?): GoalReply {
        if (code == 401) return GoalReply.Error(SIGN_IN)
        if (code == 422) return GoalReply.Error(PRIVATE)
        if (code == 429) return GoalReply.Error("Your AI allowance is used up for now. Try a starter plan.")
        if (code !in 200..299 || raw.length !in 1..16_384) return GoalReply.Error(NO_PLAN)
        val answer = runCatching {
            val objectValue = WeeklyGoals.json.parseToJsonElement(raw).jsonObject
            require(objectValue["ok"] == JsonPrimitive(true) && !objectValue.containsKey("error"))
            WeeklyGoals.json.decodeFromJsonElement<GoalPlan>(objectValue).takeIf {
                WeeklyGoals.valid(it) && (requested == null || requested == it.area)
            }
        }.getOrNull()
        return if (answer == null) GoalReply.Error(NO_PLAN) else GoalReply.Draft(answer)
    }

    suspend fun request(client: HttpClient, bridge: PlatformBridge, owner: String,
                        text: String, locale: String, preferred: GoalArea?): GoalReply {
        val payload = body(text, locale, preferred) ?: return GoalReply.Error(PRIVATE)
        if (owner.isBlank() || bridge.getLocalPref("auth_user_id") != owner) return GoalReply.Error(SIGN_IN)
        return try {
            val token = AuthSessions.accessToken(bridge, owner) ?: return GoalReply.Error(SIGN_IN)
            currentCoroutineContext().ensureActive()
            if (bridge.getLocalPref("auth_user_id") != owner || bridge.getLocalPref("auth_access_token") != token)
                return GoalReply.Error(SIGN_IN)
            val response = client.post("${SankalpConfig.SUPABASE_URL}/functions/v1/goal-starter") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
            val answer = response.bodyAsText()
            currentCoroutineContext().ensureActive()
            if (bridge.getLocalPref("auth_user_id") != owner) GoalReply.Error(SIGN_IN)
            else parse(response.status.value, answer, preferred)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            GoalReply.Error("I couldn’t connect. You can still choose a starter plan.")
        }
    }
}
