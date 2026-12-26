package `in`.goldenskaraoke.sankalp.brain

/**
 * Own only a mute requested by Goldy. The Android call controller serializes access.
 * A preview or a pre-existing user/system mute must never be undone.
 */
class CallMicLease(private val isMuted: () -> Boolean, private val setMuted: (Boolean) -> Unit) {
    var ownsMute: Boolean = false
        private set

    fun acquire(): Boolean {
        if (ownsMute || runCatching(isMuted).getOrDefault(true)) return false
        // A platform call can fail after applying the change.
        ownsMute = true
        val muted = runCatching {
            setMuted(true)
            isMuted()
        }.getOrDefault(false)
        if (!muted) release()
        return muted
    }

    fun release(): Boolean {
        if (!ownsMute) return true
        if (!runCatching { setMuted(false); !isMuted() }.getOrDefault(false)) return false
        ownsMute = false
        return true
    }
}
