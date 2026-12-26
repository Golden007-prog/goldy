package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** A device fact, independent of the screen, network, profile, and the last assistant reply. */
object ClockQuestions {
    private val spaces = Regex("""[\s,،]+""")
    private val polite = Regex("""^(?:(?:can|could|would|will) you (?:please )?|please |kindly |just |zara |ज़रा |जरा |कृपया )?(?:tell me |show me |give me |let me know |do you know )?""")
    private val ending = Regex("""(?: right now| now| please| for me| here| at the moment| on my phone){1,3}$""")
    private val time = Regex(
        """(?:what time (?:is it|it is|is it there|is this|is now|it is there|it is currently|is it currently)|what time|what(?:'s|s| is) (?:the )?(?:current |local |exact |present )?time(?: is it| it is)?|(?:the )?(?:current |local |exact |present )?time|time (?:please|bata(?:o| do)|kya (?:hai|hua|hua hai))|kitn[ae] (?:time hua|baj[ae] (?:hain?|hua)|baj rahe (?:hain?|hai)))"""
    )
    private val date = setOf("date", "the date", "what date is today", "what is the date", "what's the date", "today's date", "todays date",
        "what date is it", "what date it is", "what day is it", "what day it is", "what day is today", "what day is it today",
        "what is today's date", "what's today's date", "what is the date today", "what's the date today", "aaj ki tareekh")
    private val both = Regex("""(?:(?:what(?:'s|s| is) )?(?:the )?(?:current )?)(?:time and date|date and time)(?: is it| it is| today)?""")
    private val extra = setOf(
        "कितना टाइम हुआ है", "कितने बजे हैं", "क्या समय हुआ है", "क्या टाइम हुआ है", "कितने बज रहे हैं", "समय क्या है",
        "अभी कितने बजे हैं", "अभी कितने बज रहे हैं", "टाइम क्या है", "व्हाट टाइम इट इज", "व्हाट टाइम इज़ इट",
        "কটা বাজে", "কয়টা বাজে", "এখন কয়টা বাজে", "এখন কয়টা বাজে", "এখন কটা বাজে", "এখন ক'টা বাজে",
        "ক'টা বাজে", "কটা বেজেছে", "এখন কটা বেজেছে", "সময় কত", "এখন সময় কত", "টাইম কত", "হোয়াট টাইম ইট ইজ",
        "இப்போது என்ன நேரம்", "இப்போ மணி என்ன", "இப்போது மணி என்ன", "ఇప్పుడు సమయం ఎంత", "ఇప్పుడు టైమ్ ఎంత",
        "ಈಗ ಸಮಯ ಎಷ್ಟು", "ഇപ്പോൾ എത്രയായി", "ഇപ്പോൾ സമയം എത്രയായി", "आता किती वाजले आहेत", "आता किती वाजले",
        "ਹੁਣ ਕੀ ਸਮਾਂ ਹੋਇਆ ਹੈ", "ਹੁਣ ਕਿੰਨੇ ਵਜੇ ਹਨ", "હમણાં કેટલા વાગ્યા છે", "અત્યારે કેટલા વાગ્યા",
        "ବର୍ତ୍ତମାନ କେତେ ବାଜିଛି", "ଏବେ କେତେ ବାଜିଲା", "اب کیا وقت ہے", "ابھی کیا وقت ہے",
        "হোয়াট টাইম ইজ ইট", "நேரம் என்ன", "மணி என்ன", "ఎంత సమయం అయింది", "എത്ര മണിയായി", "સમય કેટલો થયો"
    )

    private fun normalized(raw: String): String = WakeWordMatcher.commandPayload(raw.replace(spaces, " ")).lowercase()
        .replace('’', '\'').replace(spaces, " ").trim().replaceFirst(polite, "").replace(ending, "")

    private fun kind(q: String) = when {
        q in date -> "date"
        q in extra || time.matches(q.removePrefix("abhi ")) -> "time"
        else -> null
    }

    fun simpleKind(text: String): String? = if (text.length in 3..150) kind(normalized(text)) else null

    /** Return null for timers, settings, messages, arithmetic, or ambiguous questions. */
    fun answer(raw: String): String? = answer(raw, null, null)

