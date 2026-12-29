package `in`.goldenskaraoke.sankalp.platform

import android.content.Context
import java.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/** Only a sealed, short-lived verifier is persisted. No code or Google token is written here. */
internal actual object GoogleSecrets {
    private const val SLOT = "browser_pkce_v1"
    private fun prefs() = AndroidAudioCoordinator.resolveContext()?.applicationContext
        ?.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)

    actual fun create(): Pair<String, String>? = runCatching {
        fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val raw = ByteArray(32).also(SecureRandom()::nextBytes)
        val verifier = try { encode(raw) } finally { raw.fill(0) }
        verifier to encode(MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray()))
    }.getOrNull()

    actual fun read(): String? = runCatching {
        val blob = prefs()?.getString(SLOT, null) ?: return null
        SessionVault.open(SLOT, "google", blob)
    }.getOrNull()

    actual fun replace(value: String?): Boolean = runCatching {
        val edit = prefs()?.edit() ?: return false
        if (value == null) edit.remove(SLOT)
        else edit.putString(SLOT, SessionVault.seal(SLOT, "google", value))
        edit.commit()
    }.getOrDefault(false)
}
