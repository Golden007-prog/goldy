package `in`.goldenskaraoke.sankalp.platform

/**
 * One Android manual microphone read loop. A private recording has an opaque owner.
 * No ordinary stop (owner = null), or late callback from a previous attempt, can
 * retrieve or cancel it. Only this attempt's reader writes here, never into a
 * subsequent recording. Fixed storage avoids leaving old PCM on buffer growth.
 */
internal class ManualCapture(private val owner: Any?, val epoch: Long) {
    private val pcm = ByteArray(32_000 * if (owner != null) 9 else 65)
    private var count = 0
    @Volatile
    var failed = false
        private set

    @Volatile
    var reading = true
        private set

    fun belongsTo(token: Any?) = token === owner

    @Synchronized
    fun append(bytes: ByteArray, length: Int): Boolean {
        if (!reading) return false
        if (length !in 1..bytes.size || length % 2 != 0 || length > pcm.size - count) {
            interrupt()
            return false
        }
        bytes.copyInto(pcm, count, 0, length)
        count += length
        return true
    }

    @Synchronized
    fun interrupt() {
        failed = true
        reading = false
        wipe()
    }

    @Synchronized
    fun stopReading() {
        reading = false
    }

    /** Call after stopping the recorder. Interrupted reads never return a partial utterance. */
    @Synchronized
    fun finish(token: Any?, currentEpoch: Long, complete: Boolean): ByteArray? {
        if (!belongsTo(token)) return null
        reading = false
        return try {
            if (!failed && complete && count > 0 && currentEpoch == epoch) pcm.copyOf(count) else null
        } finally {
            wipe()
        }
    }

    private fun wipe() {
        pcm.fill(0, 0, count)
        count = 0
    }
}
