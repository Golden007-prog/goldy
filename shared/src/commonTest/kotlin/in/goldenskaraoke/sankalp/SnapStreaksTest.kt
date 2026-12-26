package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlinx.datetime.*
import kotlin.test.*

class SnapStreaksTest {
    private val day = LocalDate.parse("2027-01-31")
    private val nextDay = LocalDate.parse("2027-02-01")
    private val third = LocalDate.parse("2027-02-02")
    private val first = SnapStreak(SnapList.FIRST, "Cousin")
    private val list = SnapList().putName(first.nickname)!!

    @Test fun openAndShutterAreDistinctWholeRequests() {
        for (text in listOf("open Snapchat", "Snapchat kholo", "Open Snapchat camera", "স্ন্যাপচ্যাট খোলো")) {
            assertEquals(SnapRequest.Launch, SnapRequest.parse("Hey Goldy, $text"), text)
        }
        for (text in listOf("click a photo in Snapchat", "take one picture on snapchat", "open Snapchat and take a photo",
            "take a Snapchat photo", "Snapchat kholo photo lo", "Snapchat kholo, photo lo", "Snapchat pe photo kheecho",
            "स्नैपचैट पर फोटो लो", "স্ন্যাপচ্যাটে ছবি তোলো")) {
            assertEquals(SnapRequest.Photo, SnapRequest.parse("Hey Goldy, $text!"), text)
        }
    }

    @Test fun previewSaveIsAnIndependentRequest() {
        for (text in listOf("Save this snap", "save the Snapchat preview", "Snapchat photo save karo")) {
            assertEquals(SnapRequest.Save, SnapRequest.parse(text))
        }
        for (text in listOf("save", "save picture", "save my photo", "open snapchat then save", "snapchat screenshot",
            "what is Snapchat", "don't take a photo in snapchat", "type save this snap", "copy save this snap")) {
            assertNull(SnapRequest.parse(text), text)
        }
    }

    @Test fun noCommandCanCombineCaptureWithSendingOrPrivateActions() {
        for (text in listOf("send this snap", "post on Snapchat", "share a snap", "click a photo in Snapchat and send it",
            "take a Snapchat photo, click checkout", "save this snap and tap pay", "Goldy stop, take a Snapchat photo",
            "Snapchat kholo photo lo and enter OTP 1234", "send a snap to a friend")) {
            val result = SnapRequest.parse(text)
            assertTrue(result == null || result == SnapRequest.Manual, text)
        }
        assertEquals(SnapRequest.Manual, SnapRequest.parse("send this snap"))
        assertEquals(SnapRequest.Streaks, SnapRequest.parse("Show my Snapchat streaks"))
    }

    @Test fun privateNamesStayShortAndUnique() {
        assertNull(SnapList.cleanName("  "))
        assertNull(SnapList.cleanName("contact@example.com"))
        assertNull(SnapList.cleanName("OTP"))
        assertNull(SnapList.cleanName("A\u200bB"))
        assertNull(SnapList.cleanName("कूट १२३४"))
        assertNull(SnapList.cleanName("a".repeat(29)))
        assertEquals("My Cousin", SnapList.cleanName(" My   Cousin "))
        assertEquals("দিদি", SnapList.cleanName("দিদি"))
        assertEquals("दीदी", SnapList.cleanName("दीदी"))
        assertNull(list.putName("COUSIN"))
        val changed = assertNotNull(list.putName("School friend", first.id))
        assertEquals(first.id, changed.people.single().id)
        assertNull(changed.putName("Other", first.id + 1))
        val replacement = changed.remove(first.id).putName("Cousin")!!
        assertNotEquals(first.id, replacement.people.single().id)
    }

    @Test fun markIsIdempotentAcrossMidnightAndUndoRestoresYesterday() {
        assertTrue(first.due(day))
        val a = first.mark(day, TimeZone.UTC)
        assertEquals(a, a.mark(day, TimeZone.UTC))
        assertTrue(a.kept(day))
        assertFalse(a.due(day))
        assertEquals(1, a.count(nextDay))
        assertTrue(a.due(nextDay))
        val b = a.mark(nextDay, TimeZone.UTC)
        assertEquals(2, b.count(nextDay))
        assertEquals(a, b.undo(nextDay))
        assertEquals(b, b.undo(day))
        assertEquals(b, b.mark(day, TimeZone.UTC))
        assertEquals(first, a.undo(day))
    }

