package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.VoiceTurn
import java.security.MessageDigest

/** Captured at speech onset. Turns are identity tokens, never reconstructed from timestamps. */
internal class CommandCapture(
    val owner: String,
    val generation: Long,
    val interruption: Long,
    val call: Long?,
    val wake: VoiceTurn?,
    val dictation: VoiceTurn?,
    val camera: VoiceTurn?,
    val cursorOnly: Boolean,
    val cursorRevision: Long,
    val privateMode: Boolean,
    val overlapFilter: Boolean,
    private val profile: String,
    val pattern: String?,
    val stopPattern: String?,
    val practice: Boolean = false
) {
    fun sameListener(other: CommandCapture): Boolean =
        owner.isNotBlank() && owner == other.owner && generation == other.generation &&
            profile.isNotBlank() && profile == other.profile && privateMode == other.privateMode &&
            pattern == other.pattern && stopPattern == other.stopPattern && overlapFilter == other.overlapFilter

    /** Pre-roll belongs to one authorization context, including before speech onset. */
    fun sameAudioContext(other: CommandCapture): Boolean =
        sameListener(other) && interruption == other.interruption && call == other.call &&
            wake === other.wake && dictation === other.dictation && camera === other.camera &&
            practice == other.practice && cursorOnly == other.cursorOnly &&
            (!(practice || cursorOnly) || cursorRevision == other.cursorRevision)

    /** A complete repeated wake can supersede only an ordinary, still-open follow-up. */
    fun canReplaceWake(onset: Long): Boolean =
        wake?.covers(owner, onset) == true && call == null && dictation == null &&
            camera == null && !practice && !cursorOnly

    fun canProceed(
        other: CommandCapture, onset: Long, ended: Long, now: Long, dispatch: Boolean,
        available: Boolean, preview: Boolean, cursorActive: Boolean
    ): Boolean {
        if (!available || !sameListener(other) || interruption != other.interruption || call != other.call ||
            onset > ended || ended - onset !in 0L..14_000L ||
            now - ended !in 0L..(if (dispatch) 8_000L else 3_500L)) return false
        if (practice != other.practice || (practice && cursorRevision != other.cursorRevision)) return false
        if (wake !== other.wake || dictation !== other.dictation || camera !== other.camera) return false
        if (camera != null && !preview) return false
        if (cursorOnly && (!cursorActive || cursorRevision != other.cursorRevision || wake == null)) return false
        val turns = listOfNotNull(wake, dictation, camera)
        if (turns.size > 1 || (call != null && turns.isNotEmpty())) return false
        return turns.all { it.covers(owner, onset) && now < it.untilMs }
    }
}

/**
 * Reject duplicate digital submissions, even with different zero padding. Only short-lived
 * digests live in memory. This cannot detect a recording re-played through a room speaker.
 */
internal class RecentCommands {
    private val recent = ArrayDeque<Pair<Long, ByteArray>>()

    @Synchronized
    fun claim(wav: ByteArray, now: Long): Boolean {
        if (wav.size <= 44 || wav.size % 2 != 0) return false
        var start = 44
        var end = wav.size
        while (start < end && wav[start].toInt() == 0 && wav[start + 1].toInt() == 0) start += 2
        while (end > start && wav[end - 1].toInt() == 0 && wav[end - 2].toInt() == 0) end -= 2
        if (end == start) return false
        val hash = MessageDigest.getInstance("SHA-256").apply { update(wav, start, end - start) }.digest()
        while (recent.isNotEmpty() && now - recent.first().first !in 0..30_000L) recent.removeFirst().second.fill(0)
        if (recent.any { it.second.contentEquals(hash) }) {
            hash.fill(0)
            return false
        }
        if (recent.size == 32) recent.removeFirst().second.fill(0)
        recent.addLast(now to hash)
        return true
    }

    @Synchronized
    fun clear() {
        recent.forEach { it.second.fill(0) }
        recent.clear()
    }
}
