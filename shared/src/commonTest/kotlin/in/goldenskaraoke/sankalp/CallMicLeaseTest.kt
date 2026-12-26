package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.CallMicLease
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CallMicLeaseTest {
    @Test fun callEndReleasesOnlyTheOwnedMute() {
        val writes = mutableListOf<Boolean>()
        val lease = CallMicLease({ writes.lastOrNull() ?: false }, { writes.add(it) })
        assertTrue(lease.acquire())
        assertTrue(lease.ownsMute)
        assertTrue(lease.release())
        assertFalse(lease.ownsMute)
        assertEquals(listOf(true, false), writes)
    }

    @Test fun repeatedStopAndDestroyAreIdempotent() {
        var muted = false
        var count = 0
        val lease = CallMicLease({ muted }, { muted = it; count++ })
        assertTrue(lease.acquire())
        repeat(4) { assertTrue(lease.release()) }
        assertEquals(2, count)
        assertFalse(muted)
    }

    @Test fun aPreexistingUserMuteIsNeverOverridden() {
        var writes = 0
        val lease = CallMicLease({ true }, { writes++ })
        assertFalse(lease.acquire())
        assertTrue(lease.release())
        assertEquals(0, writes)
    }

    @Test fun unreadableSystemStatePreventsAnswerAndMute() {
        var writes = 0
        val lease = CallMicLease({ error("Permission denied") }, { writes++ })
        assertFalse(lease.acquire())
        assertFalse(lease.ownsMute)
        assertEquals(0, writes)
    }

    @Test fun mutedStateIsCheckedBeforeAnswering() {
        val writes = mutableListOf<Boolean>()
        val lease = CallMicLease({ false }, { writes.add(it) })
        assertFalse(lease.acquire())
        assertEquals(listOf(true, false), writes)
        assertFalse(lease.ownsMute)
    }

    @Test fun muteThatThrowsAfterTakingEffectIsRolledBack() {
        var muted = false
        val lease = CallMicLease({ muted }, {
            muted = it
            if (it) error("Audio service restarted")
        })
        assertFalse(lease.acquire())
        assertFalse(muted)
        assertFalse(lease.ownsMute)
    }

    @Test fun failedReleaseRemainsOwnedForRetry() {
        var muted = false
        var reject = true
        val lease = CallMicLease({ muted }, {
            if (!it && reject) error("Unavailable")
            muted = it
        })
        assertTrue(lease.acquire())
        assertFalse(lease.release())
        assertTrue(lease.ownsMute)
        reject = false
        assertTrue(lease.release())
        assertFalse(muted)
    }

    @Test fun silentReleaseFailureAlsoAllowsRetry() {
        var muted = false
        var reject = true
        val lease = CallMicLease({ muted }, { if (it || !reject) muted = it })
        assertTrue(lease.acquire())
        assertFalse(lease.release())
        reject = false
        assertTrue(lease.release())
        assertFalse(lease.ownsMute)
    }

    @Test fun duplicateIncomingCallbacksCannotAcquireTwice() {
        var muted = false
        var attempts = 0
        val lease = CallMicLease({ muted }, { muted = it; attempts++ })
        assertTrue(lease.acquire())
        assertFalse(lease.acquire())
        assertEquals(1, attempts)
        assertTrue(lease.release())
    }
}
