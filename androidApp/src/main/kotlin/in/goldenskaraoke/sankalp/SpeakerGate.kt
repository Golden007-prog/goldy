package `in`.goldenskaraoke.sankalp

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A speaker must match across the utterance, not just on average. A long quiet gap
 * is a useful place to test both sides separately, even if the VAD kept them together.
 */
internal object SpeakerGate {
    const val DIM = 192
    const val PROFILE_SIZE = 2 * DIM // short prototype, then long prototype, independently normalized
    private const val FRAME = 320 // 20 ms at 16 kHz
    private const val SHORT = 85
    private const val LONG = 165
    private const val STRIDE = 90
    private const val MIN_WINDOW = 16
    private const val PAUSE = 15
    private const val CONSISTENCY = .36f
    // A long comparison may borrow at most two frames at each edge.
    internal const val MAX_SAMPLES = (LONG + 4) * FRAME

    private fun voiced(pcm: ShortArray): IntArray {
        if (pcm.size !in FRAME * MIN_WINDOW..16_000 * 65) return IntArray(0)
        val energies = DoubleArray(pcm.size / FRAME)
        for (i in energies.indices) {
            var sum = 0.0
            for (j in i * FRAME until (i + 1) * FRAME) {
                val v = pcm[j].toDouble()
                sum += v * v
            }
            energies[i] = sum / FRAME
        }
        val cut = maxOf(160.0 * 160, (energies.maxOrNull() ?: 0.0) * .0036)
        val active = IntArray(energies.count { it > cut })
        var n = 0
        for (i in energies.indices) if (energies[i] > cut) active[n++] = i
        return active
    }

    fun unit(raw: FloatArray): FloatArray? = if (raw.size == DIM) normalized(raw, 0) else null

    private fun normalized(raw: FloatArray, offset: Int): FloatArray? {
        var power = 0.0
        for (i in offset until offset + DIM) power += raw[i].toDouble() * raw[i]
        if (!power.isFinite() || power < 1e-8) return null
        val factor = 1.0 / sqrt(power)
        return FloatArray(DIM) { (raw[offset + it] * factor).toFloat() }
    }

    private fun score(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        for (i in 0 until DIM) sum += a[i] * b[i]
        return sum
    }

    fun validProfile(value: FloatArray): Boolean {
        if (value.size != PROFILE_SIZE) return false
        var shortPower = 0.0
        var longPower = 0.0
        var agreement = 0.0
        for (i in 0 until DIM) {
            val a = value[i].toDouble()
            val b = value[DIM + i].toDouble()
            shortPower += a * a
            longPower += b * b
            agreement += a * b
        }
        return shortPower in .999..1.001 && longPower in .999..1.001 && agreement >= CONSISTENCY
    }

    private fun extract(
        pcm: ShortArray, startFrame: Int, endFrame: Int, infer: (FloatArray) -> FloatArray?
    ): FloatArray? {
        val lo = maxOf(0, startFrame) * FRAME
        val hi = minOf(pcm.size, endFrame * FRAME)
        if (hi - lo !in MIN_WINDOW * FRAME..MAX_SAMPLES || Thread.currentThread().isInterrupted) return null
        var peak = 1
        for (i in lo until hi) peak = maxOf(peak, kotlin.math.abs(pcm[i].toInt()))
        val samples = FloatArray(hi - lo) { pcm[lo + it].toFloat() / peak }
        return try { infer(samples)?.let(::unit) } finally { samples.fill(0f) }
    }

    fun enrol(pcm: ShortArray, infer: (FloatArray) -> FloatArray?): FloatArray? {
        val frames = voiced(pcm)
        if (frames.size < 150 || pcm.size < 8 * 16000) return null

        // Space observations across elapsed speech time. Longer observations
        // must agree with one another. Every short observation must also match
        // the resulting long reference before either prototype can be saved.
        fun prototype(length: Int, parts: Int, anchor: FloatArray?): FloatArray? {
            val refs = ArrayList<FloatArray>(parts)
            val result = FloatArray(DIM)
            val span = frames.last() - frames.first() - length + 4
            for (part in 0 until parts) {
                val center = (frames.first() + length / 2.0 - 2 + span.toDouble() * part / (parts - 1)).roundToInt()
                val begin = center - length / 2
                if (frames.count { it in begin until begin + length } < MIN_WINDOW) return null
                val ref = extract(pcm, begin, begin + length, infer) ?: return null
                if (anchor == null) {
                    if (refs.any { score(ref, it) < CONSISTENCY }) return null
                    refs += ref
                } else if (score(ref, anchor) < CONSISTENCY) return null
                for (i in ref.indices) result[i] += ref[i]
            }
            return unit(result)
        }
        val long = prototype(LONG, 3, null) ?: return null
        val short = prototype(SHORT, 5, long) ?: return null
        return (short + long).takeIf(::validProfile)
    }

