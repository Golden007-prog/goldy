package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.VoiceTrial
import `in`.goldenskaraoke.sankalp.brain.VoiceTrial.Result
import kotlin.test.*

class VoiceTrialTest {
    private val forbidden: (ByteArray) -> Boolean = { error("Wrong verification path") }

    @Test fun commandChecksLocalOwnerAndErasesTheSample() {
        for (pass in listOf(true,false)) {
            val wave = ByteArray(18_000) { 5 }
            val result = VoiceTrial.check(wave, false, "", { true }, forbidden) {
                assertSame(it, wave)
                assertEquals(5, it[0].toInt())
                pass
            }
            assertEquals(if (pass) Result.COMMAND_MATCH else Result.RETRY, result)
            assertTrue(wave.all { it == 0.toByte() })
        }
    }

    @Test fun aChangedAccountNeverGetsAResult() {
        for (before in listOf(true,false)) {
            val wave = ByteArray(18_000) { 5 }
            var current = before
            val result = VoiceTrial.check(wave, false, "", { current }, forbidden) {
                assertTrue(before)
                current = false
                true
            }
            assertEquals(Result.UNAVAILABLE, result)
            assertTrue(wave.all { it == 0.toByte() })
        }
    }

    @Test fun missingOrInvalidWakeNeverUsesTheCommandPath() {
        for (paired in listOf("", "wake1.fake", "wake2.bad", "wake3.bad")) {
            val wave = ByteArray(18_000) { 1 }
            assertEquals(Result.SET_UP_WAKE, VoiceTrial.check(wave, true, paired, { true }, forbidden, forbidden))
            assertTrue(wave.all { it == 0.toByte() })
        }
    }

    @Test fun failedCheckErasesAudio() {
        val wave = ByteArray(18_000) { 1 }
        assertFailsWith<IllegalStateException> { VoiceTrial.check(wave, false, "", { true }, forbidden, forbidden) }
        assertTrue(wave.all { it == 0.toByte() })
    }

    @Test fun tooShortOrLongNeverRunsInference() {
        for (n in listOf(0, 8000, 288045)) {
            val wave = ByteArray(n) { 5 }
            assertEquals(Result.RETRY, VoiceTrial.check(wave, false, "", { true }, forbidden, forbidden))
            assertTrue(wave.all { it == 0.toByte() })
        }
    }
}
