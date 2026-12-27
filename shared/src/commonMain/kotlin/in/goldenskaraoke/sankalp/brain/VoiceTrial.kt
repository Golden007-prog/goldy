package `in`.goldenskaraoke.sankalp.brain

/** The rehearsal has no network, navigation, dictation or persistence capability. */
internal object VoiceTrial {
    enum class Result { WAKE_MATCH, COMMAND_MATCH, RETRY, SET_UP_WAKE, UNAVAILABLE }

    /** Takes ownership of the temporary sample, even when checking fails. */
    fun check(
        wav: ByteArray, wake: Boolean, paired: String, current: () -> Boolean,
        matchWake: (ByteArray) -> Boolean, matchCommand: (ByteArray) -> Boolean
    ): Result = try {
        when {
            !current() -> Result.UNAVAILABLE
            wav.size !in 8_044..288_044 -> Result.RETRY
            wake -> {
                val template = paired.takeIf(WakeTemplate::isPaired)?.let(WakeTemplate::parse)
                when {
                    template == null -> Result.SET_UP_WAKE
                    !template.matches(wav) || !matchWake(wav) -> Result.RETRY
                    current() -> Result.WAKE_MATCH
                    else -> Result.UNAVAILABLE
                }
            }
            !matchCommand(wav) -> Result.RETRY
            current() -> Result.COMMAND_MATCH
            else -> Result.UNAVAILABLE
        }
    } finally { wav.fill(0) }
}
