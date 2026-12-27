package `in`.goldenskaraoke.sankalp

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** Deterministic synthetic harmonic stacks, no speech recordings or device APIs. */
class ConcurrentSpeechTest {
    private fun stack(hz: Double, drift: Double = 0.0, size: Int = 16_000): ShortArray =
        ShortArray(size) { i ->
            val t = i / 16_000.0
            val phase = 2 * PI * hz * t + drift * sin(2 * PI * 2 * t)
            var signal = 0.0
            for (harmonic in 1..7) signal += sin(phase * harmonic) / sqrt(harmonic.toDouble())
            (3400 * signal).roundToInt().toShort()
        }

    private fun echo(x: ShortArray, delay: Int) = ShortArray(x.size) { i ->
        ((x[i] + if (i >= delay) .4 * x[i - delay] else 0.0) * .7).roundToInt().toShort()
    }

    private fun pair(a: ShortArray, b: ShortArray) = ShortArray(a.size) { i ->
        (a[i] + b[i]).toShort()
    }

    @Test fun lowInformationNoiseDoesNotClaimTwoSpeakers() {
        for (size in listOf(0, 512, 5120, 16000, 65 * 16000, 65 * 16000 + 1)) {
            assertFalse(ConcurrentSpeech.suspected(ShortArray(size)))
        }
        assertFalse(ConcurrentSpeech.suspected(ShortArray(16_000) { 1000 }))
    }

    @Test fun aFundamentalAndItsOctaveAreNotIndependentVoices() {
        val single = stack(125.0)
        assertFalse(ConcurrentSpeech.suspected(single))
        assertFalse(ConcurrentSpeech.suspected(pair(single, stack(250.0))))
    }

    @Test fun separatedPartsAreLeftToTheOwnerGate() {
        assertFalse(ConcurrentSpeech.suspected(stack(113.0) + ShortArray(9600) + stack(201.0)))
    }

    @Test fun audibleIndependentPitchesPersistAcrossTime() {
        val both = pair(stack(127.0, .45), stack(193.0, -.6))
        assertTrue(ConcurrentSpeech.suspected(both))
        assertTrue(ConcurrentSpeech.suspected(ShortArray(both.size) { (both[it] / 4).toShort() }))
    }

    @Test fun aSingleDelayedReflectionDoesNotCountAsASecondVoice() {
        val speaker = stack(157.0, 5.0)
        for (lag in listOf(720, 1331, 1920)) {
            assertFalse(ConcurrentSpeech.suspected(echo(speaker, lag)))
        }
    }

    @Test fun noStateOrVoiceSamplesCarryBetweenRequests() {
        val first = pair(stack(127.0, .45), stack(193.0, -.6))
        val snapshot = first.copyOf()
        val expected = ConcurrentSpeech.suspected(first)
        assertTrue(expected)
        assertArrayEquals(snapshot, first)
        assertFalse(ConcurrentSpeech.suspected(stack(205.0, .75)))
        assertEquals(expected, ConcurrentSpeech.suspected(first))
        assertArrayEquals(snapshot, first)
    }
}
