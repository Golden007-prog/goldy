package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine

/** The relay accepts only verified, explicitly submitted PCM from Goldy's manual recorder. */
internal object PracticeTurn {
    /** One verified clip and its capture-specific permission, kept together across the socket wait. */
    class Submission(private val pcm: ByteArray, private val current: (dispatch: Boolean) -> Boolean) {
        private var consumed = false
        private var awaiting = false

        // Both operations run on the UI thread. A transport failure never retries partial delivery.
        fun send(offer: (ByteArray) -> Boolean): Boolean {
            if (consumed) return false
            consumed = true
            val copy = pcm.copyOf()
            try {
                awaiting = current(false) && offer(copy)
                return awaiting
            } finally {
                pcm.fill(0)
                if (!awaiting) copy.fill(0)
            }
        }

        fun acceptReply(): Boolean {
            if (!awaiting) return false
            awaiting = false
            return current(true)
        }

        fun wipe() {
            consumed = true
            pcm.fill(0)
        }
    }

    fun verifiedPcm(wav: ByteArray, verify: (ByteArray) -> Boolean): ByteArray? {
        if (wav.size !in 16_044..288_044 || wav.size % 2 != 0) return null
        fun word(i: Int) = (wav[i].toInt() and 255) or ((wav[i + 1].toInt() and 255) shl 8)
        fun dword(i: Int) = word(i) or (word(i + 2) shl 16)
        if (wav.decodeToString(0, 4) != "RIFF" || dword(4) != wav.size - 8 ||
            wav.decodeToString(8, 16) != "WAVEfmt " || dword(16) != 16 ||
            word(20) != 1 || word(22) != 1 || dword(24) != 16_000 ||
            dword(28) != 32_000 || word(32) != 2 || word(34) != 16 ||
            wav.decodeToString(36, 40) != "data" || dword(40) != wav.size - 44 ||
            !verify(wav)
        ) return null
        return wav.copyOfRange(44, wav.size)
    }

    // Neither participant's transcript is a command. Treat stop as a cancellation only.
    fun safeCaption(value: String): Boolean =
        value.length in 1..800 && value.any(Char::isLetter) && value.count(Char::isDigit) < 4 &&
            !value.contains("://") && !value.contains("__NAV__") &&
            !BasicActions90kEngine.isEmergencyStop(value) &&
            !BasicActions90kEngine.isStopListeningCompletely(value) && VoiceToolContract.safe(value)
}
