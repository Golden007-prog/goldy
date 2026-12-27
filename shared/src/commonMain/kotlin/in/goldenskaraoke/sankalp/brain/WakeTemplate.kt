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
 * Only the default listening mode can fall back to online transcription after a miss.
 */
@OptIn(ExperimentalEncodingApi::class)
class WakeTemplate private constructor(
    private val shape: ByteArray,
    private val alternate: ByteArray? = null,
    private val smooth: Boolean = false
) {
    // Never change serialized features or reinterpret a wake1/wake2 enrollment.
    private val firstContour = if (smooth) contour(shape) else null
    private val secondContour = if (smooth && alternate != null) contour(alternate) else null
    sealed interface Setup {
        class First internal constructor(internal val shape: ByteArray) : Setup
        class Ready(val template: WakeTemplate) : Setup
        enum class Retry : Setup {
            INVALID, SILENT, QUIET, CLIPPED, NOISY, SHORT, LONG, SPLIT, UNCLEAR, OWNER, PHRASE
        }
    }

    fun matches(wav: ByteArray): Boolean = matches(wav, null)

    /** Rehearsal can surface the reason for an unusable take without trying a different match. */
    internal fun matches(wav: ByteArray, quality: ((Setup.Retry) -> Unit)?): Boolean {
        val second = alternate
        if (second == null) {
            val probe = features(wav) ?: return false
            return try { distance(shape, probe) <= MAX_DISTANCE } finally { probe.fill(0) }
        }
        val take = sample(wav)
        if (take is Setup.Retry) quality?.invoke(take)
        val probe = (take as? Setup.First)?.shape ?: return false
        return try {
            if (firstContour != null && secondContour != null) {
                val candidate = contour(probe)
                try {
                    // A near match must be supported by the same raw recordings.
                    // More tempo variation requires a tighter nearest raw anchor;
                    // a little more frame offset requires BOTH full shapes to be close.
                    val a = contourDistance(firstContour, candidate, 0.25)
                    if (a > 0.25) return false
                    val b = contourDistance(secondContour, candidate, if (a <= MATCH_NEAR) 0.25 else MATCH_NEAR)
                    if (min(a, b) > MATCH_NEAR || max(a, b) > 0.25) return false
                    val x = distance(shape, probe, calibrated = true, cutoff = 0.35)
                    if (x > 0.35) return false
                    val y = distance(second, probe, calibrated = true, cutoff = 0.35)
                    val near = min(x, y)
                    val both = max(x, y)
                    if (max(a, b) <= MATCH_BOTH && near <= RAW_NEAR && both <= RAW_BOTH) return true
                    // Similar recordings provide no evidence of natural variation.
                    if (distance(shape, second, calibrated = true, cutoff = 0.18) <= 0.18) return false
                    if (max(a, b) <= MATCH_BOTH && near <= 0.23 && both <= 0.265) return true
                    return both <= 0.35 && ((x <= 0.20 && a <= MATCH_NEAR) || (y <= 0.20 && b <= MATCH_NEAR))
                } finally { candidate.fill(0.0) }
            }
            val a = distance(shape, probe, calibrated = true, cutoff = MATCH_BOTH)
            if (a > MATCH_BOTH) return false
            val limit = if (a <= MATCH_NEAR) MATCH_BOTH else MATCH_NEAR
            distance(second, probe, calibrated = true, cutoff = limit) <= limit
        } finally { probe.fill(0) }
    }

    /** Keep STOP and WAKE patterns separate. Neither path is command authorization. */
    internal fun conflicts(other: WakeTemplate): Boolean =
        listOfNotNull(shape, alternate).any { a ->
            listOfNotNull(other.shape, other.alternate).any { b ->
                distance(a, b, calibrated = true) <= CONFIRM ||
                    ((smooth || other.smooth) && contourDistance(contour(a), contour(b), CONFIRM) <= CONFIRM)
            }
        }

    class Calibration {
        private var first: Setup.First? = null
        private var second: Setup.First? = null
        val hasFirst get() = first != null
        fun clear() {
            first?.shape?.fill(0)
            second?.shape?.fill(0)
            first = null
            second = null
        }
        /** A cancelled or interrupted comparison cannot contribute a take to the next pair. */
        internal fun addWhileCurrent(
            wav: ByteArray, current: () -> Boolean, owner: (ByteArray) -> Boolean
        ): Setup {
            if (!current()) {
                clear()
                return Setup.Retry.INVALID
            }
            val result = add(wav) { current() && owner(it) && current() }
            if (current()) return result
            clear()
            return Setup.Retry.INVALID
        }

        fun add(wav: ByteArray, owner: (ByteArray) -> Boolean): Setup {
            val next = sample(wav)
            if (next !is Setup.First) return next
            if (!owner(wav)) { next.shape.fill(0); return Setup.Retry.OWNER }
            val a = first
            if (a == null) { first = next; return next }
            // A hesitant first attempt need not lock every later attempt to that exact pace.
            // Still require two independently verified phrases within the original distance.
            val candidate = contour(next.shape)
            val accepted = listOfNotNull(a, second).firstOrNull {
                confirmedPair(it.shape, next.shape, contour(it.shape), candidate)
            }
            candidate.fill(0.0)
            if (accepted == null) {
                second?.shape?.fill(0)
                second = next
                return Setup.Retry.PHRASE
            }
            val result = Setup.Ready(WakeTemplate(accepted.shape.copyOf(), next.shape, smooth = true))
            clear()
            return result
        }
    }

    fun serialize(): String {
        fun encoded(bytes: ByteArray) = Base64.UrlSafe.encode(bytes) + "." + checksum(bytes)
        return if (alternate == null) PREFIX + encoded(shape)
            else (if (smooth) CONTOUR_PREFIX else PAIR_PREFIX) + encoded(shape) + "." + encoded(alternate)
    }

    companion object {
        private const val PREFIX = "wake1."
        private const val PAIR_PREFIX = "wake2."
        private const val CONTOUR_PREFIX = "wake3."
        private const val PAIR_MIN = 20
        private const val PAIR_MAX = 156
        private const val CONFIRM = 0.135
        private const val MATCH_NEAR = 0.090
        private const val MATCH_BOTH = 0.145
        private const val RAW_NEAR = 0.21
        private const val RAW_BOTH = 0.30
        const val MAX_WAKE_BYTES = 160_044 // Five seconds, including pre-roll and pauses.
        private const val MAX_SETUP_BYTES = 288_044 // 8 s plus one second of recorder slack.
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

        /** Check signal quality before asking the unchanged owner gate to approve this sample.
         * The caller may keep a successful first shape while re-recording only the second. */
        internal fun calibrate(wav: ByteArray, first: Setup.First?, verifyOwner: (ByteArray) -> Boolean): Setup {
            val next = sample(wav)
            if (next !is Setup.First) return next
            if (!verifyOwner(wav)) return Setup.Retry.OWNER
            if (first == null) return next
            if (distance(first.shape, next.shape, calibrated = true) > CONFIRM) return Setup.Retry.PHRASE
            return Setup.Ready(WakeTemplate(first.shape, next.shape))
        }

        /** Fast version check only. parse() checks the actual shapes, checksums and pair distance. */
        fun isPaired(value: String): Boolean = value.startsWith(PAIR_PREFIX) || value.startsWith(CONTOUR_PREFIX)

        /** A format prefix alone says nothing about either saved take's integrity. */
        fun isUsablePair(value: String): Boolean = isPaired(value) && parse(value) != null

        fun parse(value: String): WakeTemplate? {
            val pair = isPaired(value)
            if (!pair && !value.startsWith(PREFIX)) return null
            if (value.length > (if (pair) 9000 else 3200)) return null
            val fields = value.split('.', limit = 6)
            if (fields.size != (if (pair) 5 else 3)) return null
            val frames = if (pair) PAIR_MIN..PAIR_MAX else MIN..MAX
            fun read(index: Int): ByteArray? {
                val bytes = runCatching { Base64.UrlSafe.decode(fields[index]) }.getOrNull() ?: return null
                if (bytes.size % STRIDE != 0 || bytes.size / STRIDE !in frames ||
                    fields[index + 1] != checksum(bytes) || !informative(bytes, pair)) return null
                return bytes
            }
            val first = read(1) ?: return null
            val second = if (pair) read(3) ?: return null else null
            val template = WakeTemplate(first, second, smooth = value.startsWith(CONTOUR_PREFIX))
            if (second != null) {
                if (template.smooth) {
                    if (!confirmedPair(first, second, template.firstContour!!, template.secondContour!!)) return null
                } else if (distance(first, second, calibrated = true) > CONFIRM) return null
            }
            return template.takeIf { it.serialize() == value }
        }

        // A sample used for setup must also satisfy the other recording's
        // full-band veto when replayed. Validate this at setup and load time.
        private fun confirmedPair(a: ByteArray, b: ByteArray, left: DoubleArray, right: DoubleArray): Boolean =
            contourDistance(left, right, CONFIRM) <= CONFIRM &&
                distance(a, b, calibrated = true, cutoff = RAW_BOTH) <= RAW_BOTH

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

        /** Only accepts our recorder's 16 kHz mono PCM format. Caller must clear the result. */
        internal fun pcm(wav: ByteArray, limit: Int): ShortArray? {
            if (wav.size !in (44 + FRAME * 2)..limit || wav.size % 2 != 0) return null
            fun short(i: Int) = (wav[i].toInt() and 255) or (wav[i + 1].toInt() shl 8)
            fun int(i: Int) = (short(i) and 65535) or (short(i + 2) shl 16)
            if (int(0) != 0x46464952 || int(4) != wav.size - 8 || int(8) != 0x45564157 ||
                int(12) != 0x20746d66 || int(16) != 16 || short(20) != 1 || short(22) != 1 ||
                int(24) != 16000 || int(28) != 32000 || short(32) != 2 || short(34) != 16 ||
                int(36) != 0x61746164 || int(40) != wav.size - 44) return null
            return ShortArray((wav.size - 44) / 2) { short(44 + 2 * it).toShort() }
        }

        private fun features(wav: ByteArray): ByteArray? {
            val samples = pcm(wav, 128_044) ?: return null
            return try {
                val result = extract(samples, calibrated = false)
                (result as? Setup.First)?.shape
            } finally {
                samples.fill(0)
            }
        }

        private fun sample(wav: ByteArray): Setup {
            val samples = pcm(wav, MAX_SETUP_BYTES) ?: return Setup.Retry.INVALID
            return try { extract(samples, calibrated = true) } finally { samples.fill(0) }
        }

        private fun extract(pcm: ShortArray, calibrated: Boolean): Setup {
            val count = pcm.size
            val clipped = pcm.count { abs(it.toInt()) >= 32760 }
            if (clipped > count / 100) return Setup.Retry.CLIPPED
            val volume = DoubleArray((count - FRAME) / HOP + 1) { index ->
                var energy = 0.0
                val start = index * HOP
                for (i in start until start + FRAME) {
                    val x = pcm[i].toDouble()
                    energy += x * x
                }
                sqrt(energy / FRAME)
            }
            val peak = volume.maxOrNull() ?: return Setup.Retry.SILENT
            if (peak < 100.0) return Setup.Retry.SILENT
            if (peak < 480.0) return Setup.Retry.QUIET

            // Estimate the room from quiet frames anywhere in the recording. Use a
            // contiguous span, never cherry-pick a matching word from inside a command.
            val floor = if (calibrated) volume.sortedArray()[volume.size / 8] else 0.0
            if (floor * 3.0 > peak) return Setup.Retry.NOISY
            val threshold = max(max(110.0, peak * 0.075), floor * 1.85)
            val first = volume.indexOfFirst { it >= threshold }
            val last = volume.indexOfLast { it >= threshold }
            val length = last - first + 1
            if (length < (if (calibrated) PAIR_MIN else MIN)) return Setup.Retry.SHORT
            if (length > (if (calibrated) PAIR_MAX else MAX)) return Setup.Retry.LONG
            if (calibrated && clipped > length * HOP / 100) return Setup.Retry.CLIPPED
            val result = ByteArray(length * STRIDE)
            val real = DoubleArray(FFT)
            val imag = DoubleArray(FFT)
            val bands = DoubleArray(BANDS)
            fun measure(frame: Int) {
                val start = frame * HOP
                real.fill(0.0)
                imag.fill(0.0)
                for (i in 0 until FRAME) {
                    val j = start + i
                    val previous = if (j == 0) 0.0 else pcm[j - 1].toDouble()
                    real[Spectrum.reversed[i]] = (pcm[j] - 0.97 * previous) * Spectrum.window[i]
                }
                Spectrum.power(real, imag)
                for (b in bands.indices) {
                    val left = Spectrum.edges[b]
                    val mid = Spectrum.edges[b + 1]
                    val right = Spectrum.edges[b + 2]
                    var sum = 0.0
                    for (k in left + 1..mid) sum += real[k] * (k - left) / (mid - left)
                    for (k in mid + 1 until right) sum += real[k] * (right - k) / (right - mid)
                    bands[b] = sum
                }
            }

            // Suppress stationary fan/hiss energy before log compression magnifies it.
            val room = DoubleArray(BANDS)
            if (calibrated && floor > 4.0) {
                var used = 0
                for (frame in volume.indices) {
                    if (volume[frame] > floor * 1.2 || volume[frame] >= threshold) continue
                    measure(frame)
                    for (b in room.indices) room[b] += bands[b]
                    if (++used == 24) break
                }
                if (used > 0) for (b in room.indices) room[b] = room[b] / used
            }
            var gap = 0
            for (frame in first..last) {
                if (volume[frame] < threshold) {
                    if (++gap > (if (calibrated) 26 else 15)) return Setup.Retry.SPLIT
                    continue
                }
                gap = 0
                val offset = (frame - first) * STRIDE
                result[offset + BANDS] = (sqrt(volume[frame] / peak) * SCALE).roundToInt().toByte()
                measure(frame)
                var total = 0.0
                for (b in bands.indices) {
                    if (room[b] > 0.0) {
                        val fraction = bands[b] / (bands[b] + 3.0 * room[b])
                        bands[b] *= fraction * fraction
                    }
                    total += bands[b]
                }
                if (total <= 0.0) return Setup.Retry.UNCLEAR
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
                if (norm < 0.01) return Setup.Retry.UNCLEAR
                val scale = SCALE / sqrt(norm)
                for (b in bands.indices) result[offset + b] = (bands[b] * scale).roundToInt().toByte()
            }
            if (!informative(result, calibrated)) return Setup.Retry.UNCLEAR
            if (!calibrated) return Setup.First(result)

            // Ignore only internal silence duration after verifying the entire span.
            // A pause between "Hey" and "Goldy" need not be identical each time.
            var write = 0
            for (offset in result.indices step STRIDE) {
                if (result[offset + BANDS].toInt() == 0) continue
                if (write != offset) result.copyInto(result, write, offset, offset + STRIDE)
                write += STRIDE
            }
            return if (write < PAIR_MIN * STRIDE) Setup.Retry.SHORT else Setup.First(result.copyOf(write))
        }

        // Reject silence, steady tones and clips split by a long gap.
        private fun informative(data: ByteArray, calibrated: Boolean): Boolean {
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
                    if (norm != 0 || ++gap > (if (calibrated) 26 else 15)) return false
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

        // Triangular smoothing preserves the broad formant path while reducing
        // sensitivity to pitch changes and small timing differences between takes.
        private fun contour(raw: ByteArray): DoubleArray {
            val count = raw.size / STRIDE
            val result = DoubleArray(raw.size)
            val pooled = IntArray(BANDS)
            for (i in 0 until count) {
                val offset = i * STRIDE
                pooled.fill(0)
                var weight = 0
                var energy = 0
                for (t in max(0, i - 2)..min(count - 1, i + 2)) {
                    val w = 3 - abs(i - t)
                    val base = t * STRIDE
                    weight += w
                    energy += w * raw[base + BANDS]
                    for (k in 0 until BANDS) pooled[k] += w * raw[base + k]
                }
                var norm = 0.0
                for (k in 0 until BANDS) {
                    var sum = 0
                    for (band in max(0, k - 3)..min(BANDS - 1, k + 3)) {
                        sum += (4 - abs(k - band)) * pooled[band]
                    }
                    result[offset + k] = sum.toDouble()
                    norm += sum.toDouble() * sum
                }
                val scale = sqrt(norm + 1e-9)
                for (k in 0 until BANDS) result[offset + k] /= scale
                result[offset + BANDS] = energy.toDouble() / (weight * SCALE)
            }
            return result
        }

        private fun contourDistance(a: DoubleArray, b: DoubleArray, cutoff: Double): Double =
            align(a.size / STRIDE, b.size / STRIDE, true, cutoff) { x, y ->
                val left = a[x + BANDS]
                val right = b[y + BANDS]
                var dot = 0.0
                for (k in 0 until BANDS) dot += a[x + k] * b[y + k]
                max(0.0, 1.0 - dot) * sqrt(left * right) + 0.20 * abs(left - right)
            }

        private fun distance(
            a: ByteArray, b: ByteArray, calibrated: Boolean = false,
            cutoff: Double = Double.POSITIVE_INFINITY
        ): Double = align(a.size / STRIDE, b.size / STRIDE, calibrated, cutoff) { x, y ->
            val energyA = a[x + BANDS].toInt()
            val energyB = b[y + BANDS].toInt()
            var dot = 0
            for (k in 0 until BANDS) dot += a[x + k] * b[y + k]
            if (energyA == 0 && energyB == 0) 0.0 else
                max(0.0, 1.0 - dot.toDouble() / (SCALE * SCALE)) + 0.3 * abs(energyA - energyB) / SCALE
        }

        // Band-limited dynamic time warping. Penalize repeats and constrain tempo,
        // local alignment and both endpoints so a longer command cannot match a prefix.
        private inline fun align(n: Int, m: Int, calibrated: Boolean, cutoff: Double, cost: (Int, Int) -> Double): Double {
            if (min(n, m) * (if (calibrated) 1.65 else 1.4) < max(n, m)) return Double.POSITIVE_INFINITY
            var prev = DoubleArray(m + 1) { Double.POSITIVE_INFINITY }
            var row = DoubleArray(m + 1)
            prev[0] = 0.0
            // Integer bounds for the original 18% alignment band. The left hand
            // side of abs(i*m - j*n) <= 0.18*m*n is always an integer.
            val width = (0.18 * m * n).toInt()
            for (i in 1..n) {
                row.fill(Double.POSITIVE_INFINITY)
                val x = (i - 1) * STRIDE
                val start = max(1, (i * m - width + n - 1) / n)
                val end = min(m, (i * m + width) / n)
                var best = Double.POSITIVE_INFINITY
                for (j in start..end) {
                    val y = (j - 1) * STRIDE
                    row[j] = cost(x, y) + min(prev[j - 1], min(prev[j], row[j - 1]) + 0.035)
                    if (row[j] < best) best = row[j]
                }
                // Path costs only increase. Every complete path crosses this row.
                if (best * 2.0 / (m + n) > cutoff) return Double.POSITIVE_INFINITY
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
