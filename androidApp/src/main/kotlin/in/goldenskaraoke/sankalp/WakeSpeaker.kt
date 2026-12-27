package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import kotlin.math.abs

/**
 * A wake is unusually short compared with the enrollment passage. Compare the voiced
 * region with BOTH enrolled prototypes. A result can only open a local listening turn.
 * Never use it as an authorization token for transcription, dictation or actions.
 */
internal object WakeSpeaker {
    private const val FRAME = 320
    // These scores are for *paired local phrases only*. A pitch change such as
    // raising the voice on “Hey” requires stronger independent speaker evidence.
    private const val MIN_EACH = 0.25f
    private const val MIN_MEAN = 0.28f
    private const val STRONG_EACH = 0.30f
    private const val STRONG_MEAN = 0.36f

    fun accepts(
        reference: FloatArray, pcm: ShortArray, similarity: Float, infer: (FloatArray) -> FloatArray?
    ): Boolean {
        if (!SpeakerGate.validProfile(reference) || !similarity.isFinite() || similarity !in 0f..1f ||
            pcm.size !in 4_800..144_000 || Thread.currentThread().isInterrupted) return false
        val strong = similarity < HandsFreePolicy.MIN_SIMILARITY
        // An onset can straddle a 20 ms frame. Retry only a borderline match
        // with the measurement grid shifted by 10 ms, using the same samples,
        // references and decision thresholds. No retry on invalid model output.
        return when (evaluate(reference, pcm, 0, strong, infer)) {
            Decision.MATCH -> true
            Decision.MISS -> false
            Decision.BORDERLINE -> evaluate(reference, pcm, FRAME / 2, strong, infer) == Decision.MATCH
        }
    }

    private enum class Decision { MATCH, BORDERLINE, MISS }

    private fun evaluate(
        reference: FloatArray, pcm: ShortArray, offset: Int, strong: Boolean,
        infer: (FloatArray) -> FloatArray?
    ): Decision {
        val energy = DoubleArray((pcm.size - offset) / FRAME)
        var loudest = 0.0
        for (i in energy.indices) {
            var power = 0.0
            val begin = offset + i * FRAME
            for (n in begin until begin + FRAME) {
                val v = pcm[n].toDouble()
                power += v * v
            }
            energy[i] = power
            loudest = maxOf(loudest, power)
        }
        val threshold = maxOf(160.0 * 160 * FRAME, loudest * .0036)
        val first = energy.indexOfFirst { it >= threshold }
        val last = energy.indexOfLast { it >= threshold }
        if (first < 0 || last - first !in 14..135 || energy.count { it >= threshold } < 12 ||
            Thread.currentThread().isInterrupted) return Decision.MISS
        val start = maxOf(offset + (first - 2) * FRAME, 0)
        val end = minOf(offset + (last + 3) * FRAME, pcm.size)
        var peak = 1
        for (n in start until end) peak = maxOf(peak, abs(pcm[n].toInt()))
        val samples = FloatArray(end - start) { pcm[start + it].toFloat() / peak }
        val raw = try { infer(samples) } finally { samples.fill(0f) } ?: return Decision.MISS
        val vector = try { SpeakerGate.unit(raw) } finally { raw.fill(0f) } ?: return Decision.MISS
        var short = 0f
        var long = 0f
        for (i in vector.indices) {
            short += reference[i] * vector[i]
            long += reference[SpeakerGate.DIM + i] * vector[i]
        }
        vector.fill(0f)
        val least = minOf(short, long) - if (strong) STRONG_EACH else MIN_EACH
        val average = (short + long) / 2f - if (strong) STRONG_MEAN else MIN_MEAN
        return when {
            minOf(least, average) >= 0f -> Decision.MATCH
            minOf(least, average) >= -.03f -> Decision.BORDERLINE
            else -> Decision.MISS
        }
    }
}
