package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.network.EmailSignIn
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Local wire-format fixtures only. These tests never construct the HTTP client. */
class EmailSignInTest {
    private val email = "reader@example.invalid"
    private val owner = "00000000-0000-4000-8000-000000000001"
    private val response = """
        {
          "access_token":"fixture",
          "user":{"id":"$owner","email":"$email","email_confirmed_at":"2025-01-01T00:00:00Z",
                  "user_metadata":{"full_name":"Reader"}}
        }
    """.trimIndent()

    @Test fun requestContainsOnlyAddressAndCreateOption() {
        val body = EmailSignIn.request(email)
        assertEquals(setOf("email", "create_user"), body.keys)
        assertEquals(email, body.getValue("email").jsonPrimitive.content)
        assertEquals("true", body.getValue("create_user").jsonPrimitive.content)
    }

    @Test fun verificationDoesNotSendNameOrUseAnAccountIdFromTheForm() {
        val body = EmailSignIn.verification(email, "000000")
        assertEquals(setOf("type", "email", "token"), body.keys)
        assertEquals("email", body.getValue("type").jsonPrimitive.content)
        assertEquals(email, body.getValue("email").jsonPrimitive.content)
        assertEquals("000000", body.getValue("token").jsonPrimitive.content)
    }

    @Test fun addressValidation() {
        assertTrue(EmailSignIn.validEmail("reader+mobile@example.invalid"))
        listOf("", "no address", "one@two", "a@b@c.d", "a b@example.invalid", "a@b..d", "a\n@b.co").forEach {
            assertFalse(EmailSignIn.validEmail(it))
        }
    }

    @Test fun acceptsOnlyDigitCodesWithinLengthBounds() {
        assertTrue(EmailSignIn.validCode("012345"))
        assertTrue(EmailSignIn.validCode("00000000"))
        listOf("", "12345", "123 456", "123A56", "12345678901").forEach { assertFalse(EmailSignIn.validCode(it)) }
    }

    @Test fun sendAcknowledgementDoesNotAuthenticate() = assertNull(EmailSignIn.session(200, "{}", email))
    @Test fun addressAndNameAloneCannotAuthenticate() =
        assertNull(EmailSignIn.session(200, """{"ok":true,"email":"$email","fullName":"Reader"}""", email))

    @Test fun verifiedIdentityComesFromTheReturnedUser() {
        val session = assertNotNull(EmailSignIn.session(200, response, email.uppercase()))
        assertTrue(session.ok)
        assertEquals(owner, session.userId)
        assertEquals(email, session.email)
        assertEquals("Reader", session.fullName)
    }

    @Test fun failedStatusCannotAuthenticate() {
        listOf(302, 400, 401, 403, 429, 500).forEach { assertNull(EmailSignIn.session(it, response, email)) }
    }
    @Test fun mismatchedAccountRejected() = assertNull(EmailSignIn.session(200, response, "someone@example.invalid"))
    @Test fun unconfirmedEmailRejected() =
        assertNull(EmailSignIn.session(200, response.replace("email_confirmed_at", "phone_confirmed_at"), email))
    @Test fun missingUserIdRejected() = assertNull(EmailSignIn.session(200, response.replace(owner, ""), email))
    @Test fun malformedIdRejected() =
        assertNull(EmailSignIn.session(200, response.replace(owner, "not-a-user-id"), email))
    @Test fun missingAccessTokenRejected() =
        assertNull(EmailSignIn.session(200, response.replace("\"fixture\"", "null"), email))
    @Test fun emptyResponseOrMalformedBodyRejected() {
        listOf("", "null", "[]", "not-json", """{"user":"unexpected"}""").forEach {
            assertNull(EmailSignIn.session(200, it, email))
        }
    }
    @Test fun rateLimitAdviceUsesNoAccountDetails() {
        assertTrue("wait" in EmailSignIn.error(429, true))
        assertFalse(email in EmailSignIn.error(400, true))
        assertEquals(EmailSignIn.error(500, false), EmailSignIn.error(502, true))
    }
}
