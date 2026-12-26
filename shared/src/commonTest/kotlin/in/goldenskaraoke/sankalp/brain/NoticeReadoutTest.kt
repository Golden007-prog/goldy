package `in`.goldenskaraoke.sankalp.brain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoticeReadoutTest {
    private val pkg = "com.whatsapp"
    private val now = 1_800_000_000_000L
    private val rule = NoticeDigest.Rule(pkg, freshness = NoticeDigest.Freshness.FIVE_MINUTES)

    private fun alert(i: Int = 0, age: Long = 1_000L, body: String = "Urgent please reply") =
        assertNotNull(NoticeDigest.classify(pkg, "private-id-$i", now - age, 4, NoticeDigest.Sender.DIRECT,
            false, true, true, setOf(pkg), body, "PrivateSender"))

    @Test fun theClockExpiresAnAlertWithoutAListenerCallback() {
        val item = alert(age = 299_999)
        val result = NoticeDigest.summarize(sequenceOf(item), listOf(rule), now)
        assertEquals(now + 1, result.nextExpiryAt)
        assertNull(NoticeReadout.describe(result, listOf(rule), "en-IN", now + 1))
        val after = NoticeDigest.summarize(sequenceOf(item), listOf(rule), now + 1)
        assertEquals(0, after.highPriorityCount)
        assertNull(after.nextExpiryAt)
        assertTrue(NoticeReadout.describe(after, listOf(rule), "en-IN", now + 1)!!.contains("No matching"))
    }

    @Test fun shorterRuleExpiresEvenWhileALongerRuleKeepsTheSameAlert() {
        val rules = listOf(rule.copy(type = NoticeDigest.Type.URGENT),
            rule.copy(type = NoticeDigest.Type.REPLY, freshness = NoticeDigest.Freshness.HOUR))
        val item = alert(age = 299_000)
        val first = NoticeDigest.summarize(sequenceOf(item), rules, now)
        assertEquals(now + 1_000, first.nextExpiryAt)
        val next = NoticeDigest.summarize(sequenceOf(item), rules, now + 1_000)
        assertEquals("Reply requested", next.items.single().reason)
        assertEquals(now + 3_301_000, next.nextExpiryAt)
    }

    @Test fun hiddenRowsStillAffectExpiryAndCountWithoutBeingReadAloud() {
        val items = (1..24).asSequence().map { alert(it, if (it == 24) 299_999L else 1_000L) }
        val digest = NoticeDigest.summarize(items, listOf(rule), now)
        assertEquals(20, digest.items.size)
        assertEquals(now + 1, digest.nextExpiryAt)
        val spoken = assertNotNull(NoticeReadout.describe(digest, listOf(rule), "en-IN", now))
        assertTrue("24 matching alerts" in spoken)
        assertEquals(1, Regex("WhatsApp").findAll(spoken).count())
    }

    @Test fun onlyFixedLabelsAreSpokenAndRevokedRulesCancelTheReadout() {
        val item = alert(body = "PrivatePerson missed call about SecretPlan")
        val result = NoticeDigest.summarize(sequenceOf(item), listOf(rule), now)
        val modified = result.copy(message = "Private body", items = result.items.map { it.copy(appName = "Injected name") })
        val line = assertNotNull(NoticeReadout.describe(modified, listOf(rule), "en-IN", now))
        assertTrue("WhatsApp, Missed call" in line)
        assertFalse(listOf("Private", "Injected", "SecretPlan", "private-id").any { it in line })
        assertNull(NoticeReadout.describe(result, emptyList(), "en-IN", now))
        assertNull(NoticeReadout.describe(result, listOf(rule.copy(type = NoticeDigest.Type.MEETING)), "en-IN", now))
        assertNull(NoticeReadout.describe(modified.copy(items = modified.items.map { it.copy(reason = "Unsafe words") }),
            listOf(rule), "en-IN", now))
    }

    @Test fun nativeScriptsUseTheSelectedLanguageAndNeverEchoAnError() {
        val result = NoticeDigest.summarize(sequenceOf(alert(body = "Missed call")), listOf(rule), now)
        assertTrue("मिस्ड कॉल" in NoticeReadout.describe(result, listOf(rule), "hi-IN", now)!!)
        assertTrue("মিসড কল" in NoticeReadout.describe(result, listOf(rule), "bn-IN", now)!!)
        val failed = NoticeDigest.Result("Private error text")
        assertFalse("Private" in NoticeReadout.describe(failed, listOf(rule), "en-IN", now)!!)
    }

    @Test fun explicitRequestsOnlyNavigateToTheSummary() {
        for (request in listOf("read my important updates", "important updates batao", "मेरे जरूरी अपडेट बताओ",
            "জরুরি আপডেট বলো", "முக்கிய தகவல்களைப் படி", "महत्त्वाच्या सूचना वाच", "ਜ਼ਰੂਰੀ ਸੂਚਨਾਵਾਂ ਪੜ੍ਹੋ")) {
            val result = LocalCommands.handle("Hey Goldy, $request.", life = { error("Unexpected change") }) {
                error("No automatic action")
            }
            assertEquals(LocalCommands.NAV + "sheet:brief_say|", result, request)
        }
    }
}
