package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.network.HostedGoogle
import `in`.goldenskaraoke.sankalp.platform.DeviceSession
import `in`.goldenskaraoke.sankalp.platform.GooglePkce
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Synthetic, non-authorizing inputs. Never opens a browser or constructs a client. */
@OptIn(ExperimentalEncodingApi::class)
class HostedGoogleTest {
    private val owner = "00000000-0000-4000-8000-000000000001"
    private val code = "dummy-grant-once-123"
    private val verifier = "a".repeat(43)
    private val challenge = "b".repeat(43)
    private val issued = GooglePkce.Pending(owner, 100, verifier, challenge)
    private val callback = "https://goldenskaraoke.in/auth/callback"
    private val scheme = "goldensankalp://auth/callback"
    private val token = "test." + Base64.UrlSafe.encode(
        """{"sub":"$owner","exp":1000}""".encodeToByteArray()
    ).trimEnd('=') + ".fixture"
    private val body = """{"user":{"id":"$owner","email":"new@example.invalid","email_confirmed_at":"now",
        "app_metadata":{"provider":"google"}},"access_token":"$token","refresh_token":"fixture-refresh"}"""

    @Test fun loginUsesFixedOriginS256AndNarrowScopes() {
        val url = GooglePkce.authorize(challenge)
        assertTrue(url.startsWith("https://rxtwlaxkkmbhjfrldchi.supabase.co/auth/v1/authorize?provider=google&"))
        assertTrue("redirect_to=https%3A%2F%2Fgoldenskaraoke.in%2Fauth%2Fcallback" in url)
        assertTrue("code_challenge_method=s256&code_challenge=$challenge" in url)
        for (invalid in listOf(verifier, "drive", "access_token", "client_secret", owner)) assertFalse(invalid in url)
    }

    @Test fun applicationAndPortalCallbacksAreExact() {
        for (link in listOf(callback, "$callback/", scheme)) {
            assertEquals(code, GooglePkce.reply("$link?code=$code", 101)?.authCode)
            assertEquals(code, GooglePkce.reply("$link?code=$code#", 101)?.authCode)
        }
    }

    @Test fun neverAcceptBearerOrArbitraryLinks() {
        listOf("http://goldenskaraoke.in/auth/callback?code=$code", "goldensankalp://auth/callback/other?code=$code",
            "$callback.fake?code=$code", "https://goldenskaraoke.in@other.invalid/auth/callback?code=$code",
            "$scheme#access_token=x", "$scheme?access_token=x", "$scheme?code=$code&code=$code",
            "$scheme?code=$code#error=y", "$scheme?code=$code&state=x", "$scheme?code=x",
            "$scheme?code=$code%0d", "$callback?code=$code\n", "$scheme?error=denied&code=$code").forEach {
            assertNull(GooglePkce.reply(it, 101))
        }
    }

    @Test fun rejectedReturnDiscardsReplyWithoutShowingProviderText() {
        val reply = assertNotNull(GooglePkce.reply("$scheme?error=access_denied&error_description=private", 101))
        assertNull(reply.authCode)
        assertFalse("private" in reply.toString())
        var cleared = false
        assertNull(GooglePkce.claim(issued.encode(), owner, 101, challenge, reply) { cleared = true; true })
        assertTrue(cleared)
    }

    @Test fun requireFreshAndMatchingAccountBoundVerifier() {
        val reply = GooglePkce.Reply(code, 101)
        for (bad in listOf(null, "", "malformed", issued.encode() + "|extra", issued.encode().replace(owner, "other"),
            issued.encode().replace(challenge, verifier))) {
            assertNull(GooglePkce.claim(bad, owner, 102, challenge, reply) { error("wrong attempt") })
        }
        assertNull(GooglePkce.claim(issued.encode(), owner, 101, "c".repeat(43), reply) { error("wrong attempt") })
        for (now in listOf(99L, 100L, GooglePkce.LIFETIME_MS + 100L, Long.MAX_VALUE)) {
            assertNull(GooglePkce.claim(issued.encode(), owner, now, challenge, reply) { error("expired") })
        }
        assertNull(GooglePkce.claim(issued.encode(), owner, 101, challenge, reply) { false })
    }

