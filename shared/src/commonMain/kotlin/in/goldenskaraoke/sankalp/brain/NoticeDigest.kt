package `in`.goldenskaraoke.sankalp.brain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Local, read-only triage. Only fixed labels and aggregate counts can reach the UI. */
object NoticeDigest {
    /** Invalidation only. No alert, app name, account identifier or payload is published. */
    val changes: MutableStateFlow<Long> = MutableStateFlow(0L)

    fun invalidate() {
        changes.update { if (it == Long.MAX_VALUE) 0L else it + 1L }
    }

    enum class Type(val label: String) {
        IMPORTANT("Important"), MISSED_CALL("Missed call"), URGENT("Urgent request"),
        DUE("Due soon"), CHANGE("Plans changed"), MENTION("Mention"), TASK("Task assigned"),
        REPLY("Reply requested"), MEETING("Meeting"), DELIVERY("Delivery update"),
        TRAVEL("Travel update"), REMINDER("Reminder"), QUESTION("Question"), WEATHER("Weather warning")
    }

    enum class Priority(val label: String) {
        ANY("Any priority"), HIGH("High"), NORMAL("Normal"), QUIET("Quiet");

        internal fun matches(importance: Int) = when (this) {
            ANY -> importance in 1..5
            HIGH -> importance in 4..5
            NORMAL -> importance == 3
            QUIET -> importance in 1..2
        }
    }

    enum class Freshness(val label: String, val minutes: Int) {
        FIVE_MINUTES("5 minutes", 5), FIFTEEN_MINUTES("15 minutes", 15), HALF_HOUR("30 minutes", 30),
        HOUR("1 hour", 60), TWO_HOURS("2 hours", 120), FOUR_HOURS("4 hours", 240),
        EIGHT_HOURS("8 hours", 480), HALF_DAY("12 hours", 720), DAY("24 hours", 1440), TWO_DAYS("2 days", 2880)
    }

    enum class Sender(val label: String) {
        ANY("Any sender"), DIRECT("One person"), GROUP("Group"), APP("No sender shown")
    }

    enum class Status(val label: String) {
        ANY("Any alert"), HAS_BUTTONS("With buttons"), NO_BUTTONS("No buttons")
    }

    data class Rule(
        val packageName: String,
        val type: Type = Type.IMPORTANT,
        val priority: Priority = Priority.ANY,
        val freshness: Freshness = Freshness.DAY,
        val sender: Sender = Sender.ANY,
        val status: Status = Status.ANY
    ) {
        internal fun matches(signal: Signal, now: Long): Boolean =
            packageName == signal.app.packageName && (type == Type.IMPORTANT || type in signal.reasons) &&
                priority.matches(signal.importance) &&
                signal.postedAt in 1L..now && now - signal.postedAt < freshness.minutes * 60_000L &&
                (sender == Sender.ANY || signal.sender == sender) &&
                (status == Status.ANY || (status == Status.HAS_BUTTONS) == signal.hasButtons)
    }

    data class Item(
        val packageName: String, val appName: String, val reason: String, val ageMinutes: Int,
        val highPriority: Boolean
    )

    data class Result(
        val message: String, val items: List<Item> = emptyList(),
        val highPriorityCount: Int = 0, val totalCount: Int = 0,
        val nextExpiryAt: Long? = null, val checked: Boolean = false
    )

    private class Profile(val types: List<Type>, val senders: List<Sender>)

