package `in`.goldenskaraoke.sankalp.brain

/** Shared numeric scale expansion for calculators and local amount parsers. */
internal object IndianNumbers {
    private val small = (
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen " +
            "sixteen seventeen eighteen nineteen"
        ).split(' ').withIndex().associate { (i, word) -> word to i }
    private val tens = "twenty thirty forty fifty sixty seventy eighty ninety".split(' ')
        .withIndex().associate { (i, word) -> word to (i + 2) * 10 }
    private val scales = mapOf(
        "thousand" to 1000, "hazar" to 1000, "हजार" to 1000,
        "lakh" to 100000, "lac" to 100000, "लाख" to 100000,
        "crore" to 10000000, "करोड़" to 10000000
    )
    private val scale = Regex(
        """(?<![\w.])([0-9]+(?:\.[0-9]+)?|(?:${tens.keys.joinToString("|")})(?:[ -](?:${small.keys.joinToString("|")}))?|${small.keys.joinToString("|")})\s*(${scales.keys.joinToString("|")})s?(?![\w.])"""
    )
    private val commaRun = Regex("""[0-9,]+""")
    private val grouped = Regex("""(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,2}(?:,[0-9]{2})+,[0-9]{3})""")

    /** Reject malformed separators instead of accidentally turning two amounts into one. */
    fun ungroup(text: String): String? {
        if (',' !in text) return text
        if (commaRun.findAll(text).any { ',' in it.value && !grouped.matches(it.value) }) return null
        return text.replace(",", "")
    }

    fun expand(text: String): String {
        if (scales.keys.none { it in text }) return text
        return scale.replace(text) { m ->
            val raw = m.groupValues[1]
            val value = raw.toDoubleOrNull() ?: words(raw)?.toDouble() ?: return@replace m.value
            val scaled = value * scales.getValue(m.groupValues[2])
            // Numbers beyond this bound no longer preserve paise in Double.
            if (scaled > 10_000_000_000_000.0) return@replace m.value
            val hundredths = kotlin.math.round(scaled * 100).toLong()
            if (kotlin.math.abs(scaled * 100 - hundredths) > 0.001) return@replace m.value
            val fraction = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
            (hundredths / 100).toString() + if (fraction.isEmpty()) "" else ".$fraction"
        }
    }

    private fun words(raw: String): Int? {
        small[raw]?.let { return it }
        val parts = raw.split(' ', '-')
        val base = tens[parts.first()] ?: return null
        if (parts.size == 1) return base
        val tail = small[parts.last()]?.takeIf { it in 1..9 } ?: return null
        return base + tail
    }
}
