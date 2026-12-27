package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy.Route
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate.Setup
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate.Setup.Retry
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class WakeCalibrationTest {
    // A series of moving resonances, never a recording of a person.
    private fun phrase(
        leading: Int = 8_000, trailing: Int = 5_000, duration: Int = 2_560, gain: Double = 1.0,
        gap: Int = 0, noise: Int = 0, tones: List<Int> = listOf(360, 1190, 560, 1880, 720, 1510)
    ): ByteArray {
        val count = leading + trailing + duration * tones.size + gap
        val data = ByteArray(44 + count * 2)
        fun write(at: Int, value: Int, width: Int = 4) {
            repeat(width) { data[at + it] = (value ushr (8 * it)).toByte() }
        }
        write(0, 0x46464952)
        write(4, data.size - 8)
        write(8, 0x45564157)
        write(12, 0x20746d66)
        write(16, 16)
        write(20, 1, 2)
        write(22, 1, 2)
        write(24, 16_000)
        write(28, 32_000)
        write(32, 2, 2)
        write(34, 16, 2)
        write(36, 0x61746164)
        write(40, data.size - 44)
        val random = Random(5300)
        val split = duration * (tones.size / 2)
        for (i in 0 until count) {
            var value = random.nextInt(-noise, noise + 1)
            val index = i - leading
            if (index >= 0 && i < count - trailing && index !in split until split + gap) {
                val offset = if (index < split) index else index - gap
                val t = 2.0 * PI * offset / 16_000
                val envelope = 0.14 + 0.86 * sin(PI * (offset % duration) / duration)
                val f = tones[offset / duration]
                val tone = 2000 * sin(173 * t) + 8100 * sin(f * t) + 3400 * sin((f + 118) * t)
                value += (tone * envelope * gain).toInt()
            }
            write(i * 2 + 44, value.coerceIn(-32768, 32767), 2)
        }
        return data
    }

    private fun first() = assertIs<Setup.First>(WakeTemplate.calibrate(phrase(), null) { true })
    private fun saved() = assertIs<Setup.Ready>(
        WakeTemplate.calibrate(phrase(duration = 2750), first()) { true }
    ).template

    private fun fresh(a: ByteArray, b: ByteArray): WakeTemplate {
        val session = WakeTemplate.Calibration()
        assertIs<Setup.First>(session.add(a) { true })
        return assertIs<Setup.Ready>(session.add(b) { true }).template
    }

    @Test fun newPairsRetainRawShapesWithoutChangingStoredPairMeaning() {
        val modern = fresh(phrase(), phrase(duration = 2750))
        val old = saved()
        val single = assertNotNull(WakeTemplate.enroll(phrase()))
        assertTrue(modern.serialize().startsWith("wake3."))
        assertFalse(WakeTemplate.isPaired(single.serialize()))
        assertTrue(WakeTemplate.isPaired(old.serialize()))
        assertTrue(WakeTemplate.isPaired(modern.serialize()))
        assertEquals(old.serialize().replaceFirst("wake2.", "wake3."), modern.serialize())
        for (template in listOf(old, single, modern)) {
            val loaded = assertNotNull(WakeTemplate.parse(template.serialize()))
            assertEquals(template.serialize(), loaded.serialize())
            assertTrue(modern.conflicts(loaded))
            assertTrue(loaded.conflicts(modern))
        }
        assertNull(WakeTemplate.parse(modern.serialize().dropLast(1)))
        assertNull(WakeTemplate.parse(modern.serialize().replaceFirst("wake3.", "wake4.")))
    }

    @Test fun pairedWakeAndStopStaySeparateAndRejectAppendedSpeech() {
        val notes = listOf(360, 1190, 560, 1880, 720, 1510)
        val opposite = notes.reversed()
        val wake = fresh(phrase(), phrase(duration = 2750))
        val stop = fresh(phrase(tones = opposite), phrase(duration = 2750, tones = opposite))
        val parsed = assertNotNull(WakeTemplate.parse(wake.serialize()))
        assertFalse(wake.conflicts(stop))
        assertFalse(stop.conflicts(wake))
        assertFalse(parsed.matches(phrase(tones = opposite)))
        assertFalse(stop.matches(phrase()))
        assertTrue(parsed.matches(phrase(duration = 2300, noise = 100)))
        for (suffix in listOf(listOf(310, 1170), listOf(2220, 690), listOf(1600, 420, 338))) {
            assertFalse(parsed.matches(phrase(tones = notes + suffix)))
        }
    }

    @Test fun hesitantFirstTryCanBeReplacedByTwoConsistentVerifiedSamples() {
        val session = WakeTemplate.Calibration()
        val mistaken = phrase(tones = listOf(1880, 1520, 300, 860, 1320, 520))
        assertIs<Setup.First>(session.add(mistaken) { true })
        assertEquals(Retry.PHRASE,session.add(phrase()) { true })
        assertEquals(Retry.OWNER,session.add(phrase()) { false })
        val pair = assertIs<Setup.Ready>(session.add(phrase(duration=2700)) { true }).template
        assertTrue(pair.matches(phrase()))
        assertFalse(pair.matches(mistaken))
        assertTrue(pair.conflicts(saved()))
        assertFalse(session.hasFirst)
    }

    @Test fun otherSpeakersCannotSeedTheBackupSample() {
        val session = WakeTemplate.Calibration()
        assertIs<Setup.First>(session.add(phrase()) { true })
        val mistaken = phrase(tones = listOf(1880,1520,300,860,1320,520))
        assertEquals(Retry.OWNER, session.add(mistaken) { false })
        assertEquals(Retry.PHRASE,session.add(mistaken) { true })
        session.clear()
        assertIs<Setup.First>(session.add(mistaken) { true })
    }

    @Test fun bothRecordingsRequireIndependentOwnerApproval() {
        val firstWav = phrase()
        val secondWav = phrase(duration = 2750)
        val accepted = assertIs<Setup.First>(WakeTemplate.calibrate(firstWav, null) { it === firstWav })
        assertEquals(Retry.OWNER, WakeTemplate.calibrate(firstWav, null) { false })
        assertEquals(Retry.OWNER, WakeTemplate.calibrate(secondWav, accepted) { false })
        assertIs<Setup.Ready>(WakeTemplate.calibrate(secondWav, accepted) { it === secondWav })
    }

    @Test fun clearingRawSamplesLeavesOnlyCompactPatterns() {
        val a = phrase()
        val b = phrase(duration = 2750)
        val accepted = assertIs<Setup.First>(WakeTemplate.calibrate(a, null) { true })
        a.fill(0)
        val template = assertIs<Setup.Ready>(WakeTemplate.calibrate(b, accepted) { true }).template
        b.fill(0)
        val encoded = template.serialize()
        assertTrue(encoded.startsWith("wake2.") && encoded.length < 9000)
        val restored = assertNotNull(WakeTemplate.parse(encoded))
        assertEquals(encoded, restored.serialize())
        assertTrue(restored.matches(phrase()))
        assertTrue(restored.matches(phrase(duration = 2750)))
    }

    @Test fun trimsSilenceEvenWhenUserStartsAfterFiveSeconds() {
        val delayed = phrase(leading = 88_000, trailing = 23_000)
        val regular = phrase(leading = 16_000, trailing = 48_000)
        val a = assertIs<Setup.First>(WakeTemplate.calibrate(delayed, null) { true })
        val result = assertIs<Setup.Ready>(WakeTemplate.calibrate(regular, a) { true })
        assertTrue(result.template.matches(phrase(leading = 50_000)))
    }

    @Test fun gapsBetweenWordsMayVary() {
        val result = WakeTemplate.calibrate(phrase(gap = 5000), first()) { true }
        val template = assertIs<Setup.Ready>(result).template
        assertTrue(template.matches(phrase(gap = 3200)))
        assertFalse(template.matches(phrase(gap = 9100)))
    }

    @Test fun steadyBackgroundHissAndVariableLoudness() {
        val paired = saved()
        assertTrue(paired.matches(phrase(gain = 0.6)))
        assertTrue(paired.matches(phrase(noise = 140, leading = 12_100)))
        assertTrue(paired.matches(phrase(duration = 2400, noise = 55)))
    }

    @Test fun failedConfirmationCanReuseFirstSample() {
        val a = first()
        val wrong = phrase(tones = listOf(1880, 1520, 300, 860, 1320, 520))
        assertEquals(Retry.PHRASE, WakeTemplate.calibrate(wrong, a) { true })
        assertEquals(Retry.QUIET, WakeTemplate.calibrate(phrase(gain = 0.04), a) { true })
        assertIs<Setup.Ready>(WakeTemplate.calibrate(phrase(duration = 2470), a) { true })
    }

    @Test fun reportsAudioFailuresBeforeOwnerCheck() {
        fun failure(clip: ByteArray, reason: Retry) {
            assertEquals(reason, WakeTemplate.calibrate(clip, null) { error("Unsuitable recording") })
        }
        failure(byteArrayOf(), Retry.INVALID)
        failure(phrase(leading = 150_000), Retry.INVALID)
        failure(phrase(gain = 0.0), Retry.SILENT)
        failure(phrase(gain = 0.04), Retry.QUIET)
        failure(phrase(gain = 10.0), Retry.CLIPPED)
        failure(phrase(noise = 4000, gain = 0.0), Retry.NOISY)
        failure(phrase(duration = 440), Retry.SHORT)
        failure(phrase(duration = 7000), Retry.LONG)
        failure(phrase(gap = 10_000), Retry.SPLIT)
        failure(phrase(tones = List(6) { 560 }), Retry.UNCLEAR)
    }

    @Test fun speechWithAppendedActionCannotBecomeAnIsolatedWake() {
        val paired = saved()
        val extensions = listOf(listOf(310, 1170), listOf(2220, 690), listOf(1600, 420, 338))
        for (extra in extensions) {
            assertFalse(paired.matches(phrase(tones = listOf(360, 1190, 560, 1880, 720, 1510) + extra)))
        }
        assertFalse(paired.matches(phrase().apply { this[22] = 2 }))
        assertFalse(paired.matches(phrase(tones = listOf(1500, 720, 1880, 560, 1190, 360))))
    }

    @Test fun pairFormatRejectsTruncationAndSwappedOrMissingFields() {
        val valid = saved().serialize()
        val parts = valid.split('.')
        for (value in listOf(valid.dropLast(1), valid + ".extra", valid.replaceFirst("wake2", "wake9"),
            parts.take(3).joinToString("."), listOf(parts[0], parts[3], parts[2], parts[1], parts[4]).joinToString("."),
            valid + "0".repeat(10_000))) assertNull(WakeTemplate.parse(value))
    }

    @Test fun existingSinglePatternStillWorks() {
        val encoded = assertNotNull(WakeTemplate.enroll(phrase())).serialize()
        assertTrue(encoded.startsWith("wake1."))
        val old = assertNotNull(WakeTemplate.parse(encoded))
        assertTrue(old.matches(phrase()))
        assertEquals(encoded, old.serialize())
    }

    @Test fun localWakeNeverRunsAnAction() {
        for (bits in 0 until 64) {
            val result = HandsFreePolicy.localWakeRoute(
                verified = bits and 1 != 0, stopOnly = bits and 2 != 0,
                dictating = bits and 4 != 0, callActive = bits and 8 != 0, playing = bits and 16 != 0
            ) {
                assertEquals(1, bits and 31)
                bits and 32 != 0
            }
            assertEquals(if (bits == 33) Route.WAKE else Route.IGNORE, result)
        }
    }

    @Test fun followingClipNeverInheritsOwnerVerification() {
        assertEquals(Route.WAKE, HandsFreePolicy.localWakeRoute(true, false, false, false, false) { true })
        for (text in listOf("open camera", "start talking", "give me a minute", "log water", "tap Send")) {
            assertEquals(Route.IGNORE, HandsFreePolicy.route(text, false, false, false, true, false))
            assertEquals(Route.IGNORE, HandsFreePolicy.route(text, false, false, false, true, true))
            assertEquals(Route.IGNORE, HandsFreePolicy.route(text, false, false, true, true, false))
        }
        assertEquals(Route.STOP, HandsFreePolicy.route("Goldy stop", true, true, true, true, true))
        assertEquals(0.86f, HandsFreePolicy.MIN_SIMILARITY)
        assertEquals(420L, HandsFreePolicy.COOLDOWN_MS)
    }

    @Test fun pairedMatcherTimingIncludesDecoding() {
        val phrase = phrase(noise = 80)
        val preference = saved().serialize()
        repeat(20) { assertTrue(WakeTemplate.parse(preference)?.matches(phrase) == true) }
        val start = TimeSource.Monotonic.markNow()
        repeat(200) { assertTrue(WakeTemplate.parse(preference)?.matches(phrase) == true) }
        println("paired_wake n=200 mean_us=" + start.elapsedNow().inWholeNanoseconds / 200_000.0)
    }
}
