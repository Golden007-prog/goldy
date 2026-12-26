package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest.Freshness
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest.Priority
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest.Rule
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest.Sender
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest.Signal
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest.Status
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest.Type
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoticeDigestTest {
    private val now = 1_800_000_000_000L
    private val chat = "com.whatsapp"
    private val mail = "com.google.android.gm"
    private val maps = "com.google.android.apps.maps"

    private fun alert(
        body: String, pkg: String = chat, key: String = "synthetic", ago: Int = 1,
        importance: Int = 3, sender: Sender = Sender.DIRECT, hasButtons: Boolean = false,
        extra: String = "", visible: Boolean = true, sameUser: Boolean = true, allowed: Set<String> = setOf(pkg),
        category: Type? = null
    ) = NoticeDigest.classify(pkg, key, now - ago * 60_000L, importance, sender, hasButtons, visible,
        sameUser, allowed, body, extra, category)

    private fun one(body: String, pkg: String = chat) = assertNotNull(alert(body, pkg), body)

    private val examples = mapOf(
        Type.MISSED_CALL to "Missed voice call",
        Type.URGENT to "Urgent help needed",
        Type.DUE to "Essay due tomorrow",
        Type.CHANGE to "The plan was rescheduled",
        Type.MENTION to "Someone mentioned you",
        Type.TASK to "New assignment",
        Type.REPLY to "Please reply today",
        Type.MEETING to "Team meeting",
        Type.DELIVERY to "Out for delivery",
        Type.TRAVEL to "Boarding at the gate",
        Type.REMINDER to "Reminder for tomorrow",
        Type.QUESTION to "Can you join us?",
        Type.WEATHER to "Heavy rain expected"
    )

    @Test fun filtersHaveDistinctAcceptedInputsInTheClassifierAndMatcher() {
        // Each accepted set is a Cartesian product. Probe one axis at a time
        // against a matched witness, then check uniqueness of the product of
        // those actual acceptance masks. This avoids an all-pairs comparison.
        val apps = NoticeDigest.catalog.values.toList()
        val seenTags = mutableSetOf<Type>()
        val seenSenders = mutableSetOf<Sender>()
        var checked = 0
        for (app in apps) {
            val pkg = app.packageName
            val types = NoticeDigest.typesFor(pkg)
            val senders = NoticeDigest.sendersFor(pkg)
            val tags = types.filterNot { it == Type.IMPORTANT }
            assertTrue(tags.size >= 2)
            seenTags += types
            seenSenders += senders
            val actualSenders = senders.filterNot { it == Sender.ANY }.ifEmpty { listOf(Sender.APP) }
            for (tag in tags) {
                val signal = one(examples.getValue(tag), pkg)
                assertEquals(tag, signal.type)
            }
            val signatures = mutableSetOf<Long>()
            for (type in types) for (sender in senders) for (priority in Priority.entries)
                for (status in Status.entries) for (age in Freshness.entries) {
                    val filter = Rule(pkg, type, priority, age, sender, status)
                    val label = if (type == Type.IMPORTANT) tags.first() else type
                    val source = if (sender == Sender.ANY) actualSenders.first() else sender
                    val importance = when (priority) {
                        Priority.ANY, Priority.NORMAL -> 3
                        Priority.HIGH -> 4
                        Priority.QUIET -> 2
                    }
                    val buttons = status == Status.HAS_BUTTONS
                    fun test(tag: Type = label, src: Sender = source, p: Int = importance,
                        actions: Boolean = buttons, minutesAgo: Int = 0) =
                        filter.matches(Signal("example", app, now - minutesAgo * 60_000L, tag, p, src, actions), now)
                    val witness = alert(examples.getValue(label), pkg, ago = age.minutes - 1,
                        importance = importance, sender = source, hasButtons = buttons)
                    check(NoticeDigest.supported(filter) && witness != null && filter.matches(witness, now)) {
                        "No public alert witness for $filter"
                    }
                    var mask = 0L
                    fun bit(accepted: Boolean) { mask = (mask shl 1) or if (accepted) 1L else 0L }
                    for (tag in tags) bit(test(tag = tag))
                    for (src in actualSenders) bit(test(src = src))
                    for (level in 1..5) bit(test(p = level))
                    bit(test(actions = true))
                    bit(test(actions = false))
                    for (fresh in Freshness.entries) bit(test(minutesAgo = fresh.minutes - 1))
                    check(signatures.add(mask)) { "Duplicated behavior for $filter" }
                    checked++
                }
        }
        assertEquals(Type.entries.toSet(), seenTags)
        assertEquals(Sender.entries.toSet(), seenSenders)
        assertEquals(checked, NoticeDigest.countFor(apps))
        assertEquals(checked, NoticeDigest.countFor(apps + apps))
        assertTrue(checked >= 20_000)
        println("notification_catalog eligible_packages=${apps.size} unique_filter_predicates=$checked")
    }

    @Test fun installedCountIsRestrictedToTheEligibleSubset() {
        val installed = BasicActions90kEngine.KNOWN_APPS.filter { it.packageName in setOf(chat, mail, maps) }
        val each = installed.map { NoticeDigest.countFor(listOf(it)) }
        assertEquals(3, each.distinct().size)
        assertEquals(each.sum(), NoticeDigest.countFor(installed))
        assertEquals(0, NoticeDigest.countFor(emptyList()))
        assertFalse(NoticeDigest.supported(Rule(maps, Type.MISSED_CALL)))
        assertFalse(NoticeDigest.supported(Rule(maps, sender = Sender.GROUP)))
        assertFalse(NoticeDigest.supported(Rule(chat, Type.WEATHER)))
    }

    @Test fun noAutomaticAccessFromAnEmptyAllowlist() {
        assertNull(alert("Urgent", allowed = emptySet()))
        assertNull(alert("Urgent", allowed = setOf(mail)))
        val result = NoticeDigest.summarize(sequenceOf(one("Urgent")), emptyList(), now)
        assertTrue(result.items.isEmpty())
        assertEquals(0, result.highPriorityCount)
    }

    @Test fun ignoreWorkPrivateAndTextFreeNotificationsEvenWhenHighlyRanked() {
        assertNull(alert("Urgent", visible = false, importance = 5))
        assertNull(alert("Missed call", sameUser = false, importance = 4))
        assertNull(alert("", extra = "Urgent", importance = 4))
        assertNull(alert(" ", category = Type.REMINDER))
        assertNull(alert("Urgent", importance = 0))
        assertNull(alert("Urgent", importance = 6))
        assertNull(alert("Urgent", key = ""))
        assertNull(alert("Urgent", extra = "x".repeat(4100)))
        val result = NoticeDigest.summarize(emptySequence(), listOf(Rule(chat)), now)
        assertContains(result.message, NoticeDigest.EXCLUSIONS)
    }

    @Test fun packageCatalogNeverAdmitsFinancialIdentityOrHealthApps() {
        for (app in listOf("com.phonepe.app", "com.google.android.apps.nbu.paisa.user", "com.bitwarden",
            "com.google.android.apps.authenticator2", "com.samsung.android.app.shealth",
            "com.digilocker.android", "com.whatsapp.fake", "not.installed")) {
            assertNull(alert("Missed call", pkg = app))
            assertTrue(NoticeDigest.typesFor(app).isEmpty())
            assertFalse(NoticeDigest.supported(Rule(app)))
        }
    }

    @Test fun sensitiveAlertInAnyFieldSuppressesTheEntireItem() {
        for (phrase in listOf("OTP 123456", "UPI PIN", "pay now", "o t p", "bank transfer", "CVV",
            "passcode", "login", "verify", "credit card", "invoice", "credentials", "magic link",
            "2fa", "₹99", "₹", "enter your secret", "password expired", "bank", "rs 40", "card details",
            "बैंक", "पैसे", "ओटीपी", "भुगतान", "ওটিপি", "পেমেন্ট", "টাকা", "https://example.test/link")) {
            assertNull(alert("Urgent $phrase"), phrase)
            assertNull(alert("Please reply", extra = phrase), phrase)
            assertNull(alert(phrase, category = Type.MISSED_CALL), phrase)
        }
    }

    @Test fun shortCodesAcrossScriptsCannotBecomeDigestItems() {
        val seeds = listOf("12345678", "১২৩৪৫৬৭৮", "१२३४५६७८", "١٢٣٤٥٦٧٨", "１２３４５６７８")
        for (text in seeds) for (count in 4..8) for (separator in listOf("", " ", "-", ".", "\u200b")) {
            val code = text.take(count).toList().joinToString(separator)
            assertNull(alert("Urgent $code"))
            assertNull(alert("Meeting", extra = code))
        }
    }

    @Test fun nativeLanguageSignalsBecomeFixedTags() {
        assertEquals(Type.MISSED_CALL, one("মিসড কল").type)
        assertEquals(Type.MISSED_CALL, one("मिस्ड कॉल").type)
        assertEquals(Type.URGENT, one("জরুরি").type)
        assertEquals(Type.DUE, one("आज जमा करना है").type)
        assertEquals(Type.CHANGE, one("আজ বাতিল").type)
        assertEquals(Type.REPLY, one("कृपया उत्तर दें").type)
        assertEquals(Type.QUESTION, one("क्या आप आ रहे हैं?").type)
        assertEquals(Type.TRAVEL, one("ट्रेन आने वाली है", maps).type)
        assertEquals(Type.DELIVERY, one("ডেলিভারি", "in.swiggy.android").type)
    }

    @Test fun avoidPromotionAndKeywordSubstrings() {
        for (body in listOf("Urgent coupon", "Discount reminder", "Offer ends tomorrow?",
            "suburgent", "unassigned items", "missed callers", "great", "switchboard")) {
            assertNull(alert(body), body)
        }
    }

    @Test fun sideEffectsAreNotInTheOutputContract() {
        val signal = assertNotNull(alert("PrivateName mentioned you about SecretProject",
            key = "private-notice-key", hasButtons = true))
        val digest = NoticeDigest.summarize(sequenceOf(signal), listOf(Rule(chat)), now)
        val item = digest.items.single()
        assertEquals(chat, item.packageName)
        assertEquals("WhatsApp", item.appName)
        assertEquals("Mention", item.reason)
        assertEquals(1, item.ageMinutes)
        for (hidden in listOf("PrivateName", "SecretProject", "private-notice-key")) {
            assertFalse(digest.toString().contains(hidden))
        }
    }

    @Test fun rankThenReasonAndRecencyWithNoDuplicates() {
        val pending = sequenceOf(
            assertNotNull(alert("Missed call", key = "c", importance = 2)),
            assertNotNull(alert("Due today", key = "d", importance = 4, ago = 8)),
            assertNotNull(alert("Urgent", key = "u", importance = 4, ago = 4)),
            assertNotNull(alert("Due today", key = "d", importance = 4, ago = 8)),
            assertNotNull(alert("Due today", key = "r", importance = 4, ago = 2)))
        val rules = listOf(Rule(chat), Rule(chat, Type.DUE), Rule(chat, priority = Priority.HIGH))
        val digest = NoticeDigest.summarize(pending, rules, now)
        assertEquals(4, digest.totalCount)
        assertEquals(3, digest.highPriorityCount)
        assertEquals(listOf(4, 2, 8, 1), digest.items.map { it.ageMinutes })
    }

    @Test fun capsListButCountsAllMatchingItems() {
        val signals = (0..25).asSequence().map {
            assertNotNull(alert("urgent", key = "a$it", importance = 4, ago = it))
        }
        val result = NoticeDigest.summarize(signals, listOf(Rule(chat)), now)
        assertEquals(20, result.items.size)
        assertEquals(26, result.totalCount)
        assertEquals(26, result.highPriorityCount)
    }

    @Test fun exactExpiryFutureDatesAndDifferentAppsExcluded() {
        val rule = Rule(chat, freshness = Freshness.HOUR)
        assertTrue(rule.matches(assertNotNull(alert("Urgent", ago = 59)), now))
        assertFalse(rule.matches(assertNotNull(alert("Urgent", ago = 60)), now))
        assertFalse(rule.matches(assertNotNull(alert("Urgent", ago = -1)), now))
        assertFalse(rule.matches(one("Urgent", mail), now))
    }

    @Test fun invalidPreferencesNeverBroadenConsent() {
        val rule = Rule(chat, Type.MENTION, Priority.HIGH, Freshness.HOUR, Sender.GROUP, Status.NO_BUTTONS)
        val encoded = assertNotNull(NoticeDigest.encode(listOf(rule, rule)))
        assertEquals(listOf(rule), NoticeDigest.decode(encoded))
        for (bad in listOf("", encoded + "|", encoded + "|bad", encoded.replace("GROUP", "FUTURE"),
            encoded.replace(chat, "not.allowed"), encoded.dropLast(4), "x".repeat(33000))) {
            assertTrue(NoticeDigest.decode(bad).isEmpty())
        }
        assertNull(NoticeDigest.encode(listOf(Rule("bank.foreign"))))
        assertNull(NoticeDigest.encode(List(257) { rule }))
        assertEquals("", NoticeDigest.encode(emptyList()))
    }

    @Test fun foregroundInvalidationCarriesOnlyARevision() {
        val before = NoticeDigest.changes.value
        NoticeDigest.invalidate()
        assertEquals(before + 1, NoticeDigest.changes.value)
        val next = NoticeDigest.changes.value
        NoticeDigest.summarize(sequenceOf(one("Please reply")), listOf(Rule(chat)), now)
        assertEquals(next, NoticeDigest.changes.value)
    }

    @Test fun anUrgentReminderAboutADeadlineMatchesEachRelevantFilterOnce() {
        val alert = assertNotNull(alert("Urgent essay due today", category = Type.REMINDER))
        val filters = listOf(Type.URGENT, Type.DUE, Type.REMINDER).map { Rule(chat, type = it) }
        for (filter in filters) {
            val result = NoticeDigest.summarize(sequenceOf(alert), listOf(filter), now)
            assertEquals(filter.type.label, result.items.single().reason)
        }
        val combined = NoticeDigest.summarize(sequenceOf(alert), filters.reversed(), now)
        assertEquals(1, combined.totalCount)
        assertEquals(Type.URGENT.label, combined.items.single().reason)
    }
}
