package `in`.goldenskaraoke.sankalp.ui

import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlin.time.TimeSource

/** One foreground capture. Finishing a recording cannot renew a previous clip's age. */
internal class ManualCommand(private val bridge: PlatformBridge) {
    private val owner = bridge.getLocalPref("auth_user_id")
    private val epoch = bridge.voiceInterruptionEpoch()
    private var ended = false
    private var timer = TimeSource.Monotonic.markNow()
    private var revision = CursorControls.revision

    fun finish() {
        if (ended) return
        ended = true
        timer = TimeSource.Monotonic.markNow()
        // The physical Finish press itself yields the pointer. Only subsequent changes matter.
        revision = CursorControls.revision
    }

    fun current(dispatch: Boolean = false, transcript: String = ""): Boolean =
        ended && owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id") &&
            timer.elapsedNow().inWholeMilliseconds in 0L..(if (dispatch) 8_000L else 3_500L) &&
            (!bridge.isAndroid || (epoch == bridge.voiceInterruptionEpoch() && bridge.canUseManualCommand() &&
                bridge.isOwnerVoiceLockEnabled() && bridge.isOwnerVoiceEnrolled() &&
                (revision == CursorControls.revision || !CursorControls.recognizes(transcript))))
}
