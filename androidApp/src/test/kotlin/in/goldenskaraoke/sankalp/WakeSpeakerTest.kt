package `in`.goldenskaraoke.sankalp

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.sqrt

class WakeSpeakerTest {
    private fun direction(first: Float) = FloatArray(SpeakerGate.DIM).apply {
        this[0] = first
        this[1] = sqrt(1f - first * first)
    }
    private val profile = direction(1f) + direction(1f)
    private val wave = ShortArray(16_000) { if (it % 2 == 0) 2000 else -2000 }

    @Test fun genericPitchMatchIsInsufficient() {
        assertFalse(WakeSpeaker.accepts(profile, wave, .98f) { direction(.2f) })
        assertTrue(WakeSpeaker.accepts(profile, wave, .95f) { direction(.5f) })
    }

    @Test fun bothProfilesHaveToAgree() {
        val prototype = direction(1f) + direction(.5f)
        val wrong = direction(.8f).also { it[1] *= -1f }
        assertFalse(WakeSpeaker.accepts(prototype, wave, .94f) { wrong })
    }

    @Test fun pitchRecoveryRequiresStrongerEvidence() {
        assertFalse(WakeSpeaker.accepts(profile, wave, .6f) { direction(.32f) })
        assertTrue(WakeSpeaker.accepts(profile, wave, 0f) { direction(.6f) })
    }

    @Test fun shortSpeechMayVaryButWeakEvidenceOnEitherReferenceStillFails() {
        assertTrue(WakeSpeaker.accepts(profile, wave, .95f) { direction(.32f) })
        assertFalse(WakeSpeaker.accepts(profile, wave, .95f) { direction(.26f) })
        assertFalse(WakeSpeaker.accepts(profile, wave, 0f) { direction(.33f) })
        assertTrue(WakeSpeaker.accepts(profile, wave, 0f) { direction(.4f) })
    }

    @Test fun malformedOrMissingResultsAreRejections() {
        assertFalse(WakeSpeaker.accepts(profile, wave, .94f) { null })
        assertFalse(WakeSpeaker.accepts(profile, wave, .94f) { floatArrayOf(1f) })
        assertFalse(WakeSpeaker.accepts(profile, wave, .94f) { FloatArray(192) { Float.NaN } })
        assertFalse(WakeSpeaker.accepts(profile, wave, Float.NaN) { error("inference") })
        assertFalse(WakeSpeaker.accepts(FloatArray(384), wave, 1f) { error("inference") })
    }

    @Test fun modelReceivesTheSameVoicedRegionWithSetupOrRecorderPadding() {
        for (padding in listOf(0,3200,32000,64000)) {
            val audio = ShortArray(padding) + wave + ShortArray(padding)
            var given: FloatArray? = null
            val vector = direction(.9f)
            assertTrue(WakeSpeaker.accepts(profile, audio, .94f) {
                assertEquals(if (padding == 0) 16000 else 17280, it.size)
                given = it
                vector
            })
            assertTrue(given!!.all { it == 0f })
            assertTrue(vector.all { it == 0f })
        }
    }

    @Test fun borderlineWakesMayRetryOnlyOnceOnAnOffsetGrid() {
        val padded = ShortArray(3200) + wave + ShortArray(3200)
        var runs = 0
        assertTrue(WakeSpeaker.accepts(profile, padded, 0f) {
            direction(if (++runs == 1) .345f else .385f)
        })
        assertEquals(2, runs)
        runs = 0
        assertFalse(WakeSpeaker.accepts(profile, padded, 0f) { runs++; direction(.345f) })
        assertEquals(2, runs)
        runs = 0
        assertFalse(WakeSpeaker.accepts(profile, padded, .96f) { runs++; direction(.08f) })
        assertEquals(1, runs)
        runs = 0
        assertFalse(WakeSpeaker.accepts(profile, padded, .96f) { runs++; null })
        assertEquals(1, runs)
    }

    @Test fun silenceClicksAndLongPhrasesSkipTheModel() {
        for (x in listOf(ShortArray(22000), ShortArray(22000).apply { this[400] = 20000 },
            wave + wave + wave, ShortArray(200))) {
            assertFalse(WakeSpeaker.accepts(profile, x, 1f) { error("inference") })
        }
    }
}
