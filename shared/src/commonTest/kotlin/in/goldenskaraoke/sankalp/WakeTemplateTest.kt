package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class WakeTemplateTest {
    private fun wav(samples: Int, sample: (Int) -> Int): ByteArray {
        val bytes = ByteArray(44 + samples * 2)
        fun put(index: Int, n: Int, size: Int = 4) {
            repeat(size) { bytes[index + it] = (n ushr (8 * it)).toByte() }
        }
        put(0, 0x46464952)
        put(4, bytes.size - 8)
        put(8, 0x45564157)
        put(12, 0x20746d66)
        put(16, 16)
        put(20, 1, 2)
        put(22, 1, 2)
        put(24, 16_000)
        put(28, 32_000)
        put(32, 2, 2)
        put(34, 16, 2)
        put(36, 0x61746164)
        put(40, bytes.size - 44)
        repeat(samples) { put(44 + it * 2, sample(it), 2) }
        return bytes
    }

    // An artificial sequence of moving resonances. No speech recordings or account data.
    private fun pattern(
        bands: List<Int> = listOf(350, 1140, 535, 1860, 725),
        duration: Int = 2560, leading: Int = 1600, gain: Double = 1.0,
        gap: Int = 0, noise: Int = 0
    ): ByteArray {
        val rng = Random(596)
        val length = bands.size * duration
        return wav(length + leading + 2000 + gap) { i ->
            val index = i - leading
            if (index < 0 || index >= length + gap || index in (length / 2) until (length / 2 + gap)) 0
            else {
                val j = if (index >= length / 2) index - gap else index
                val t = 2 * PI * j / 16_000.0
                val envelope = 0.14 + 0.86 * sin(PI * (j % duration) / duration)
                val center = bands[j / duration]
                ((sin(t * 173) * 2000 + sin(t * center) * 8000 + sin(t * (center + 115)) * 3500) *
                    envelope * gain).toInt() + rng.nextInt(-noise, noise + 1)
            }
        }
    }

    @Test fun privateShapeCanRoundTripWithoutRawSamples() {
        val sample = pattern()
        val template = assertNotNull(WakeTemplate.enroll(sample))
        val encoded = template.serialize()
        assertTrue(encoded.length < 3200 && encoded.length < sample.size / 8)
        sample.fill(0)
        val parsed = assertNotNull(WakeTemplate.parse(encoded))
        assertEquals(encoded, parsed.serialize())
        assertTrue(parsed.matches(pattern()))
    }

    @Test fun toleratesPaddingVolumeAndModestTempoChanges() {
        val template = assertNotNull(WakeTemplate.enroll(pattern()))
        assertTrue(template.matches(pattern(leading = 0, gain = 1.3)))
        assertTrue(template.matches(pattern(leading = 9600, gain = 0.55)))
        assertTrue(template.matches(pattern(duration = 2800, leading = 3000)))
        assertTrue(template.matches(pattern(duration = 2380, leading = 3000)))
    }

    @Test fun rejectDifferentOrderAndAttachedCommands() {
        val template = assertNotNull(WakeTemplate.enroll(pattern()))
        assertFalse(template.matches(pattern(listOf(725, 1860, 535, 1140, 350))))
        assertFalse(template.matches(pattern(listOf(350, 1140, 535, 1860, 725, 1480, 360))))
        assertFalse(template.matches(pattern(listOf(350, 1140, 535))))
        assertFalse(template.matches(pattern(duration = 4000)))
    }

    @Test fun rejectSilenceWeakOrSteadyNoiseAndClipping() {
        assertNull(WakeTemplate.enroll(wav(32_000) { 0 }))
        assertNull(WakeTemplate.enroll(pattern(gain = 0.01)))
        assertNull(WakeTemplate.enroll(wav(12_000) { (6000 * sin(2 * PI * 280 * it / 16_000)).toInt() }))
        assertNull(WakeTemplate.enroll(wav(14_000) { 32_767 }))
        val random = Random(5)
        assertNull(WakeTemplate.enroll(wav(14_000) { random.nextInt(-5000, 5000) }))
    }

    @Test fun rejectShortOverlongSplitAndWrongFormat() {
        val valid = pattern()
        assertNull(WakeTemplate.enroll(pattern(duration = 900)))
        assertNull(WakeTemplate.enroll(pattern(duration = 6300)))
        assertNull(WakeTemplate.enroll(pattern(gap = 6000)))
        assertNull(WakeTemplate.enroll(pattern(leading = 56_000)))
        for (offset in listOf(0, 4, 8, 12, 16, 20, 22, 24, 28, 32, 34, 36, 40)) {
            assertNull(WakeTemplate.enroll(valid.copyOf().apply { this[offset]++ }), "offset $offset")
        }
        assertFalse(assertNotNull(WakeTemplate.enroll(valid)).matches(valid.copyOf(valid.size - 1)))
    }

    @Test fun damagedPrivatePreferenceIsAnOrdinaryMiss() {
        val valid = assertNotNull(WakeTemplate.enroll(pattern())).serialize()
        val altered = valid.replaceRange(12, 13, if (valid[12] == 'a') "b" else "a")
        for (value in listOf("", ".", "wake1.", "wake1.****.0", "wake1." + "a".repeat(3200),
            valid.dropLast(1), valid + "x", altered, valid.replaceFirst("wake1.", "wake2."))) {
            assertNull(WakeTemplate.parse(value))
        }
    }

    @Test fun boundedMatcherTiming() {
        val reference = assertNotNull(WakeTemplate.enroll(pattern()))
        val probe = pattern(duration = 2800)
        repeat(30) { assertTrue(reference.matches(probe)) }
        val start = TimeSource.Monotonic.markNow()
        repeat(200) { assertTrue(reference.matches(probe)) }
        println("isolated_wake n=200 mean_us=" + start.elapsedNow().inWholeNanoseconds / 200_000.0)
    }
}
