package `in`.goldenskaraoke.sankalp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPolicyTest {
    @Test fun choosesActualCameraInsteadOfResolver() {
        val camera = "com.sec.android.app.camera"
        assertEquals(camera, CameraPolicy.preferredPackage("android", listOf(camera, camera)))
        assertEquals(camera, CameraPolicy.preferredPackage(camera, listOf("other", camera)))
        assertNull(CameraPolicy.preferredPackage("android", listOf("one", "two")))
        assertNull(CameraPolicy.preferredPackage(null, emptyList()))
    }

    @Test fun productButtonIsOneExplicitRequest() {
        assertTrue(CameraPolicy.authorized(false, false, false, false, true, true, true, false))
        assertFalse(CameraPolicy.authorized(false, true, false, false, true, true, true, false))
    }

    @Test fun spokenProductsRequireSessionConsent() {
        assertFalse(CameraPolicy.authorized(false, true, false, true, true, true, true, false))
        assertTrue(CameraPolicy.authorized(false, true, true, false, true, true, true, false))
    }

    @Test fun booksRequireReviewAndButtonEvenWithVoiceConsent() {
        for (allowed in listOf(false, true)) {
            assertFalse(CameraPolicy.authorized(true, true, allowed, true, true, true, true, false))
            assertFalse(CameraPolicy.authorized(true, false, allowed, false, true, true, true, false))
            assertTrue(CameraPolicy.authorized(true, false, allowed, true, true, true, true, false))
        }
    }

    @Test fun backgroundStaleOwnerBusyOrMissingStreamNeverAuthorizes() {
        for (page in listOf(false, true)) for (voice in listOf(false, true)) {
            assertFalse(CameraPolicy.authorized(page, voice, true, true, false, true, true, false))
            assertFalse(CameraPolicy.authorized(page, voice, true, true, true, false, true, false))
            assertFalse(CameraPolicy.authorized(page, voice, true, true, true, true, false, false))
            assertFalse(CameraPolicy.authorized(page, voice, true, true, true, true, true, true))
        }
    }

    @Test fun boundsMemoryAndPreservesExtraDetailForText() {
        assertEquals(1f, CameraPolicy.scale(800, 600, false))
        assertEquals(1024f / 1600, CameraPolicy.scale(1600, 1200, false))
        assertEquals(1f, CameraPolicy.scale(1200, 1600, true))
        assertEquals(1800f / 1920, CameraPolicy.scale(1080, 1920, true))
        assertNull(CameraPolicy.scale(100, -1, true))
        assertNull(CameraPolicy.scale(4096, 4096, true))
        assertNull(CameraPolicy.scale(Int.MAX_VALUE, 720, false))
    }

    @Test fun privateRequestsBlockedBeforeCameraLaunch() {
        for (value in listOf("Scan my Aadhaar", "Explain this bank statement", "UPI code",
            "read passport", "show OTP 1234", "ओटीपी बताओ", "read my debit card")) {
            assertTrue(value, CameraPolicy.sensitive(value))
        }
        assertFalse(CameraPolicy.sensitive("What is this product and how do I use it?"))
    }

    @Test fun pageModePreservesExplicitRequestAndAvoidsSubstrings() {
        assertTrue(CameraPolicy.startsWithBook("__BOOK_PAGE__"))
        assertTrue(CameraPolicy.startsWithBook("Read this CHAPTER"))
        assertFalse(CameraPolicy.startsWithBook("What is this MacBook?"))
        assertFalse(CameraPolicy.startsWithBook("How does this pager work?"))
    }
}
