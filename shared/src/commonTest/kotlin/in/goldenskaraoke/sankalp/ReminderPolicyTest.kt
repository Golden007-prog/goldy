package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.ReminderPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPolicyTest {
    @Test fun oneMinuteLastsSixtySeconds() = assertEquals(62_500L, ReminderPolicy.triggerAt(2500, 1))
    @Test fun thirtyMinutesAreNotCapped() = assertEquals(1_800_123L, ReminderPolicy.triggerAt(123, 30))
    @Test fun nextDayUsesLongArithmetic() = assertEquals(4_086_400_000L, ReminderPolicy.triggerAt(4_000_000_000, 1440))
    @Test fun noElapsedClockOverflow() = assertNull(ReminderPolicy.triggerAt(Long.MAX_VALUE, 1))
    @Test fun negativeDelaysRejected() = assertNull(ReminderPolicy.triggerAt(0, -2))
    @Test fun immediateNoteHasNoAlarm() = assertNull(ReminderPolicy.triggerAt(123, 0))
    @Test fun sameOwnerCanReceive() = assertTrue(ReminderPolicy.canDeliver("A", "A"))
    @Test fun switchedOwnerCannotReceive() = assertFalse(ReminderPolicy.canDeliver("A", "B"))
    @Test fun signedOutUserCannotReceive() = assertFalse(ReminderPolicy.canDeliver("A", null))
    @Test fun missingOwnerCannotReceive() = assertFalse(ReminderPolicy.canDeliver("", ""))
    @Test fun otpNotPersistedAsReminder() = assertFalse(ReminderPolicy.safeText("Bank OTP 456123"))
    @Test fun numericOnlyNoteNotStored() = assertFalse(ReminderPolicy.safeText("１２３４５６"))
    @Test fun legitimateNumberInReadingReminder() = assertTrue(ReminderPolicy.safeText("Read 15 pages"))
}
