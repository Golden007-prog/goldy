package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WakeAlignmentTest {
    // Independent reference using the full rectangular score matrix and the previous band test.
    private fun reference(a: ByteArray, b: ByteArray): Double {
        val n = a.size / 21
        val m = b.size / 21
        if (min(n, m) * 1.65 < max(n, m)) return Double.POSITIVE_INFINITY
        val score = Array(n + 1) { DoubleArray(m + 1) { Double.POSITIVE_INFINITY } }
        score[0][0] = 0.0
        for (i in 1..n) for (j in 1..m) {
            if (abs(i * m - j * n) > 0.18 * m * n) continue
            val x = (i - 1) * 21
            val y = (j - 1) * 21
            var dot = 0
            for (k in 0 until 20) dot += a[x + k] * b[y + k]
            val cost = max(0.0, 1.0 - dot / 14400.0) + 0.3 * abs(a[x + 20] - b[y + 20]) / 120
            score[i][j] = cost + min(score[i - 1][j - 1], min(score[i - 1][j], score[i][j - 1]) + 0.035)
        }
        return score[n][m] * 2.0 / (m + n)
    }

    private fun clip(length: Int, shift: Int, noise: Int): ByteArray {
        val tones = listOf(320, 890, 460, 1500, 560, 1920)
        val frames = 4000 + length * tones.size + 4000
        val bytes = ByteArray(44 + frames * 2)
        fun write(at: Int, v: Int, width: Int = 4) {
            repeat(width) { bytes[at + it] = (v ushr (it * 8)).toByte() }
        }
        write(0, 0x46464952); write(4, bytes.size - 8); write(8, 0x45564157)
        write(12, 0x20746d66); write(16, 16); write(20, 1, 2); write(22, 1, 2)
        write(24, 16000); write(28, 32000); write(32, 2, 2); write(34, 16, 2)
        write(36, 0x61746164); write(40, bytes.size - 44)
        val random = Random(length + shift)
        repeat(frames) { i ->
            val step = i - 4000
            var value = random.nextInt(-noise, noise + 1)
            if (step in 0 until length * tones.size) {
                val f = tones[step / length] + shift
                val t = 2 * PI * step / 16000.0
                value += ((7200 * sin(f * t) + 2800 * sin((f + 172) * t)) * sin(PI * (step % length) / length)).toInt()
            }
            write(44 + 2 * i, value, 2)
        }
        return bytes
    }

    @Test fun smoothMatchAloneCannotOverrideFullBandDifferences() {
        val first = clip(2200, 0, 0)
        val second = clip(2450, 24, 22)
        for ((a, b) in listOf(first to second, second to first)) {
            val setup = WakeTemplate.Calibration()
            assertIs<WakeTemplate.Setup.First>(setup.add(a) { true })
            val pair = assertIs<WakeTemplate.Setup.Ready>(setup.add(b) { true }).template
            assertTrue(pair.matches(first))
            assertTrue(pair.matches(second))
            // Both synthetic probes pass the contour test. The first fails the
            // nearest full-band bound, the second fails the two-sample bound.
            assertFalse(pair.matches(clip(2200, 150, 0)))
            assertFalse(pair.matches(clip(2900, 135, 0)))
        }
    }

    @Test fun setupAndParsingBothRejectPairsOutsideTheFullBandLimit() {
        val a = clip(2200, 0, 0)
        val b = clip(2900, 135, 0)
        val session = WakeTemplate.Calibration()
        assertIs<WakeTemplate.Setup.First>(session.add(a) { true })
        assertEquals(WakeTemplate.Setup.Retry.PHRASE, session.add(b) { true })
        fun fields(wav: ByteArray): List<String> {
            val own = WakeTemplate.Calibration()
            assertIs<WakeTemplate.Setup.First>(own.add(wav) { true })
            return assertIs<WakeTemplate.Setup.Ready>(own.add(wav) { true }).template.serialize().split('.')
        }
        // Both stored shapes and their checksums are individually valid.
        val mixed = (fields(a).take(3) + fields(b).takeLast(2)).joinToString(".")
        assertTrue(WakeTemplate.isPaired(mixed))
        assertEquals(null, WakeTemplate.parse(mixed))
    }

    @Test fun boundedPairMatchesFullMatrixAcrossDifferentAcousticShapes() {
        val a = clip(2200, 0, 0)
        val b = clip(2450, 24, 22)
        fun shape(w: ByteArray) = assertIs<WakeTemplate.Setup.First>(WakeTemplate.calibrate(w, null) { true }).shape
        val left = shape(a)
        val right = shape(b)
        fun pair(x: ByteArray, y: ByteArray): WakeTemplate {
            val first = assertIs<WakeTemplate.Setup.First>(WakeTemplate.calibrate(x, null) { true })
            return assertIs<WakeTemplate.Setup.Ready>(WakeTemplate.calibrate(y, first) { true }).template
        }
        val normal = pair(a, b)
        val reverse = pair(b, a)
        var accepted = 0
        var rejected = 0
        for (length in listOf(1200, 1700, 2100, 2400, 2880, 3900)) {
            for (shift in listOf(0, 30, 75, 150, 300)) for (noise in listOf(0, 130)) {
                val probe = clip(length, shift, noise)
                val sample = shape(probe)
                val first = reference(left, sample)
                val second = reference(right, sample)
                val expected = min(first, second) <= 0.09 && max(first, second) <= 0.145
                assertEquals(expected, normal.matches(probe))
                assertEquals(expected, reverse.matches(probe))
                if (expected) accepted++ else rejected++
            }
        }
        assertTrue(accepted > 0 && rejected > 0)
        assertTrue(normal.conflicts(reverse))
        assertFalse(normal.matches(byteArrayOf()))
    }
}
