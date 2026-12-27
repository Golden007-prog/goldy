package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.sqrt

/**
 * One instance per open recorder. The reader writes directly to the ring and can
 * return any positive number of samples up to [remaining]. Only a complete
 * 100 ms frame advances speech, pre-roll and pause timers.
 */
class SpeechSegmenter(private val onStart: (Long) -> Int) {
    companion object {
        const val FRAME = 1600 // 16 kHz mono
        private const val HISTORY = 6
        private const val LIMIT = 130
        private const val STABLE_FRAMES = 6
    }

    class Clip(
        val pcm: ByteArray, val onsetMs: Long, val stopOnly: Boolean,
        val earlyWake: Boolean = false, val silentFrames: Int = 0
    )

    // A single local check on a natural pause, never an instruction to issue a command.
    // A non-match stays in the ring until the ordinary end-of-utterance rule.
    var earlyWakeMatch: ((ByteArray) -> Boolean)? = null
    var earlyWakeEnabled = false
    // Wake first expects two distinct turns. Ordinary and accessible pause
    // settings retain their full budgets on every non-match.
    var wakeFirst = false
    private var wakeTried = false

    private val ring = VoiceFrameBuffer(FRAME, LIMIT)
    val writeFrame: ShortArray get() = ring.writeFrame
    var offset = 0
        private set
    val remaining get() = FRAME - offset
    var level = 0.0
        private set
    var lastSpeechAt = 0L
        private set
    private var frameStart = 0L
    private var overlap = false
    private var interruptionOnly = false
    private var speaking = false
    private var consecutive = 0
    private var voiced = 0
    private var quiet = 0
    private var pause = 6
    private var floor = 120.0
    private var stable = 0
    private var average = 0.0
    private var continuation = false
    private var continuationQuiet = 0

    /** Drop partial samples as well as pre-roll when manual recording or the echo guard takes over. */
    fun reset() {
        offset = 0
        level = 0.0
        overlap = false
        stable = 0
        continuation = false
        continuationQuiet = 0
        clearClip()
    }

    private fun clearClip() {
        interruptionOnly = false
        speaking = false
        consecutive = 0
        voiced = 0
        quiet = 0
        wakeTried = false
        ring.clear()
    }

    private fun stableNoise(rms: Double): Boolean {
        if (rms !in 80.0..1100.0) {
            stable = 0
            return false
        }
        if (stable == 0 || rms < average * 0.88 || rms > average * 1.12) {
            average = rms
            stable = 1
        } else {
            stable = minOf(stable + 1, STABLE_FRAMES)
            average += (rms - average) / stable
        }
        if (stable < STABLE_FRAMES) return false
        // A fan that is already running at startup may exceed the initial speech
        // threshold. Adapt even if it caused a false onset or speech never ends.
        floor = average.coerceIn(65.0, 1050.0)
        return true
    }

    fun accept(count: Int, readStartMs: Long, playing: Boolean, cooling: Boolean, muted: Boolean): Clip? {
        require(count in 1..remaining)
        if (muted || (cooling && !playing && !interruptionOnly && !overlap)) {
            reset()
            return null
        }
        if (offset == 0) frameStart = readStartMs
        overlap = overlap || playing
        offset += count
        if (offset < FRAME) return null
        offset = 0
        val playback = overlap
        overlap = false
        var energy = 0.0
        for (s in writeFrame) energy += s.toDouble() * s
        level = sqrt(energy / FRAME)

        if (playback && !speaking && !interruptionOnly) ring.clear()
        if (playback && speaking) interruptionOnly = true
        if (stableNoise(level) && speaking && voiced < STABLE_FRAMES && quiet == 0) {
            clearClip()
        }
        val threshold = HandsFreePolicy.voiceThreshold(floor, speaking)
        val speech = level > threshold
        if (continuation) {
            continuationQuiet = if (speech) 0 else continuationQuiet + 1
            if (continuationQuiet >= HISTORY) continuation = false
        }
        if (!speaking) {
            ring.commit(FRAME, HISTORY)
            if (!speech) {
                val weight = if (level < floor * 0.6) 0.24 else 0.06
                floor = (floor + (level - floor) * weight).coerceIn(65.0, 1050.0)
                consecutive = 0
                interruptionOnly = false
                return null
            }
            if (consecutive++ == 0) lastSpeechAt = frameStart
            interruptionOnly = interruptionOnly || playback || continuation
            if (consecutive >= 2 || level > threshold * 1.4) {
                speaking = true
                pause = onStart(lastSpeechAt).coerceIn(6, 11)
                voiced = consecutive
            }
            return null
        }

        ring.commit(FRAME, LIMIT)
        if (speech) {
            voiced++
            quiet = 0
        } else quiet++
        // Keep short wake phrases and interruptions responsive. Give a sustained
        // utterance more room for a natural pause before the next word.
        val check = earlyWakeMatch
        val earlyPause = if (wakeFirst && pause == 6) 2 else 4
        if (earlyWakeEnabled && check != null && !wakeTried && quiet == earlyPause && voiced in 3..25 && !interruptionOnly &&
            !continuation && (pause == 6 || wakeFirst) && ring.size < LIMIT) {
            wakeTried = true
            val candidate = ring.pcm16()
            if (runCatching { check(candidate) }.getOrDefault(false)) {
                val fast = Clip(candidate, lastSpeechAt, false, earlyWake = true, silentFrames = quiet)
                clearClip()
                return fast
            }
            candidate.fill(0)
        }
        val end = if (voiced >= 6 && !interruptionOnly) maxOf(pause, 9) else pause
        if (quiet < end && ring.size < LIMIT) return null
        val truncated = quiet < end
        if (truncated) {
            continuation = true
            continuationQuiet = quiet
        }
        val result = if (voiced >= 2) Clip(ring.pcm16(), lastSpeechAt, interruptionOnly || truncated, silentFrames = quiet) else null
        clearClip()
        return result
    }
}

/** Single worker, at most two waiting clips. Caller serializes access.
 * Keep interruption-only audio in preference to ordinary turns on overload. */
class SpeechBacklog<T : Any>(
    private val ended: (T) -> Long,
    private val stopOnly: (T) -> Boolean,
    private val discard: (T) -> Unit
) {
    private val queue = ArrayDeque<T>(2)

    private fun expire(now: Long) {
        while (queue.isNotEmpty() && now - ended(queue.first()) !in 0L..3500L) {
            discard(queue.removeFirst())
        }
    }

    fun add(clip: T) {
        expire(ended(clip))
        if (queue.size == 2) {
            val ordinary = queue.indexOfFirst { !stopOnly(it) }
            if (ordinary == -1 && !stopOnly(clip)) {
                discard(clip)
                return
            }
            discard(queue.removeAt(maxOf(ordinary, 0)))
        }
        queue.addLast(clip)
    }

    fun take(now: Long): T? {
        expire(now)
        return queue.removeFirstOrNull()
    }

    fun clear() {
        while (queue.isNotEmpty()) discard(queue.removeFirst())
    }
}

/** Immutable turn identity prevents an old clip from borrowing a later wake. */
class VoiceTurn(val owner: String, val fromMs: Long, val untilMs: Long) {
    fun covers(account: String, onset: Long): Boolean =
        account.isNotBlank() && owner == account && onset >= fromMs && onset < untilMs

    fun acceptsCamera(
        original: VoiceTurn?, account: String, onset: Long, now: Long, exactSceneQuestion: Boolean
    ): Boolean = this === original && exactSceneQuestion && covers(account, onset) && now in onset until untilMs
}
