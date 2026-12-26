package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.ui.customReminder
import `in`.goldenskaraoke.sankalp.ui.familyPhone
import `in`.goldenskaraoke.sankalp.ui.queueDraft
import `in`.goldenskaraoke.sankalp.ui.shareableDraft
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.*

class GoalQueueTest {
    private val now = Instant.parse("2026-12-25T14:00:30Z")
    private val india = TimeZone.of("Asia/Kolkata")

    @Test fun customLocalTimeRoundsUpToTheSelectedMinute() {
        val plan = assertNotNull(customReminder("2026-12-25", "20:00", now, india))
        assertEquals(30, plan.delayMinutes)
        assertEquals("2026-12-25 · 20:00", plan.label)
    }

    @Test fun elapsedCustomTimeCannotSilentlyRollToTomorrow() {
        assertNull(customReminder("2026-12-25", "19:30", now, india))
    }

    @Test fun userMustCorrectAnInvalidCalendarDate() {
        assertNull(customReminder("2027-02-29", "13:00", now, india))
        assertNull(customReminder("2027-02-28", "25:00", now, india))
    }

    @Test fun aSkippedDstTimeIsRejected() {
        val london = TimeZone.of("Europe/London")
        assertNull(customReminder("2027-03-28", "01:15", now, london))
    }

    @Test fun postIdeaNeedsNoNetworkOrSchedule() {
        val draft = assertNotNull(queueDraft("draft", listOf("LinkedIn", "X"), " Hello! ", null))
        assertEquals("idea", draft.status)
        assertEquals("Hello!", draft.content)
        assertTrue(draft.scheduledSlot.isBlank())
    }

    @Test fun queuedTextRetainsItsTimeAndRequiresReview() {
        val due = assertNotNull(customReminder("2027-02-14", "08:15", now, india))
        val post = assertNotNull(queueDraft("post", listOf("X", "X"), "Done for today.", due))
        assertEquals("X", post.platforms)
        assertEquals("scheduled", post.status)
        assertEquals(due.label, post.scheduledSlot)
    }

    @Test fun blankOrSensitiveDraftsAreNeverQueued() {
        for (text in listOf(" ", "OTP 1234", "बैंक ओटीपी १२३४५६")) {
            assertFalse(shareableDraft(text))
            assertNull(queueDraft("draft", listOf("LinkedIn"), text, null))
        }
    }

    @Test fun nativeContactDigitsAreNormalizedBeforeStorage() {
        assertEquals("+919876543210", familyPhone("+९१ ९८७६५४३२१०"))
        assertNull(familyPhone("112"))
        assertNull(familyPhone("12345-12345;112"))
    }
}