    /** Frame indexes are inclusive at the start, exclusive at the end. */
    private class Window(val start: Int, val end: Int) {
        val duration get() = end - start
    }

    private fun windows(frames: IntArray): List<Window>? {
        if (frames.size < MIN_WINDOW) return null
        val result = ArrayList<Window>()
        var begin = 0
        while (begin < frames.size) {
            // Segment on possible handoffs before applying a duration limit.
            // A short, isolated speaker must not be merged into a longer one.
            var end = begin + 1
            while (end < frames.size && frames[end] - frames[end - 1] < PAUSE) end++
            if (end - begin < MIN_WINDOW) return null

            // Keep the original cadence of independent checks on continuous
            // speech, but give each check wider context instead of a tiny tail.
            val span = frames[end - 1] - frames[begin] + 1
            val count = if (span <= STRIDE + MIN_WINDOW) 1 else (span + STRIDE - 1) / STRIDE
            // For a short phrase, overlapping edges preserve quiet consonants.
            // Beyond three seconds, use more independent speech in each check.
            // Keep every handoff, both endpoints and the original check count.
            val contextTenths = if (span > 3 * 50) 11 else 17
            val width = minOf(LONG, span, (span * contextTenths + count * 10 - 1) / (count * 10))
            var cursor = begin
            for (part in 0 until count) {
                val offset = if (count == 1) 0 else (part * (span - width).toFloat() / (count - 1)).roundToInt()
                val start = frames[begin] + offset
                while (cursor < end && frames[cursor] < start) cursor++
                val i = cursor
                var j = i
                while (j < end && frames[j] < start + width) j++
                if (j - i < MIN_WINDOW) return null
                // At most 40 ms of context per edge, never past a neighboring voice.
                val left = if (i == 0) frames[i] - 2
                    else maxOf(frames[i] - 2, (frames[i - 1] + frames[i] + 1) / 2)
                val right = if (j == frames.size) frames[j - 1] + 2
                    else minOf(frames[j - 1] + 2, (frames[j - 1] + frames[j]) / 2)
                result += Window(maxOf(0, left), right + 1)
            }
            begin = end
        }
        return result
    }

    fun accepts(reference: FloatArray, pcm: ShortArray, infer: (FloatArray) -> FloatArray?): Boolean {
        if (!validProfile(reference)) return false
        val spans = windows(voiced(pcm)) ?: return false
        // Choose exactly one reference by duration, before computing any scores.
        val only = spans.singleOrNull()
        val offset = if (only != null &&
            minOf(only.end * FRAME, pcm.size) - only.start * FRAME <= SHORT * FRAME) 0 else DIM
        val ref = normalized(reference, offset) ?: return false
        // When a short request follows a separate wake, check the request
        // first. A failed check avoids another inference. Exactly two windows
        // have symmetric adjacency and identical mean in either order.
        val requestFirst = spans.size == 2 && spans[1].start > spans[0].end &&
            spans[1].duration <= SHORT && spans[1].duration <= spans[0].duration + MIN_WINDOW
        var previous: FloatArray? = null
        var total = 0f
        for (index in spans.indices) {
            val span = spans[if (requestFirst) 1 - index else index]
            val window = extract(pcm, span.start, span.end, infer) ?: return false
            val match = score(ref, window)
            // Even a perfect earlier match must never compensate for a request
            // that would fail the acceptance floor as a separate command.
            if (match < .575f || (previous != null && score(previous, window) < .35f)) return false
            total += match
            previous = window
        }
        return total / spans.size >= .575f
    }
}
