package `in`.goldenskaraoke.sankalp.platform

/** Bound to the Swift host's per-installation, device-only Keychain before first composition. */
internal actual object GoogleSecrets {
    private const val SLOT = "browser_pkce_v1"
    internal var createPair: (() -> String)? = null
    internal var load: ((String) -> String)? = null
    internal var save: ((String, String) -> String)? = null

    actual fun create(): Pair<String, String>? {
        val values = createPair?.invoke()?.split('|', limit = 3) ?: return null
        return if (values.size == 2) values[0] to values[1] else null
    }
    actual fun read() = load?.invoke(SLOT)?.takeIf { it.isNotEmpty() }
    actual fun replace(value: String?) = save?.invoke(SLOT, value.orEmpty()) == "ok"
}
