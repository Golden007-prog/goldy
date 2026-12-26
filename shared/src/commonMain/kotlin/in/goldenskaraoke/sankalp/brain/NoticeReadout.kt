package `in`.goldenskaraoke.sankalp.brain

/** Spoken words are drawn from fixed catalog names and categories, never notification text. */
internal object NoticeReadout {
    private val hindi = listOf(
        "सूचना", "मिस्ड कॉल", "ज़रूरी अनुरोध", "समय सीमा पास है", "योजना बदली है", "आपका ज़िक्र है",
        "नया काम", "जवाब चाहिए", "बैठक", "डिलीवरी की खबर", "यात्रा की खबर", "याद दिलाना", "सवाल", "मौसम की चेतावनी"
    )
    private val bengali = listOf(
        "বিজ্ঞপ্তি", "মিসড কল", "জরুরি অনুরোধ", "সময়সীমা কাছে", "পরিকল্পনা বদলেছে", "আপনার উল্লেখ আছে",
        "নতুন কাজ", "উত্তর দরকার", "মিটিং", "ডেলিভারির খবর", "যাত্রার খবর", "রিমাইন্ডার", "প্রশ্ন", "আবহাওয়ার সতর্কতা"
    )

    fun setup(locale: String, noApps: Boolean): String = when (locale.take(2).lowercase()) {
        "hi" -> if (noApps) "पहले चुनें कि किन ऐप की सूचनाएँ देखनी हैं।" else "सेटिंग में सूचनाएँ पढ़ने की अनुमति दें।"
        "bn" -> if (noApps) "আগে বেছে নিন কোন অ্যাপের খবর চান।" else "সেটিংসে বিজ্ঞপ্তি পড়ার অনুমতি দিন।"
        else -> if (noApps) "Choose which apps to check first." else "Allow notification access to check these apps."
    }

    fun describe(result: NoticeDigest.Result, rules: List<NoticeDigest.Rule>, locale: String, now: Long): String? {
        val language = locale.take(2).lowercase()
        if (rules.isEmpty() || result.nextExpiryAt?.let { it <= now } == true) return null
        if (!result.checked) return when (language) {
            "hi" -> "अभी सूचनाएँ नहीं देख पाया। फिर कोशिश करें।"
            "bn" -> "এখন বিজ্ঞপ্তি দেখা যায়নি। আবার চেষ্টা করুন।"
            else -> "I couldn’t check your alerts. Please try again."
        }
        if (result.totalCount == 0) return when (language) {
            "hi" -> "चुने हुए ऐप में कोई मेल खाती सार्वजनिक सूचना नहीं है।"
            "bn" -> "বাছাই করা অ্যাপে মিলে যাওয়া কোনো প্রকাশ্য বিজ্ঞপ্তি নেই।"
            else -> "No matching public alerts from your selected apps."
        }
        val examples = mutableListOf<String>()
        for (item in result.items) {
            val name = NoticeDigest.catalog[item.packageName]?.canonicalName ?: return null
            val type = NoticeDigest.typesFor(item.packageName).find { it.label == item.reason } ?: return null
            if (rules.none { it.packageName == item.packageName && NoticeDigest.supported(it) &&
                (it.type == type || it.type == NoticeDigest.Type.IMPORTANT) }) return null
            val reason = when (language) {
                "hi" -> hindi[type.ordinal]
                "bn" -> bengali[type.ordinal]
                else -> type.label
            }
            val line = "$name, $reason."
            if (examples.size < 3 && line !in examples) examples += line
        }
        if (examples.isEmpty()) return null
        val n = result.totalCount
        val count = if (n > 99) "99+" else n.toString()
        val high = result.highPriorityCount.takeIf { it in 1..99 } ?: 0
        val lead = when (language) {
            "hi" -> "$count सूचनाएँ मिलीं।" + if (high > 0) " इनमें $high ज़रूरी हैं।" else ""
            "bn" -> "${count}টি বিজ্ঞপ্তি মিলেছে।" + if (high > 0) " এর মধ্যে ${high}টি জরুরি।" else ""
            else -> (if (n == 1) "One matching alert." else "$count matching alerts.") +
                if (high > 0) " $high high priority." else ""
        }
        return lead + " " + examples.joinToString(" ")
    }
}
