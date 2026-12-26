package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.platform.Renewal
import `in`.goldenskaraoke.sankalp.platform.Renewal.Status
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalEncodingApi::class)
class SessionRenewalTest {
    // Synthetic, unsigned fixtures. Only the remote endpoint can authorize a request.
    private fun token(owner: String = "A", expiry: String = "3600"): String {
        val json = """{"sub":"$owner","exp":$expiry}"""
        return "fixture." + Base64.UrlSafe.encode(json.encodeToByteArray()).trimEnd('=') + ".fixture"
    }

    private fun response(owner: String = "A", access: String = token(), refresh: String = "renew-fixture") =
        """{"user":{"id":"$owner"},"access_token":"$access","refresh_token":"$refresh"}"""

    @Test fun onlyRefreshNearExpiry() {
        assertEquals(Status.CURRENT, Renewal.status(token(), "A", 3509))
        assertEquals(Status.EXPIRING, Renewal.status(token(), "A", 3510))
        assertEquals(Status.EXPIRING, Renewal.status(token(), "A", 3599))
        assertEquals(Status.EXPIRED, Renewal.status(token(), "A", 3600))
        assertEquals(Status.EXPIRED, Renewal.status(token(), "A", 7200))
    }

    @Test fun allValidJwtPaddingLengthsWork() {
        for (owner in listOf("A", "AB", "ABC", "1a0a1b0c-1234-4567-8900-123456789abc")) {
            assertEquals(Status.CURRENT, Renewal.status(token(owner), owner, 100))
        }
    }

    @Test fun oldAccountCannotAuthorizeANewAccount() {
        assertEquals(Status.INVALID, Renewal.status(token(), "B", 100))
        assertEquals(Status.INVALID, Renewal.status(token(), "", 100))
        assertNull(Renewal.parse(response(owner = "B"), "A", 100))
        assertNull(Renewal.parse(response(access = token(owner = "B")), "A", 100))
    }

    @Test fun rejectMalformedOrUnsafeFields() {
        for (value in listOf("", "x", "x.x.x", "a...b", token() + ".extra", "x.@@@@.x",
            token(expiry = "0"), token(expiry = "null"), token(expiry = "-1"), token(expiry = "true"),
            token(expiry = "\"3600\""), token() + "\n", "a".repeat(16385))) {
            assertEquals(Status.INVALID, Renewal.status(value, "A", 100))
        }
    }

    @Test fun rotateOnlyCompleteMatchingResponses() {
        val result = assertNotNull(Renewal.parse(response(), "A", 100))
        assertEquals(token(), result.access)
        assertEquals("renew-fixture", result.refresh)
        assertFalse(result.toString().contains("renew-fixture"))
        assertFalse(result.toString().contains(result.access))
    }

    @Test fun noReplacementForExpiredPartialOrErrorResponse() {
        assertNull(Renewal.parse(response(), "A", 3600))
        for (body in listOf("", "{}", "null", "[]", response(refresh = ""), response(refresh = "two words"),
            response(access = ""), response().replaceFirst("{", """{"error":"unavailable","""),
            response().replaceFirst("{", """{"error_code":500,"""), " ".repeat(65537))) {
            assertNull(Renewal.parse(body, "A", 100))
        }
    }
}
