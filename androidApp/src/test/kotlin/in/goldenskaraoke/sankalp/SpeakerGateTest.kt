package `in`.goldenskaraoke.sankalp

import org.junit.Assert.*
import org.junit.Test

class SpeakerGateTest {
    private fun identity(i: Int) = FloatArray(192).apply { this[i] = 1f }
    private fun profile(i: Int) = identity(i) + identity(i)
    private fun voice(n: Int, amplitude: Int = 8000) =
        ShortArray(320 * n) { (if (it % 91 < 46) amplitude else -amplitude).toShort() }

    @Test fun rejectPartialOrCorruptFeatures() {
        assertNull(SpeakerGate.unit(floatArrayOf(1f)))
        assertNull(SpeakerGate.unit(FloatArray(192)))
        assertNull(SpeakerGate.unit(identity(0).also { it[1] = Float.NaN }))
        assertFalse(SpeakerGate.accepts(profile(0), voice(55)) { null })
    }
    @Test fun silenceDoesNotInvokeModel() {
        assertFalse(SpeakerGate.accepts(profile(1), ShortArray(32000)) { error("inference") })
        assertFalse(SpeakerGate.accepts(profile(1), voice(6)) { error("inference") })
    }
    @Test fun mixedEnrollmentCannotSetAProfile() {
        var part = 0
        assertNull(SpeakerGate.enrol(voice(440)) { identity(part++) })
        assertNotNull(SpeakerGate.enrol(voice(440)) { identity(1) })
        assertNull(SpeakerGate.enrol(voice(399)) { identity(1) })
    }
    @Test fun changeOfSpeakerAfterWakeIsRejected() {
        val mixed = voice(48) + ShortArray(9600) + voice(51)
        var count = 0
        assertFalse(SpeakerGate.accepts(profile(0), mixed) { identity(count++) })
        assertEquals(2, count)
        assertTrue(SpeakerGate.accepts(profile(0), mixed) { identity(0) })
    }
    @Test fun shortSpeakerBeforeOrAfterAnotherVoiceCannotRideAlong() {
        val pause = ShortArray(9600)
        assertFalse(SpeakerGate.accepts(profile(0), voice(12) + pause + voice(68)) { identity(0) })
        assertFalse(SpeakerGate.accepts(profile(0), voice(68) + pause + voice(12)) { identity(0) })
    }
    @Test fun aBorderlineMatchDoesNotQualify() {
        val probe = identity(1)
        probe[0] = .65f
        assertFalse(SpeakerGate.accepts(profile(0), voice(54)) { probe })
    }
    @Test fun lastCommandCannotInheritFirstSpeakerWithoutAPause() {
        var count = 0
        assertFalse(SpeakerGate.accepts(profile(0), voice(201)) { identity(if (++count < 3) 0 else 1) })
        assertEquals(3,count)
    }
    @Test fun failureAtAnyWindowIsClosed() {
        var count = 0
        assertFalse(SpeakerGate.accepts(profile(0), voice(150)) { if (++count == 2) null else identity(0) })
    }
    @Test fun inputsAreClearedAfterInference() {
        var seen: FloatArray? = null
        assertTrue(SpeakerGate.accepts(profile(0),voice(37)) { seen=it; identity(0) })
        assertTrue(seen!!.all { it == 0f })
    }

    @Test fun bothPrototypesMustBeValidAndRelated() {
        assertTrue(SpeakerGate.validProfile(profile(0)))
        for (invalid in listOf(
            identity(0), identity(0) + identity(1),
            identity(0) + FloatArray(192), FloatArray(192) + identity(0),
            profile(0).also { it[200] = Float.NaN }, profile(0).also { it[0] = Float.POSITIVE_INFINITY }
        )) {
            assertFalse(SpeakerGate.validProfile(invalid))
            assertFalse(SpeakerGate.accepts(invalid, voice(50)) { error("No inference for invalid profile") })
        }
    }

    @Test fun invalidShortEnrollmentCannotFallBackToALongReference() {
        var count = 0
        assertNull(SpeakerGate.enrol(voice(520)) { identity(if (++count <= 3) 0 else 1) })
        assertEquals(4, count)
    }

    @Test fun choosesByDurationBeforeMatching() {
        // Profiles agree above .36 but cannot satisfy the .575 mean for each other.
        val short = identity(0)
        val long = identity(1).apply { this[0] = .5f }
        val both = short + SpeakerGate.unit(long)!!
        assertTrue(SpeakerGate.accepts(both, voice(85)) { short })
        assertFalse(SpeakerGate.accepts(both, voice(85)) { long })
        assertTrue(SpeakerGate.accepts(both, voice(86)) { long })
        assertFalse(SpeakerGate.accepts(both, voice(86)) { short })
    }

    @Test fun everyShortSampleMustAgreeWithTheLongEnrollment() {
        val lengths = mutableListOf<Int>()
        val padded = ShortArray(1600) + voice(540) + ShortArray(1600)
        val profile = SpeakerGate.enrol(padded) {
            lengths += it.size / 320
            identity(0)
        }!!
        assertEquals(listOf(165, 165, 165, 85, 85, 85, 85, 85), lengths)
        assertEquals(SpeakerGate.PROFILE_SIZE, profile.size)
        assertTrue(SpeakerGate.validProfile(profile))
        var count = 0
        assertNull(SpeakerGate.enrol(voice(540)) { identity(if (++count == 8) 1 else 0) })
    }

    @Test fun hardHandoffBoundaryCannotBeBridgedByOverlap() {
        var count = 0
        val phrase = voice(34) + ShortArray(320 * 15) + voice(35)
        assertFalse(SpeakerGate.accepts(profile(0), phrase) { identity(count++) })
        assertEquals(2, count)
    }

    @Test fun overlappingContextsCoverBothEndsWithoutTinyTail() {
        val lengths = mutableListOf<Int>()
        assertTrue(SpeakerGate.accepts(profile(1), voice(150)) {
            lengths += it.size / 320
            identity(1)
        })
        assertEquals(2, lengths.size)
        assertTrue(lengths.all { it in 125..135 })
    }
}
