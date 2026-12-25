package `in`.goldenskaraoke.sankalp

import android.telecom.Call
import android.telecom.CallScreeningService

object CallRelayState {
    @Volatile
    var busyRelayArmed: Boolean = true

    @Volatile
    var activeBusyReason: String = "In a meeting right now — I will call you back shortly."

    @Volatile
    var lastCallerHandle: String? = null
}

/**
 * Flagship Engine C (W-0750 / W-0752): Android 10-15 CallScreeningService.
 * Never silently drops or rejects incoming calls; instead glides up the frosted
 * Goldy Ambient Busy-Relay capsule over the incoming call so the user can tap or
 * whisper a reason and let Goldy speak courteously in the caller's detected language.
 */
class GoldyCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(callDetails, response)

        if (!CallRelayState.busyRelayArmed) return
        val handle = callDetails.handle?.schemeSpecificPart?.takeLast(14).orEmpty()
        CallRelayState.lastCallerHandle = handle.ifBlank { "Incoming Caller" }
        SkydiveOverlayService.instance?.presentIncomingCallRelaySheet(
            callerLabel = CallRelayState.lastCallerHandle ?: "Incoming Caller",
            busyHint = CallRelayState.activeBusyReason
        )
    }
}
