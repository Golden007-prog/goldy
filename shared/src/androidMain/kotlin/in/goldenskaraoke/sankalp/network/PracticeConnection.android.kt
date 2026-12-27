package `in`.goldenskaraoke.sankalp.network

import android.util.Base64
import android.os.SystemClock
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

internal class PracticeConnection(private val routineId: Int? = null) {
    companion object {
        // No polling. Avoid probing a missing integration again on every tab change.
        @Volatile private var unavailableUntil = 0L
        fun canCheck() = SystemClock.elapsedRealtime() >= unavailableUntil
    }

    private val endpoint = SankalpConfig.SUPABASE_URL + "/functions/v1/voice-practice"
    private val http = lazy {
        HttpClient {
            followRedirects = false
            install(WebSockets) { maxFrameSize = 512_000L }
        }
    }

    suspend fun available(token: String): Boolean = withTimeoutOrNull(5_000) {
        val code = withContext(Dispatchers.IO) {
            http.value.get(endpoint) { header(HttpHeaders.Authorization, "Bearer " + token) }.status.value
        }
        if (code == 404 || code == 503) unavailableUntil = SystemClock.elapsedRealtime() + 300_000
        code == 204
    } == true

    /** One socket per foreground practice session. Never reconnect or replay a clip. */
    suspend fun converse(
        token: String,
        turns: ReceiveChannel<PracticeTurn.Submission>,
        current: () -> Boolean,
        reply: (String, String) -> Unit
    ) = withTimeout(70_000) {
        http.value.webSocket(
            urlString = endpoint.replaceFirst("https://", "wss://"),
            request = {
                header(HttpHeaders.Authorization, "Bearer " + token)
                header("X-Goldy-Consent", "verified-practice-v1")
                routineId?.let { header("X-Goldy-Routine", it.toString()) }
            }
        ) {
            withTimeout(12_000) { check((incoming.receive() as? Frame.Text)?.readText() == "ready") }
            // The receive loop must notice an idle or closed socket even between turns.
            var outstanding: PracticeTurn.Submission? = null
            val sender = launch {
                for (turn in turns) {
                    try {
                        withContext(Dispatchers.Main.immediate) {
                            check(outstanding == null && current())
                            check(turn.send { outgoing.trySend(Frame.Binary(true, it)).isSuccess })
                            outstanding = turn
                        }
                    } finally {
                        turn.wipe()
                    }
                }
            }
            try {
                for (frame in incoming) {
                    val text = (frame as? Frame.Text)?.readText() ?: error("Missing caption")
                    if (text == "stop") break
                    check(text.startsWith("reply:"))
                    val caption = text.removePrefix("reply:")
                    check(PracticeTurn.safeCaption(caption))
                    val pcm = withTimeout(3_000) { (incoming.receive() as Frame.Binary).data }
                    check(pcm.size in 2..480_000 && pcm.size % 2 == 0)
                    val wav = withContext(Dispatchers.Default) {
                        val bytes = AndroidAudioCoordinator.wrapPcmAsWav(pcm, 16_000, 1, 16)
                        Base64.encodeToString(bytes, Base64.NO_WRAP)
                    }
                    withContext(Dispatchers.Main.immediate) {
                        check(current() && outstanding?.acceptReply() == true)
                        outstanding = null
                        reply(caption, wav)
                    }
                }
            } finally {
                sender.cancel()
            }
        }
    }

    fun close() { if (http.isInitialized()) http.value.close() }
}
