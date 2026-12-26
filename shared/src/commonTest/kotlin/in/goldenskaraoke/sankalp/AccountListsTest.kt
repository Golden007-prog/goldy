package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.model.FamilyContact
import `in`.goldenskaraoke.sankalp.model.SocialBufferItem
import `in`.goldenskaraoke.sankalp.ui.AccountList
import `in`.goldenskaraoke.sankalp.ui.ReminderSlot
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccountListsTest {
    private val data = mutableMapOf<String, String>()
    private fun read(key: String, default: String) = data[key] ?: default
    private fun write(key: String, value: String) { data[key] = value }
    private fun contacts(owner: String) = AccountList("family", owner, FamilyContact.serializer(), ::read, ::write)
    private fun posts() = AccountList("posts", "a", SocialBufferItem.serializer(), ::read, ::write)
    private val contact = FamilyContact("id", "माँ", "Family", "00", "hi-IN", lastCalledNote = "")

    @Test fun newAccountsHaveNoDemoContacts() {
        assertTrue(contacts("a").isEmpty())
        assertTrue(data.isEmpty())
    }

    @Test fun familyContactPersistsEvenIfTheTabClosesAtOnce() {
        contacts("a").add(0, contact)
        assertEquals(contact, contacts("a").single())
    }

    @Test fun previousAccountIsNotVisibleAfterSignIn() {
        contacts("a").add(0, contact)
        assertTrue(contacts("b").isEmpty())
        assertTrue(contacts("").isEmpty())
    }

    @Test fun changingOnboardingContactSurvivesRestart() {
        val list = contacts("a")
        list.add(contact)
        list.removeAll { it.name == contact.name }
        list.add(0, contact.copy(phone = "01"))
        assertEquals("01", contacts("a").single().phone)
    }

    @Test fun corruptDataIsPreservedOnRecovery() {
        data["life_family_v1_a"] = "invalid"
        val recovered = contacts("a")
        assertTrue(recovered.isEmpty())
        recovered.add(contact)
        assertEquals("invalid", data["life_family_v1_a_backup"])
        assertEquals(contact, contacts("a").single())
    }

    @Test fun queuedPostsCanBeMarkedAsPostedWithoutLosingText() {
        val item = SocialBufferItem("ps-1", "X", "My draft", "2027-01-01", "scheduled")
        posts().add(item)
        posts()[0] = item.copy(status = "published")
        assertEquals(item.copy(status = "published"), posts().single())
    }

    @Test fun eveningReminderUsesLocalWallClock() {
        val now = Instant.parse("2026-12-25T14:10:00Z")
        val plan = ReminderSlot.EveningGreeting.plan(now, TimeZone.of("Asia/Kolkata"))
        assertEquals("2026-12-25 · 20:30", plan.label)
        assertEquals(50, plan.delayMinutes)
    }

    @Test fun elapsedEveningReminderMovesToTheNextDay() {
        val now = Instant.parse("2026-12-31T20:00:00Z")
        val plan = ReminderSlot.EveningPost.plan(now, TimeZone.UTC)
        assertEquals("2027-01-01 · 18:30", plan.label)
        assertEquals(1350, plan.delayMinutes)
    }

    @Test fun sundayReminderDoesNotUseAnElapsedSlotToday() {
        val now = Instant.parse("2026-12-27T09:00:00Z")
        val plan = ReminderSlot.SundayGreeting.plan(now, TimeZone.UTC)
        assertEquals(7 * 24 * 60, plan.delayMinutes)
    }

    @Test fun thursdayReminderUsesTheNearestFutureThursday() {
        val now = Instant.parse("2026-12-29T11:00:00Z")
        val plan = ReminderSlot.ThursdayPost.plan(now, TimeZone.UTC)
        assertEquals("2026-12-31 · 12:30", plan.label)
        assertEquals(2 * 24 * 60 + 90, plan.delayMinutes)
    }

    @Test fun tomorrowReminderHonoursAnOvernightDstTransition() {
        val now = Instant.parse("2026-03-28T09:00:00Z")
        val plan = ReminderSlot.TomorrowPost.plan(now, TimeZone.of("Europe/London"))
        assertEquals(23 * 60, plan.delayMinutes)
    }

    @Test fun subMinuteGapRoundsUpToPreventEarlyReminder() {
        val now = Instant.parse("2026-12-31T18:29:50Z")
        assertEquals(1, ReminderSlot.EveningPost.plan(now, TimeZone.UTC).delayMinutes)
    }
}
