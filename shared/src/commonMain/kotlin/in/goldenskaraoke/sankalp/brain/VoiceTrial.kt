package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.brain.WakeTemplate.Setup.Retry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** One private rehearsal. No network, navigation, dictation, storage, or enrollment interface. */
internal object VoiceTrial {
    enum class Result(val guidance: String, val canRepeat: Boolean = true) {
        WAKE_MATCH("The phrase matched this time. In Hands-free, wait for the chime before asking your question."),
        COMMAND_MATCH("This sample passed the voice check. No command was run."),
        SET_UP_VOICE("There’s no voice match yet. Close this check and read the passage in My voice.", false),
        ENABLE_LOCK("Voice matching is off. Choose Use my saved voice match in My voice.", false),
        SET_UP_WAKE("There’s no usable wake phrase yet. Teach “Hey Goldy” in Hands-free.", false),
        PERMISSION("Microphone access is off. Allow it to try this check."),
        MIC_BUSY("The microphone is busy or muted. Try again when it’s free."),
        INTERRUPTED("The recording was interrupted. Try again with this window open."),
        UNAVAILABLE("The session or voice settings changed. Close this check and start again.", false),
        SILENT("I didn’t hear speech. Check that the microphone is clear."),
        QUIET("That was too quiet. Move a little closer to the phone."),
        CLIPPED("The sound was distorted. Hold the phone a little farther away."),
        NOISY("It’s hard to separate speech from background sound. Try a quieter spot."),
        SHORT("I heard too little speech. Say the whole phrase once."),
        LONG("I heard extra sound. Say only “Hey Goldy” once."),
        SPLIT("There was a long gap. Say “Hey Goldy” with a shorter pause."),
        UNCLEAR("The sound wasn’t clear. Try your usual speaking voice."),
        START("I may have missed the start. Wait for Listening before you speak."),
        END("I may have missed the ending. Pause briefly after the last word."),
        PHRASE("It sounded different from your saved phrase. Say “Hey Goldy” at your usual pace."),
        OVERLAP("Two voices may have overlapped. Wait until you can speak on your own."),
        RETRY("I couldn’t match this sample to the saved reading. Try speaking naturally in a quiet spot.")
    }

    fun buttonLabel(result: Result?): String = if (result == null) "Start check" else "Check again"

    fun prerequisites(signedIn: Boolean, enrolled: Boolean, locked: Boolean, wake: Boolean, paired: String): Result? =
        when {
            !signedIn -> Result.UNAVAILABLE
            !enrolled -> Result.SET_UP_VOICE
            !locked -> Result.ENABLE_LOCK
            wake && !WakeTemplate.isPaired(paired) -> Result.SET_UP_WAKE
            else -> null
        }

    /** Only a verdict reaches the dialog. No recording leaves the session. */
    class Recording(
        val current: () -> Boolean,
        private val finish: () -> ByteArray?,
        val cancel: () -> Unit,
        private val matchWake: (ByteArray) -> Boolean,
        private val matchCommand: (ByteArray, () -> Unit) -> Boolean
    ) {
        suspend fun evaluate(wake: Boolean, paired: String, unchanged: () -> Boolean): Result {
            val wav = finish() ?: return Result.INTERRUPTED
            return try {
                withContext(Dispatchers.Default) {
                    check(wav, wake, paired, { isActive && current() && unchanged() }, matchWake, matchCommand)
                }
            } finally {
                // Also covers cancellation before the worker even starts.
                wav.fill(0)
            }
        }
    }

    /** Takes ownership of the temporary sample even if verification throws or is cancelled. */
    fun check(
        wav: ByteArray, wake: Boolean, paired: String, current: () -> Boolean,
        matchWake: (ByteArray) -> Boolean, matchCommand: (ByteArray, () -> Unit) -> Boolean
    ): Result = try {
        val verdict = when {
            !current() -> Result.UNAVAILABLE
            wav.size !in 44..288_044 -> Result.INTERRUPTED
            wake -> checkWake(wav, paired, current, matchWake)
            else -> checkCommand(wav, current, matchCommand)
        }
        if (current()) verdict else Result.UNAVAILABLE
    } finally {
        wav.fill(0)
    }

    private fun checkWake(
        wav: ByteArray, paired: String, current: () -> Boolean, matchWake: (ByteArray) -> Boolean
    ): Result {
        val template = paired.takeIf(WakeTemplate::isPaired)?.let(WakeTemplate::parse) ?: return Result.SET_UP_WAKE
        var issue: Retry? = null
        if (!template.matches(wav) { issue = it }) return when (issue) {
            Retry.INVALID -> Result.INTERRUPTED
            Retry.SILENT -> Result.SILENT
            Retry.QUIET -> Result.QUIET
            Retry.CLIPPED -> Result.CLIPPED
            Retry.NOISY -> Result.NOISY
            Retry.SHORT -> Result.SHORT
            Retry.LONG -> Result.LONG
            Retry.SPLIT -> Result.SPLIT
            Retry.UNCLEAR -> Result.UNCLEAR
            Retry.OWNER -> Result.RETRY
            Retry.PHRASE, null -> Result.PHRASE
        }
        if (!current()) return Result.UNAVAILABLE
        return if (matchWake(wav)) Result.WAKE_MATCH else Result.RETRY
    }

    private fun checkCommand(
        wav: ByteArray, current: () -> Boolean, matchCommand: (ByteArray, () -> Unit) -> Boolean
    ): Result {
        val pcm = WakeTemplate.pcm(wav, 288_044) ?: return Result.INTERRUPTED
        try {
            if (pcm.size < 16 * 320) return Result.SHORT
            if (!current()) return Result.UNAVAILABLE
            var overlap = false
            val passed = matchCommand(wav) { overlap = true }
            return when {
                !current() -> Result.UNAVAILABLE
                overlap -> Result.OVERLAP
                passed -> Result.COMMAND_MATCH
                else -> commandHint(pcm)
            }
        } finally {
            pcm.fill(0)
        }
    }

    // Explanations only after the complete command gate rejects the whole unmodified clip.
    // 20 ms frames and the same activity floor used by the Android speaker check.
    private fun commandHint(pcm: ShortArray): Result {
        val energy = DoubleArray(pcm.size / 320) { frame ->
            var sum = 0.0
            for (i in frame * 320 until (frame + 1) * 320) sum += pcm[i].toDouble() * pcm[i]
            sum / 320
        }
        val peak = energy.maxOrNull() ?: return Result.SHORT
        val floor = energy.sortedArray()[energy.size / 8]
        val cutoff = maxOf(160.0 * 160, peak * 0.0036)
        val active = energy.count { it > cutoff }
        return when {
            peak < 100.0 * 100 -> Result.SILENT
            peak < 480.0 * 480 -> Result.QUIET
            pcm.count { abs(it.toInt()) >= 32760 } > active * 320 / 100 -> Result.CLIPPED
            floor * 9 > peak -> Result.NOISY
            active < 16 -> Result.SHORT
            energy.first() > peak / 4 -> Result.START
            energy.last() > peak / 4 -> Result.END
            else -> Result.RETRY
        }
    }
}
