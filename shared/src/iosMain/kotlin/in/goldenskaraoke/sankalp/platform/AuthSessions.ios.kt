package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.model.AuthSessionResult
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Keep a single owner-bound token pair in the application's private Keychain. */
actual object AuthSessions {
    private const val SLOT = "supabase_session_v1"
    private val cached = MutableStateFlow<DeviceSession?>(null)
    private val rotation = Mutex()
    private val client by lazy {
        HttpClient {
            followRedirects = false
            install(HttpTimeout) {
                connectTimeoutMillis = 6_000
                requestTimeoutMillis = 14_000
                socketTimeoutMillis = 8_000
            }
        }
    }

    internal fun read(owner: String): DeviceSession? {
        if (owner.isBlank()) return null
        cached.value?.let { return it.takeIf { it.owner == owner } }
        val old = GoogleSecrets.load?.invoke(SLOT) ?: return null
        val restored = DeviceSession.restore(old, owner) ?: return null
        cached.compareAndSet(null, restored)
        return cached.value?.takeIf { it.owner == owner }
    }

    private fun save(session: DeviceSession) {
        // An unavailable Keychain can leave a session in memory only. Never fall back to defaults.
        GoogleSecrets.save?.invoke(SLOT, session.encode())
        cached.value = session
    }

    actual fun install(bridge: PlatformBridge, auth: AuthSessionResult) {
        if (!auth.ok) return
        val session = DeviceSession.of(auth.userId, auth.access_token, auth.refresh_token) ?: return
        bridge.setLocalPref("auth_access_token", "") // Erase any previous version's defaults entry.
        save(session)
        bridge.setLocalPref("auth_user_id", auth.userId)
        bridge.setLocalPref("auth_email", auth.email)
    }

    actual fun clear(bridge: PlatformBridge) {
        bridge.setLocalPref("auth_user_id", "")
        cached.value = null
        GoogleSecrets.save?.invoke(SLOT, "")
        bridge.setLocalPref("auth_access_token", "")
        bridge.setLocalPref("auth_email", "")
    }

    actual suspend fun accessToken(bridge: PlatformBridge, owner: String): String? =
        withContext(Dispatchers.Main.immediate) {
            rotation.withLock {
                if (owner.isBlank() || bridge.getLocalPref("auth_user_id") != owner) return@withLock null
                val saved = read(owner) ?: return@withLock bridge.getLocalPref("auth_access_token")
                    .takeIf { Renewal.status(it, owner, now()) in usable }
                fun current() = cached.value === saved && bridge.getLocalPref("auth_user_id") == owner
                when (Renewal.status(saved.access, owner, now())) {
                    Renewal.Status.CURRENT -> return@withLock saved.access
                    Renewal.Status.INVALID -> return@withLock null
                    else -> Unit
                }
                val next = try {
                    if (saved.refresh.isBlank()) null else exchange(saved)
                } catch (_: Renewal.Rejected) {
                    if (current()) {
                        clear(bridge)
                        Renewal.rejected.value++
                    }
                    return@withLock null
                }
                // Sign-out or account replacement can proceed immediately while Ktor is suspended.
                if (!current()) return@withLock null
                if (next != null) {
                    save(next)
                    return@withLock next.access
                }
                saved.access.takeIf { Renewal.status(it, owner, now()) in usable }
            }
        }

    private val usable = setOf(Renewal.Status.CURRENT, Renewal.Status.EXPIRING)
    private fun now() = Clock.System.now().epochSeconds

    private suspend fun exchange(session: DeviceSession): DeviceSession? {
        return try {
            val response = client.post("${SankalpConfig.SUPABASE_URL}/auth/v1/token?grant_type=refresh_token") {
                header("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("refresh_token", session.refresh) }.toString())
            }
            val status = response.status.value
            val raw = response.bodyAsText()
            if (Renewal.definitiveRejection(status, raw)) throw Renewal.Rejected()
            if (status !in 200..299) return null
            val updated = Renewal.parse(raw, session.owner, now()) ?: return null
            DeviceSession.of(session.owner, updated.access, updated.refresh)
        } catch (rejected: Renewal.Rejected) {
            throw rejected
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
