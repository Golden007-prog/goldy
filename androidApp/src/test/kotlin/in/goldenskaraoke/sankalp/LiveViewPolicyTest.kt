package `in`.goldenskaraoke.sankalp

import org.junit.Assert.*
import org.junit.Test

class LiveViewPolicyTest {
    @Test fun cropRejectsGalleryContentButAllowsControlsOutsideTheView() {
        val portrait = FinderWindow(15, 0, 40, 1080, 2400)
        assertEquals(864, portrait.edge)
        assertFalse(portrait.intersectsCrop(24, 2100, 168, 2250))
        assertFalse(portrait.intersectsCrop(440, 2170, 640, 2370))
        assertTrue(portrait.intersectsCrop(0, 40, 1080, 2440))
        assertTrue(portrait.intersectsCrop(0, 0, 0, 0))
        assertTrue(portrait.intersectsCrop(108, 808, 109, 809))
        assertFalse(portrait.intersectsCrop(108, 807, 109, 808))
        val wide = FinderWindow(16, 10, 0, 2400, 1080)
        assertFalse(wide.intersectsCrop(2180, 390, 2380, 590))
        assertTrue(wide.intersectsCrop(777, 420, 780, 520))
    }
    @Test fun windowIdentityIncludesPositionSizeAndId() {
        val source = FinderWindow(22, 0, 20, 1080, 2400)
        assertTrue(source.fits(1080, 2400))
        assertFalse(source.fits(2400, 1080))
        assertFalse(source.fits(1080, 2399))
        assertNotEquals(source, source.copy(id = 23))
        assertNotEquals(source, source.copy(top = 0))
        assertNotEquals(source, source.copy(left = 1))
        assertNotEquals(source, source.copy(width = 1079))
    }

    @Test fun rejectMissingOrUnexpectedWindowGeometry() {
        assertFalse(FinderWindow(-1,0,0,1080,2400).fits(1080,2400))
        assertFalse(FinderWindow(3,0,0,359,720).fits(359,720))
        assertFalse(FinderWindow(3,0,0,1280,8192).fits(1280,8192))
    }

    @Test fun declinePrivateRequestsBeforeReadingPixels() {
        for (text in listOf("Read this QR code", "Read my bank statement", "read Aadhaar",
            "What is this medicine?", "read १२३४", "my OTP 123456", "read my passport",
            "दवाई", "ওষুধ", "மருந்து", "మందులు", "x".repeat(401))) {
            assertTrue(text, LiveViewPolicy.privateRequest(text))
        }
        assertFalse(LiveViewPolicy.privateRequest("What do you see now?"))
        assertFalse(LiveViewPolicy.privateRequest("Read the visible sign or label."))
    }
}
