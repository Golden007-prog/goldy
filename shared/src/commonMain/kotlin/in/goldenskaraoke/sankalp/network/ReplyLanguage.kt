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
    private val languages = names.keys.joinToString("|")
    private val output = Regex(
        """(?:^| )(?:(?:in|into) (?:(?:simple|plain|easy) )?($languages)|""" +
            """($languages)(?: (?:में|मे|mein|me|भाषा में|ভাষায়|e|te)|তে|য়|y))(?= |$)"""
    )
    private val languageOnly = Regex("""(?:please ($languages)|($languages) (?:please|only))""")
    private val quoted = Regex("""“[^”]*”|‘[^’]*’|"[^"]*"|'[^']*'|`[^`]*`""")
    private val separator = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val polite = Regex("""(?:^| )(?:please|kindly|कृपया|দয়া করে)(?= |$)""")
    private val spaces = Regex(" +")
    private val negative = Regex("""(?:^| )(?:not|don t|never|नहीं|मत|না|nahi|nahin)(?= |$)""")
    private val directive = Regex(
        """^(?:(?:can|could|would) you )?(?:answer|explain|respond|reply|translate|say|tell me|write|summari[sz]e|repeat)(?: |$)|""" +
            """(?:^| )(?:answer|reply|respond|explain|translate|बताओ|बताइए|बताइये|बताएं|समझाओ|समझाइए|समझाइये|बोलो|जवाब|उत्तर|""" +
            """batao|bataiye|samjhao|bolo|বলুন|বলো|বল|বুঝিয়ে|বোঝাও|লিখুন|লেখো|উত্তর|উত্তরটা|অনুবাদ)(?= |$)"""
    )
    private val brief = Regex(
        """(?:why|how so|again|repeat|shorter|simpler|simplify|continue|go on|tell me more|more|""" +
            """(?:say|explain|repeat|simplify) (?:it|that)(?: again)?|make (?:it|that) (?:shorter|simpler|clearer)|""" +
            """(?:give (?:me )?)?(?:an |another |one |one more )?example)"""
    )
    private val mixedFollowUp = Regex(
        """(?:(?:ek )?(?:aur )?(?:example|udaharan) (?:do|batao)|aur batao|phir se|samjhao|""" +
            """(?:एक )?(?:और )?(?:example|उदाहरण)(?: दो| दीजिए| बताओ)?|(?:इसे )?(?:आसान|simple) (?:करो|बनाओ)|""" +
            """(?:আরেকটা |আরেকটি |(?:আরও |আরো |আর )?(?:একটা |একটি )?)(?:example|উদাহরণ)(?: দাও| দিন)?|(?:এটা )?(?:সহজ|simple) করে (?:বলো|বলুন|দিন))"""
    )
    private val restatement = Regex(
        """(?:(?:can|could|would) you )?(?:answer|reply|respond|explain|translate|say|repeat|tell me)(?: it| that)?|""" +
            """(?:(?:इसे|यह|इसका|मुझे|isko|এটা|এটি|এটার) )?(?:बताओ|बताइए|बताइये|बताएं|समझाओ|समझाइए|समझाइये|बोलो|""" +
            """(?:जवाब|उत्तर) (?:दो|दीजिए|दें)|batao|bataiye|samjhao|bolo|বলো|বলুন|বল|বোঝাও|""" +
            """বুঝিয়ে (?:বলো|বলুন)|উত্তর(?:টা)? (?:দাও|দিন)|অনুবাদ (?:করো|করুন))"""
    )
    private val abbreviation = Regex("""[A-Z]{2,6}(?:[- ]?[0-9]{1,2})?[?!.]*""")

    private val definition = Regex("""^what (?:is|are|does) .+""")
    private val english = Regex("""(?:^| )(?:is|are|am|the|a|they|this|these|it|to|from|with|and)(?: |$)""")

    fun inspect(question: String): Cue {
        // Match only within the router's question limit. Keep the actual question untouched.
        val normalized = question.take(1000).replace(quoted, " quoted ").lowercase()
            .replace("ज़", "ज").replace("ज़", "ज").replace("য়", "য়")
            .replace(separator, " ").trim()
        languageOnly.matchEntire(normalized)?.let {
            return Cue(names[it.groupValues[1].ifEmpty { it.groupValues[2] }], follows = true, ambiguous = false)
        }
        val words = normalized.replace(polite, " ").trim().replace(spaces, " ")
        val target = if (negative.containsMatchIn(words)) null else output.findAll(words).singleOrNull()
        val remaining = if (target == null) words else words.removeRange(target.range).trim()
        val short = brief.matches(remaining)
        val more = short || mixedFollowUp.matches(remaining)
        val restate = target != null && (remaining.isEmpty() || remaining == "only" || restatement.matches(remaining))
        val definitionIn = target?.range?.last == words.lastIndex && definition.matches(remaining)
        val code = if (target != null && (more || restate || definitionIn || directive.containsMatchIn(remaining))) {
            names[target.groupValues[1].ifEmpty { target.groupValues[2] }]
        } else null
        return Cue(code, more || restate, short || abbreviation.matches(question.trim()))
    }

    // Infer only script, never a directive, from a permitted prior answer. An explicit
    // choice also survives short replies made up entirely of figures or acronyms.
    fun priorLocale(reply: String, request: AnswerRequest?): String? {
        if (request?.autoLanguage == false) return request.locale
        val letters = reply.filter(Char::isLetter)
        if (letters.length < 2) return null
        if (letters.all { it in 'A'..'Z' || it in 'a'..'z' } && english.containsMatchIn(reply.lowercase())) {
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
