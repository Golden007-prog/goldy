package `in`.goldenskaraoke.sankalp

import kotlin.math.*

/**
 * Optional, local second opinion on an already verified 16 kHz mono command.
 * True means ask for a repeat. False is NOT evidence of identity or consent.
 * Two simultaneous harmonic patterns are only a heuristic. Similar pitches,
 * very short interruptions, music and reflected sound are ambiguous.
 */
internal object ConcurrentSpeech {
    private const val RATE = 16_000
    private const val HOP = 320 // 20 ms
    private const val FFT = 1024
    private const val HALF = FFT / 2
    private const val HARMONICS = 16
    private const val THRESHOLD = 60.0
    private val hann = DoubleArray(HALF) { .5 - .5 * cos(2 * PI * it / (HALF - 1)) }
    private val realTwiddle = DoubleArray(HALF) { cos(2 * PI * it / FFT) }
    private val imagTwiddle = DoubleArray(HALF) { -sin(2 * PI * it / FFT) }
    private val reversed = IntArray(FFT) { Integer.reverse(it) ushr 22 }

    /** No input mutation, retained samples, shared mutable scratch space or I/O. */
    fun suspected(pcm: ShortArray): Boolean {
        if (pcm.size !in 5120..RATE * 65) return false
        val scan = Scan()
        if (!scan.overlaps(pcm)) return false
        // Only a first-pass alert justifies the extra delay search.
        if (pcm.size < 8192) return true
        return scan.afterEchoCheck(pcm)
    }

    private class Scan {
        private val real = DoubleArray(FFT)
        private val imag = DoubleArray(FFT)
        private val power = DoubleArray(HALF)
        private val frequencies = DoubleArray(160)
        private val weight = DoubleArray(160)
        private val harmonics = DoubleArray(HARMONICS + 1)
        private var n = 0
        private var total = 0.0
        private var bestMass = 0.0

        // A light low-pass before 2:1 decimation. Window 64 ms, zero pad for a 7.8125 Hz grid.
        private fun spectrum(samples: ShortArray, start: Int, minimumPower: Double): Boolean {
            var energy = 0.0
            for (i in 0 until HALF) {
                val k = start + 2 * i
                val sample = (samples[k] + 2 * samples[k + 1] + samples[k + 2]) * .25
                real[reversed[i]] = hann[i] * sample
                real[reversed[i + HALF]] = 0.0
                energy += sample * sample
            }
            if (energy < minimumPower) return false
            imag.fill(0.0)
            var half = 1
            while (half < FFT) {
                val span = 2 * half
                val stride = FFT / span
                var base = 0
                while (base < FFT) {
                    var k = 0
                    for (i in base until base + half) {
                        val j = i + half
                        val re = realTwiddle[k] * real[j] - imagTwiddle[k] * imag[j]
                        val im = realTwiddle[k] * imag[j] + imagTwiddle[k] * real[j]
                        real[j] = real[i] - re
                        imag[j] = imag[i] - im
                        real[i] += re
                        imag[i] += im
                        k += stride
                    }
                    base += span
                }
                half = span
            }
            return true
        }

        private fun findPeaks(): Boolean {
            var strongest = 0.0
            for (i in 1..454) {
                val value = real[i] * real[i] + imag[i] * imag[i]
                power[i] = value
                if (i >= 10) strongest = max(value, strongest)
            }
            if (strongest <= 1) return false
            n = 0
            total = 0.0
            for (i in 10..440) {
                val mid = power[i]
                val left = power[i - 1]
                val right = power[i + 1]
                if (mid <= left || mid < right || mid < strongest * .00035) continue
                val floor = .25 * (power[i - 3] + power[i + 3] + power[i - 4] + power[i + 4])
                if (floor > mid * .32) continue
                val delta = .5 * (left - right) / (left + right - 2 * mid)
                frequencies[n] = (i + delta) * (RATE * .5 / FFT)
                weight[n] = (mid / strongest).pow(.27) * (1 - 1.5 * floor / mid)
                total += weight[n]
                if (++n == frequencies.size) break
            }
            return n >= 4 && total >= 1.0
        }