    // Use only known packages, and only relevant options for each type of app.
    // Banking, identity, medical and credential apps do not enter the catalog.
    private val profiles = buildMap<String, Profile> {
        fun allow(names: String, people: Boolean, vararg types: Type) {
            val profile = Profile(listOf(Type.IMPORTANT) + types,
                if (people) Sender.entries.toList() else listOf(Sender.ANY))
            for (name in names.split('|')) put(name, profile)
        }
        allow("WhatsApp|WhatsApp Business|Telegram|Signal|Discord|Teams|Slack", true,
            Type.MISSED_CALL, Type.URGENT, Type.DUE, Type.CHANGE, Type.MENTION, Type.TASK, Type.REPLY,
            Type.MEETING, Type.REMINDER, Type.QUESTION)
        allow("Gmail|Outlook|Proton Mail|Messages", true, Type.URGENT, Type.DUE, Type.CHANGE,
            Type.MENTION, Type.TASK, Type.REPLY, Type.MEETING, Type.DELIVERY, Type.TRAVEL, Type.REMINDER, Type.QUESTION)
        allow("Instagram|Threads|Snapchat|Facebook|LinkedIn|X|Reddit", true,
            Type.MENTION, Type.REPLY, Type.QUESTION, Type.URGENT, Type.REMINDER)
        allow("Drive|Docs|Sheets|Slides|GitHub|Trello|Figma|Notion", true,
            Type.MENTION, Type.REPLY, Type.QUESTION, Type.DUE, Type.TASK, Type.CHANGE)
        allow("Phone|Truecaller", false, Type.MISSED_CALL, Type.REMINDER)
        allow("Calendar|Notion Calendar|Zoom|Meet", false, Type.MEETING, Type.CHANGE, Type.REMINDER, Type.DUE)
        allow("Keep|Google Tasks|Todoist|TickTick|Microsoft To Do|Notes|Zoho Notebook", false,
            Type.TASK, Type.DUE, Type.REMINDER, Type.CHANGE)
        allow("Classroom|Coursera|Udemy|Khan Academy|Duolingo|Unacademy", false,
            Type.DUE, Type.REMINDER, Type.TASK, Type.CHANGE)
        allow("Maps|Uber|Ola|Rapido|Namma Yatri|IRCTC|Where is My Train|MakeMyTrip|redBus|RailOne|ixigo|ConfirmTkt|Cleartrip|Goibibo|Airbnb",
            false, Type.TRAVEL, Type.CHANGE, Type.REMINDER)
        allow("Amazon|Flipkart|Myntra|AJIO|Meesho|Blinkit|Zepto|Swiggy|Zomato|BigBasket|Porter|JioMart",
            false, Type.DELIVERY, Type.CHANGE, Type.REMINDER)
        allow("Weather|AccuWeather|Windy|Zoom Earth", false, Type.WEATHER, Type.CHANGE)
    }

    internal val catalog by lazy {
        BasicActions90kEngine.KNOWN_APPS.filter { it.canonicalName in profiles }.associateBy { it.packageName }
    }

    fun typesFor(packageName: String): List<Type> =
        catalog[packageName]?.let { profiles[it.canonicalName]?.types }.orEmpty()

    fun sendersFor(packageName: String): List<Sender> =
        catalog[packageName]?.let { profiles[it.canonicalName]?.senders }.orEmpty()

    fun countFor(apps: List<KnownAppEntry>): Int = apps.distinctBy { it.packageName }.sumOf {
        typesFor(it.packageName).size * sendersFor(it.packageName).size *
            Priority.entries.size * Freshness.entries.size * Status.entries.size
    }

    fun supported(rule: Rule): Boolean =
        rule.type in typesFor(rule.packageName) && rule.sender in sendersFor(rule.packageName)

    // Only package allowlists and enum choices are stored. Malformed or unknown
    // fields invalidate the configuration instead of broadening permission.
    internal fun encode(rules: List<Rule>): String? {
        if (rules.size > 256 || rules.any { !supported(it) }) return null
        return rules.distinct().joinToString("|") {
            "${it.packageName},${it.type},${it.priority},${it.freshness},${it.sender},${it.status}"
        }
    }

    internal fun decode(value: String): List<Rule> {
        if (value.length !in 1..32_768) return emptyList()
        val records = value.split('|', limit = 257)
        if (records.size > 256) return emptyList()
        return runCatching {
            records.map {
                val fields = it.split(',', limit = 7)
                require(fields.size == 6)
                val rule = Rule(fields[0], Type.valueOf(fields[1]), Priority.valueOf(fields[2]),
                    Freshness.valueOf(fields[3]), Sender.valueOf(fields[4]), Status.valueOf(fields[5]))
                require(supported(rule))
                rule
            }.distinct()
        }.getOrDefault(emptyList())
    }

