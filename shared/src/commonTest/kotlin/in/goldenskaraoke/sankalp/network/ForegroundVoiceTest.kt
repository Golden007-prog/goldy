package `in`.goldenskaraoke.sankalp.network

import `in`.goldenskaraoke.sankalp.ui.EnrollmentTake
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ForegroundVoiceTest {
    @Test fun socketWaitCannotRenewAnExpiredOrInterruptedCapture() {
        var ready = true
        val audio = ByteArray(32) { 3 }
        val submission = PracticeTurn.Submission(audio) { ready }
        ready = false
        assertFalse(submission.send { error("Sent stale recording") })
        assertTrue(audio.all { it == 0.toByte() })
        ready = true
        assertFalse(submission.send { error("Replayed stale recording") })
        assertFalse(submission.acceptReply())
    }

    @Test fun cancellationInTheSocketQueueWipesPcmAndPreventsDelivery() {
        val audio = ByteArray(32) { 3 }
        val submission = PracticeTurn.Submission(audio) { true }
        submission.wipe()
        assertTrue(audio.all { it == 0.toByte() })
        assertFalse(submission.send { error("Sent after Stop") })
        assertFalse(submission.acceptReply())
    }

    @Test fun verifiedPracticeAudioAndReplyAreBothSingleUse() {
        val audio = ByteArray(30) { 33 }
        val checks = mutableListOf<Boolean>()
        val submission = PracticeTurn.Submission(audio) { checks += it; true }
        assertFalse(submission.acceptReply())
        assertTrue(submission.send { outgoing -> outgoing !== audio && outgoing.contentEquals(audio) })
        assertTrue(audio.all { it == 0.toByte() })
        assertFalse(submission.send { error("Duplicate send") })
        assertTrue(submission.acceptReply())
        assertFalse(submission.acceptReply())
        assertEquals(listOf(false, true), checks)
    }

    @Test fun staleRepliesAndRejectedWritesAreNeverReplayed() {
        val audio = ByteArray(30) { 33 }
        val late = PracticeTurn.Submission(audio.copyOf()) { dispatch -> !dispatch }
        assertTrue(late.send { true })
        assertFalse(late.acceptReply())
        var unsent: ByteArray? = null
        val failed = PracticeTurn.Submission(audio) { true }
        assertFalse(failed.send { unsent = it; false })
        assertTrue(unsent!!.all { it == 0.toByte() } && audio.all { it == 0.toByte() })
        assertFalse(failed.acceptReply())
        assertFalse(failed.send { error("Duplicate send") })
    }

    @Test fun enrollmentRequiresTheOriginalAccountLanguageAndExplicitConsentAtEachBoundary() {
        for (share in listOf(false, true)) {
            val take = EnrollmentTake("a", "hi-IN", share, 10L)
            for (saved in listOf(false, true)) {
                val epoch = if (saved) 11L else 10L
                assertTrue(take.current("a", "hi-IN", share, true, epoch, saved))
                assertFalse(take.current("b", "hi-IN", share, true, epoch, saved))
                assertFalse(take.current("a", "bn-IN", share, true, epoch, saved))
                assertFalse(take.current("a", "hi-IN", !share, true, epoch, saved))
                assertFalse(take.current("a", "hi-IN", share, false, epoch, saved))
                assertFalse(take.current("a", "hi-IN", share, true, epoch + 1L, saved))
                assertFalse(take.current("a", "hi-IN", share, true, epoch - 1L, saved))
            }
        }
    }
}
