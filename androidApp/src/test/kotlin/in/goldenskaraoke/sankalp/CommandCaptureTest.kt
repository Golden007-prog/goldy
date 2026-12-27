package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.VoiceTurn
import org.junit.Assert.*
import org.junit.Test

class CommandCaptureTest {
    private val turn = VoiceTurn("owner", 10L, 10_010L)
    private fun state(owner: String = "owner", epoch: Long = 1L, generation: Long = 2L,
                      call: Long? = null, wake: VoiceTurn? = turn, dictation: VoiceTurn? = null,
                      camera: VoiceTurn? = null, cursor: Boolean = false, revision: Long = 0L,
                      privateMode: Boolean = true, filter: Boolean = true, profile: String = "enrolled",
                      phrase: String = "wake3", stop: String = "stop", practice: Boolean = false) =
        CommandCapture(owner, generation, epoch, call, wake, dictation, camera, cursor, revision,
            privateMode, filter, profile, phrase, stop, practice)

    @Test fun preRollIsBoundToTheOriginalAccountInterruptionAndTurn() {
        val initial = state()
        assertTrue(initial.sameAudioContext(state()))
        for (other in listOf(
            state(owner = "guest"), state(epoch = 2), state(generation = 8), state(call = 9),
            state(wake = null), state(wake = VoiceTurn("owner", 10, 10010)), state(dictation = turn),
            state(camera = turn), state(cursor = true), state(profile = "new"), state(filter = false),
            state(phrase = "changed"), state(stop = "changed"), state(practice = true)
        )) {
            assertFalse(initial.sameAudioContext(other))
            assertFalse(other.sameAudioContext(initial))
        }
        assertFalse(state(cursor = true).sameAudioContext(state(cursor = true, revision = 2)))
    }

    @Test fun aReplacementCandidateIsRestrictedToAnOrdinaryFollowUp() {
        assertTrue(state().canReplaceWake(11))
        assertFalse(state().canReplaceWake(9))
        assertFalse(state().canReplaceWake(10010))
        for (other in listOf(
            state(wake = null), state(owner = "guest"), state(call = 9), state(dictation = turn),
            state(camera = turn), state(cursor = true), state(practice = true)
        )) assertFalse(other.canReplaceWake(11))
    }

    private fun CommandCapture.permits(other: CommandCapture = this, start: Long = 30, end: Long = 500,
                now: Long = 501, dispatch: Boolean = false, available: Boolean = true,
                preview: Boolean = false, cursor: Boolean = false) =
        canProceed(other, start, end, now, dispatch, available, preview, cursor)

    @Test fun recheckEveryBoundaryEvenIfAnInterruptionAlreadyEnded() {
        for (dispatch in listOf(false, true)) {
            assertTrue(state().permits(state(), dispatch = dispatch))
            for (changed in listOf(
                state(owner = ""), state(owner = "guest"), state(generation = 3), state(epoch = 2),
                state(profile = ""), state(profile = "re-enrolled"), state(privateMode = false),
                state(filter = false), state(phrase = "new"), state(stop = "new"), state(call = 99),
                state(wake = null), state(wake = VoiceTurn("owner", 10, 10010)), state(dictation = turn),
                state(camera = turn)
            )) assertFalse(state().permits(changed, dispatch = dispatch))
            assertFalse(state().permits(dispatch = dispatch, available = false))
        }
    }

    @Test fun lateOrImpossibleTimestampsFailEvenForAnOwner() {
        val request = state()
        assertTrue(request.permits(now = 4000))
        assertFalse(request.permits(now = 4001))
        assertTrue(request.permits(now = 8500, dispatch = true))
        assertFalse(request.permits(now = 8501, dispatch = true))
        assertFalse(request.permits(now = 499))
        assertFalse(request.permits(start = 501))
        assertFalse(request.permits(start = 9))
        assertFalse(request.permits(end = 9900, now = 10010, dispatch = true))
        assertFalse(state(wake = null).permits(end = 16000, now = 16001))
    }

    @Test fun aNewWakeCannotAdoptWaitingAudioOrDedicateSomeoneElsesTurn() {
        assertFalse(state(wake = null).permits(state()))
        assertFalse(state(wake = VoiceTurn("guest", 10, 10010)).permits())
        assertFalse(state(wake = null, dictation = turn).permits(state()))
        assertFalse(state(call = 1, wake = null).permits(state(call = 2, wake = null)))
        assertFalse(state(call = 1).permits())
    }

    @Test fun cameraAndDictationNeverBecomeRegularCommands() {
        val camera = state(wake = null, camera = turn)
        val dictation = state(wake = null, dictation = turn)
        assertTrue(camera.permits(preview = true))
        assertFalse(camera.permits(preview = false))
        assertTrue(dictation.permits())
        assertFalse(camera.permits(dictation, preview = true))
        assertFalse(dictation.permits(state(wake = null)))
    }

    @Test fun pointerHandoffInvalidatesInFlightAudio() {
        val clip = state(cursor = true)
        assertTrue(clip.permits(cursor = true))
        assertFalse(clip.permits(cursor = false))
        assertFalse(clip.permits(state(cursor = true, revision = 1), cursor = true, dispatch = true))
        assertFalse(state(cursor = true, wake = null).permits(cursor = true))
    }

    @Test fun repeatedExactPcmCannotBeSubmittedAgainWithDifferentPadding() {
        val recent = RecentCommands()
        val pcm = byteArrayOf(1, 2, 3, 4)
        assertFalse(recent.claim(ByteArray(64), 0))
        assertTrue(recent.claim(ByteArray(44) + pcm, 1))
        assertFalse(recent.claim(ByteArray(48) + pcm + ByteArray(2), 2))
        assertTrue(recent.claim(ByteArray(44) + pcm.reversedArray(), 3))
        assertTrue(recent.claim(ByteArray(44) + pcm, 30_002))
        recent.clear()
        assertTrue(recent.claim(ByteArray(44) + pcm, 30_003))
    }
}
