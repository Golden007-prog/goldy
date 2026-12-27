package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.VoiceTrial
import `in`.goldenskaraoke.sankalp.brain.VoiceTrial.Result
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import kotlin.test.*

class VoiceTrialTest {
    private val forbidden: (ByteArray) -> Boolean = { error("Wrong wake path") }
    private val noCommand: (ByteArray, () -> Unit) -> Boolean = { _, _ -> error("Wrong command path") }
    private val paired by lazy {
        val session = WakeTemplate.Calibration()
        assertIs<WakeTemplate.Setup.First>(session.add(phrase()) { true })
        assertIs<WakeTemplate.Setup.Ready>(session.add(phrase(duration = 2750)) { true }).template.serialize()
    }

    @Test fun commandChecksLocalOwnerAndErasesTheSample() {
        for (pass in listOf(true, false)) {
            val wave = phrase()
            val expected = wave.copyOf()
            val result = VoiceTrial.check(wave, false, "", { true }, forbidden) { audio, _ ->
                assertSame(audio, wave)
                assertContentEquals(expected, audio)
                pass
            }
            assertEquals(if (pass) Result.COMMAND_MATCH else Result.RETRY, result)
            assertTrue(wave.all { it == 0.toByte() })
        }
    }

    @Test fun aChangedAccountNeverGetsAResult() {
        for (before in listOf(true, false)) {
            val wave = phrase()
            var current = before
            val result = VoiceTrial.check(wave, false, "", { current }, forbidden) { _, _ ->
                assertTrue(before)
                current = false
                true
            }
            assertEquals(Result.UNAVAILABLE, result)
            assertTrue(wave.all { it == 0.toByte() })
        }
    }

    @Test fun missingOrInvalidWakeNeverUsesTheCommandPath() {
        for (invalid in listOf("", "wake1.fake", "wake2.bad", "wake3.bad", paired.dropLast(1))) {
            assertFalse(WakeTemplate.isUsablePair(invalid))
            val wave = phrase()
            assertEquals(Result.SET_UP_WAKE, VoiceTrial.check(wave, true, invalid, { true }, forbidden, noCommand))
            assertTrue(wave.all { it == 0.toByte() })
        }
    }

    @Test fun interruptionDuringSetupInvalidatesBothTakes() {
        val session = WakeTemplate.Calibration()
        var epoch = 1
        val current = { epoch == 1 }
        assertIs<WakeTemplate.Setup.First>(session.addWhileCurrent(phrase(), current) { true })
        val result = session.addWhileCurrent(phrase(duration = 2750), current) {
            epoch++
            true
        }
        assertEquals(WakeTemplate.Setup.Retry.INVALID, result)
        assertFalse(session.hasFirst)
        assertEquals(WakeTemplate.Setup.Retry.INVALID, session.addWhileCurrent(phrase(), current, forbidden))
        assertIs<WakeTemplate.Setup.First>(session.addWhileCurrent(phrase(), { true }) { true })
        assertIs<WakeTemplate.Setup.Ready>(session.addWhileCurrent(phrase(duration = 2750), { true }) { true })
    }

    @Test fun failedCheckErasesAudio() {
        val wave = phrase()
        assertFailsWith<IllegalStateException> { VoiceTrial.check(wave, false, "", { true }, forbidden, noCommand) }
        assertTrue(wave.all { it == 0.toByte() })
    }

    @Test fun tooShortOrLongNeverRunsInference() {
        for (n in listOf(0, 8000, 288045)) {
            val wave = ByteArray(n) { 5 }
            assertEquals(Result.INTERRUPTED, VoiceTrial.check(wave, false, "", { true }, forbidden, noCommand))
            assertTrue(wave.all { it == 0.toByte() })
        }
        val brief = phrase(leading = 0, trailing = 0, duration = 800)
        assertEquals(Result.SHORT, VoiceTrial.check(brief, false, "", { true }, forbidden, noCommand))
        assertTrue(brief.all { it == 0.toByte() })
    }

    @Test fun setupGuidanceAndRetryLabelsNeedNoRecording() {
        assertEquals(Result.UNAVAILABLE, VoiceTrial.prerequisites(false, true, true, true, paired))
        assertEquals(Result.SET_UP_VOICE, VoiceTrial.prerequisites(true, false, false, false, ""))
        assertEquals(Result.ENABLE_LOCK, VoiceTrial.prerequisites(true, true, false, true, paired))
        assertEquals(Result.SET_UP_WAKE, VoiceTrial.prerequisites(true, true, true, true, ""))
        assertNull(VoiceTrial.prerequisites(true, true, true, false, ""))
        assertNull(VoiceTrial.prerequisites(true, true, true, true, paired))
        assertEquals("Start check", VoiceTrial.buttonLabel(null))
        for (result in Result.entries) {
            assertTrue(result.guidance.isNotBlank())
            if (result.canRepeat) assertEquals("Check again", VoiceTrial.buttonLabel(result))
        }
    }

