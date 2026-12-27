package `in`.goldenskaraoke.sankalp.brain

/** Shared policy for voice preflight, accessibility actions and workflow execution. */
object CommandSafety {
    private val emergency = setOf("100", "101", "102", "108", "112", "911")
    private val passwordApp = setOf("open 1password", "1password", "launch 1password")

    /** Normalize spoken separators, native decimal digits and common dialler prefixes. */
    fun isEmergencyNumber(raw: String): Boolean {
        val digits = buildString {
            for (c in raw.substringBefore(',').substringBefore(';')) {
                c.digitToIntOrNull()?.let { append(it) }
            }
        }.trimStart('0')
        return digits in emergency || digits.removePrefix("91") in emergency
    }

    // Accessibility metadata contains both camelCase identifiers and spoken text.
    private val boundary = Regex("""([a-z])([A-Z])""")
    private val noise = Regex("""[^\p{L}\p{M}]+""")
    private val invisible = Regex("""\p{Cf}""")
    private val credentials = Regex(
        """ (?:o ?t ?p|m?pin|p i n|c ?v ?[vc]|password|passcode|passphrase|secret|""" +
            """one time (?:password|passcode|code)|card (?:number|expiry|details)|""" +
            """(?:security|verification|verification pin|login|auth|access|confirmation) code|""" +
            """otp(?:field|input|code|edittext|view)|pin(?:code|field|input|edittext)|""" +
            """upi ?pin|ओटीपी|पिन|पासवर्ड|पासकोड|ओ टी पी|ওটিপি|ও টি পি|পাসওয়ার্ড|পাসওয়ার্ড|পাসকোড|পিন|ஓடிபி|ఓటీపీ|ઓટીપી|ಒಟಿಪಿ|ഒടിപി|ਓਟੀਪੀ|ଓଟିପି) """
    )
    private val payment = Regex(
        """ (?:p ?a ?y|pay(?:ment|ments|now|bill|tm)|u ?p ?i|check ?out|""" +
            """place (?:my |your |the |this )?order|placeorder|confirm order|buy now|""" +
            """send (?:money|payment|cash)|transfer|debit|credit card|bank|net ?banking|""" +
            """razorpay|gpay|phonepe|bhim|autopay|paywall|proceedtopay|confirm[ ]?payment|""" +
            """भुगतान|पेमेंट|पैसे भेजो|यूपीआई|पे करें|ऑर्डर दें|পেমেন্ট|টাকা পাঠাও|""" +
            """கட்டணம்|பணம் செலுத்து|చెల్లించండి|पेमेंट करा|ચુકવણી|ಪಾವತಿ|പണമടയ്ക്കുക|ਭੁਗਤਾਨ|ଦେୟ) """
    )
    private val manipulation = Regex(
        """ (?:tap|click|press|hit|hold|select|touch|choose|submit|type|write|dictate|enter|""" +
            """paste|read|copy|tell|send|share|speak|show|repeat|confirm|transfer|""" +
            """टैप|क्लिक|दबाओ|दबाएं|লিখো|চাপুন|அழுத்து|నొక్కు|દબાવો|ಒತ್ತಿ|അമർത്തുക|ਦਬਾਓ|ଦବାନ୍ତୁ) """
    )
    private val otpContext = Regex(
        """ (?:code|kyc|verify|verification|banking|authentication|secure|validation|bank|upi|login|""" +
            """कोड|बैंक|কোড|ব্যাঙ্ক|ব্যাংক|பின்|குறியீடு|కోడ్|ಕೋಡ್|કોડ|കോഡ്|ਕੋਡ|କୋଡ୍|کوڈ) """
    )
    // A distant noun ("reading type") must not turn the time of a weekly plan into a code.
    // Retain unrestricted masking for credentials, banks, clipboard and direct entry requests.
    private val entry = Regex(""" clipboard |^ (?:please )?(?:type|enter|paste|dictate|likho|लिखो|লিখো) """)
    private val nearEntry = Regex("""(?:^|[^\p{L}])(?:type|enter|paste|dictate|likho|लिखो|লিখো)\b(?:\s+\p{L}+){0,3}[^\p{L}]*\p{Nd}""", RegexOption.IGNORE_CASE)

    private fun words(text: String): String {
        val visible = text.replace(invisible, "")
        val normal = visible.lowercase().replace(noise, " ")
        if (!boundary.containsMatchIn(visible)) return " $normal "
        val separated = boundary.replace(visible, "$1 $2").lowercase().replace(noise, " ")
        return " $normal $separated "
    }

    fun isSensitiveField(text: String): Boolean = credentials.containsMatchIn(words(text))

    fun isSensitiveLabel(text: String): Boolean {
        val tokens = words(text)
        return credentials.containsMatchIn(tokens) || payment.containsMatchIn(tokens)
    }

    /** Opening an app by name is distinct from pressing its payment controls. */
    fun blocksCommand(text: String): Boolean {
        if (text.trim().lowercase() in passwordApp) return false
        val tokens = words(text)
        val sensitive = credentials.containsMatchIn(tokens)
        if (sensitive && text.any { it.isDigit() }) return true
        if (manipulation.containsMatchIn(tokens) && (sensitive || payment.containsMatchIn(tokens))) return true
        if (tokens.trimStart().startsWith("pay ") || tokens.trimStart().startsWith("transfer ")) return true
        if (tokens.contains(" place order ") || tokens.contains(" checkout ") || tokens.contains(" check out ")) return true
        return text.any { it.isDigit() } && otpContext.containsMatchIn(tokens) && redactOtp(text).second
    }

    /**
     * Mask a code before truncation, speech, display or upload. Codes can
     * be split by dictation and can use non-ASCII digits. A clipboard consisting
     * solely of a short code has no surrounding bank or verification keywords.
     */
    fun redactOtp(text: String): Pair<String, Boolean> {
        if (text.none { it.isDigit() }) return text to false
        val tokens = words(text)
        val credential = credentials.containsMatchIn(tokens)
        if (tokens.isNotBlank() && !credential &&
            !otpContext.containsMatchIn(tokens) && !payment.containsMatchIn(tokens) && !entry.containsMatchIn(tokens) &&
            !nearEntry.containsMatchIn(text.replace(invisible, ""))
        ) return text to false
        val masked = StringBuilder()
        var cursor = 0
        var i = 0
        while (i < text.length) {
            if (!text[i].isDigit()) { i++; continue }
            val start = i
            var end = i
            var digits = 0
            while (i < text.length && !text[i].isLetter()) {
                if (text[i].isDigit()) {
                    digits++
                    end = i + 1
                }
                i++
            }
            if (digits in 4..8 || (digits > 8 && tokens.isNotBlank()) || (digits == 3 && credential)) {
                masked.append(text, cursor, start).append("[BLOCKED_OTP]")
                cursor = end
            }
        }
        if (cursor == 0) return text to false
        return masked.append(text, cursor, text.length).toString() to true
    }
}
