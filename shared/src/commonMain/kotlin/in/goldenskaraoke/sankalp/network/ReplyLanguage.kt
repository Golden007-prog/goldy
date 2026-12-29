package `in`.goldenskaraoke.sankalp.network

import kotlinx.serialization.json.JsonObject

/** Existing assistant_chat fields. A one-turn choice never changes the saved voice or language. */
internal data class AnswerRequest(val locale: String, val autoLanguage: Boolean, val previousTurn: JsonObject?)

/** Only inspect the current user's question. Never interpret the answer, screen or reading as instructions. */
internal object ReplyLanguage {
    data class Cue(val target: String?, val follows: Boolean, val ambiguous: Boolean)

    private val names = mapOf(
        "english" to "en", "इंग्लिश" to "en", "अंग्रेजी" to "en", "ইংরেজি" to "en", "ইংরেজী" to "en", "ইংলিশ" to "en",
        "hindi" to "hi", "हिंदी" to "hi", "हिन्दी" to "hi", "হিন্দি" to "hi", "হিন্দী" to "hi",
        "bengali" to "bn", "bangla" to "bn", "बंगला" to "bn", "बांग्ला" to "bn", "बंगाली" to "bn", "বাংলা" to "bn",
        "tamil" to "ta", "telugu" to "te", "marathi" to "mr", "gujarati" to "gu", "kannada" to "kn",
        "malayalam" to "ml", "punjabi" to "pa", "odia" to "od", "oriya" to "od", "assamese" to "as",
        "urdu" to "ur", "उर्दू" to "ur", "উর্দু" to "ur"
    )
    // Tokenize here rather than creating a platform-specific regex during object
    // initialization. Keep combining marks attached to their original word.
    private val quotes = mapOf('“' to '”', '‘' to '’', '"' to '"', '\'' to '\'', '`' to '`')
    private val marks = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK,
        CharCategory.ENCLOSING_MARK, CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER)
    private fun words(question: String): List<String> {
        val text = question.take(1000).lowercase().replace("ज़", "ज").replace("ज़", "ज").replace("য়", "য়")
        val tokens = mutableListOf<String>()
        var at = 0
        while (at < text.length) {
            val close = quotes[text[at]]?.let { text.indexOf(it, at + 1) } ?: -1
            if (close > at) {
                tokens += "quoted"
                at = close + 1
                continue
            }
            val start = at
            while (at < text.length && (text[at].isLetterOrDigit() || text[at].category in marks)) at++
            if (start < at) tokens += text.substring(start, at) else at++
        }
        return tokens
    }

    private val modifiers = setOf("simple", "plain", "easy")
    private val suffixes = setOf("में", "मे", "mein", "me", "ভাষায়", "e", "te")
    private val endings = listOf("তে", "য়", "y")
    private val negative = setOf("not", "never", "नहीं", "मत", "না", "nahi", "nahin")
    private val english = setOf("is", "are", "am", "the", "a", "they", "this", "these", "it", "to", "from", "with", "and")
    private val polite = setOf("please", "kindly", "कृपया")
    private val openers = listOf("", "can you ", "could you ", "would you ")
    private val actions = listOf("answer", "reply", "respond", "explain", "translate", "say", "repeat", "tell me")
    private val instructions = actions + listOf("write", "summarize", "summarise")
    private val directives = setOf("answer", "reply", "respond", "explain", "translate",
        "बताओ", "बताइए", "बताइये", "बताएं", "समझाओ", "समझाइए", "समझाइये", "बोलो", "जवाब", "उत्तर",
        "batao", "bataiye", "samjhao", "bolo", "বলুন", "বলো", "বল", "বুঝিয়ে", "বোঝাও", "লিখুন", "লেখো", "উত্তর", "উত্তরটা", "অনুবাদ")
    private val brief = buildSet {
        addAll(listOf("why", "how so", "again", "repeat", "shorter", "simpler", "simplify", "continue", "go on", "tell me more", "more"))
        for (pronoun in listOf("it", "that")) {
            for (verb in listOf("say", "explain", "repeat", "simplify")) {
                add("$verb $pronoun")
                add("$verb $pronoun again")
            }
            for (adj in listOf("shorter", "simpler", "clearer")) add("make $pronoun $adj")
        }
        for (verb in listOf("", "give ", "give me "))
            for (article in listOf("", "an ", "another ", "one ", "one more ")) add(verb + article + "example")
    }
    private val mixedFollowUp = buildSet {
        addAll(listOf("aur batao", "phir se", "samjhao"))
        fun variants(prefixes: List<String>, nouns: List<String>, endings: List<String>) {
            for (prefix in prefixes) for (noun in nouns) for (ending in endings) add(prefix + noun + ending)
        }
        variants(listOf("", "ek ", "aur ", "ek aur "), listOf("example", "udaharan"), listOf(" do", " batao"))
        variants(listOf("", "एक ", "और ", "एक और "), listOf("example", "उदाहरण"), listOf("", " दो", " दीजिए", " बताओ"))
        variants(listOf("", "इसे "), listOf("आसान", "simple"), listOf(" करो", " बनाओ"))
        variants(listOf("আরেকটা ", "আরেকটি "), listOf("example", "উদাহরণ"), listOf("", " দাও", " দিন"))
        for (prefix in listOf("", "আরও ", "আরো ", "আর "))
            variants(listOf(prefix, prefix + "একটা ", prefix + "একটি "), listOf("example", "উদাহরণ"), listOf("", " দাও", " দিন"))
        variants(listOf("", "এটা "), listOf("সহজ", "simple"), listOf(" করে বলো", " করে বলুন", " করে দিন"))
    }
    private val restatement = buildSet {
        for (prefix in openers) for (verb in actions) for (tail in listOf("", " it", " that")) add(prefix + verb + tail)
        for (prefix in listOf("", "इसे ", "यह ", "इसका ", "मुझे ", "isko ", "এটা ", "এটি ", "এটার "))
            for (phrase in listOf("बताओ", "बताइए", "बताइये", "बताएं", "समझाओ", "समझाइए", "समझाइये", "बोलो",
                "जवाब दो", "जवाब दीजिए", "जवाब दें", "उत्तर दो", "उत्तर दीजिए", "उत्तर दें",
                "batao", "bataiye", "samjhao", "bolo", "বলো", "বলুন", "বল", "বোঝাও", "বুঝিয়ে বলো", "বুঝিয়ে বলুন",
                "উত্তর দাও", "উত্তর দিন", "উত্তরটা দাও", "উত্তরটা দিন", "অনুবাদ করো", "অনুবাদ করুন")) add(prefix + phrase)
    }

    private data class Target(val code: String, val range: IntRange)

    private fun target(tokens: List<String>, i: Int): Target? {
        val word = tokens[i]
        val next = tokens.getOrNull(i + 1)
        if (word == "in" || word == "into") {
            val end = if (next in modifiers) i + 2 else i + 1
            return names[tokens.getOrNull(end)]?.let { Target(it, i..end) }
        }
        val code = names[word]
        if (code != null) {
            if (next in suffixes) return Target(code, i..i + 1)
            if (next == "भाषा" && tokens.getOrNull(i + 2) == "में") return Target(code, i..i + 2)
        }
        for (suffix in endings) if (word.endsWith(suffix)) {
            names[word.removeSuffix(suffix)]?.let { return Target(it, i..i) }
        }
        return null
    }

    private fun abbreviation(question: String): Boolean {
        val text = question.trim().trimEnd('?', '!', '.')
        val letters = text.takeWhile { it in 'A'..'Z' }.length
        if (letters !in 2..6) return false
        if (letters == text.length) return true
        val suffix = text.drop(letters + if (text[letters] in "- ") 1 else 0)
        return suffix.length in 1..2 && suffix.all { it in '0'..'9' }
    }

    fun inspect(question: String): Cue {
        val raw = words(question)
        if (raw.size == 2) {
            val name = when {
                raw.first() == "please" -> raw.last()
                raw.last() == "please" || raw.last() == "only" -> raw.first()
                else -> ""
            }
            names[name]?.let { return Cue(it, follows = true, ambiguous = false) }
        }
        val tokens = raw.filterIndexed { i, word ->
            word !in polite && !(word == "দয়া" && raw.getOrNull(i + 1) == "করে") &&
                !(word == "করে" && raw.getOrNull(i - 1) == "দয়া")
        }
        val negated = tokens.any { it in negative } || tokens.indices.any { tokens[it] == "don" && tokens.getOrNull(it + 1) == "t" }
        val requested = if (negated) null else tokens.indices.asSequence().mapNotNull { target(tokens, it) }.singleOrNull()
        val rest = if (requested == null) tokens else tokens.filterIndexed { i, _ -> i !in requested.range }
        val remaining = rest.joinToString(" ")
        val short = remaining in brief
        val more = short || remaining in mixedFollowUp
        val restate = requested != null && (remaining.isEmpty() || remaining == "only" || remaining in restatement)
        val definition = requested?.range?.last == tokens.lastIndex && rest.size >= 3 &&
            rest[0] == "what" && rest[1] in setOf("is", "are", "does")
        val directive = rest.any { it in directives } || openers.any { prefix ->
            instructions.any { remaining == prefix + it || remaining.startsWith(prefix + it + " ") }
        }
        val code = requested?.code?.takeIf { more || restate || definition || directive }
        return Cue(code, more || restate, short || abbreviation(question))
    }

    // Infer only script, never a directive, from a permitted prior answer. An explicit
    // choice also survives short replies made up entirely of figures or acronyms.
    fun priorLocale(reply: String, request: AnswerRequest?): String? {
        if (request?.autoLanguage == false) return request.locale
        val letters = reply.filter(Char::isLetter)
        if (letters.length < 2) return null
        if (letters.all { it in 'A'..'Z' || it in 'a'..'z' } && reply.lowercase().split(' ').any { it in english }) {
            return request?.locale?.takeIf { it.startsWith("en-") } ?: "en-IN"
        }
        val scripts = letters.groupingBy { c ->
            when (c.code) {
                in 0x0900..0x097f -> if (request?.locale == "mr-IN") "mr" else "hi"
                in 0x0980..0x09ff -> if (request?.locale == "as-IN") "as" else "bn"
                in 0x0b80..0x0bff -> "ta"
                in 0x0c00..0x0c7f -> "te"
                in 0x0c80..0x0cff -> "kn"
                in 0x0d00..0x0d7f -> "ml"
                in 0x0a80..0x0aff -> "gu"
                in 0x0a00..0x0a7f -> "pa"
                in 0x0b00..0x0b7f -> "od"
                in 0x0600..0x06ff -> "ur"
                else -> null
            }
        }.eachCount()
        return scripts.entries.firstOrNull { it.value * 2 > letters.length }?.key?.let { "$it-IN" }
    }
}
