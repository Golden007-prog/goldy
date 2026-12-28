package `in`.goldenskaraoke.sankalp.platform

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import `in`.goldenskaraoke.sankalp.model.AuthSessionResult
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

actual object AuthSessions {
    private const val OWNER = "auth_user_id"
    private const val ACCESS = "auth_access_token"
    private const val EMAIL = "auth_email"
    private const val SEALED = "auth_renewal_v1"
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Only the IO lock is held across Keystore/network work. Sign-out invalidates it immediately.
    private val io = Any()
    private val state = Any()
    private var generation = 0L

    private fun prefs(context: Context) = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)

    private fun SharedPreferences.current(owner: String, access: String, epoch: Long): Boolean =
        generation == epoch && getString(OWNER, null) == owner && getString(ACCESS, null) == access

    actual fun install(bridge: PlatformBridge, auth: AuthSessionResult) {
        if (!auth.ok || auth.userId.isBlank() || auth.access_token.isBlank()) return
        val app = AndroidAudioCoordinator.resolveContext()?.applicationContext ?: return
        val epoch = synchronized(state) {
            generation++
            bridge.updateLocalPref(OWNER, auth.userId) {
                putString(ACCESS, auth.access_token)
                putString(EMAIL, auth.email)
                remove(SEALED)
            }
            generation
        }
        if (!Renewal.validValue(auth.refresh_token)) return
        background.launch {
            synchronized(io) {
                val store = prefs(app)
                if (!synchronized(state) { store.current(auth.userId, auth.access_token, epoch) }) return@launch
                val encrypted = runCatching {
                    SessionVault.seal(auth.userId, auth.access_token, auth.refresh_token)
                }.getOrNull() ?: return@launch
                synchronized(state) {
                    if (store.current(auth.userId, auth.access_token, epoch)) {
                        store.edit().putString(SEALED, encrypted).apply()
                    }
                }
            }
        }
    }

    actual fun clear(bridge: PlatformBridge) {
        synchronized(state) {
            generation++
            bridge.updateLocalPref(OWNER, "") {
                remove(ACCESS)
                remove(EMAIL)
                remove(SEALED)
            }
        }
    }

    actual suspend fun accessToken(bridge: PlatformBridge, owner: String): String? {
        val app = AndroidAudioCoordinator.resolveContext()?.applicationContext ?: return null
        return withContext(Dispatchers.IO) { accessTokenBlocking(app, owner) }
    }

    /** Local side effects are denied at expiry. Only the server can issue a new session. */
    fun currentOwner(context: Context): String? {
        // Voice shutdown and sign-out can run concurrently. Never acquire the
        // session monitor while the caller may be holding a voice-engine lock.
        val store = prefs(context)
        val owner = store.getString(OWNER, null) ?: return null
        val token = store.getString(ACCESS, null) ?: return null
        if (!Renewal.usable(token, owner, now())) return null
        return owner.takeIf { store.getString(OWNER, null) == owner && store.getString(ACCESS, null) == token }
    }

    /** For existing camera and hands-free IO workers only. Never retry the image or audio upload. */
    fun accessTokenBlocking(context: Context, owner: String): String? {
        if (owner.isBlank() || Looper.myLooper() == Looper.getMainLooper()) return null
        val store = prefs(context)
        val epoch = synchronized(state) { generation }
        val initial = store.getString(ACCESS, null) ?: return null
        if (Renewal.status(initial, owner, now()) == Renewal.Status.CURRENT) {
            return initial.takeIf { synchronized(state) { store.current(owner, initial, epoch) } }
        }
        synchronized(io) {
            // Another worker may have completed the rotation while we waited.
            val access = store.getString(ACCESS, null) ?: return null
            if (!synchronized(state) { store.current(owner, access, epoch) }) return null
            when (Renewal.status(access, owner, now())) {
                Renewal.Status.CURRENT -> return access
                Renewal.Status.INVALID -> return null
                else -> Unit
            }
            val refreshed = runCatching {
                val encrypted = store.getString(SEALED, null) ?: return@runCatching null
                val credential = SessionVault.open(owner, access, encrypted)
                if (!synchronized(state) { store.current(owner, access, epoch) }) return null
                val tokens = exchange(credential, owner) ?: return@runCatching null
                val replacement = SessionVault.seal(owner, tokens.access, tokens.refresh)
                synchronized(state) {
                    if (!store.current(owner, access, epoch)) return null
                    store.edit().putString(ACCESS, tokens.access).putString(SEALED, replacement).apply()
                }
                tokens.access
            }.getOrElse { failure ->
                if (failure is Renewal.Rejected) {
                    synchronized(state) {
                        if (store.current(owner, access, epoch)) {
                            val rejectedEpoch = ++generation
                            // Deny effects now. Platform voice shutdown belongs on the main thread.
                            store.edit().remove(ACCESS).remove(SEALED).remove(EMAIL).apply()
                            Handler(Looper.getMainLooper()).post {
                                synchronized(state) {
                                    if (generation == rejectedEpoch && store.getString(OWNER, null) == owner) {
                                        clear(PlatformBridge())
                                        Renewal.rejected.value++
                                    }
                                }
                            }
                        }
                    }
                    return null
                }
                null
            }
            if (refreshed != null) return refreshed
            // Transient failure leaves local data and credentials untouched.
            return access.takeIf {
                Renewal.status(access, owner, now()) == Renewal.Status.EXPIRING &&
                    synchronized(state) { store.current(owner, access, epoch) }
            }
        }
    }

    private fun now() = System.currentTimeMillis() / 1000L

    private fun exchange(credential: String, owner: String): Renewal.Tokens? {
        if (!Renewal.validValue(credential)) return null
        val url = URL(SankalpConfig.SUPABASE_URL + "/auth/v1/token?grant_type=refresh_token")
        require(url.protocol == "https")
        val connection = url.openConnection() as HttpURLConnection
        val payload = buildJsonObject { put("refresh_token", credential) }.toString().toByteArray()
        try {
            connection.apply {
                instanceFollowRedirects = false
                useCaches = false
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("apikey", SankalpConfig.SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(payload.size)
            }
            connection.outputStream.use { it.write(payload) }
            val status = connection.responseCode
            if (Renewal.definitiveRejection(status, "")) throw Renewal.Rejected()
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream ?: return null
            val raw = stream.bufferedReader().use { reader ->
                val buffer = CharArray(2048)
                buildString {
                    while (true) {
                        val read = reader.read(buffer)
                        if (read < 0) break
                        check(length + read <= 65_536)
                        append(buffer, 0, read)
                    }
                }
            }
            if (Renewal.definitiveRejection(status, raw)) throw Renewal.Rejected()
            if (status !in 200..299) return null
            return Renewal.parse(raw, owner, now())
        } finally {
            payload.fill(0)
            connection.disconnect()
        }
    }
}

internal object SessionVault {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "goldy.auth.renewal.v1"
    private const val IV_BYTES = 12
    private const val TRANSFORM = "AES/GCM/NoPadding"

    @Synchronized private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create)
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    // Bind every sealed value to the exact account and corresponding access token.
    fun seal(owner: String, access: String, refresh: String): String {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD("$owner:$access".toByteArray())
        val bytes = refresh.toByteArray()
        return try {
            Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
        } finally {
            bytes.fill(0)
        }
    }

    fun open(owner: String, access: String, encoded: String): String {
        require(encoded.length in 1..32_768)
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        require(bytes.size > IV_BYTES + 16)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        cipher.updateAAD("$owner:$access".toByteArray())
        val plain = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
        return try { plain.decodeToString(throwOnInvalidSequence = true) } finally { plain.fill(0) }
    }
}
