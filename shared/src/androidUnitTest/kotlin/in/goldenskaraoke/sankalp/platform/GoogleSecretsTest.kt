package `in`.goldenskaraoke.sankalp.platform

import java.security.MessageDigest
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GoogleSecretsTest {
    @Test fun eachBrowserAttemptGetsFreshUnpaddedS256Material() {
        val (verifier, challenge) = assertNotNull(GoogleSecrets.create())
        val second = assertNotNull(GoogleSecrets.create())
        assertNotEquals(verifier, second.first)
        assertNotEquals(challenge, second.second)
        assertTrue(Regex("[A-Za-z0-9_-]{43}").matches(verifier))
        assertEquals(32, Base64.getUrlDecoder().decode(verifier).size)
        assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())), challenge)
    }
}
