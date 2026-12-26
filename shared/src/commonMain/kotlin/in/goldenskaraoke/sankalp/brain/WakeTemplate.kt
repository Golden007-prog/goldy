package `in`.goldenskaraoke.sankalp.brain

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Optional isolated-phrase chime only. This compares acoustic shapes, never verifies a
 * speaker, decodes a command or changes the owner lock. Enroll only by explicit request.
 * A miss must return to normal transcription. Treat the compact template as private.
 */
@OptIn(ExperimentalEncodingApi::class)
class WakeTemplate private constructor(private val shape: ByteArray) {
    fun matches(wav: ByteArray): Boolean {
        val probe = features(wav) ?: return false
        return distance(shape, probe) <= MAX_DISTANCE
    }

    fun serialize(): String = PREFIX + Base64.UrlSafe.encode(shape) + "." + checksum(shape)

    companion object {
        private const val PREFIX = "wake1."
        private const val FRAME = 400 // 25 ms at 16 kHz
        private const val HOP = 256
        private const val FFT = 512
        private const val BANDS = 20
        private const val STRIDE = BANDS + 1 // spectral shape and relative energy
        private const val MIN = 22
        private const val MAX = 111
        private const val SCALE = 120
        // Conservative by design. Ambiguous or noisy speech goes through normal STT.
        private const val MAX_DISTANCE = 0.095

        fun enroll(wav: ByteArray): WakeTemplate? = features(wav)?.let { WakeTemplate(it) }

        fun parse(value: String): WakeTemplate? {
            if (!value.startsWith(PREFIX) || value.length > 3200) return null
            val data = value.substring(PREFIX.length).substringBefore('.')
            val decoded = runCatching { Base64.UrlSafe.decode(data) }.getOrNull() ?: return null
            if (decoded.size % STRIDE != 0 || decoded.size / STRIDE !in MIN..MAX ||
                value.substringAfterLast('.') != checksum(decoded) || !informative(decoded)) return null
            val result = WakeTemplate(decoded)
            return result.takeIf { it.serialize() == value }
        }

        // Detect damaged local preferences. This is never a security or authentication check.
        private fun checksum(bytes: ByteArray): String {
            var a = 1
            var b = 0
            for (byte in bytes) {
                a = (a + (byte.toInt() and 255)) % 65521
                b = (b + a) % 65521
            }
            return ((b.toLong() shl 16) + a).toString(16)
        }

        private fun features(wav: ByteArray): ByteArray? {
            // Accept only the exact format emitted by Goldy. Keep computation bounded
            // even for partially corrupt input or a recording with long leading silence.
            if (wav.size !in (44 + FRAME * 2)..128_044 || wav.size % 2 != 0) return null
            fun short(i: Int) = (wav[i].toInt() and 255) or (wav[i + 1].toInt() shl 8)
            fun int(i: Int) = (short(i) and 65535) or (short(i + 2) shl 16)
            if (int(0) != 0x46464952 || int(4) != wav.size - 8 || int(8) != 0x45564157 ||
                int(12) != 0x20746d66 || int(16) != 16 || short(20) != 1 || short(22) != 1 ||
                int(24) != 16000 || int(28) != 32000 || short(32) != 2 || short(34) != 16 ||
                int(36) != 0x61746164 || int(40) != wav.size - 44) return null
            val count = (wav.size - 44) / 2
            val pcm = ShortArray(count)
            var clipped = 0
            for (i in pcm.indices) {
                val sample = short(44 + 2 * i)
                if (abs(sample) >= 32760) clipped++
                pcm[i] = sample.toShort()
            }
            if (clipped > count / 100) return null

            val volume = DoubleArray((count - FRAME) / HOP + 1) { index ->
                var energy = 0.0
                val start = index * HOP
                for (i in start until start + FRAME) {
                    val x = pcm[i].toDouble()
                    energy += x * x
                }
                sqrt(energy / FRAME)
            }
            val peak = volume.maxOrNull() ?: return null
            if (peak < 480.0) return null
            val threshold = max(110.0, peak * 0.075)
            val first = volume.indexOfFirst { it >= threshold }
            val last = volume.indexOfLast { it >= threshold }
            if (last - first + 1 !in MIN..MAX) return null
            val result = ByteArray((last - first + 1) * STRIDE)
            val real = DoubleArray(FFT)
            val imag = DoubleArray(FFT)
            val bands = DoubleArray(BANDS)
            for (frame in first..last) {
                if (volume[frame] < threshold) continue
                val offset = (frame - first) * STRIDE
                result[offset + BANDS] = (sqrt(volume[frame] / peak) * SCALE).roundToInt().toByte()
                val start = frame * HOP
                real.fill(0.0)
                imag.fill(0.0)
                for (i in 0 until FRAME) {
                    val j = start + i
                    val previous = if (j == 0) 0.0 else pcm[j - 1].toDouble()
                    real[Spectrum.reversed[i]] = (pcm[j] - 0.97 * previous) * Spectrum.window[i]
                }
                Spectrum.power(real, imag)
                var total = 0.0
                for (b in bands.indices) {
                    val left = Spectrum.edges[b]
                    val mid = Spectrum.edges[b + 1]
                    val right = Spectrum.edges[b + 2]
                    var sum = 0.0
                    for (k in left + 1..mid) sum += real[k] * (k - left) / (mid - left)
                    for (k in mid + 1 until right) sum += real[k] * (right - k) / (right - mid)
                    bands[b] = sum
                    total += sum
                }
                if (total <= 0.0) return null
                var mean = 0.0
                for (b in bands.indices) {
                    bands[b] = ln(1 + 500 * bands[b] / total)
                    mean += bands[b] / BANDS
                }
                var norm = 0.0
                for (b in bands.indices) {
                    bands[b] -= mean
                    norm += bands[b] * bands[b]
                }
                if (norm < 0.01) return null
                val scale = SCALE / sqrt(norm)
                for (b in bands.indices) result[offset + b] = (bands[b] * scale).roundToInt().toByte()
            }
            return result.takeIf(::informative)
        }

        // Reject silence, steady tones and clips split by a long gap.
        private fun informative(data: ByteArray): Boolean {
            var voiced = 0
            var gap = 0
            var low = SCALE
            var high = 0
            val sum = IntArray(BANDS)
            for (i in data.indices step STRIDE) {
                val energy = data[i + BANDS].toInt()
                var norm = 0
                for (b in sum.indices) {
                    val x = data[i + b].toInt()
                    sum[b] += x
                    norm += x * x
                }
                if (energy == 0) {
                    if (norm != 0 || ++gap > 15) return false
                } else {
                    if (energy !in 1..SCALE || norm !in 13_500..15_300) return false
                    gap = 0
                    voiced++
                    low = min(low, energy)
                    high = max(high, energy)
                }
            }
            if (voiced < 18 || voiced * 2 < data.size / STRIDE || high != SCALE || high - low < 28) return false
            val consistency = sum.sumOf { it.toDouble() * it } / (voiced * voiced * SCALE * SCALE)
            return consistency < 0.88
        }

        // Band-limited dynamic time warping. Penalize repeats and constrain tempo,
        // local alignment and both endpoints so a longer command cannot match a prefix.
        private fun distance(a: ByteArray, b: ByteArray): Double {
            val n = a.size / STRIDE
            val m = b.size / STRIDE
            if (min(n, m) * 1.4 < max(n, m)) return Double.POSITIVE_INFINITY
            var prev = DoubleArray(m + 1) { Double.POSITIVE_INFINITY }
            var row = DoubleArray(m + 1)
            prev[0] = 0.0
            for (i in 1..n) {
                row.fill(Double.POSITIVE_INFINITY)
                val x = (i - 1) * STRIDE
                for (j in 1..m) {
                    if (abs(i * m - j * n) > 0.18 * m * n) continue
                    val y = (j - 1) * STRIDE
                    val energyA = a[x + BANDS].toInt()
                    val energyB = b[y + BANDS].toInt()
                    var dot = 0
                    for (k in 0 until BANDS) dot += a[x + k] * b[y + k]
                    val cost = if (energyA == 0 && energyB == 0) 0.0 else
                        max(0.0, 1.0 - dot.toDouble() / (SCALE * SCALE)) + 0.3 * abs(energyA - energyB) / SCALE
                    row[j] = cost + min(prev[j - 1], min(prev[j], row[j - 1]) + 0.035)
                }
                val old = prev
                prev = row
                row = old
            }
            return prev[m] * 2.0 / (m + n)
        }

        // Hann window and in-place radix-2 FFT with fixed coefficients across clips.
        private object Spectrum {
            val window = DoubleArray(FRAME) { 0.5 - 0.5 * cos(2 * PI * it / (FRAME - 1)) }
            val edges = intArrayOf(3, 6, 9, 12, 16, 20, 24, 29, 35, 42, 49, 57, 66, 76, 87, 100, 114, 130, 148, 168, 191, 217)
            val reversed = IntArray(FRAME) { i ->
                var index = 0
                repeat(9) { bit -> index = (index shl 1) or ((i ushr bit) and 1) }
                index
            }
            val cs = DoubleArray(FFT / 2) { cos(2 * PI * it / FFT) }
            val sn = DoubleArray(FFT / 2) { -sin(2 * PI * it / FFT) }
            fun power(re: DoubleArray, im: DoubleArray) {
                var half = 1
                while (half < FFT) {
                    val step = FFT / (2 * half)
                    for (base in 0 until FFT step 2 * half) {
                        for (j in 0 until half) {
                            val k = j * step
                            val l = base + j
                            val r = l + half
                            val tr = re[r] * cs[k] - im[r] * sn[k]
                            val ti = re[r] * sn[k] + im[r] * cs[k]
                            re[r] = re[l] - tr
                            im[r] = im[l] - ti
                            re[l] += tr
                            im[l] += ti
                        }
                    }
                    half *= 2
                }
                for (i in 0 until FFT / 2) re[i] = re[i] * re[i] + im[i] * im[i]
            }
        }
    }
}
