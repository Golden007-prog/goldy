package `in`.goldenskaraoke.sankalp.brain

/** Reuse the Money screen's exact arithmetic. The full utterance must be one comparison.
 * Missing delivery fees are never inferred, and no provider or merchant is consulted. */
internal object PriceQuestion {
    private const val amount = """₹?\s*(\d{1,8}(?:\.\d{1,2})?)"""
    private val question = Regex(
        """(?:compare(?: prices)? |तुलना करो |তুলনা করো )?(online|ऑनलाइन|অনলাইন) $amount""" +
            """(?: (?:plus|और|ও|\+))? (?:delivery|shipping|डिलीवरी|ডেলিভারি) $amount""" +
            """(?: (?:vs|versus|and|और|ও|से))? (?:local|local shop|shop|दुकान|দোকান) $amount"""
    )
    private fun rupees(value: Long): String =
        "₹${value / 100}" + if (value % 100 == 0L) "" else ".${(value % 100).toString().padStart(2, '0')}"

    fun answer(input: String): String? {
        val text = input.lowercase().map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")
        val (language, online, delivery, local) = question.matchEntire(text)?.destructured ?: return null
        val comparison = compareMarket(online, local, delivery, "", "1", "1") ?: return null
        val total = rupees(comparison.delivered)
        val shop = rupees(comparison.local)
        val difference = rupees(comparison.differencePerUnit)
        val equal = comparison.local == comparison.delivered
        val cheaper = comparison.local < comparison.delivered
        return when (language) {
            "ऑनलाइन" -> "डिलीवरी सहित $total, दुकान में $shop। " + when {
                equal -> "दोनों बराबर हैं।"
                cheaper -> "दुकान में $difference कम।"
                else -> "ऑनलाइन $difference कम।"
            }
            "অনলাইন" -> "ডেলিভারি সহ $total, দোকানে $shop। " + when {
                equal -> "দুটোই সমান।"
                cheaper -> "দোকানে $difference কম।"
                else -> "অনলাইনে $difference কম।"
            }
            else -> "Delivered $total, local shop $shop. " + when {
                equal -> "Same price."
                cheaper -> "Save $difference at the shop."
                else -> "Save $difference online."
            }
        }
    }
}