    internal fun answer(raw: String, at: Instant?, zone: TimeZone?): String? {
        if (raw.length !in 3..150) return null
        val q = normalized(raw)
        if (q.isBlank()) return null
        val type = kind(q) ?: when {
            both.matches(q) || q == "what time and date is it" || q == "what date and time is it" -> "both"
            else -> {
                val city = q.substringAfterLast(" in ", "")
                if (city.isNotBlank()) {
                    val prefix = q.removeSuffix(" in $city")
                    if (kind(prefix) == "time" || both.matches(prefix)) {
                        return OfflineClock.evaluate("time in $city", at, zone)
                    }
                }
                // Reuse the exact multilingual aliases. Never promote arbitrary text to an action.
                if (q.all { it.code < 128 } && "time" !in q && "baj" !in q && "date" !in q) return null
                EverydaySpeech.canonical(raw).takeIf { it == "time" || it == "date" } ?: return null
            }
        }
        val stamp = (at ?: Clock.System.now()).toLocalDateTime(zone ?: TimeZone.currentSystemDefault())
        val local = timeText(stamp, q)
        if (type == "time") return local
        val day = stamp.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
        val month = stamp.month.name.lowercase().replaceFirstChar { it.uppercase() }
        val calendar = "$day, ${stamp.dayOfMonth} $month ${stamp.year}"
        return if (type == "date") "Today is $calendar." else "$calendar · $local"
    }

    private fun timeText(t: LocalDateTime, q: String): String {
        val hour = (t.hour + 11) % 12 + 1
        val minute = t.minute.toString().padStart(2, '0')
        val period = if (t.hour < 12) "AM" else "PM"
        val clock = "$hour:$minute"
        fun periodName(morning: String, afternoon: String, evening: String, night: String) = when (t.hour) {
            in 5..11 -> morning
            in 12..15 -> afternoon
            in 16..19 -> evening
            else -> night
        }
        return when {
            q.any { it in '\u0b80'..'\u0bff' } -> "இப்போது ${periodName("காலை", "மதியம்", "மாலை", "இரவு")} $clock."
            q.any { it in '\u0c00'..'\u0c7f' } -> "ఇప్పుడు ${periodName("ఉదయం", "మధ్యాహ్నం", "సాయంత్రం", "రాత్రి")} $clock."
            q.any { it in '\u0c80'..'\u0cff' } -> "ಈಗ ${periodName("ಬೆಳಿಗ್ಗೆ", "ಮಧ್ಯಾಹ್ನ", "ಸಂಜೆ", "ರಾತ್ರಿ")} $clock ಆಗಿದೆ."
            q.any { it in '\u0d00'..'\u0d7f' } -> "ഇപ്പോൾ ${periodName("രാവിലെ", "ഉച്ചയ്ക്ക്", "വൈകുന്നേരം", "രാത്രി")} $clock ആണ്."
            "वाज" in q -> "आता ${periodName("सकाळचे", "दुपारचे", "संध्याकाळचे", "रात्रीचे")} $clock वाजले आहेत."
            q.any { it in '\u0a00'..'\u0a7f' } -> "ਹੁਣ $clock $period ਹੈ।"
            q.any { it in '\u0a80'..'\u0aff' } -> "અત્યારે ${periodName("સવારના", "બપોરના", "સાંજના", "રાતના")} $clock થયા છે."
            q.any { it in '\u0b00'..'\u0b7f' } -> "ବର୍ତ୍ତମାନ ${periodName("ସକାଳ", "ଅପରାହ୍ନ", "ସନ୍ଧ୍ୟା", "ରାତି")} $clock।"
            q.any { it in '\u0600'..'\u06ff' } -> "اب ${periodName("صبح", "دوپہر", "شام", "رات")} کے $clock ہیں۔"
            q.any { it in '\u0980'..'\u09ff' } -> {
                val part = when (t.hour) { in 5..11 -> "সকাল"; in 12..15 -> "দুপুর"; in 16..17 -> "বিকেল"; in 18..19 -> "সন্ধ্যা"; else -> "রাত" }
                if (t.minute == 0) "এখন $part ${hour}টা।" else "এখন $part ${hour}টা ${t.minute} মিনিট।"
            }
            q.any { it in '\u0900'..'\u097f' } && "वाज" !in q -> {
                val part = when (t.hour) { in 5..11 -> "सुबह"; in 12..15 -> "दोपहर"; in 16..19 -> "शाम"; else -> "रात" }
                "अभी $part के $hour:$minute बजे हैं।"
            }
            "baj" in q || "bata" in q || "kya" in q || "abhi" in q -> "Abhi $hour:$minute $period hai."
            else -> "It’s $hour:$minute $period."
        }
    }
}