    internal class Signal(
        val key: String, val app: KnownAppEntry, val postedAt: Long, val type: Type,
        val importance: Int, val sender: Sender, val hasButtons: Boolean,
        val reasons: Set<Type> = setOf(type)
    )

    private val privateTerms = Regex(
        """(?:^|[^\p{L}\p{M}])(?:o\W*t\W*p|pin|cvv|cvc|login|log in|sign in|signin|verification|verify|""" +
            """code|passcode|security|authentication|authenticate|two factor|2fa|mfa|password|reset|""" +
            """account|banking|debited|credited|transaction|balance|paid|refund|billed|invoice|purchase|""" +
            """credentials?|access key|token|passkey|magic link|log-in|sign-in|rupee|paisa|rs|""" +
            """card|cash|upi|payment|amount|rupees?|inr|withdrawal|deposit|recharge|credit|debit|""" +
            """नेटबैंकिंग|रुपये|राशि|खाता|भुगतान|पासकोड|कोड|ओटीपी|पैसे|बैंक|""" +
            """লেনদেন|টাকা|পাসওয়ার্ড|ওটিপি|কোড|ব্যাংক|পেমেন্ট)(?:$|[^\p{L}\p{M}])"""
    )
    private val groupedDigits = Regex("""(?:\p{Nd}[\s\p{P}\p{Cf}]*){4}""")
    private val promotional = Regex("""(?:^| )(?:promo|marketing|coupon|flash sale|offer ends|deal ends|discount|unsubscribe)(?: |$)""")
    private val invisible = Regex("""\p{Cf}""")
    private val spacing = Regex("""\s+""")

    // Keep every applicable tag. The highest-ranked matching reason is shown once.
    private val tags = listOf(
        Type.MISSED_CALL to listOf("missed call", "missed voice call", "missed video call", "मिस्ड कॉल", "মিসড কল"),
        Type.URGENT to listOf("urgent", "asap", "need help now", "right away", "तुरंत", "ज़रूरी", "जरूरी", "জরুরি"),
        Type.DUE to listOf("due soon", "due today", "deadline", "due tomorrow", "overdue", "आज जमा", "अंतिम तारीख", "সময়সীমা", "আজ জমা"),
        Type.CHANGE to listOf("rescheduled", "postponed", "cancelled", "canceled", "moved to", "time changed", "new time", "स्थगित", "रद्द", "বাতিল", "সময় বদল"),
        Type.MENTION to listOf("mentioned you", "tagged you", "mentioned your name", "आपको टैग", "আপনাকে ট্যাগ"),
        Type.TASK to listOf("assigned to you", "assigned you", "new assignment", "task assigned", "काम सौंपा", "কাজ দেওয়া"),
        Type.REPLY to listOf("please reply", "please respond", "reply needed", "needs your reply", "please confirm", "जवाब दें", "उत्तर दें", "উত্তর দিন"),
        Type.MEETING to listOf("meeting", "appointment", "conference", "event starts", "video call starts", "बैठक", "मीटिंग", "মিটিং", "সভা"),
        Type.DELIVERY to listOf("out for delivery", "delivered", "shipped", "package arriving", "order ready", "delivery today", "डिलीवरी", "पहुंच गया", "ডেলিভারি"),
        Type.TRAVEL to listOf("train delayed", "flight delayed", "boarding", "platform changed", "driver arrived", "driver is arriving", "cab arriving", "train arriving", "gate changed", "यात्रा", "फ्लाइट", "ट्रेन", "ট্রেন", "বিমান"),
        Type.REMINDER to listOf("reminder", "remind you", "starts soon", "याद दिलाना", "रिमाइंडर", "মনে করিয়ে", "রিমাইন্ডার"),
        Type.QUESTION to listOf("क्या", "কী", "কি"),
        Type.WEATHER to listOf("weather alert", "weather warning", "storm", "heavy rain", "heatwave", "thunderstorm", "flood warning", "भारी बारिश", "ঝড়", "বজ্রপাত")
    )
    private val tagPatterns by lazy {
        tags.map { (type, words) ->
            val options = words.joinToString("|") { Regex.escape(it) }
            type to Regex("""(?:^|[^\p{L}\p{M}])(?:$options)(?:$|[^\p{L}\p{M}])""")
        }
    }

