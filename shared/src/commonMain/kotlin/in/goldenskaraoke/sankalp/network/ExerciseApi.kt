package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios
import `in`.goldenskaraoke.sankalp.brain.PracticeExercise
import `in`.goldenskaraoke.sankalp.brain.PracticeTool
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal sealed interface ExerciseReply {
    data class Success(val exercise: PracticeExercise) : ExerciseReply
    data class Error(val message: String) : ExerciseReply
}

/** No user material is needed to generate a practice session. Answers are checked on this phone. */
internal suspend fun ConsumerRepository.practice(
    bridge: PlatformBridge, owner: String, routine: EverydayScenarios.Routine,
    tool: PracticeTool, locale: String
): ExerciseReply {
    val signIn = ExerciseReply.Error("Please sign in again to start practice.")
    val failure = ExerciseReply.Error("This exercise couldn’t load. Try another or return to the offline tools.")
    if (owner.isBlank() || owner != bridge.getLocalPref("auth_user_id")) return signIn
    val payload = PracticeExercise.request(routine.ordinal, tool, locale) ?: return failure
    return try {
        val access = AuthSessions.accessToken(bridge, owner) ?: return signIn
        currentCoroutineContext().ensureActive()
        if (owner != bridge.getLocalPref("auth_user_id") || access != bridge.getLocalPref("auth_access_token")) return signIn
        val response = client.post("${SankalpConfig.SUPABASE_URL}/functions/v1/goal-practice") {
            header(HttpHeaders.Authorization, "Bearer $access")
            contentType(ContentType.Application.Json)
            setBody(payload)
        }
        currentCoroutineContext().ensureActive()
        if (owner != bridge.getLocalPref("auth_user_id")) return signIn
        when (response.status.value) {
            401 -> signIn
            429 -> ExerciseReply.Error("The practice limit was reached. You can still use the offline tools.")
            200 -> PracticeExercise.parse(response.bodyAsText(), routine.ordinal, tool, locale)
                ?.let { ExerciseReply.Success(it) } ?: failure
            else -> failure
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) { failure }
}
