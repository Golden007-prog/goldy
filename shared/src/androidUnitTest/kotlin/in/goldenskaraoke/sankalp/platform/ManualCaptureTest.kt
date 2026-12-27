package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.VoiceTrial
import `in`.goldenskaraoke.sankalp.phrase
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ManualCaptureTest {
    private val clip = ByteArray(3200) { (it + 17).toByte() }

    @Test fun neitherGenericStopNorAnotherAttemptCanRetrieveTrialAudio() {
        val token = Any()
        val capture = ManualCapture(token, 11)
        assertTrue(capture.append(clip, 1600))
        assertNull(capture.finish(null, 11, true))
        assertNull(capture.finish(Any(), 11, true))
        assertTrue(capture.append(clip.copyOfRange(1600, 3200), 1600))
        assertContentEquals(clip, capture.finish(token, 11, true))
        assertFalse(capture.append(clip, 3200))
        assertNull(capture.finish(token, 11, true))
    }

    @Test fun genericManualCaptureKeepsTheOriginalSamplesAndIsOneShot() {
        val capture = ManualCapture(null, 27)
        assertTrue(capture.append(clip, clip.size))
        assertNull(capture.finish(Any(), 27, true))
        capture.stopReading()
        assertFalse(capture.append(clip, 3200))
        assertContentEquals(clip, capture.finish(null, 27, true))
        assertNull(capture.finish(null, 27, true))
    }

    @Test fun interruptedStaleCancelledAndUnjoinedReadersNeverReturnPartialAudio() {
        for (token in listOf(Any(), null)) {
            for (scenario in 0..3) {
                val capture = ManualCapture(token, 10)
                assertTrue(capture.append(clip, clip.size))
                when (scenario) {
                    0 -> capture.interrupt()
                    1 -> assertNull(capture.finish(token, 11, true))
                    2 -> assertNull(capture.finish(token, 10, false))
                    3 -> assertFalse(capture.append(clip, -1))
                }
                assertNull(capture.finish(token, 10, true))
                assertFalse(capture.append(clip, clip.size))
            }
        }
    }

    @Test fun invalidReadsAndOverrunsDiscardInsteadOfTruncating() {
        for (length in listOf(-1, 0, 17, 3201, 3202)) {
            val token = Any()
            val capture = ManualCapture(token, 7)
            assertTrue(capture.append(clip, clip.size))
            assertFalse(capture.append(clip, length))
            assertNull(capture.finish(token, 7, true))
        }
        val token = Any()
        val capture = ManualCapture(token, 7)
        repeat(90) { assertTrue(capture.append(clip, clip.size)) }
        assertFalse(capture.append(clip, 2))
        assertNull(capture.finish(token, 7, true))
    }

    @Test fun cancelBeforeOrDuringInferenceErasesTheClipAndPublishesNoVerdict() = runBlocking {
        for (before in listOf(true, false)) {
            var verdict: VoiceTrial.Result? = null
            val wav = phrase()
            var called = false
            lateinit var job: Job
            val recording = VoiceTrial.Recording(
                current = { true },
                finish = { if (before) job.cancel(); wav },
                cancel = {},
                matchWake = { error("Wrong path") },
                matchCommand = { _, _ ->
                    called = true
                    job.cancel()
                    true
                }
            )
            job = launch(start = CoroutineStart.LAZY) {
                verdict = recording.evaluate(false, "") { true }
            }
            job.start()
            job.join()
            assertTrue(job.isCancelled)
            assertEquals(!before, called)
            assertNull(verdict)
            assertTrue(wav.all { it == 0.toByte() })
        }
    }

    @Test fun anInterruptedTakeHasNoFallbackPath() = runBlocking {
        val recording = VoiceTrial.Recording(
            current = { true },
            finish = { null },
            cancel = {},
            matchWake = { error("Lost recording") },
            matchCommand = { _, _ -> error("Lost recording") }
        )
        assertEquals(VoiceTrial.Result.INTERRUPTED, recording.evaluate(false, "") { true })
    }
}