    internal fun classify(
        packageName: String, key: String, postedAt: Long, importance: Int, sender: Sender, hasButtons: Boolean,
        visible: Boolean, sameUser: Boolean, allowed: Set<String>, body: String, extra: String = "",
        category: Type? = null
    ): Signal? {
        if (!visible || !sameUser || packageName !in allowed || key.isBlank() || postedAt <= 0 ||
            importance !in 1..5 || sender == Sender.ANY || body.isBlank() || body.length + extra.length > 4096) return null
        val app = catalog[packageName] ?: return null
        val value = (body + " " + extra).replace(invisible, "").lowercase().replace(spacing, " ")
        if (value.any { it in "₹$€£¥" } || "://" in value ||
            CommandSafety.isSensitiveLabel(value) || CommandSafety.redactOtp(value).second ||
            privateTerms.containsMatchIn(value) || groupedDigits.containsMatchIn(value) ||
            promotional.containsMatchIn(value)) return null
        val available = typesFor(packageName)
        val reasons = buildSet {
            if (category != null && category != Type.IMPORTANT && category in available) add(category)
            for ((type, pattern) in tagPatterns) {
                if (type in available && (pattern.containsMatchIn(value) ||
                        (type == Type.QUESTION && ('?' in value || '؟' in value)))) add(type)
            }
        }
        val tag = reasons.minByOrNull { it.ordinal } ?: return null
        return Signal(key, app, postedAt, tag, importance, sender, hasButtons, reasons)
    }

    private val order = compareByDescending<Signal> { it.importance }.thenBy { it.type.ordinal }
        .thenByDescending { it.postedAt }.thenBy { it.app.canonicalName }

    const val EXCLUSIONS = "Private, sensitive and text-free alerts are excluded."

    internal fun summarize(signals: Sequence<Signal>, rules: List<Rule>, now: Long): Result {
        val allowed = rules.filter(::supported).groupBy { it.packageName }
        if (allowed.isEmpty()) return Result("Choose an app and a rule first.")
        var nextExpiry = Long.MAX_VALUE
        val filtered = signals.mapNotNull { signal ->
            val matching = allowed[signal.app.packageName]?.filter { it.matches(signal, now) }.orEmpty()
            val selected = matching.minByOrNull { it.type.ordinal }?.type ?: return@mapNotNull null
            // A short rule can expire before a longer one for the same alert. Reclassify then.
            for (rule in matching) {
                val duration = rule.freshness.minutes * 60_000L
                if (signal.postedAt <= Long.MAX_VALUE - duration) {
                    nextExpiry = minOf(nextExpiry, signal.postedAt + duration)
                }
            }
            if (selected == Type.IMPORTANT || selected == signal.type) signal
            else Signal(signal.key, signal.app, signal.postedAt, selected, signal.importance,
                signal.sender, signal.hasButtons, signal.reasons)
        }.distinctBy { it.key }.sortedWith(order).toList()
        if (filtered.isEmpty()) return Result("No matching public alerts. $EXCLUSIONS", checked = true)
        val high = filtered.count { Priority.HIGH.matches(it.importance) }
        val items = filtered.take(20).map {
            Item(it.app.packageName, it.app.canonicalName, it.type.label,
                ((now - it.postedAt) / 60_000L).toInt(), Priority.HIGH.matches(it.importance))
        }
        val noun = if (filtered.size == 1) "alert" else "alerts"
        val suffix = if (filtered.size > items.size) " Showing the first ${items.size}." else ""
        return Result("${filtered.size} matching $noun, $high high priority.$suffix $EXCLUSIONS",
            items, high, filtered.size, nextExpiry.takeIf { it < Long.MAX_VALUE }, checked = true)
    }
}