    @Test fun onlyAPairedPhraseAndTheLocalWakeGateCanMatch() {
        for (saved in listOf(paired, paired.replaceFirst("wake3.", "wake2."))) {
            assertTrue(WakeTemplate.isUsablePair(saved))
            for (pass in listOf(false, true)) {
                val wav = phrase()
                var calls = 0
                val result = VoiceTrial.check(wav, true, saved, { true }, {
                    assertSame(wav, it)
                    calls++
                    pass
                }, noCommand)
                assertEquals(1, calls)
                assertEquals(if (pass) Result.WAKE_MATCH else Result.RETRY, result)
                assertTrue(wav.all { it == 0.toByte() })
            }
        }
    }

    @Test fun wakeHintsComeFromThePairedMatcherBeforeSpeakerInference() {
        fun expect(wav: ByteArray, expected: Result) {
            assertEquals(expected, VoiceTrial.check(wav, true, paired, { true }, forbidden, noCommand))
            assertTrue(wav.all { it == 0.toByte() })
        }
        expect(phrase(gain = 0.0), Result.SILENT)
        expect(phrase(gain = 0.04), Result.QUIET)
        expect(phrase(gain = 10.0), Result.CLIPPED)
        expect(phrase(gain = 0.0, noise = 4000), Result.NOISY)
        expect(phrase(duration = 440), Result.SHORT)
        expect(phrase(duration = 7000), Result.LONG)
        expect(phrase(gap = 10_000), Result.SPLIT)
        expect(phrase(tones = List(6) { 560 }), Result.UNCLEAR)
        expect(phrase(tones = listOf(1500, 720, 1880, 560, 1190, 360)), Result.PHRASE)
        expect(phrase().apply { this[22] = 2 }, Result.INTERRUPTED)
    }

    @Test fun commandHintsExplainRejectionsButNeverModifyTheSpeakerDecision() {
        fun expect(wav: ByteArray, expected: Result) {
            for (pass in listOf(false, true)) {
                val take = wav.copyOf()
                var calls = 0
                val result = VoiceTrial.check(take, false, paired, { true }, forbidden) { audio, _ ->
                    assertContentEquals(wav, audio)
                    calls++
                    pass
                }
                assertEquals(1, calls)
                assertEquals(if (pass) Result.COMMAND_MATCH else expected, result)
                assertTrue(take.all { it == 0.toByte() })
            }
        }
        expect(phrase(gain = 0.0), Result.SILENT)
        expect(phrase(gain = 0.04), Result.QUIET)
        expect(phrase(gain = 10.0), Result.CLIPPED)
        expect(phrase(gain = 0.0, noise = 4000), Result.NOISY)
        expect(phrase(duration = 440), Result.SHORT)
        expect(phrase(leading = 0).apply { for (i in 44 until 684) this[i] = 32 }, Result.START)
        expect(phrase(trailing = 0).apply { for (i in size - 640 until size) this[i] = 32 }, Result.END)
    }

    @Test fun overlapRequiresALocalVetoAndWinsEvenOverAContradictoryAnswer() {
        for (pass in listOf(true, false)) {
            val wav = phrase()
            val result = VoiceTrial.check(wav, false, "", { true }, forbidden) { _, overlap ->
                overlap()
                pass
            }
            assertEquals(Result.OVERLAP, result)
            assertTrue(wav.all { it == 0.toByte() })
        }
    }

    @Test fun interruptionsInvalidateEvenARejectedCheckAndEraseTheWholeClip() {
        for (wake in listOf(true, false)) {
            for (pass in listOf(true, false)) {
                val wav = phrase()
                var current = true
                val result = VoiceTrial.check(wav, wake, paired, { current }, {
                    assertTrue(wake)
                    current = false
                    pass
                }) { _, overlap ->
                    assertFalse(wake)
                    overlap()
                    current = false
                    pass
                }
                assertEquals(Result.UNAVAILABLE, result)
                assertTrue(wav.all { it == 0.toByte() })
            }
        }
    }
}