    @Test fun eachReplyCanBeExchangedOnlyOnce() {
        val stored = issued.encode()
        val attempt = `in`.goldenskaraoke.sankalp.platform.GoogleBrowser.Attempt(challenge, 1200)
        val reply = assertNotNull(GooglePkce.reply("$callback?code=$code", 102))
        fun claim() = GooglePkce.claim(stored, owner, 103, challenge, reply) { attempt.reserve(code) }
        val grant = assertNotNull(claim())
        assertNull(claim())
        val request = HostedGoogle.body(grant)
        assertEquals(setOf("auth_code", "code_verifier"), request.keys)
        assertEquals(code, request.getValue("auth_code").jsonPrimitive.content)
        assertEquals(verifier, request.getValue("code_verifier").jsonPrimitive.content)
        assertFalse(verifier in grant.toString())
    }

    @Test fun staleBrowserReplyDoesNotDestroyTheNewVerifier() {
        var stored: String? = issued.encode()
        val attempt = `in`.goldenskaraoke.sankalp.platform.GoogleBrowser.Attempt(challenge, 1200)
        fun grant(value: String) = GooglePkce.claim(stored, owner, 120, challenge,
            GooglePkce.Reply(value, 115)) { attempt.reserve(value) }
        assertNotNull(grant("older-grant-that-will-fail"))
        assertNull(grant("older-grant-that-will-fail"))
        // A rejected grant never reaches complete(). The second tab can still succeed.
        assertNotNull(grant(code))
        assertFalse(GooglePkce.complete(stored, owner, 121, "other") { error("wrong attempt") })
        assertFalse(GooglePkce.complete(stored, "other", 121, challenge) { error("wrong account") })
        assertTrue(GooglePkce.complete(stored, owner, 121, challenge) { stored = null; true })
        assertNull(grant("new-attempt-after-completion"))
    }

    @Test fun initialInstallCanReturnWithoutAnOwner() {
        val fresh = GooglePkce.Pending("", 100, verifier, challenge)
        assertNotNull(GooglePkce.decode(fresh.encode(), "", 102))
        assertNull(GooglePkce.decode(fresh.encode(), owner, 102))
    }

    @Test fun acceptsBothFreshAndLinkedGoogleAccounts() {
        val linked = body.replace("\"provider\":\"google\"", "\"provider\":\"email\",\"providers\":[\"email\",\"google\"]")
        for (response in listOf(body, linked)) {
            val login = assertNotNull(HostedGoogle.session(200, response, 500))
            assertEquals(owner, login.userId)
            assertFalse("fixture" in login.toString())
        }
    }

    @Test fun rejectsMismatchedUnverifiedOrExpiredAccounts() {
        for (status in listOf(0, 302, 400, 401, 429, 500)) assertNull(HostedGoogle.session(status, body, 500))
        for (invalid in listOf("null", "{}", "not-json", body.replace(owner, owner.reversed()),
            body.replace("google", "email"), body.replace("email_confirmed_at", "other"),
            body.replace("app_metadata", "user_metadata"), body.replace("fixture-refresh", ""),
            body.replace("fixture-refresh", "unsafe text"), body.replace("access_token", "provider_token"))) {
            assertNull(HostedGoogle.session(200, invalid, 500))
        }
        assertNull(HostedGoogle.session(200, body, 1000))
    }

    @Test fun deviceSessionRejectsWrongOwnerOrUnboundCredentials() {
        val saved = assertNotNull(DeviceSession.of(owner, token, "refresh-test"))
        assertEquals("refresh-test", DeviceSession.restore(saved.encode(), owner)?.refresh)
        assertNull(DeviceSession.restore(saved.encode(), "other"))
        assertNull(DeviceSession.restore(saved.encode() + "\nextra", owner))
        assertNull(DeviceSession.of("other", token, "refresh-test"))
        assertNull(DeviceSession.of(owner, token, "unsafe text"))
        assertFalse("refresh-test" in saved.toString())
    }
}
