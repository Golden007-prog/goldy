package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.ReminderPolicy
import `in`.goldenskaraoke.sankalp.ui.FamilyCallPlan
import `in`.goldenskaraoke.sankalp.ui.appointmentId
import `in`.goldenskaraoke.sankalp.ui.nextAppointmentId
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.*

class AppointmentPolicyTest {
    private val now = Instant.parse("2026-12-28T08:45:30Z") // Monday
    private fun clock(text: String) = ReminderPolicy.clockRequest(text, now, TimeZone.UTC)

    @Test fun customAppointmentHonorsTomorrowAndTime() {
        assertEquals("call the dentist" to 2055, clock("call the dentist tomorrow at 7 pm"))
    }

    @Test fun customAppointmentUsesTheNextAvailableHour() {
        assertEquals("water plants" to 15, clock("water plants at 09:00"))
        assertEquals("water plants" to 1395, clock("water plants at 8 am"))
    }

    @Test fun calendarReminderDoesNotInheritSecondsFromVoiceCommand() {
        val result = assertNotNull(ReminderPolicy.clockAppointment("read a book today at 09:30", now, TimeZone.UTC))
        assertEquals(Instant.parse("2026-12-28T09:30:00Z").toEpochMilliseconds(), result.second.dueAtMillis)
    }

    @Test fun todayIsNeverSilentlyChangedToTomorrow() {
        assertNull(clock("call the dentist today at 8 am"))
        assertEquals("call the dentist" to 45, clock("call the dentist today at 09:30"))
    }

    @Test fun weekdayRollsForwardAfterTheClockHasPassed() {
        assertEquals("collect supplies" to 10035, clock("collect supplies on monday at 08:00"))
        assertEquals("collect supplies" to 1395, clock("collect supplies tuesday at 8 am"))
    }

    @Test fun correctNoonAndMidnight() {
        assertEquals(195, clock("call dentist at 12 pm")?.second)
        assertEquals(915, clock("call dentist at 12 am")?.second)
    }

    @Test fun oneHourDstSkipDoesNotCreateANonexistentTime() {
        val london = TimeZone.of("Europe/London")
        val saturday = Instant.parse("2026-03-28T10:00:00Z")
        assertNull(ReminderPolicy.clockRequest("walk tomorrow at 01:30", saturday, london))
    }

    @Test fun unresolvedOrRepeatedDatesAreNotDefaulted() {
        for (request in listOf("call the dentist tomorrow", "call the dentist at 7 pm tomorrow",
            "call the dentist today tomorrow at 8 pm", "phone today at 8 pm at 9 pm", "run weekly at 9 am",
            "visit on 2026-12-30 at 8 pm", "tomorrow at 8 pm", "call at 18:00 pm", "call at 29:71")) {
            assertNull(clock(request), request)
        }
    }

    @Test fun invalidOrIncompleteReminderNeverBecomesAFifteenMinuteAlert() {
        for (request in listOf("visit the dentist tomorrow", "visit the dentist next week",
            "book tickets at 28:99", "check on friday", "stretch tomorrow in 10 minutes")) {
            assertFalse(BasicActions90kEngine.parseBasicIntent("remind me to $request") is BasicVoiceIntent.CreateReminderOrNote)
        }
    }

    @Test fun actualParserAcceptsTomorrowInsteadOfDefaultingToFifteenMinutes() {
        val action = assertIs<BasicVoiceIntent.CreateReminderOrNote>(
            BasicActions90kEngine.parseBasicIntent("remind me to call the dentist tomorrow at 7 pm")
        )
        assertEquals("call the dentist", action.title)
        assertTrue(action.delayMinutes > 15)
        assertFalse(action.isCalendar)
    }

    @Test fun ordinaryRelativeReminderRetainsItsMinutes() {
        val reminder = assertIs<BasicVoiceIntent.CreateReminderOrNote>(
            BasicActions90kEngine.parseBasicIntent("remind me to take a break in 25 minutes")
        )
        assertEquals(25, reminder.delayMinutes)
    }

    @Test fun newQueueItemsHaveStableIdsOutsideTheRoutineRange() {
        val first = assertNotNull(nextAppointmentId(""))
        val second = assertNotNull(nextAppointmentId(first.toString()))
        assertTrue(first > 4_000_000)
        assertEquals(first + 1, second)
        assertEquals(first, appointmentId("alert-$first"))
        assertEquals(second, appointmentId("alert-$second"))
    }

    @Test fun invalidOrExhaustedIdsAreNeverReused() {
        assertNull(nextAppointmentId("oops"))
        assertNull(nextAppointmentId(Int.MAX_VALUE.toString()))
        assertNull(appointmentId("alert-10000"))
        assertNull(appointmentId("gr-10000002"))
        assertNull(appointmentId("ps-1775678234333"))
    }

    @Test fun oldCallRecordsLoadWithoutInventingAnAlert() {
        val call = Json.decodeFromString<FamilyCallPlan>("""{"phone":"00","due":"2027-01-02 · 18:00"}""")
        assertNull(call.reminderId)
        val updated = call.copy(reminderId = 10_000_009)
        assertEquals(updated, Json.decodeFromString<FamilyCallPlan>(Json.encodeToString(updated)))
    }

    @Test fun deliveryRequiresTheActiveOwnerAndCurrentRevision() {
        assertTrue(ReminderPolicy.isCurrent("a", "a", "current", "current"))
        assertFalse(ReminderPolicy.isCurrent("a", "b", "current", "current"))
        assertFalse(ReminderPolicy.isCurrent("a", null, "current", "current"))
        assertFalse(ReminderPolicy.isCurrent("a", "a", "new", "replaced"))
        assertFalse(ReminderPolicy.isCurrent("a", "a", null, "canceled"))
        assertFalse(ReminderPolicy.isCurrent("a", "a", "", ""))
    }

    @Test fun safeLifePromptsAndSpeechRemainAvailable() {
        assertTrue(ReminderPolicy.cloudSafe("chapter", "Read ten pages every evening."))
        assertTrue(ReminderPolicy.cloudSafe("My laptop", "Compare prices", ""))
        assertTrue(ReminderPolicy.cloudSafe("Finance", "Review the report", "Book club"))
    }

    @Test fun unsafeInputOrSpokenOutputSuppressesTheEntireRequest() {
        assertFalse(ReminderPolicy.cloudSafe("term", "My bank OTP is 654321"))
        assertFalse(ReminderPolicy.cloudSafe("ordinary item", "१२३४५६"))
        assertFalse(ReminderPolicy.cloudSafe("List", "Please send your PIN"))
        assertFalse(ReminderPolicy.cloudSafe("Preview", "ओटीपी १२३४"))
        assertFalse(ReminderPolicy.cloudSafe("", ""))
    }
}
