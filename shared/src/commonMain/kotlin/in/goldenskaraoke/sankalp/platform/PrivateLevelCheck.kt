package `in`.goldenskaraoke.sankalp.platform

/** A foreground-only native sheet. No audio, verdict or user ID crosses this bridge. */
internal object PrivateLevelCheck {
    private var handler: ((String) -> String)? = null
    fun install(native: (String) -> String) { handler = native }
    fun open() = handler?.invoke("open") == "ok"
    fun stop() { handler?.invoke("stop") }
}
