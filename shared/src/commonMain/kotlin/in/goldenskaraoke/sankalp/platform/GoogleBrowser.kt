package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock

/** The random verifier never enters a link, a saved UI state or a log. */
internal expect object GoogleSecrets {
    fun create(): Pair<String, String>?
    fun read(): String?
    fun replace(value: String?): Boolean
}

internal object GooglePkce {
    const val LIFETIME_MS = 5 * 60_000L
    private val randomValue = Regex("[A-Za-z0-9_-]{43}")
    private val code = Regex("code=([A-Za-z0-9_-]{16,256})")
    private val error = Regex("error=[A-Za-z0-9_-]{1,80}(?:&(?:error_description|error_code)=[^&#]{0,1024})*")

    // Deliberately no generated toString methods on credential-bearing objects.
    class Pending(val owner: String, val started: Long, val verifier: String, val challenge: String) {
        fun encode() = "$started|$owner|$verifier|$challenge"
        fun remaining(now: Long): Long = if (started > 0 && now >= started)
            (LIFETIME_MS - (now - started)).coerceAtLeast(0L) else 0L
    }
    class Reply(val authCode: String?, val received: Long)
    class Exchange(val authCode: String, val verifier: String)

    fun decode(value: String?, owner: String, now: Long): Pending? {
        if (value == null || value.length > 256) return null
        val parts = value.split('|', limit = 5)
        if (parts.size != 4 || owner != parts[1] || !randomValue.matches(parts[2]) ||
            !randomValue.matches(parts[3]) || parts[2] == parts[3]) return null
        return Pending(owner, parts[0].toLongOrNull() ?: return null, parts[2], parts[3])
            .takeIf { it.remaining(now) > 0 }
    }

    // Claim only this inbound reply. Until the remote exchange validates the code,
    // its URL cannot identify the browser attempt that produced it.
    fun claim(stored: String?, owner: String, now: Long, challenge: String,
              reply: Reply, takeReply: () -> Boolean): Exchange? {
        val pending = decode(stored, owner, now) ?: return null
        if (challenge != pending.challenge || reply.received !in pending.started..now || !takeReply()) return null
        return Exchange(reply.authCode ?: return null, pending.verifier)
    }

    fun complete(stored: String?, owner: String, now: Long, challenge: String, erase: () -> Boolean): Boolean =
        decode(stored, owner, now)?.challenge == challenge && erase()

    fun authorize(challenge: String): String {
        require(randomValue.matches(challenge))
        val redirect = SankalpConfig.OAUTH_CALLBACK_WEB.encodeURLParameter()
        return "${SankalpConfig.SUPABASE_URL}/auth/v1/authorize?provider=google&redirect_to=$redirect" +
            "&scopes=openid%20email%20profile&prompt=select_account" +
            "&code_challenge_method=s256&code_challenge=$challenge"
    }

    fun reply(url: String, received: Long): Reply? {
        if (url.length !in 1..2048 || url.any { it.isWhitespace() || it.isISOControl() }) return null
        val base = url.substringBefore('?')
        if (base != SankalpConfig.OAUTH_CALLBACK_WEB && base != SankalpConfig.OAUTH_CALLBACK_WEB + "/" &&
            base != SankalpConfig.OAUTH_CALLBACK_SCHEME) return null
        val query = url.substringAfter('?', "").removeSuffix("#")
        if (error.matches(query)) return Reply(null, received)
        return code.matchEntire(query)?.let { Reply(it.groupValues[1], received) }
    }
}

/** Single active browser attempt. Platform URL callbacks can arrive before Compose mounts. */
object GoogleBrowser {
    // A late callback cannot overwrite the latest matching one while its predecessor is exchanged.
    private val replies = Channel<GooglePkce.Reply>(8, BufferOverflow.DROP_OLDEST)
    private fun discardReplies() { while (replies.tryReceive().isSuccess) Unit }
    private val lock = Mutex()
    private fun now() = Clock.System.now().toEpochMilliseconds()

    fun receive(url: String): Boolean {
        val reply = GooglePkce.reply(url, now()) ?: return false
        return replies.trySend(reply).isSuccess
    }

    internal class Attempt(val challenge: String, val remainingMillis: Long) {
        private val submitted = mutableSetOf<String>()
        fun reserve(code: String): Boolean = submitted.size < 16 && submitted.add(code)
    }
    private suspend fun <T> storage(operation: () -> T): T = withContext(Dispatchers.Default) {
        lock.withLock { operation() }
    }

    internal suspend fun begin(owner: String): Attempt? = storage {
        discardReplies()
        val pair = GoogleSecrets.create() ?: return@storage null
        val value = GooglePkce.Pending(owner, now(), pair.first, pair.second).encode()
        val p = GooglePkce.decode(value, owner, now()) ?: return@storage null
        if (GoogleSecrets.replace(value)) Attempt(p.challenge, p.remaining(now())) else null
    }

    internal suspend fun resume(owner: String): Attempt? = storage {
        val pending = GooglePkce.decode(GoogleSecrets.read(), owner, now()) ?: return@storage null
        Attempt(pending.challenge, pending.remaining(now()))
    }

    internal suspend fun cancel(owner: String, attempt: Attempt) = storage {
        val stored = GoogleSecrets.read()
        val fields = stored?.split('|', limit = 5)
        if (stored == null || (fields?.getOrNull(1) == owner && fields.getOrNull(3) == attempt.challenge)) {
            discardReplies()
            GoogleSecrets.replace(null)
        }
    }

    internal suspend fun await(owner: String, attempt: Attempt): GooglePkce.Exchange? {
        val reply = replies.receive()
        return storage {
            GooglePkce.claim(GoogleSecrets.read(), owner, now(), attempt.challenge, reply) {
                reply.authCode?.let(attempt::reserve) == true
            }
        }
    }

    internal suspend fun complete(owner: String, attempt: Attempt): Boolean = storage {
        GooglePkce.complete(GoogleSecrets.read(), owner, now(), attempt.challenge) {
            discardReplies()
            GoogleSecrets.replace(null)
        }
    }
}