    @Test fun missedDayStartsANewLocalCount() {
        val old = first.mark(day, TimeZone.UTC)
        assertEquals(0, old.count(third))
        val restart = old.mark(third, TimeZone.UTC)
        assertEquals(1, restart.count(third))
        assertEquals(old, restart.undo(third))
    }

    @Test fun remindersAreOneTimeAndWallClockBased() {
        val now = Instant.parse("2027-01-31T18:45:00Z")
        val india = TimeZone.of("Asia/Kolkata")
        val late = assertNotNull(SnapList.reminder("20:00", now, india))
        assertEquals(nextDay, late.date)
        assertEquals(LocalTime(20, 0), late.time)
        assertEquals(third, SnapList.reminder("00:01", now, india)?.date)
        for (bad in listOf("8 pm", "19:60", "24:00", "9:00", "00:00:00")) {
            assertNull(SnapList.reminder(bad, now, india))
        }
        val change = Instant.parse("2027-03-28T00:00:00Z")
        assertNull(SnapList.reminder("01:30", change, TimeZone.of("Europe/London")))
        assertFalse((SnapList.ALERT_BODY + SnapList.ALERT_TITLE).contains(first.nickname))
    }

    @Test fun markingOnlyClearsSameDayReminders() {
        val at = Instant.parse("2027-02-01T03:00:00Z")
        val entry = first.copy(reminderAt = at.toEpochMilliseconds())
        assertEquals(at.toEpochMilliseconds(), entry.mark(day, TimeZone.UTC).reminderAt)
        assertNull(entry.mark(nextDay, TimeZone.UTC).reminderAt)
        assertNull(entry.reminder(at))
    }

    @Test fun ownerChangesCannotLeakDataOrReplaceANewerEdit() {
        val data = mutableMapOf("auth_user_id" to "ownerA")
        fun store(owner: String) = SnapListStore(owner,
            { key, fallback -> data[key] ?: fallback }, { key, value -> data[key] = value })
        val original = store("ownerA")
        assertTrue(original.save(SnapList(), list))
        assertEquals(list, store("ownerA").load())
        assertFalse(original.save(SnapList(), list.remove(first.id)))
        data["auth_user_id"] = "ownerB"
        assertNull(original.load())
        assertFalse(original.save(list, list.remove(first.id)))
        assertEquals(SnapList(), store("ownerB").load())
        assertNull(original.remind(list, first.id, 1000L) { _, _ -> error("Wrong owner") })
        data["auth_user_id"] = "ownerA"
        assertEquals(list, original.load())
    }

    @Test fun aRejectedAlertPreservesTheOldOne() {
        val data = mutableMapOf("auth_user_id" to "one")
        val store = SnapListStore("one", { key, fallback -> data[key] ?: fallback }, { key, value -> data[key] = value })
        assertTrue(store.save(SnapList(), list))
        val armed = assertNotNull(store.remind(list, first.id, 24000L) { id, due -> id == first.id && due == 24000L })
        assertNull(store.remind(armed, first.id, 48000L) { _, _ -> false })
        assertEquals(armed, store.load())
        assertNull(store.remind(armed, first.id + 5, 58000L) { _, _ -> error("Unexpected scheduling") })
    }

    @Test fun damagedStateCannotBeSilentlyOverwritten() {
        val store = SnapListStore("one", { key, _ -> if (key == "auth_user_id") "one" else "{invalid" },
            { _, _ -> error("Must not replace a damaged list") })
        assertNull(store.load())
        assertFalse(store.save(SnapList(), list))
        assertFalse(SnapList(next = SnapList.FIRST, people = listOf(first)).valid())
        assertFalse(SnapList(next = first.id + 1, people = listOf(first, first)).valid())
    }
}
