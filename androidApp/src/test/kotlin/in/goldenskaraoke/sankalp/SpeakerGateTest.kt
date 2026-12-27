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

    @Test fun aForeignShortRequestAfterAWakeCanRejectOnFirstInference() {
        val joined = voice(50) + ShortArray(9600) + voice(30)
        val sizes = mutableListOf<Int>()
        assertFalse(SpeakerGate.accepts(profile(0), joined) {
            sizes += it.size / 320
            identity(if (it.size < 40 * 320) 1 else 0)
        })
        assertEquals(listOf(32), sizes)
    }

    @Test fun matchingRequestStillRequiresVerificationOfTheEarlierWake() {
        val joined = voice(50) + ShortArray(9600) + voice(30)
        val sizes = mutableListOf<Int>()
        assertFalse(SpeakerGate.accepts(profile(0), joined) {
            sizes += it.size / 320
            identity(if (it.size < 40 * 320) 0 else 1)
        })
        assertEquals(listOf(32, 52), sizes)
    }

    @Test fun twoSeparatelyPlausibleVoicesStillMustAgree() {
        val joined = voice(50) + ShortArray(9600) + voice(30)
        val a = identity(1).also { it[0] = 0.8f }
        val b = identity(1).also { it[0] = 0.8f; it[1] = -1f }
        assertTrue(SpeakerGate.accepts(profile(0), voice(50)) { a })
        assertTrue(SpeakerGate.accepts(profile(0), voice(50)) { b })
        assertFalse(SpeakerGate.accepts(profile(0), joined) { if (it.size < 40 * 320) a else b })
    }

    @Test fun reorderedRequestsKeepTheMeanAndPerWindowFloors() {
        val joined = voice(50) + ShortArray(9600) + voice(30)
        fun candidate(score: Float) =
            identity(1).also { it[0] = score; it[1] = kotlin.math.sqrt(1f - score * score) }
        for ((first, second) in listOf(.399f to .85f, .85f to .399f, .57f to .57f)) {
            assertFalse(SpeakerGate.accepts(profile(0), joined) {
                candidate(if (it.size < 40 * 320) first else second)
            })
        }
        assertTrue(SpeakerGate.accepts(profile(0), joined) { candidate(.58f) })
    }

    @Test fun aThirdWindowAlwaysKeepsChronologicalChecks() {
        val gap = ShortArray(9600)
        val joined = voice(50) + gap + voice(40) + gap + voice(30)
        val sizes = mutableListOf<Int>()
        assertTrue(SpeakerGate.accepts(profile(0), joined) {
            sizes += it.size / 320
            identity(0)
        })
        assertEquals(listOf(52, 44, 32), sizes)
    }

    @Test fun directTensorInputIsClearedEvenAfterFailure() {
        val scratch = SpeakerInput()
        var retained: java.nio.FloatBuffer? = null
        val failure = runCatching {
            scratch.useSamples(FloatArray(SpeakerGate.MAX_SAMPLES) { .83f }) {
                assertTrue(it.isDirect)
                retained = it.duplicate()
                throw IllegalStateException("synthetic failure")
            }
        }
        assertTrue(failure.isFailure)
        val remaining = checkNotNull(retained)
        while (remaining.hasRemaining()) assertEquals(0f, remaining.get(), 0f)
        scratch.useSamples(floatArrayOf(.1f, .5f)) {
            assertEquals(2, it.remaining())
            assertEquals(.1f, it.get(), 0f)
            assertEquals(.5f, it.get(), 0f)
        }
        remaining.rewind()
        while (remaining.hasRemaining()) assertEquals(0f, remaining.get(), 0f)
    }

    @Test fun invalidDirectInputNeverReachesInference() {
        val scratch = SpeakerInput()
        for (size in listOf(0, SpeakerGate.MAX_SAMPLES + 1)) {
            var invoked = false
            val result = runCatching { scratch.useSamples(FloatArray(size)) { invoked = true } }
            assertTrue(result.isFailure)
            assertFalse(invoked)
        }
    }

    @Test fun extendedSpeechChecksMoreIndependentAudioWithoutDroppingWindows() {
        val lengths = mutableListOf<Int>()
        assertTrue(SpeakerGate.accepts(profile(0), voice(210)) {
            lengths += it.size / 320
            identity(0)
        })
        assertEquals(3, lengths.size)
        assertTrue(lengths.all { it in 77..81 })
        assertTrue(lengths.sum() < 250)
    }

    @Test fun foreignWindowCannotRideThroughLongUninterruptedSpeech() {
        for (changed in 0..2) {
            var count = 0
            assertFalse(SpeakerGate.accepts(profile(0), voice(225)) {
                identity(if (count++ == changed) 1 else 0)
            })
            assertEquals(changed + 1, count)
        }
    }

    @Test fun fullSpanAndEndSamplesAreCoveredAtTheContextBoundary() {
        for (length in listOf(149, 150, 151, 179, 180, 181, 270, 271, 450)) {
            val pcm = voice(length)
            pcm[0] = 12000
            pcm[pcm.lastIndex] = -12000
            var beginsAtStart = false
            var endsAtEnd = false
            var calls = 0
            assertTrue(SpeakerGate.accepts(profile(0), pcm) {
                if (calls++ == 0) beginsAtStart = it.first() == 1f
                endsAtEnd = it.last() == -1f
                identity(0)
            })
            assertTrue(beginsAtStart && endsAtEnd)
            assertEquals((length + 89) / 90, calls)
        }
    }

    @Test fun perfectMatchesCannotRescueAWeakWindow() {
        for (weakPart in 0..2) {
            var part = 0
            val weak = identity(1).apply {
                this[0] = .53f
                this[1] = kotlin.math.sqrt(1f - .53f * .53f)
            }
            assertFalse(SpeakerGate.accepts(profile(0), voice(225)) {
                if (part++ == weakPart) weak else identity(0)
            })
            assertEquals(weakPart + 1, part)
        }
    }
}
