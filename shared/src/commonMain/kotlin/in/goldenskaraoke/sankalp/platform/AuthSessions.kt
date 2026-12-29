package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.model.AuthSessionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Account changes invalidate queued renewals. Credentials never enter UI state. */
expect object AuthSessions {
    fun install(bridge: PlatformBridge, auth: AuthSessionResult)
    fun clear(bridge: PlatformBridge)
    suspend fun accessToken(bridge: PlatformBridge, owner: String): String?
}

internal object Renewal {
    private const val EARLY_SECONDS = 90L
    enum class Status { CURRENT, EXPIRING, EXPIRED, INVALID }
    val rejected = MutableStateFlow(0L)
    class Rejected : Exception()

    fun usable(access: String, owner: String, now: Long): Boolean = when (status(access, owner, now)) {
        Status.CURRENT, Status.EXPIRING -> true
        else -> false
    }

    /** Waking up early is safe. Never postpone the gate beyond the actual expiry. */
    fun remainingMillis(access: String, owner: String, nowMillis: Long): Long {
        val expires = expiry(access, owner) ?: return 0
        if (expires > Long.MAX_VALUE / 1000 || nowMillis < 0) return 0
        return (expires * 1000 - nowMillis).coerceIn(0, 60_000)
    }

    /** Keep the sealed renewal on network failures, rate limits, and server outages. */
    fun definitiveRejection(status: Int, raw: String): Boolean {
        if (status == 401 || status == 403) return true
        if (status != 400 || raw.length !in 1..65_536) return false
        val body = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return false
        val code = body.string("error_code") ?: body.string("error")
        return code in setOf("refresh_token_not_found", "refresh_token_already_used", "invalid_grant",
            "session_not_found", "session_expired", "user_banned", "user_not_found", "bad_jwt")
    }

    fun status(access: String, owner: String, now: Long): Status {
        val expires = expiry(access, owner) ?: return Status.INVALID
        return when {
            expires <= now -> Status.EXPIRED
            expires - now <= EARLY_SECONDS -> Status.EXPIRING
            else -> Status.CURRENT
        }
    }
    private fun JsonObject.string(name: String): String? =
        (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun validValue(value: String): Boolean =
        value.length in 1..16_384 && value.all { it.code in 33..126 }

    /** Unverified claims are used for scheduling and rejection only. The server authenticates every request. */
    @OptIn(ExperimentalEncodingApi::class)
    private fun expiry(access: String, owner: String): Long? {
        if (owner.isBlank() || !validValue(access)) return null
        val parts = access.split('.', limit = 4)
        if (parts.size != 3 || parts.any { it.isEmpty() }) return null
        val claims = runCatching {
            val body = parts[1]
            val padded = body.padEnd((body.length + 3) / 4 * 4, '=')
            val decoded = Base64.UrlSafe.decode(padded).decodeToString(throwOnInvalidSequence = true)
            Json.parseToJsonElement(decoded) as? JsonObject
        }.getOrNull() ?: return null
        if (claims.string("sub") != owner) return null
        return (claims["exp"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it > 0 }
    }

    // Plain class deliberately omits a generated toString containing credentials.
    class Tokens(val access: String, val refresh: String)

    fun parse(raw: String, owner: String, now: Long): Tokens? {
        if (raw.length !in 1..65_536) return null
        val body = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        if ("error" in body || "error_code" in body || (body["user"] as? JsonObject)?.string("id") != owner) return null
        val access = body.string("access_token") ?: return null
        val refresh = body.string("refresh_token") ?: return null
        if (!validValue(refresh) || (expiry(access, owner) ?: 0L) <= now) return null
        return Tokens(access, refresh)
    }
}

/** A single Keychain record prevents pairing an access token with another owner's refresh token. */
internal class DeviceSession private constructor(val owner: String, val access: String, val refresh: String) {
    fun encode() = "$owner\n$access\n$refresh"
    companion object {
        fun of(owner: String, access: String, refresh: String): DeviceSession? {
            if (owner.length !in 1..128 || !Renewal.validValue(owner) ||
                (refresh.isNotEmpty() && !Renewal.validValue(refresh)) ||
                Renewal.status(access, owner, 0L) == Renewal.Status.INVALID) return null
            return DeviceSession(owner, access, refresh)
        }

        fun restore(record: String, owner: String): DeviceSession? {
            if (record.length > 33_000) return null
            val parts = record.split('\n', limit = 4)
            if (parts.size != 3 || owner != parts[0]) return null
            return of(owner, parts[1], parts[2])
        }
    }
}
