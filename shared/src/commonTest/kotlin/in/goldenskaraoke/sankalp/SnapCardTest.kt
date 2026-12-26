package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

class SnapCardTest {
    private val day = LocalDate.parse("2027-01-25")
    private val entry = SnapStreak(SnapList.FIRST, "School friend", SnapCheck(day, 18), reminderAt = 99_999L)

    @Test fun allDesignsHideTheNicknameUnlessRequested() {
        for (style in SnapDesign.entries) for (light in listOf(true, false)) {
            val safe = assertNotNull(SnapCard.create(entry, day, "Together again", style, light))
            assertEquals(style, safe.style)
            assertEquals(light, safe.light)
            assertEquals("18 DAYS. Together again", safe.description)
            assertNull(safe.name)
            assertFalse(safe.description.contains(entry.nickname))
            val personal = assertNotNull(SnapCard.create(entry, day, "Together again", style, light, true))
            assertEquals(entry.nickname, personal.name)
            assertEquals("18 DAYS. School friend. Together again", personal.description)
            assertFalse(personal.description.contains(entry.id.toString()))
            assertFalse(personal.description.contains("99999"))
        }
    }

    @Test fun aCardReflectsActualProgressIncludingAMissedDay() {
        val single = entry.copy(last = SnapCheck(day, 1))
        val tomorrow = LocalDate.parse("2027-01-26")
        val expired = LocalDate.parse("2027-01-27")
        val card = assertNotNull(SnapCard.create(single, tomorrow, "", SnapDesign.Poster, false))
        assertEquals("1 DAY", card.description)
        assertNull(SnapCard.create(single, expired, "", SnapDesign.Poster, false))
        assertNull(SnapCard.create(entry.copy(last = null), day, "", SnapDesign.Dots, true))
        assertNull(SnapCard.create(entry.copy(last = SnapCheck(tomorrow, 18)), day, "", SnapDesign.Dots, false))
    }

    @Test fun captionIsBoundedAndSupportsIndianScripts() {
        for (caption in listOf("সঙ্গে আরও একটি দিন", "एक और दिन", "இன்னொரு நாள்", "ಮತ್ತೊಂದು ದಿನ", "一起", "x".repeat(72))) {
            assertEquals(caption, SnapCard.create(entry, day, caption, SnapDesign.Orbit, true)?.caption)
        }
        assertEquals("Two words", SnapCard.create(entry, day, "   Two   words  ", SnapDesign.Orbit, true)?.caption)
        assertNull(SnapCard.create(entry, day, "x".repeat(73), SnapDesign.Orbit, true))
    }

    @Test fun rejectPrivateDetailsBeforeRendering() {
        for (text in listOf("call 12345678", "OTP 1234", "1 2 3 4", "१२३४", "UPI PIN", "name@example.test",
            "example.com", "https://invalid", "my password", "hello\nworld", "invisible\u200bspace")) {
            assertNull(SnapCard.create(entry, day, text, SnapDesign.Dots, true), text)
        }
        val unsafe = entry.copy(nickname = "example.com")
        assertNull(SnapCard.create(unsafe, day, "", SnapDesign.Dots, true, true))
        assertNull(SnapCard.create(unsafe, day, "", SnapDesign.Dots, true)?.name)
    }

    @Test fun grantRequiresTheSameAccountAndExactLinkWhileUnlocked() {
        val ticket = SnapCardGrant("one", "ticket", 200L)
        assertTrue(ticket.valid("one", "ticket", true, 200L))
        assertFalse(ticket.valid("two", "ticket", true, 220L))
        assertFalse(ticket.valid(null, "ticket", true, 220L))
        assertFalse(ticket.valid("one", "other", true, 220L))
        assertFalse(ticket.valid("one", "ticket", false, 220L))
        assertFalse(SnapCardGrant("", "ticket", 0L).valid("", "ticket", true, 20L))
    }

    @Test fun grantExpiresEvenIfTheClockIsSetBack() {
        val ticket = SnapCardGrant("one", "ticket", 500L)
        val end = 500L + SnapCardGrant.LIFETIME_MS
        assertTrue(ticket.valid("one", "ticket", true, end - 1))
        assertFalse(ticket.valid("one", "ticket", true, end))
        assertFalse(ticket.valid("one", "ticket", true, 499L))
    }

    @Test fun recognitionIsWholePhraseAndNeverTurnsSharingIntoCapture() {
        for (text in listOf("Could you please take a photo in Snap Chat?", "snapchat khol ke photo lo",
            "snapchat open karke photo lo", "स्नैपचैट खोलकर फोटो लो", "স্ন্যাপচ্যাট খুলে ছবি তোলো",
            "ஸ்னாப்சாட்டில் படம் எடு", "સ્નેપચેટમાં ફોટો લો")) {
            assertEquals(SnapRequest.Photo, SnapRequest.parse(text), text)
        }
        for (text in listOf("open camera", "snapchat", "click a photo", "snap chat kholo",
            "share this card on Snapchat", "save this snap and send", "never take a photo in Snap Chat",
            "snapchat khol ke photo lo aur bhejo", "send my streak card", "Goldy stop, click a Snapchat photo")) {
            val action = SnapRequest.parse(text)
            assertFalse(action == SnapRequest.Photo || action == SnapRequest.Save, text)
        }
    }
}
