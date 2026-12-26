package `in`.goldenskaraoke.sankalp

import kotlin.math.abs
import kotlin.math.sqrt

/** Only for an already recognised, isolated wake/stop shape. No normalisation of command audio. */
internal object WakeGain {
    fun normalize(pcm: ShortArray): Boolean {
        if (pcm.size !in 4800..144000) return false
        val block = 400
        val levels = DoubleArray(pcm.size / block)
        var peak = 0
        var loudest = 0.0
        for (i in levels.indices) {
            var power = 0.0
            for (k in 0 until block) {
                val n = abs(pcm[i * block + k].toInt())
                peak = maxOf(peak, n)
                power += n.toDouble() * n
            }
            val rms = sqrt(power / block)
            levels[i] = rms
            loudest = maxOf(loudest, rms)
        }
        if (peak > 12_000 || loudest !in 440.0..1800.0) return false
        levels.sort()
        if (levels[levels.size / 8] > loudest / 5 || levels.count { it > loudest * .45 } < 6) return false
        val gain = minOf(3.0, 2200.0 / loudest, 28000.0 / peak)
        if (gain <= 1.0) return false
        for (i in pcm.indices) pcm[i] = (pcm[i] * gain).toInt().coerceIn(-32768,32767).toShort()
        return true
    }
}
