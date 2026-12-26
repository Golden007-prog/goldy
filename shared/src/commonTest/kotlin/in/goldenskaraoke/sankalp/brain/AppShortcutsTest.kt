package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppShortcutsTest {
    private val now = Instant.parse("2026-12-31T13:00:00Z")
    private val india = TimeZone.of("Asia/Kolkata")
    private val today = now.toLocalDateTime(india).date

    @Test fun everyShortcutHasAUniqueReviewDestination() {
        val keys = mutableSetOf<String>()
        for (action in AppShortcut.entries) {
            val result = assertNotNull(AppShortcuts.plan(
                action, action.hint, day = today, start = "19:00", now = now, zone = india
            ), action.name)
            assertEquals(action.publicLink, result.url != null)
            assertEquals(action, result.action)
            val destination = result.url ?: action.packageName ?: action.name
            assertTrue(keys.add(destination), action.name)
        }
        assertEquals(36, keys.size)
        assertEquals(AppShortcut.entries.toSet(), AppShortcuts.search("", true).toSet())
    }

    @Test fun searchMatchesAppsActionsAndGroupsWithoutSubmittingAnything() {
        assertEquals(setOf(AppShortcut.WhatsApp, AppShortcut.Business), AppShortcuts.search("whatsapp", true).toSet())
        assertEquals(AppShortcut.Forecast, AppShortcuts.search("Weather city", true).single())
        assertEquals(AppShortcut.Agenda, AppShortcuts.search("calendar date", true).single())
        assertTrue(AppShortcuts.search("video", true, ShortcutGroup.Study).isEmpty())
        assertTrue(AppShortcuts.search("default browser", true).contains(AppShortcut.DefaultApps))
        assertTrue(AppShortcuts.search("not an app or shortcut", true).isEmpty())
    }

    @Test fun unsupportedPhoneFormsStayHiddenOnIos() {
        val visible = AppShortcuts.search("", android = false)
        assertEquals(16, visible.size)
        assertTrue(visible.all { it.publicLink && it.packageName == null })
        assertTrue(AppShortcuts.search("", false, ShortcutGroup.Write).isEmpty())
    }

    @Test fun everyPublicQueryEncodesUserTextAndKeepsTheOriginalHttpsHost() {
        AppShortcut.entries.filter { it.form == ShortcutForm.Search }.forEach { action ->
            val clean = assertNotNull(AppShortcuts.plan(action, "Robotics")?.url)
            val url = assertNotNull(AppShortcuts.plan(action, "C++ & tea / tricks?x=y #music")?.url)
            assertTrue(url.startsWith("https://"))
            assertEquals(clean.substringBefore('?').substringBefore("Robotics"), url.substringBefore('?').substringBefore("C%2B"))
            assertTrue("C%2B%2B%20%26%20tea%20%2F%20tricks%3Fx%3Dy%20%23music" in url, action.name)
            assertFalse("?x=y" in url)
        }
    }

    @Test fun directionsPreviewFiveDistinctModesWithOptionalOriginAndNoNavigationAction() {
        val urls = ShortcutTravel.entries.map { mode ->
            val url = assertNotNull(AppShortcuts.plan(AppShortcut.Directions, "City Museum", "Central Park", mode)?.url)
            assertTrue(url.startsWith("https://www.google.com/maps/dir/?api=1&destination=City%20Museum"))
            assertTrue("&origin=Central%20Park" in url && "&travelmode=" + mode.mode in url)
            assertFalse("dir_action=" in url)
            url
        }
        assertEquals(5, urls.distinct().size)
        assertFalse("origin=" in assertNotNull(AppShortcuts.plan(AppShortcut.Directions, "Delhi Gate")?.url))
        assertNull(AppShortcuts.plan(AppShortcut.Directions, "Same Place", "same place"))
    }

    @Test fun calendarYearBoundaryAndDurationUseTheReviewedLocalTime() {
        val event = assertNotNull(AppShortcuts.plan(
            AppShortcut.Event, "Study session", day = today, start = "23:45", duration = 45, now = now, zone = india
        ))
        assertEquals(Instant.parse("2026-12-31T18:15:00Z").toEpochMilliseconds(), event.beginMillis)
        assertEquals(Instant.parse("2026-12-31T19:00:00Z").toEpochMilliseconds(), event.endMillis)
        assertNull(event.url)
        assertNull(event.action.packageName)
    }

    @Test fun agendaAndEventsRequireAValidDateAndFutureTime() {
        for (date in listOf<LocalDate?>(null, LocalDate.parse("2026-12-30"), LocalDate.parse("2027-01-07"))) {
            assertNull(AppShortcuts.plan(AppShortcut.Agenda, day = date, now = now, zone = india))
        }
        for (i in 0..6) {
            val date = today.plus(i, DateTimeUnit.DAY)
            val item = assertNotNull(AppShortcuts.plan(AppShortcut.Agenda, day = date, now = now, zone = india))
            assertEquals(date, Instant.fromEpochMilliseconds(item.beginMillis).toLocalDateTime(india).date)
        }
        for (time in listOf("", "18:30", "16:00", "24:00", "12:60", "19:5", "7 pm")) {
            assertNull(AppShortcuts.plan(AppShortcut.Event, "Rehearsal", day = today, start = time, now = now, zone = india))
        }
        assertNull(AppShortcuts.plan(AppShortcut.Event, "Break", day = today, start = "19:00", duration = -1, now = now, zone = india))
    }

    @Test fun nonexistentDaylightSavingTimeIsNeverSilentlyMoved() {
        assertNull(AppShortcuts.plan(
            AppShortcut.Event, "Practice", day = LocalDate.parse("2026-03-29"), start = "01:30",
            now = Instant.parse("2026-03-28T12:00:00Z"), zone = TimeZone.of("Europe/London")
        ))
    }

    @Test fun messagesStayAsDraftContentWithoutARecipientOrExternalQuery() {
        val draft = "Would Sunday suit you?\nWe could read together."
        AppShortcut.entries.filter { it.form in listOf(ShortcutForm.Mail, ShortcutForm.Message, ShortcutForm.Note) }.forEach {
            val plan = assertNotNull(AppShortcuts.plan(it, draft))
            assertEquals(draft, plan.input)
            assertNull(plan.url)
            assertTrue(plan.subject.isBlank())
            assertFalse(draft in plan.toString())
        }
        val mail = assertNotNull(AppShortcuts.plan(AppShortcut.Gmail, draft, "A day to read"))
        assertEquals("A day to read", mail.subject)
    }

    @Test fun fixedDestinationsRejectInjectedParameters() {
        for (action in AppShortcut.entries.filter { it.form == ShortcutForm.Section || it.form == ShortcutForm.Settings }) {
            assertNull(AppShortcuts.plan(action, "Launch something else"))
            assertNull(AppShortcuts.plan(action, secondary = "Unexpected extra"))
        }
        assertNull(AppShortcuts.plan(AppShortcut.Sms, "Hello", "Recipient"))
        assertNull(AppShortcuts.plan(AppShortcut.Directions, "New\nYork"))
        assertNull(AppShortcuts.plan(AppShortcut.Gmail, "Body", "First line\nSecond line"))
    }

    @Test fun rejectsPrivateDataAndFinancialCommandsInEachField() {
        for (unsafe in listOf("  ", "Send money", "Tap Pay", "Checkout", "Open UPI", "CVV", "OTP code",
            "বাক্য ১২৩৪", "Code १ २ ३ ४", "पिन दर्ज करो", "My email person@example.invalid",
            "Open intent:bad", "See https://invalid.example", "visit www.example.invalid", "tel:123",
            "My home address", "Assistant __NAV__:life", "Call 98-7654-3210", "Co\u200Bde", "x".repeat(500))) {
            for (action in listOf(AppShortcut.WhatsApp, AppShortcut.Gmail, AppShortcut.Keep, AppShortcut.Wikipedia, AppShortcut.Directions)) {
                assertNull(AppShortcuts.plan(action, unsafe), action.name + " accepts unsafe content")
            }
            if (unsafe.isNotBlank()) {
                assertNull(AppShortcuts.plan(AppShortcut.Gmail, "Hello", unsafe))
                assertNull(AppShortcuts.plan(AppShortcut.Directions, "Museum", unsafe))
            }
        }
    }

    @Test fun IndicDraftAndDestinationRemainUsable() {
        val text = "আজ সন্ধ্যায় দেখা হবে?"
        assertEquals(text, assertNotNull(AppShortcuts.plan(AppShortcut.WhatsApp, text)).input)
        val location = assertNotNull(AppShortcuts.plan(AppShortcut.Directions, "नई दिल्ली")?.url)
        assertTrue("%E0%A4" in location)
        assertFalse(" " in location)
    }
}