        // Score a harmonic series, retaining at most one peak per harmonic. For the second
        // series exclude close pitches, octaves and peaks already explained by the first.
        private fun pitch(primary: Double): Double {
            val second = primary > 0
            if (second) for (i in 0 until n) {
                val p = frequencies[i]
                if (abs(p - primary * round(p / primary)) < max(21.0, p * .022)) weight[i] = 0.0
            }
            var bestFrequency = 0.0
            var best = 0.0
            var fundamental = 0
            for (candidate in 60..370 step 2) {
                val f = candidate.toDouble()
                if (second) {
                    if (f < 78) continue
                    // The second voice needs a non-trivial fundamental. Skip impossible fits early.
                    while (fundamental < n && (frequencies[fundamental] < f - 11 || weight[fundamental] < .29)) fundamental++
                    if (fundamental == n) break
                    if (frequencies[fundamental] > f + 11) continue
                    val ratio = max(primary / f, f / primary)
                    if (ratio < 1.145 || abs(ratio - round(ratio)) < .063) continue
                }
                harmonics.fill(0.0)
                for (i in 0 until n) {
                    val p = frequencies[i]
                    val h = (p / f + .5).toInt()
                    if (h > HARMONICS) break
                    if (h == 0 || weight[i] == 0.0) continue
                    val error = abs(p - f * h) / max(11.0, p * .010)
                    if (error < 1.0) harmonics[h] = max(harmonics[h], weight[i] * (1 - error * error))
                }
                var hits = 0
                var low = 0
                var odd = 0
                var mass = 0.0
                var first = 0.0
                for (h in 1..HARMONICS) {
                    val value = harmonics[h]
                    if (value > .09) {
                        hits++
                        if (h <= 6) low++
                        if (h % 2 == 1) odd++
                    }
                    if (h <= 4) first += value
                    mass += value
                }
                if (second) {
                    if (harmonics[1] < .29 || first < .30 || (hits < 2 && harmonics[1] < .5)) continue
                    if (hits < 2) mass *= .74
                } else if ((hits < 3 && harmonics[1] < .65) || odd == 0 || low < 2 || first < .22) continue
                val score = mass + .28 * first + .075 * low + .77 * harmonics[1]
                if (score > best) {
                    best = score
                    bestFrequency = f
                    bestMass = mass
                }
            }
            return bestFrequency
        }

        private fun close(x: Double, y: Double) = abs(x - y) < .125 * max(x, y)

        fun overlaps(x: ShortArray): Boolean {
            var energy = 0.0
            for (sample in x) energy += sample.toDouble() * sample
            val minimumPower = HALF * max(60.0 * 60, .18 * .18 * energy / x.size)
            val frames = (x.size - FFT - 1) / HOP + 1
            val lower = DoubleArray(frames)
            val upper = DoubleArray(frames)
            val scores = DoubleArray(frames)
            for (i in 0 until frames) {
                if (Thread.currentThread().isInterrupted) return true
                if (!spectrum(x, i * HOP, minimumPower) || !findPeaks()) continue
                val first = pitch(0.0)
                if (first == 0.0) continue
                val firstMass = bestMass
                val second = pitch(first)
                if (second == 0.0) continue
                lower[i] = min(first, second)
                upper[i] = max(first, second)
                scores[i] = min(26.0, 100 * min(firstMass, bestMass) / total * min(1.0, (firstMass + bestMass) / total / .65))
            }
            // Clipping each contribution at 26 requires at least three compatible frames.
            for (i in scores.indices) {
                if (scores[i] == 0.0) continue
                var sum = 0.0
                for (j in max(0, i - 3)..min(frames - 1, i + 3)) {
                    if (close(lower[i], lower[j]) && close(upper[i], upper[j])) sum += scores[j]
                }
                if (sum >= THRESHOLD) return true
            }
            return false
        }

        fun afterEchoCheck(x: ShortArray): Boolean {
            // Bound the delay estimator's memory even on unusually long manual dictation.
            val size = min(x.size, RATE * 5)
            val samples = FloatArray(size)
            val offset = (x.size - size) / 2
            var energy = 0.0
            for (i in 2 until size) {
                val j = i + offset
                val v = x[j] - 1.85 * x[j - 1] + .855 * x[j - 2]
                samples[i] = v.toFloat()
                energy += v * v
            }
            val bound = (2 * sqrt(energy / size)).toFloat()
            for (i in samples.indices) samples[i] = samples[i].coerceIn(-bound, bound)

            val lags = DoubleArray(3201)
            var best = 0
            try {
                val stride = max(1, size / 1800)
                for (lag in 480..3200) { // Search for a 30–200 ms delayed copy.
                    if (Thread.currentThread().isInterrupted) return true
                    lags[lag] = correlation(samples, lag, lag + 2, size, stride)
                    if (lags[lag] > lags[best]) best = lag
                }
                if (lags[best] < .205) return true
                val mid = (size + best) / 2
                val value = correlation(samples, best, best + 2, size, 1)
                if (value < .22 || correlation(samples, best, best + 2, mid, 1) < .11 ||
                    correlation(samples, best, mid, size, 1) < .11) return true
                for (k in 10..40 step 3) {
                    if (best - k >= 480 && value - lags[best - k] < .10) return true
                    if (best + k <= 3200 && value - lags[best + k] < .10) return true
                }
                // Never exempt an echo outright. Check the residual at the same decision threshold.
                val gain = min(.6, 2 * value / (1 + sqrt(max(0.0, 1 - 4 * value * value))))
                val residual = x.copyOf()
                return try {
                    for (i in best until x.size) {
                        residual[i] = (x[i] - gain * residual[i - best]).toInt().coerceIn(-32768, 32767).toShort()
                    }
                    overlaps(residual)
                } finally { residual.fill(0) }
            } finally { samples.fill(0f) }
        }

        private fun correlation(x: FloatArray, lag: Int, start: Int, end: Int, step: Int): Double {
            var xx = 0.0
            var yy = 0.0
            var xy = 0.0
            var i = start
            while (i < end) {
                val first = x[i].toDouble()
                val other = x[i - lag].toDouble()
                xx += first * first
                yy += other * other
                xy += first * other
                i += step
            }
            return xy / sqrt(max(1.0, xx * yy))
        }
    }
}
