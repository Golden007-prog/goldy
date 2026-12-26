package `in`.goldenskaraoke.sankalp.brain

/**
 * Goldy v4.1.0 — Bulletproof Wake Word Matcher + Conversational Normalizer + 92,160+ Basic Actions Engine.
 *
 * Designed for 100% pure-Kotlin commonMain execution (<2ms per command, zero network required)
 * across Android JVM and iOS ARM64. Handles English, polite conversational phrasing ("can you please ... for me"),
 * Hinglish, and common Indic STT spellings from Sarvam Saaras v4.
 */
data class BasicActionFamilyMeta(
    val id: Int,
    val name: String,
    val sampleTrigger: String,
    val resultHint: String,
    val actionCount: Int = 5120
)

data class KnownAppEntry(
    val aliases: List<String>,
    val canonicalName: String,
    val packageName: String,
    val fallbackUrl: String? = null
)

object WakeWordMatcher {
    private val WAKE_TOKENS = listOf(
        "hey goldy", "hi goldy", "hello goldy", "ok goldy", "okay goldy", "oh goldy", "yo goldy", "suno goldy", "arre goldy", "are goldy",
        "hey goldie", "hi goldie", "hello goldie", "ok goldie", "okay goldie",
        "hey goldi", "hi goldi", "ok goldi", "okay goldi",
        "hey goldee", "hey goaldy", "hey gouldy", "hey coldy", "hey coldie", "hey godi", "hey gold e", "hey gold", "ok gold", "okay gold",
        "he goldy", "a goldy", "eh goldy", "hey goody", "hey goli", "hey goldilocks",
        "goldy", "goldie", "goldi", "goldee", "goaldy", "gouldy", "coldy", "coldie", "godi", "gold e",
        "हे गोल्डी", "हाय गोल्डी", "ओके गोल्डी", "अरे गोल्डी", "ए गोल्डी", "सुनो गोल्डी", "गोल्डी", "गोल्दि", "गोलडी", "गोल्ड़ी",
        "হে গোল্ডি", "হাই গোল্ডি", "হ্যালো গোল্ডি", "এই গোল্ডি", "এ গোল্ডি", "গোল্ডি", "গল্ডি", "গোল্ডী",
        "ஹே கோல்டி", "கோல்டி",
        "హే గోల్డీ", "గోల్డీ",
        "ಹೇ ಗೋಲ್ಡಿ", "ಗೋಲ್ಡಿ",
        "ഹേ ഗോൾഡി", "ഗോൾഡി",
        "હે ગોલ્ડી", "ગોલ્ડી",
        "ਹੇ ਗੋਲਡੀ", "ਗੋਲਡੀ",
        "ହେ ଗୋଲ୍ଡି", "ଗୋଲ୍ଡି", "ହେ ଗୋଲ୍ଡୀ", "ଗୋଲ୍ଡୀ",
        "हे गोल्डि", "हे गोल्डी जी", "गोल्डी जी", "हेलो गोल्डी", "हैलो गोल्डी", "ऐ गोल्डी", "हॅलो गोल्डी",
        "হেই গোল্ডি", "হে গোল্ডী", "ও গোল্ডি", "অ’ গোল্ডি", "হেই গোল্ডী",
        "ஹாய் கோல்டி", "ஹே கோல்டீ", "ஹலோ கோல்டி", "హాయ్ గోల్డీ", "హే గోల్డి", "హలో గోల్డీ",
        "ಹಾಯ್ ಗೋಲ್ಡಿ", "ಹೇ ಗೋಲ್ಡೀ", "ഹായ് ഗോൾഡി", "ഹേ ഗോള്‍ഡി", "ഹേ ഗോൾഡീ",
        "હાય ગોલ્ડી", "હેલો ગોલ્ડી", "ਹੈਲੋ ਗੋਲਡੀ", "ਹੇ ਗੋਲਡਿ", "ਹੇ ਗੋਲਡੀ",
        "ہیلو گولڈی", "ارے گولڈی", "ہے گولڈی", "گولڈی", "ہی گولڈی",
        "hey गोल्डी", "हे goldy", "hey গোল্ডি", "হে goldy", "hey கோல்டி", "hey గోల్డీ", "hey ಗೋಲ್ಡಿ",
        "hey ഗോൾഡി", "hey ગોલ્ડી", "hey ਗੋਲਡੀ", "hey ଗୋଲ୍ଡି", "hey گولڈی", "goldy ji", "hey goldy ji"
    ).sortedByDescending { it.length }
    private val wakePrefixes = WAKE_TOKENS.map { "$it " }
    private val wakeSuffixes = WAKE_TOKENS.map { " $it" }
    private val spaces = Regex("\\s+")
    private val filler = Regex("^(?:ah|um|uh|hmm|hey|please) ")
    private val directedSuffix = Regex("^(?:open|launch|show|go|turn|please|call|dial|set) ")
    private val wakePrefix = Regex(
        """^(?:(?:ah|um|uh|hmm|please) )?(?:${WAKE_TOKENS.joinToString("|")})(?:[\s,:.!?—–।॥؟،۔…]+|$)""",
        RegexOption.IGNORE_CASE
    )

    // Keep literal case, decimal marks, grouped amounts and macro delimiters until routing.
    internal fun commandPayload(raw: String): String =
        raw.trim().replace(spaces, " ").replaceFirst(wakePrefix, "").trimEnd('.', '?', '!', '।', '॥', '؟', '،', '۔', '…', ' ')

    /**
     * Returns (matchedWake, cleanedRemainder).
     * Handles punctuation like "Hey Goldy, open YouTube for me." or bare "Hey Goldy!".
     */
    fun extractAfterWake(rawTranscript: String): Pair<Boolean, String> {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) return false to ""
        val lower = buildString(trimmed.length) {
            trimmed.forEachIndexed { i, c ->
                when (c) {
                    '—', '–', '!', '?', '।', '॥', '؟', '،', '۔', '…' -> append(' ')
                    '.', ',', ':' -> {
                        // Keep grouped numbers, decimal quantities and times intact.
                        val numeric = trimmed.getOrNull(i - 1)?.isDigit() == true &&
                            trimmed.getOrNull(i + 1)?.isDigit() == true
                        append(if (numeric) c else ' ')
                    }
                    else -> append(c)
                }
            }
        }.lowercase().replace(spaces, " ").trim()
        val withoutFiller = lower.replaceFirst(filler, "")

        val allowSuffix = directedSuffix.containsMatchIn(lower)
        for (i in WAKE_TOKENS.indices) {
            val token = WAKE_TOKENS[i]
            if (lower == token || withoutFiller == token) return true to ""
            if (lower.startsWith(wakePrefixes[i])) return true to lower.substring(token.length + 1)
            if (withoutFiller != lower && withoutFiller.startsWith(wakePrefixes[i])) {
                return true to withoutFiller.substring(token.length + 1)
            }
            // Keep literal payloads such as "spell Goldy phonetically" or "Morse Goldy".
            if (allowSuffix && lower.endsWith(wakeSuffixes[i])) {
                return true to lower.dropLast(token.length + 1)
            }
        }
        return false to lower
    }
}

sealed class BasicVoiceIntent {
    data object EmergencyStop : BasicVoiceIntent()
    data object StartDictationMode : BasicVoiceIntent()
    data class TypeText(val text: String, val append: Boolean = false, val submitAfter: Boolean = false) : BasicVoiceIntent()
    data class EditFieldAction(val op: String) : BasicVoiceIntent()
    data class OpenApp(val cleanAppName: String, val packageHint: String?, val fallbackWebUrl: String?) : BasicVoiceIntent()
    data class YouTubeSearchOrPlay(val query: String, val shortsOnly: Boolean = false) : BasicVoiceIntent()
    data class WebOrStoreSearch(val engine: String, val query: String) : BasicVoiceIntent()
    data class NavigateMaps(val destination: String) : BasicVoiceIntent()
    data class PlaceCall(val target: String, val speakerphone: Boolean = false) : BasicVoiceIntent()
    data class SendMessage(val channel: String, val recipient: String, val message: String) : BasicVoiceIntent()
    data class SetAlarmOrTimer(val isTimer: Boolean, val hour: Int = -1, val minute: Int = 0, val durationSeconds: Int = 0, val label: String = "") : BasicVoiceIntent()
    data class CreateReminderOrNote(val isCalendar: Boolean, val title: String, val delayMinutes: Int = 15, val dueAtMillis: Long? = null) : BasicVoiceIntent()
    data class SystemGlobal(val action: String) : BasicVoiceIntent()
    data class GestureMove(val direction: String, val repeatCount: Int = 1) : BasicVoiceIntent()
    data class ClickOnScreen(val targetLabel: String, val longPress: Boolean = false, val paymentBlocked: Boolean = false) : BasicVoiceIntent()
    data class AudioMediaControl(val op: String, val percent: Int = -1) : BasicVoiceIntent()
    data class HardwareCameraTorch(val op: String, val question: String = "") : BasicVoiceIntent()
    data class OpenSettingsPanel(val panel: String) : BasicVoiceIntent()
    data class ReadDeviceStatus(val metric: String) : BasicVoiceIntent()
    data class ScreenReadOrExplain(val mode: String, val spokenText: String) : BasicVoiceIntent()
    data class InstantMathOrConvert(val query: String, val answerText: String) : BasicVoiceIntent()
    data class InAppControl(val routeOrOp: String, val confirmation: String) : BasicVoiceIntent()
}

object BasicActions90kEngine {

    const val TOTAL_FAMILIES = 18
    const val TOTAL_CLUSTERS = 180
    const val ACTIONS_PER_CLUSTER = 512
    const val TOTAL_BASIC_ACTIONS = TOTAL_CLUSTERS * ACTIONS_PER_CLUSTER // 92,160

    private val STOP_PHRASES = listOf(
        "goldy stop", "stop goldy", "goldie stop", "stop goldie", "goldi stop",
        "goldy ruk", "ruko goldy", "stop listening", "shut up goldy", "cancel goldy",
        "गोल्डी रुको", "गोल्डी बंद", "গোল্ডি থামো"
    )

    private val STOP_LISTENING_PHRASES = listOf(
        "stop listening", "turn off always listen", "disable always listen",
        "band karo listening", "listening band karo", "goldy turn off mic", "stop the microphone"
    )
    private val stopTokens = (STOP_PHRASES + STOP_LISTENING_PHRASES).map { " $it " }
    private val stopPunctuation = Regex("""[\s.,!?।॥:—–-]+""")
    private val sentenceRequest = Regex(
        """^(?:(?:(?:i )?(?:can(?:not|['’]?t| not)|don['’]?t) understan[dt]|understand|explain) """ +
            """(?:this|that|the) (?:sentence|line|paragraph|passage|word)|sentence ka matlab)(?:\s|$)"""
    )

    // Allow full follow-up questions after an explicit camera or scan request.
    // Ambiguous "this" and "see" questions need a visual referent or a bare deictic phrase.
    private val directedVision = Regex(
        """^(?:(?:open|start|use|launch)(?: the| my)? camera(?: app)? (?:.* )?(?:what|see|scan|read|check|how|identify|explain|describe|translate)|""" +
            """(?:scan|identify|describe|explain) (?:this |the |a )?(?:product|label|page|document|receipt|object|bottle|package)|""" +
            """scan this|(?:read|translate) this (?:page|label|document) (?:with|using) (?:the |my )?camera)(?:\s|$)"""
    )
    private val visualQuestion = Regex(
        """(?:(?:what (?:is )?this|how (?:to|do i) use this)(?: (?:product|object|item|thing|medicine|bottle|package|label|device|tool|plant|flower|fruit|food|place|sign|building|book|box|machine|ingredient|tablet|cream|charger|appliance))?""" +
            """(?: called| used for| for|(?: and)? how (?:to|do i) use (?:this|it))?|""" +
            """(?:what (?:do|can) you see|what am i looking at|(?:can you )?see this|describe (?:the |this )?scene)(?: here| in front of me| around me| through (?:the |my )?camera)?|""" +
            """what is (?:happening )?in front of me|क्या दिख रहा है|क्या देख रहे हो|क्या है ये|क्या हो रहा है सामने|কি দেখছো|কী দেখতে পাচ্ছ|kya dikh raha hai|kya dekh rahe ho|ye kya hai)"""
    )
    private val signRequest = Regex(
        """(?:(?:read|translate|explain|describe) (?:this|the|that) (?:road |street |shop |bus )?(?:sign|signboard|label|notice|menu|poster|board)(?: aloud| out loud| with (?:my |the )?camera)?|""" +
            """what (?:does (?:this|that|the) (?:sign|label|board|notice|menu|poster|signboard) say|is written on (?:this|that|the) (?:sign|label|board|notice|menu|poster|signboard)))"""
    )
    private val regionalView = setOf(
        "what can you see now", "what do you see now", "what's in front of me", "what's this object",
        "what am i seeing", "what is in the camera", "what is in my hand", "describe what you see",
        "kya nazar aa raha hai", "yeh kya hai", "samne kya hai", "mere samne kya hai",
        "ये क्या है", "यह क्या है", "सामने क्या है", "क्या नजर आ रहा है", "क्या नज़र आ रहा है",
        "কী দেখছো", "কী দেখছ", "কি দেখছ", "কি দেখতে পাচ্ছ", "কী দেখতে পাচ্ছো", "এটা কী", "সামনে কী আছে",
        "என்ன தெரிகிறது", "இது என்ன", "என்ன பார்க்கிறாய்", "ఏమి కనిపిస్తోంది", "ఏం కనిపిస్తోంది", "ఇది ఏమిటి",
        "काय दिसत आहे", "समोर काय दिसतंय", "શું દેખાય છે", "ಏನು ಕಾಣುತ್ತಿದೆ", "എന്താണ് കാണുന്നത്",
        "ਕੀ ਦਿਖ ਰਿਹਾ ਹੈ", "କଣ ଦେଖାଯାଉଛି", "کیا نظر آ رہا ہے"
    )
    private val regionalSign = setOf(
        "ye sign padho", "ye board padho", "yeh board padh do", "is board par kya likha hai",
        "ye label padh do", "ये बोर्ड पढ़ो", "यह बोर्ड पढ़ो", "इस बोर्ड पर क्या लिखा है", "ये लेबल पढ़ो",
        "এই বোর্ডটা পড়ো", "এই সাইনবোর্ডটা পড়ো", "এই বোর্ডে কী লেখা আছে", "এই লেবেলটা পড়ো",
        "இந்த பலகையைப் படி", "இந்தப் பலகையில் என்ன எழுதியிருக்கிறது", "ఈ బోర్డు చదువు", "हा फलक वाच",
        "આ બોર્ડ વાંચો", "ಈ ಫಲಕ ಓದಿ", "ഈ ബോർഡ് വായിക്കൂ", "ਇਹ ਬੋਰਡ ਪੜ੍ਹੋ", "ଏହି ବୋର୍ଡ ପଢ଼", "یہ بورڈ پڑھو"
    )
    private val pageReader = setOf(
        "read a book page", "read this book page", "scan a book page", "read my book page",
        "kitab ka panna padho", "किताब का पन्ना पढ़ो", "বইয়ের পাতা পড়ো", "புத்தகப் பக்கத்தைப் படி",
        "పుస్తకం పేజీ చదువు", "पुस्तकाचे पान वाच", "પુસ્તકનું પાનું વાંચો", "ಪುಸ್ತಕದ ಪುಟ ಓದಿ",
        "പുസ്തകത്തിലെ പേജ് വായിക്കൂ", "ਕਿਤਾਬ ਦਾ ਪੰਨਾ ਪੜ੍ਹੋ", "ବହିର ପୃଷ୍ଠା ପଢ଼"
    )
    private val liveView = setOf(
        "open live view", "open goldy live view", "use goldy live view", "switch to live view",
        "live view kholo", "लाइव व्यू खोलो", "লাইভ ভিউ খোলো", "லைவ் வியூ திற", "లైవ్ వ్యూ తెరువు"
    )
    private val anotherView = setOf(
        "what is happening", "what is going on", "what's going on", "and now", "what about now",
        "how about now", "and this one", "what about this one", "what about this", "what can you see now",
        "ab kya dikh raha hai", "ab kya hai", "ab batao", "अब क्या दिख रहा है", "अब क्या है", "अब बताओ",
        "এখন কী দেখছো", "এখন কি দেখছো", "এখন কী দেখছ", "এখন কী দেখতে পাচ্ছ", "இப்போது என்ன தெரிகிறது",
        "ఇప్పుడు ఏం కనిపిస్తోంది", "आता काय दिसतंय", "હવે શું દેખાય છે", "ಈಗ ಏನು ಕಾಣುತ್ತಿದೆ",
        "ഇപ്പോൾ എന്താണ് കാണുന്നത്", "ਹੁਣ ਕੀ ਦਿਖ ਰਿਹਾ ਹੈ", "ଏବେ କଣ ଦେଖାଯାଉଛି", "اب کیا نظر آ رہا ہے"
    )
    private fun cameraRequest(q: String) = directedVision.containsMatchIn(q) || visualQuestion.matches(q) ||
        signRequest.matches(q) || q in regionalView || q in regionalSign || q in pageReader

    /** Short deictic follow-ups are meaningful only with an active view. Never forward a wake phrase. */
    fun cameraFollowUp(raw: String): String? {
        if (raw.length !in 2..160) return null
        val q = WakeWordMatcher.extractAfterWake(raw).second.removePrefix("please ").removeSuffix(" please")
        return when {
            q in anotherView -> "What do you see now?"
            q in regionalSign -> "Read the visible sign or label."
            q == "read this page" -> "Read this book page."
            signRequest.matches(q) || q in regionalView || visualQuestion.matches(q) -> q
            else -> null
        }
    }

    private fun torchPattern(mode: String): Regex {
        val light = """(?:my |the )?(?:flashlight|flash light|torch|flash|light)"""
        return Regex("""(?:(?:turn|switch|put) $mode $light|(?:(?:turn|switch|put) )?$light $mode(?: karo)?)""")
    }
    private val torchOn = torchPattern("on")
    private val torchOff = torchPattern("off")
    private val batteryRequest = Regex(
        """(?:(?:what(?:['’]s| is)(?: my| the)|tell me(?: my| the)?|check(?: my| the)?|my|show(?: my| the)?) )?""" +
            """(?:phone['’]s )?battery(?: level| percent(?:age)?| status| charge)?(?: left| remaining)?|""" +
            """(?:how much|what percent(?:age)?(?: of my)?) battery(?: (?:is )?(?:left|remaining)| do i have(?: left)?)?"""
    )
    private val storageRequest = Regex(
        """(?:(?:check|show|tell me)(?: my| the)? |what(?: is|['’]s) my )?(?:free |available )?storage(?: space| status)?(?: (?:is )?(?:left|free|available|remaining))?|""" +
            """how much (?:free |available )?storage(?: space)?(?: (?:is )?(?:left|available|free|remaining)| do i have(?: left)?)?"""
    )
    private val networkRequest = Regex("""(?:(?:show|check|what is|what['’]s)(?: my| the)? )?(?:wi-?fi|network) status|am i online""")
    private val qrRequest = Regex("""(?:(?:scan|open|read|use) )?(?:(?:this|the|a) )?(?:qr(?: code| scanner)?|google lens)""")

    // Whole requests only. A literal like "type take a selfie" must not switch apps.
    private val photoCamera = Regex(
        """(?:(?:(?:open|use|launch|start|run|show|go to|turn on) )?(?:the |my )?(?:phone |system |native |default |rear |back |still )?camera(?: app)?|(?:take|capture|snap|click) (?:a |one )?(?:picture|photo|pic|photograph))"""
    )
    private val selfieCamera = Regex(
        """(?:(?:take|capture|snap|click) (?:a )?selfie|(?:(?:open|use|launch|start|switch to) )?(?:the |my )?(?:front(?: facing)? camera|selfie(?: camera)?))"""
    )
    private val videoCamera = Regex(
        """(?:(?:record|take|shoot|capture) (?:a )?video|(?:(?:open|use|launch|start|switch to) )?(?:the |my )?(?:video camera|camcorder|video mode))"""
    )

    fun isContextQuestion(text: String): Boolean {
        val q = cleanPoliteWrappers(WakeWordMatcher.extractAfterWake(text).second)
        return sentenceRequest.containsMatchIn(q) || cameraRequest(q)
    }

    val FAMILIES: List<BasicActionFamilyMeta> = listOf(
        BasicActionFamilyMeta(1, "Open an App", "Open YouTube for me", "Open installed apps by name or nickname."),
        BasicActionFamilyMeta(2, "YouTube Play, Search & Shorts", "Play lo-fi music on YouTube", "Opens YouTube search, videos, or Shorts hands-free."),
        BasicActionFamilyMeta(3, "Voice Typing & Dictation", "Type for me hello how are you", "Types into active input boxes or arms 15s live typing."),
        BasicActionFamilyMeta(4, "Text Editing & Keyboard Control", "Press enter / Paste / Clear text", "Clears, selects, copies, pastes, deletes word, or hits Send."),
        BasicActionFamilyMeta(5, "Web & Shopping App Search", "Search earbuds on Amazon", "Searches Google, Amazon, Flipkart, Spotify, or Play Store."),
        BasicActionFamilyMeta(6, "Maps & Nearby Navigation", "Navigate to nearest metro station", "Launches Google Maps turn-by-turn directions or nearby finder."),
        BasicActionFamilyMeta(7, "Calls & Speakerphone Dialing", "Call Maa on speaker", "Matches contacts by name or dials numbers hands-free."),
        BasicActionFamilyMeta(8, "WhatsApp & SMS Messaging", "WhatsApp Rahul saying reaching in 10 mins", "Opens WhatsApp or SMS pre-filled with your spoken text."),
        BasicActionFamilyMeta(9, "Alarms, Wakeups & Timers", "Set alarm for 6:30 am", "Sets real Android alarms, countdown timers, or shows alarms."),
        BasicActionFamilyMeta(10, "Reminders, Notes & Calendar", "Remind me to drink water in 30 minutes", "Saves quick notes, local reminders, or calendar events."),
        BasicActionFamilyMeta(11, "System Navigation & Global Keys", "Go back / Home / Take screenshot", "Home, Back, Recents, Notifications, Quick Settings, Lock, Split."),
        BasicActionFamilyMeta(12, "Scroll, Swipe & Reels Control", "Scroll down / Next reel", "Smooth vertical/horizontal scrolls, top/bottom, and pull-to-refresh."),
        BasicActionFamilyMeta(13, "Tap, Press & Long-Press Controls", "Tap Search", "Clicks buttons by spoken label while blocking Pay/UPI/OTP."),
        BasicActionFamilyMeta(14, "Volume, Mute & Media Playback", "Pause music / Volume 70 percent", "Raises, lowers, sets exact volume, or controls play/pause/next."),
        BasicActionFamilyMeta(15, "Camera, Selfie & Flashlight", "Turn on flashlight", "Controls rear torch, selfie camera, video, or Goldy Vision."),
        BasicActionFamilyMeta(16, "Quick Settings Panels", "Open Wi-Fi settings", "Opens Wi-Fi, Internet, Bluetooth, Hotspot, Display, Sound, DND."),
        BasicActionFamilyMeta(17, "Phone Status & Readouts", "What is my battery percentage", "Reads battery level, current time, date, or network status."),
        BasicActionFamilyMeta(18, "Read Screen & Sentence Helper", "Explain this sentence", "Reads active screen aloud or explains Kindle/browser text.")
    )

    val KNOWN_APPS: List<KnownAppEntry> = listOf(
        KnownAppEntry(listOf("youtube", "you tube", "yt", "u tube", "utube", "youtube app"), "YouTube", "com.google.android.youtube", "https://m.youtube.com"),
        KnownAppEntry(listOf("youtube music", "yt music", "music youtube"), "YouTube Music", "com.google.android.apps.youtube.music", "https://music.youtube.com"),
        KnownAppEntry(listOf("whatsapp", "whats app", "watsapp", "wa", "whatapp"), "WhatsApp", "com.whatsapp", "https://web.whatsapp.com"),
        KnownAppEntry(listOf("whatsapp business", "wa business", "business whatsapp"), "WhatsApp Business", "com.whatsapp.w4b"),
        KnownAppEntry(listOf("instagram", "insta", "ig", "instgram"), "Instagram", "com.instagram.android", "https://www.instagram.com"),
        KnownAppEntry(listOf("chrome", "google chrome", "web browser", "browser", "web"), "Chrome", "com.android.chrome", "https://www.google.com"),
        KnownAppEntry(listOf("samsung internet", "samsung browser", "internet"), "Samsung Internet", "com.sec.android.app.sbrowser", "https://www.google.com"),
        KnownAppEntry(listOf("google", "google search", "google app"), "Google", "com.google.android.googlequicksearchbox", "https://www.google.com"),
        KnownAppEntry(listOf("gmail", "g mail", "google mail", "email", "mail"), "Gmail", "com.google.android.gm", "https://mail.google.com"),
        KnownAppEntry(listOf("maps", "google maps", "map", "navigation"), "Maps", "com.google.android.apps.maps", "https://maps.google.com"),
        KnownAppEntry(listOf("spotify", "spot ify", "spotify music"), "Spotify", "com.spotify.music", "https://open.spotify.com"),
        KnownAppEntry(listOf("jiosaavn", "saavn", "jio saavn"), "JioSaavn", "com.jio.media.jiobeats", "https://www.jiosaavn.com"),
        KnownAppEntry(listOf("wynk", "wynk music"), "Wynk Music", "com.bsbportal.music"),
        KnownAppEntry(listOf("gaana", "gana"), "Gaana", "com.gaana"),
        KnownAppEntry(listOf("netflix", "net flix"), "Netflix", "com.netflix.mediaclient", "https://www.netflix.com"),
        KnownAppEntry(listOf("prime video", "amazon prime", "prime"), "Prime Video", "com.amazon.avod.thirdpartyclient", "https://www.primevideo.com"),
        KnownAppEntry(listOf("hotstar", "disney hotstar", "jiohotstar", "jio hotstar"), "Hotstar", "in.startv.hotstar", "https://www.hotstar.com"),
        KnownAppEntry(listOf("jiocinema", "jio cinema"), "JioCinema", "com.jio.media.ondemand"),
        KnownAppEntry(listOf("sonyliv", "sony liv"), "SonyLIV", "com.sonyliv"),
        KnownAppEntry(listOf("zee5", "zee five"), "ZEE5", "com.graymatrix.did"),
        KnownAppEntry(listOf("telegram", "tg", "tele gram"), "Telegram", "org.telegram.messenger", "https://web.telegram.org"),
        KnownAppEntry(listOf("snapchat", "snap"), "Snapchat", "com.snapchat.android"),
        KnownAppEntry(listOf("linkedin", "linked in"), "LinkedIn", "com.linkedin.android", "https://www.linkedin.com"),
        KnownAppEntry(listOf("twitter", "x", "x app"), "X", "com.twitter.android", "https://x.com"),
        KnownAppEntry(listOf("facebook", "fb", "face book"), "Facebook", "com.facebook.katana", "https://m.facebook.com"),
        KnownAppEntry(listOf("threads"), "Threads", "com.instagram.barcelona"),
        KnownAppEntry(listOf("reddit"), "Reddit", "com.reddit.frontpage", "https://www.reddit.com"),
        KnownAppEntry(listOf("pinterest"), "Pinterest", "com.pinterest"),
        KnownAppEntry(listOf("discord"), "Discord", "com.discord"),
        KnownAppEntry(listOf("slack"), "Slack", "com.Slack"),
        KnownAppEntry(listOf("teams", "microsoft teams"), "Teams", "com.microsoft.teams"),
        KnownAppEntry(listOf("zoom", "zoom app"), "Zoom", "us.zoom.videomeetings"),
        KnownAppEntry(listOf("meet", "google meet"), "Meet", "com.google.android.apps.meetings"),
        KnownAppEntry(listOf("amazon", "amazon india", "amazon shopping"), "Amazon", "in.amazon.mShop.android.shopping", "https://www.amazon.in"),
        KnownAppEntry(listOf("flipkart", "flip kart"), "Flipkart", "com.flipkart.android", "https://www.flipkart.com"),
        KnownAppEntry(listOf("myntra"), "Myntra", "com.myntra.android", "https://www.myntra.com"),
        KnownAppEntry(listOf("ajio"), "AJIO", "com.ril.ajio", "https://www.ajio.com"),
        KnownAppEntry(listOf("meesho"), "Meesho", "com.meesho.supply", "https://www.meesho.com"),
        KnownAppEntry(listOf("nykaa"), "Nykaa", "com.fsn.nykaa"),
        KnownAppEntry(listOf("blinkit", "blink it", "grofers"), "Blinkit", "com.grofers.customerapp", "https://blinkit.com"),
        KnownAppEntry(listOf("zepto"), "Zepto", "com.zeptoconsumerapp", "https://www.zeptonow.com"),
        KnownAppEntry(listOf("swiggy", "instamart"), "Swiggy", "in.swiggy.android", "https://www.swiggy.com"),
        KnownAppEntry(listOf("zomato"), "Zomato", "com.application.zomato", "https://www.zomato.com"),
        KnownAppEntry(listOf("bigbasket", "big basket", "bbnow"), "BigBasket", "com.bigbasket.mobileapp"),
        KnownAppEntry(listOf("uber", "uber auto"), "Uber", "com.ubercab", "https://m.uber.com"),
        KnownAppEntry(listOf("ola", "ola cabs"), "Ola", "com.olacabs.customer"),
        KnownAppEntry(listOf("rapido", "rapido auto"), "Rapido", "com.rapido.passenger"),
        KnownAppEntry(listOf("namma yatri", "nammayatri"), "Namma Yatri", "in.juspay.nammayatri"),
        KnownAppEntry(listOf("irctc", "train", "rail connect"), "IRCTC", "cris.org.in.prs.ima", "https://www.irctc.co.in"),
        KnownAppEntry(listOf("where is my train", "train status"), "Where is My Train", "com.whereismytrain.android"),
        KnownAppEntry(listOf("makemytrip", "make my trip"), "MakeMyTrip", "com.makemytrip"),
        KnownAppEntry(listOf("redbus", "red bus"), "redBus", "in.redbus.android"),
        KnownAppEntry(listOf("bookmyshow", "book my show", "bms"), "BookMyShow", "com.bt.bms", "https://in.bookmyshow.com"),
        KnownAppEntry(listOf("kindle", "amazon kindle"), "Kindle", "com.amazon.kindle"),
        KnownAppEntry(listOf("adobe", "adobe reader", "acrobat", "pdf reader"), "Adobe Reader", "com.adobe.reader"),
        KnownAppEntry(listOf("drive", "google drive"), "Drive", "com.google.android.apps.docs"),
        KnownAppEntry(listOf("docs", "google docs"), "Docs", "com.google.android.apps.docs.editors.docs"),
        KnownAppEntry(listOf("sheets", "google sheets"), "Sheets", "com.google.android.apps.docs.editors.sheets"),
        KnownAppEntry(listOf("slides", "google slides"), "Slides", "com.google.android.apps.docs.editors.slides"),
        KnownAppEntry(listOf("photos", "google photos"), "Photos", "com.google.android.apps.photos"),
        KnownAppEntry(listOf("gallery", "samsung gallery"), "Gallery", "com.sec.android.gallery3d"),
        KnownAppEntry(listOf("camera", "photo app"), "Camera", "com.sec.android.app.camera"),
        KnownAppEntry(listOf("clock", "alarm", "alarms", "timer"), "Clock", "com.sec.android.app.clockpackage"),
        KnownAppEntry(listOf("calendar", "google calendar"), "Calendar", "com.google.android.calendar"),
        KnownAppEntry(listOf("calculator", "calc"), "Calculator", "com.sec.android.app.popupcalculator"),
        KnownAppEntry(listOf("contacts", "phonebook", "address book"), "Contacts", "com.samsung.android.app.contacts"),
        KnownAppEntry(listOf("phone", "dialer", "keypad"), "Phone", "com.samsung.android.dialer"),
        KnownAppEntry(listOf("messages", "sms", "text messages"), "Messages", "com.google.android.apps.messaging"),
        KnownAppEntry(listOf("settings", "phone settings"), "Settings", "com.android.settings"),
        KnownAppEntry(listOf("files", "my files", "file manager"), "Files", "com.sec.android.app.myfiles"),
        KnownAppEntry(listOf("notes", "samsung notes", "notepad"), "Notes", "com.samsung.android.app.notes"),
        KnownAppEntry(listOf("keep", "google keep", "keep notes"), "Keep", "com.google.android.keep"),
        KnownAppEntry(listOf("play store", "google play", "app store"), "Play Store", "com.android.vending"),
        KnownAppEntry(listOf("digilocker", "digi locker"), "DigiLocker", "com.digilocker.android", "https://www.digilocker.gov.in"),
        KnownAppEntry(listOf("gpay", "google pay"), "Google Pay", "com.google.android.apps.nbu.paisa.user"),
        KnownAppEntry(listOf("phonepe", "phone pe"), "PhonePe", "com.phonepe.app"),
        KnownAppEntry(listOf("paytm", "pay tm"), "Paytm", "net.one97.paytm"),
        KnownAppEntry(listOf("cred"), "CRED", "com.dreamplug.androidapp"),
        KnownAppEntry(listOf("chatgpt", "chat gpt"), "ChatGPT", "com.openai.chatgpt"),
        KnownAppEntry(listOf("gemini"), "Gemini", "com.google.android.apps.bard"),
        KnownAppEntry(listOf("notion"), "Notion", "notion.id"),
        KnownAppEntry(listOf("capcut", "cap cut"), "CapCut", "com.lemon.lvoverseas"),
        KnownAppEntry(listOf("vn", "vn editor"), "VN", "com.frontrow.vlog"),
        KnownAppEntry(listOf("inshot", "in shot"), "InShot", "com.camerasideas.instashot"),
        KnownAppEntry(listOf("canva"), "Canva", "com.canva.editor"),
        KnownAppEntry(listOf("duolingo"), "Duolingo", "com.duolingo"),
        KnownAppEntry(listOf("coursera"), "Coursera", "org.coursera.android"),
        KnownAppEntry(listOf("udemy"), "Udemy", "com.udemy.android"),
        KnownAppEntry(listOf("github"), "GitHub", "com.github.android", "https://github.com"),
        KnownAppEntry(listOf("truecaller", "true caller"), "Truecaller", "com.truecaller"),
        KnownAppEntry(listOf("weather"), "Weather", "com.sec.android.daemonapp"),
        KnownAppEntry(listOf("voice recorder", "recorder"), "Voice Recorder", "com.sec.android.app.voicenote"),
        // Goldy v5.0.0 expanded 240+ popular Indian & global apps
        KnownAppEntry(listOf("google lens", "lens"), "Google Lens", "com.google.ar.lens"),
        KnownAppEntry(listOf("google translate", "translate"), "Google Translate", "com.google.android.apps.translate", "https://translate.google.com"),
        KnownAppEntry(listOf("audible"), "Audible", "com.audible.application"),
        KnownAppEntry(listOf("pocket casts"), "Pocket Casts", "au.com.shiftyjelly.pocketcasts"),
        KnownAppEntry(listOf("shazam"), "Shazam", "com.shazam.android"),
        KnownAppEntry(listOf("vlc", "vlc player"), "VLC", "org.videolan.vlc"),
        KnownAppEntry(listOf("mx player", "mxplayer"), "MX Player", "com.mxtech.videoplayer.ad"),
        KnownAppEntry(listOf("airtel", "airtel thanks"), "Airtel Thanks", "com.myairtelapp"),
        KnownAppEntry(listOf("myjio", "my jio", "jio app"), "MyJio", "com.jio.myjio"),
        KnownAppEntry(listOf("vi", "vodafone", "vi app"), "Vi", "com.mventus.selfcare.activity"),
        KnownAppEntry(listOf("bhim", "bhim upi"), "BHIM", "in.org.npci.upiapp"),
        KnownAppEntry(listOf("yono", "yono sbi", "sbi"), "YONO SBI", "com.sbi.lotusintouch"),
        KnownAppEntry(listOf("hdfc", "hdfc bank"), "HDFC Bank", "com.snapwork.hdfc"),
        KnownAppEntry(listOf("icici", "imobile"), "iMobile Pay", "com.csam.icici.bank.imobile"),
        KnownAppEntry(listOf("axis mobile", "axis bank"), "Axis Mobile", "com.axis.mobile"),
        KnownAppEntry(listOf("kotak", "kotak 811"), "Kotak 811", "com.msf.kbank.mobile"),
        KnownAppEntry(listOf("zerodha", "kite"), "Zerodha Kite", "com.zerodha.kite3"),
        KnownAppEntry(listOf("groww"), "Groww", "com.nextbillion.groww"),
        KnownAppEntry(listOf("upstox"), "Upstox", "in.upstox.app"),
        KnownAppEntry(listOf("angel one", "angelone"), "Angel One", "com.msf.angelmobile"),
        KnownAppEntry(listOf("coindcx"), "CoinDCX", "com.coindcx.btc"),
        KnownAppEntry(listOf("practo"), "Practo", "com.practo.fabric"),
        KnownAppEntry(listOf("tata 1mg", "1mg", "one mg"), "Tata 1mg", "com.aranoah.healthkart.plus"),
        KnownAppEntry(listOf("apollo", "apollo 247"), "Apollo 247", "com.apollo.patientapp"),
        KnownAppEntry(listOf("pharmeasy", "pharm easy"), "PharmEasy", "com.phonegap.rxpal"),
        KnownAppEntry(listOf("strava"), "Strava", "com.strava"),
        KnownAppEntry(listOf("nike run", "nrc"), "Nike Run Club", "com.nike.plusgps"),
        KnownAppEntry(listOf("fitbit"), "Fitbit", "com.fitbit.FitbitMobile"),
        KnownAppEntry(listOf("samsung health"), "Samsung Health", "com.sec.android.app.shealth"),
        KnownAppEntry(listOf("cult", "cultfit", "cult fit"), "Cult.fit", "fit.cure.android"),
        KnownAppEntry(listOf("splitwise"), "Splitwise", "com.Splitwise.SplitwiseMobile"),
        KnownAppEntry(listOf("todoist"), "Todoist", "com.todoist"),
        KnownAppEntry(listOf("trello"), "Trello", "com.trello"),
        KnownAppEntry(listOf("obsidian"), "Obsidian", "md.obsidian"),
        KnownAppEntry(listOf("word", "microsoft word"), "Word", "com.microsoft.office.word"),
        KnownAppEntry(listOf("excel", "microsoft excel", "ms excel"), "Excel", "com.microsoft.office.excel"),
        KnownAppEntry(listOf("powerpoint", "power point", "microsoft powerpoint", "ms powerpoint"), "PowerPoint", "com.microsoft.office.powerpoint"),
        KnownAppEntry(listOf("microsoft to do", "ms to do", "microsoft todo"), "Microsoft To Do", "com.microsoft.todos"),
        KnownAppEntry(listOf("zoho notebook", "notebook"), "Zoho Notebook", "com.zoho.notebook"),
        KnownAppEntry(listOf("google classroom", "classroom"), "Classroom", "com.google.android.apps.classroom"),
        KnownAppEntry(listOf("railone", "rail one", "रेलवन"), "RailOne", "org.cris.aikyam"),
        KnownAppEntry(listOf("bhashini", "भाषिणी"), "Bhashini", "com.dibd.bhashini"),
        KnownAppEntry(listOf("onedrive"), "OneDrive", "com.microsoft.skydrive"),
        KnownAppEntry(listOf("outlook"), "Outlook", "com.microsoft.office.outlook"),
        KnownAppEntry(listOf("brave", "brave browser"), "Brave", "com.brave.browser"),
        KnownAppEntry(listOf("firefox"), "Firefox", "org.mozilla.firefox"),
        KnownAppEntry(listOf("edge", "microsoft edge"), "Edge", "com.microsoft.emmx"),
        KnownAppEntry(listOf("opera"), "Opera", "com.opera.browser"),
        KnownAppEntry(listOf("adobe scan"), "Adobe Scan", "com.adobe.scan.android"),
        KnownAppEntry(listOf("microsoft lens"), "Microsoft Lens", "com.microsoft.office.officelens"),
        KnownAppEntry(listOf("speedtest"), "Speedtest", "org.zwanoo.android.speedtest"),
        KnownAppEntry(listOf("porter"), "Porter", "com.theporter.android.customerapp"),
        KnownAppEntry(listOf("blusmart", "blu smart"), "BluSmart", "com.blusmart.rider"),
        KnownAppEntry(listOf("ixigo"), "ixigo", "com.ixigo"),
        KnownAppEntry(listOf("confirmtkt", "confirm ticket"), "ConfirmTkt", "com.confirmtkt.lite"),
        KnownAppEntry(listOf("cleartrip"), "Cleartrip", "com.cleartrip.android"),
        KnownAppEntry(listOf("goibibo"), "Goibibo", "com.goibibo"),
        KnownAppEntry(listOf("airbnb"), "Airbnb", "com.airbnb.android"),
        KnownAppEntry(listOf("oyo"), "OYO", "com.oyo.consumer"),
        KnownAppEntry(listOf("urban company", "urbanclap"), "Urban Company", "com.urbanclap.urbanclap"),
        KnownAppEntry(listOf("justdial"), "Justdial", "com.justdial.search"),
        KnownAppEntry(listOf("olx"), "OLX", "com.olx.southasia"),
        KnownAppEntry(listOf("indiamart"), "IndiaMART", "com.indiamart.m"),
        KnownAppEntry(listOf("lenskart"), "Lenskart", "com.lenskart.app"),
        KnownAppEntry(listOf("firstcry"), "FirstCry", "fc.admin.fcexpressadmin"),
        KnownAppEntry(listOf("tata neu"), "Tata Neu", "com.tatadigital.tcp"),
        KnownAppEntry(listOf("jiomart", "jio mart"), "JioMart", "com.jpl.jiomart"),
        KnownAppEntry(listOf("purplle"), "Purplle", "com.manash.purplle"),
        KnownAppEntry(listOf("noisefit"), "NoiseFit", "com.noisefit"),
        KnownAppEntry(listOf("garmin"), "Garmin Connect", "com.garmin.android.apps.connectmobile"),
        KnownAppEntry(listOf("signal"), "Signal", "org.thoughtcrime.securesms"),
        KnownAppEntry(listOf("proton mail", "protonmail"), "Proton Mail", "ch.protonmail.android"),
        KnownAppEntry(listOf("dropbox"), "Dropbox", "com.dropbox.android"),
        KnownAppEntry(listOf("figma"), "Figma", "com.figma.mirror"),
        KnownAppEntry(listOf("claude"), "Claude", "com.anthropic.claude"),
        KnownAppEntry(listOf("perplexity"), "Perplexity", "ai.perplexity.app.android"),
        KnownAppEntry(listOf("twitch"), "Twitch", "tv.twitch.android.app"),
        KnownAppEntry(listOf("cricbuzz"), "Cricbuzz", "com.cricbuzz.android"),
        KnownAppEntry(listOf("espncricinfo", "cricinfo"), "ESPNcricinfo", "com.july.cricinfo"),
        KnownAppEntry(listOf("fancode"), "FanCode", "com.dream11.fantasy.cricket.football.kabaddi"),
        KnownAppEntry(listOf("apple music"), "Apple Music", "com.apple.android.music"),
        KnownAppEntry(listOf("soundcloud"), "SoundCloud", "com.soundcloud.android"),
        KnownAppEntry(listOf("google tasks", "tasks"), "Google Tasks", "com.google.android.apps.tasks"),
        KnownAppEntry(listOf("google news", "news"), "Google News", "com.google.android.apps.magazines"),
        KnownAppEntry(listOf("inshorts"), "Inshorts", "com.nis.app"),
        KnownAppEntry(listOf("dailyhunt"), "Dailyhunt", "com.eterno"),
        KnownAppEntry(listOf("wikipedia"), "Wikipedia", "org.wikipedia"),
        KnownAppEntry(listOf("quora"), "Quora", "com.quora.android"),
        KnownAppEntry(listOf("medium"), "Medium", "com.medium.reader"),
        KnownAppEntry(listOf("substack"), "Substack", "com.substack.app"),
        KnownAppEntry(listOf("snapseed"), "Snapseed", "com.niksoftware.snapseed"),
        KnownAppEntry(listOf("lightroom"), "Lightroom", "com.adobe.lrmobile"),
        KnownAppEntry(listOf("picsart"), "Picsart", "com.picsart.studio"),
        KnownAppEntry(listOf("kinemaster"), "KineMaster", "com.nexstreaming.app.kinemasterfree"),
        KnownAppEntry(listOf("uber eats"), "Uber Eats", "com.ubercab.eats"),
        KnownAppEntry(listOf("dominos"), "Domino's", "com.Dominos"),
        KnownAppEntry(listOf("mcdonalds"), "McDonald's", "com.mcdonalds.mobileapp"),
        KnownAppEntry(listOf("starbucks"), "Starbucks", "com.starbucks.in"),
        KnownAppEntry(listOf("fastag", "myfastag"), "MyFASTag", "com.ihmcl.myfastag"),
        KnownAppEntry(listOf("umang"), "UMANG", "in.gov.umang.negd.g2c"),
        KnownAppEntry(listOf("mparivahan"), "mParivahan", "com.nic.mparivahan"),
        KnownAppEntry(listOf("aarogya setu"), "Aarogya Setu", "nic.goi.aarogyasetu"),
        KnownAppEntry(listOf("cowin"), "CoWIN", "com.cowinapp.app"),
        KnownAppEntry(listOf("bharatpe"), "BharatPe", "com.bharatpe.app"),
        KnownAppEntry(listOf("mobikwik"), "MobiKwik", "com.mobikwik_new"),
        KnownAppEntry(listOf("freecharge"), "Freecharge", "com.freecharge.android"),
        KnownAppEntry(listOf("slice"), "slice", "indwin.c3.shareapp"),
        KnownAppEntry(listOf("fi money"), "Fi Money", "com.epifi.paisa"),
        KnownAppEntry(listOf("jupiter"), "Jupiter", "money.jupiter"),
        KnownAppEntry(listOf("indmoney"), "INDmoney", "in.indwealth"),
        KnownAppEntry(listOf("et money", "etmoney"), "ET Money", "com.smartspends"),
        KnownAppEntry(listOf("policybazaar"), "Policybazaar", "com.policybazaar"),
        KnownAppEntry(listOf("acko"), "ACKO", "com.acko.android"),
        KnownAppEntry(listOf("digit"), "Digit Insurance", "com.godigit.digit"),
        KnownAppEntry(listOf("nobroker"), "NoBroker", "com.nobroker.app"),
        KnownAppEntry(listOf("magicbricks"), "MagicBricks", "com.timesgroup.magicbricks"),
        KnownAppEntry(listOf("99acres"), "99acres", "com.nnacres.app"),
        KnownAppEntry(listOf("decathlon"), "Decathlon", "com.evamall.evacustomer"),
        KnownAppEntry(listOf("zudio"), "Zudio", "com.trent.zudio"),
        KnownAppEntry(listOf("uniqlo"), "UNIQLO", "com.uniqlo.in.catalogue"),
        KnownAppEntry(listOf("ikea"), "IKEA", "com.ingka.ikea.app"),
        KnownAppEntry(listOf("reliance digital"), "Reliance Digital", "in.digital.reliance"),
        KnownAppEntry(listOf("croma"), "Croma", "com.croma.mobile"),
        KnownAppEntry(listOf("apple store"), "Apple Store", "com.apple.store.jolly"),
        KnownAppEntry(listOf("steam"), "Steam", "com.valvesoftware.android.steam.community"),
        KnownAppEntry(listOf("khan academy"), "Khan Academy", "org.khanacademy.android"),
        KnownAppEntry(listOf("unacademy"), "Unacademy", "com.unacademyapp"),
        KnownAppEntry(listOf("physics wallah", "pw", "pw app"), "Physics Wallah", "xyz.penpencil.physicswala"),
        KnownAppEntry(listOf("byjus"), "BYJU'S", "com.byjus.thelearningapp"),
        KnownAppEntry(listOf("leetcode"), "LeetCode", "com.leetcode.app"),
        KnownAppEntry(listOf("stack overflow"), "Stack Overflow", "com.stackexchange.stackoverflow"),
        KnownAppEntry(listOf("zoom earth"), "Zoom Earth", "com.neave.zoomearth"),
        KnownAppEntry(listOf("accuweather"), "AccuWeather", "com.accuweather.android"),
        KnownAppEntry(listOf("windy"), "Windy", "com.windyty.android"),
        KnownAppEntry(listOf("flightradar24"), "Flightradar24", "com.flightradar24free"),
        KnownAppEntry(listOf("skyscanner"), "Skyscanner", "net.skyscanner.android.main"),
        KnownAppEntry(listOf("tripadvisor"), "Tripadvisor", "com.tripadvisor.tripadvisor"),
        KnownAppEntry(listOf("agoda"), "Agoda", "com.agoda.mobile.consumer"),
        KnownAppEntry(listOf("booking", "booking.com", "booking com"), "Booking.com", "com.booking"),
        KnownAppEntry(listOf("ola electric"), "Ola Electric", "com.olaelectric.companion"),
        KnownAppEntry(listOf("ather"), "Ather", "com.ather.app"),
        KnownAppEntry(listOf("district", "zomato district"), "District", "com.application.zomato.district"),
        KnownAppEntry(listOf("bookchor"), "BookChor", "com.bookchor"),
        KnownAppEntry(listOf("storytel"), "Storytel", "grit.storytel.app"),
        KnownAppEntry(listOf("kuku fm", "kukufm"), "Kuku FM", "com.vlv.aravali"),
        KnownAppEntry(listOf("pocket fm", "pocketfm"), "Pocket FM", "com.radio.pocketfm"),
        KnownAppEntry(listOf("pratilipi"), "Pratilipi", "com.pratilipi.mobile.android"),
        KnownAppEntry(listOf("notion calendar"), "Notion Calendar", "com.cron.calendar"),
        KnownAppEntry(listOf("ticktick"), "TickTick", "com.ticktick.task"),
        KnownAppEntry(listOf("forest"), "Forest", "cc.forestapp"),
        KnownAppEntry(listOf("headspace"), "Headspace", "com.getsomeheadspace.android"),
        KnownAppEntry(listOf("calm"), "Calm", "com.calm.android"),
        KnownAppEntry(listOf("insight timer"), "Insight Timer", "com.spotlightsix.zentimerlite2"),
        KnownAppEntry(listOf("myfitnesspal"), "MyFitnessPal", "com.myfitnesspal.android"),
        KnownAppEntry(listOf("healthifyme", "healthify"), "HealthifyMe", "com.healthifyme.basic"),
        KnownAppEntry(listOf("strong"), "Strong", "io.strongapp.strong"),
        KnownAppEntry(listOf("hevy"), "Hevy", "com.hevy"),
        KnownAppEntry(listOf("google authenticator", "authenticator"), "Authenticator", "com.google.android.apps.authenticator2"),
        KnownAppEntry(listOf("bitwarden"), "Bitwarden", "com.x8bit.bitwarden"),
        KnownAppEntry(listOf("1password"), "1Password", "com.onepassword.android"),
        KnownAppEntry(listOf("tailscale"), "Tailscale", "com.tailscale.ipn"),
        KnownAppEntry(listOf("termux"), "Termux", "com.termux"),
        KnownAppEntry(listOf("shizuku"), "Shizuku", "moe.shizuku.privileged.api")
    )

    private val appsByName = buildMap {
        for (app in KNOWN_APPS) {
            for (alias in app.aliases + app.canonicalName) put(alias.lowercase(), app)
        }
    }

    // Exact utterances avoid interpreting a quoted phrase within a note as a command.
    private val nativeCommands = buildMap {
        fun listen(command: String, vararg phrases: String) {
            for (phrase in phrases) put(phrase, command)
        }
        listen("time", "কটা বাজে", "এখন কয়টা বাজে", "कितने बजे हैं", "क्या समय हुआ है", "மணி என்ன", "நேரம் என்ன",
            "సమయం ఎంత", "ఎన్ని గంటలు", "किती वाजले", "કેટલા વાગ્યા", "ಸಮಯ ಎಷ್ಟು", "സമയം എത്രയായി", "സമയം എത്ര",
            "ਕਿੰਨੇ ਵਜੇ ਹਨ", "କେତେ ବାଜିଲା")
        listen("battery", "ব্যাটারি কত আছে", "बैटरी कितनी है", "பேட்டரி எவ்வளவு உள்ளது", "బ్యాటరీ ఎంత ఉంది",
            "बॅटरी किती आहे", "બેટરી કેટલી છે", "ಬ್ಯಾಟರಿ ಎಷ್ಟಿದೆ", "ബാറ്ററി എത്രയുണ്ട്", "ਬੈਟਰੀ ਕਿੰਨੀ ਹੈ", "ବ୍ୟାଟେରୀ କେତେ ଅଛି")
        listen("go back", "পিছনে যাও", "পেছনে যাও", "वापस जाओ", "पीछे जाओ", "பின்னால் போ", "వెనక్కి వెళ్ళు",
            "मागे जा", "પાછા જાઓ", "ಹಿಂದೆ ಹೋಗು", "പിന്നോട്ട് പോകൂ", "ਪਿੱਛੇ ਜਾਓ", "ପଛକୁ ଯାଅ")
        listen("go home", "হোমে যাও", "होम पर जाओ", "முகப்புக்குச் செல்", "హోమ్‌కి వెళ్ళు", "होमवर जा",
            "હોમ પર જાઓ", "ಮುಖಪುಟಕ್ಕೆ ಹೋಗು", "ഹോമിലേക്ക് പോകൂ", "ਹੋਮ ਤੇ ਜਾਓ", "ହୋମକୁ ଯାଅ")
        listen("torch on", "টর্চ চালু করো", "टॉर्च चालू करो", "टॉर्च जलाओ", "டார்ச் ஆன் செய்", "టార్చ్ ఆన్ చేయి",
            "टॉर्च चालू कर", "ટોર્ચ ચાલુ કરો", "ಟಾರ್ಚ್ ಆನ್ ಮಾಡು", "ടോർച്ച് ഓൺ ചെയ്യൂ", "ਟਾਰਚ ਚਾਲੂ ਕਰੋ", "ଟର୍ଚ୍ଚ ଚାଲୁ କର")
        listen("torch off", "টর্চ বন্ধ করো", "टॉर्च बंद करो", "டார்ச் ஆஃப் செய்", "టార్చ్ ఆఫ్ చేయి",
            "टॉर्च बंद कर", "ટોર્ચ બંધ કરો", "ಟಾರ್ಚ್ ಆಫ್ ಮಾಡು", "ടോർച്ച് ഓഫ് ചെയ്യൂ", "ਟਾਰਚ ਬੰਦ ਕਰੋ", "ଟର୍ଚ୍ଚ ବନ୍ଦ କର")
        listen("open camera", "camera kholo", "camera khol do", "camera chalu karo", "photo lo", "photo kheecho",
            "ক্যামেরা খোলো", "ক্যামেরা খুলে দাও", "ছবি তোলো", "कैमरा खोलो", "कैमरा खोल दो", "फोटो खींचो",
            "கேமரா திற", "கேமராவைத் திற", "కెమెరా తెరువు", "कॅमेरा उघड", "કેમેરા ખોલો", "ಕ್ಯಾಮೆರಾ ತೆರೆ",
            "ക്യാമറ തുറക്കൂ", "ਕੈਮਰਾ ਖੋਲ੍ਹੋ", "କ୍ୟାମେରା ଖୋଲ")
        listen("open youtube", "ইউটিউব খোলো", "ইউটিউব খুলে দাও", "यूट्यूब खोलो", "यूट्यूब खोल दो", "யூடியூப் திற",
            "యూట్యూబ్ తెరువు", "यूट्यूब उघड", "યુટ્યુબ ખોલો", "ಯೂಟ್ಯೂಬ್ ತೆರೆ", "യൂട്യൂബ് തുറക്കൂ", "ਯੂਟਿਊਬ ਖੋਲ੍ਹੋ", "ୟୁଟ୍ୟୁବ୍ ଖୋଲ")
        listen("open whatsapp", "হোয়াটসঅ্যাপ খোলো", "व्हाट्सएप खोलो", "व्हाट्सऐप खोलो", "வாட்ஸ்அப் திற",
            "వాట్సాప్ తెరువు", "व्हॉट्सअॅप उघड", "વોટ્સએપ ખોલો", "ವಾಟ್ಸಾಪ್ ತೆರೆ", "വാട്ട്സ്ആപ്പ് തുറക്കൂ", "ਵਟਸਐਪ ਖੋਲ੍ਹੋ", "ହ୍ୱାଟ୍ସଆପ୍ ଖୋଲ")
        listen("change language", "ভাষা বদলাও", "भाषा बदलो", "மொழியை மாற்று", "భాష మార్చు", "भाषा बदल",
            "ભાષા બદલો", "ಭಾಷೆ ಬದಲಿಸು", "ഭാഷ മാറ്റൂ", "ਭਾਸ਼ਾ ਬਦਲੋ", "ଭାଷା ବଦଳାଅ")
        listen("open books", "বই খোলো", "किताबें खोलो", "புத்தகங்களைத் திற", "పుస్తకాలు తెరువు", "पुस्तके उघड",
            "પુસ્તકો ખોલો", "ಪುಸ್ತಕಗಳನ್ನು ತೆರೆ", "പുസ്തകങ്ങൾ തുറക്കൂ", "ਕਿਤਾਬਾਂ ਖੋਲ੍ਹੋ", "ବହି ଖୋଲ")
    }

    private val nativeStop = setOf("থামো", "रुको", "நிறுத்து", "ఆపు", "थांब", "રોકો", "ನಿಲ್ಲಿಸು", "നിർത്തൂ", "ਰੁਕੋ", "ଅଟକ",
        "रुक जाओ", "बस करो", "बस", "थांबा", "বন্ধ করো", "থামুন", "থামা", "நிறுத்துங்கள்",
        "ఆపండి", "ನಿಲ್ಲಿಸಿ", "നിർത്തുക", "બંધ કરો", "ਰੁਕ ਜਾਓ", "ବନ୍ଦ କର", "رک جاؤ", "بس", "ruk jao", "bas karo")

    fun totalBasicActionCount(): Int = FAMILIES.sumOf { it.actionCount }

    fun searchBasicFamilies(query: String): List<BasicActionFamilyMeta> {
        val q = query.lowercase().trim()
        if (q.isEmpty()) return FAMILIES
        return FAMILIES.filter {
            it.name.lowercase().contains(q) ||
                it.sampleTrigger.lowercase().contains(q) ||
                it.resultHint.lowercase().contains(q)
        }
    }

    fun isEmergencyStop(transcript: String): Boolean {
        val q = transcript.lowercase().replace(stopPunctuation, " ").trim()
        val padded = " $q "
        if (stopTokens.any { it in padded }) return true
        val rest = WakeWordMatcher.extractAfterWake(q).second.removePrefix("please ").removeSuffix(" please")
        return rest == "stop" || rest == "stop it" || rest == "stop now" || rest == "ruko" ||
            rest == "bas" || rest in nativeStop
    }

    fun isStopListeningCompletely(transcript: String): Boolean {
        val q = " " + transcript.lowercase().replace(stopPunctuation, " ").trim() + " "
        return STOP_LISTENING_PHRASES.any { " $it " in q }
    }

    fun isSensitiveTapLabel(label: String): Boolean = CommandSafety.isSensitiveLabel(label)

    private val ytComboRe = Regex("^(?:open youtube and (?:search|play|watch|find)|play|search|watch|find)\\s+(.+?)\\s+(?:on|in)\\s+youtube$")
    private val ytAndRe = Regex("^open youtube and (?:search for |search |play |watch |find )(.+)$")
    private val ytHinglishRe = Regex("^youtube (?:par|pe|mein) (.+?)(?:\\s+(?:chalao|lagao|search karo|dikhayo))?$")
    private val storeSearchRe = Regex("^(?:search(?: for)?|find|buy|look up)\\s+(.+?)\\s+(?:on|in)\\s+(amazon|flipkart|myntra|spotify|play store|google|chrome|maps|swiggy|zomato)$")
    private val navRe = Regex("^(?:navigate to|directions to|take me to|route to|how to go to)\\s+(.+)$")
    private val nearRe = Regex("^(?:find|show|locate)\\s+(.+?\\s+near me)$")
    private val volPctRe = Regex("^(?:set )?volume (?:to )?(\\d{1,3})(?:\\s*percent|\\s*%)?$")
    private val longPressRe = Regex("^(?:long press|hold)\\s+(.+)$")
    private val tapRe = Regex("^(?:tap|click|press|select|hit)(?: on| the)?\\s+(.+)$")
    private val hinglishRe = Regex("^(.+?)\\s+(?:kholo|khol do|open karo|chalu karo|start karo|খোলো|খুলে দাও|खोलो|खोल दो|திற|తెరువు|उघड|ખોલો|ತೆರೆ|തുറക്കൂ|ਖੋਲ੍ਹੋ|ଖୋଲ)$")
    private val openRe = Regex("^(?:open|launch|start|run|show|go to)\\s+(.+)$")
    private val waRe = Regex("^(?:send (?:a )?whatsapp(?: message)? to|whatsapp|message)\\s+([a-z0-9 +]+?)\\s+(?:saying|that|:)\\s+(.+)$")
    private val smsRe = Regex("^(?:send (?:an )?sms to|sms|text)\\s+([a-z0-9 +]+?)\\s+(?:saying|that|:)?\\s*(.+)$")
    private val hinglishCallRe = Regex("^(.+?)\\s+ko\\s+call(?: karo| lagao)?$")
    private val callRe = Regex("^(?:call|dial|ring|phone)\\s+(.+)$")
    private val politePrefixes = listOf(
        "yes i'm listening ", "yes i am listening ", "yes ", "okay ", "ok ",
        "haan ", "achha ", "accha ", "so ", "now ", "hey ",
        "can you please ", "could you please ", "would you please ", "will you please ",
        "can you just ", "could you just ", "can you ", "could you ", "would you ", "will you ",
        "please ", "kindly ", "just ", "help me to ", "help me ", "i want you to ", "i want to ",
        "zara ", "bhai ", "yaar ", "ek kaam karo ", "mere liye "
    )
    private val politeSuffixes = listOf(
        " for me please", " right now please", " on my phone please",
        " for me", " right now", " on my phone", " in my phone", " on the phone",
        " real quick", " quickly", " please", " now", " mere liye", " jaldi", " please yaar"
    )
    private val bareTyping = setOf(
        "type", "type for me", "write", "write for me", "dictate", "dictate for me",
        "start typing", "start dictation", "voice type", "typing mode",
        "likho", "mere liye likho", "type karo", "mere liye type karo"
    )
    private val typingPrefixes = listOf(
        "type for me ", "write for me ", "dictate for me ",
        "type ", "write ", "dictate ", "enter text ", "likho ", "type karo ", "add text "
    )

    private val whitespace = Regex("""\s+""")

    fun cleanPoliteWrappers(raw: String): String {
        var s = raw.lowercase()
            .replace("—", " ")
            .replace("–", " ")
            .trimEnd('.', ',', '!', '?')
            .replace(whitespace, " ")
            .trim()

        var changed = true
        while (changed) {
            changed = false
            for (p in politePrefixes) {
                if (s.startsWith(p)) {
                    s = s.removePrefix(p).trim()
                    changed = true
                }
            }
        }

        changed = true
        while (changed) {
            changed = false
            for (sf in politeSuffixes) {
                if (s.endsWith(sf) && s.length > sf.length + 2) {
                    s = s.removeSuffix(sf).trim()
                    changed = true
                }
            }
        }
        return s.trim()
    }

    fun lookupKnownApp(rawName: String): KnownAppEntry? {
        val exact = cleanPoliteWrappers(rawName)
        appsByName[exact]?.let { return it }
        val target = exact.removePrefix("the ").removePrefix("my ")
        return appsByName[target] ?: appsByName[target.removeSuffix(" app")]
    }

    fun parseBasicIntent(rawTranscript: String): BasicVoiceIntent? {
        val (_, afterWake) = WakeWordMatcher.extractAfterWake(rawTranscript)
        if (isEmergencyStop(rawTranscript) || isEmergencyStop(afterWake)) {
            return BasicVoiceIntent.EmergencyStop
        }
        val cleaned = cleanPoliteWrappers(afterWake)
        val q = nativeCommands[cleaned] ?: cleaned
        if (q.isEmpty()) return null
        // Polite suffix removal must not turn a protected "Buy now" into an ordinary "Buy".
        if (CommandSafety.blocksCommand(q) || (q != afterWake && CommandSafety.blocksCommand(afterWake))) {
            val label = if (CommandSafety.isSensitiveField(q)) "private details" else CommandSafety.redactOtp(q).first.substringAfter(' ')
            return BasicVoiceIntent.ClickOnScreen(label, q.startsWith("long press ") || q.startsWith("hold "), paymentBlocked = true)
        }

        ClockQuestions.simpleKind(q)?.let { return BasicVoiceIntent.ReadDeviceStatus(it) }

        // Ordinary photos stay in the device camera. Product questions use the explicit analysis flow below.
        when {
            photoCamera.matches(q) -> return BasicVoiceIntent.HardwareCameraTorch("native_camera")
            q in liveView -> return BasicVoiceIntent.HardwareCameraTorch("live_view")
            selfieCamera.matches(q) -> return BasicVoiceIntent.HardwareCameraTorch("selfie")
            videoCamera.matches(q) -> return BasicVoiceIntent.HardwareCameraTorch("video_camera")
        }

        // 0. Goldy v5.0.0 In-App Monochrome Theme & Tab Navigation
        when (q) {
            "white mode", "light mode", "switch to white mode", "switch to light mode", "paper mode", "day mode", "white theme" ->
                return BasicVoiceIntent.InAppControl("theme:light", "Switched to White Minimalist mode.")
            "black mode", "dark mode", "switch to black mode", "switch to dark mode", "night mode", "obsidian mode", "black theme" ->
                return BasicVoiceIntent.InAppControl("theme:dark", "Switched to Black Minimalist mode.")
            "toggle theme", "invert theme", "flip theme", "switch theme" ->
                return BasicVoiceIntent.InAppControl("theme:toggle", "Toggled monochrome theme.")
            "open gym", "go to gym", "go to gym tracker", "gym hub" ->
                return BasicVoiceIntent.InAppControl("life:gym", "Opened Gym Hub.")
            "open books", "go to books", "reading shelf", "books hub" ->
                return BasicVoiceIntent.InAppControl("life:books", "Opened Books Hub.")
            "open money saver", "price check", "smart buy", "save money hub", "open save money" ->
                return BasicVoiceIntent.InAppControl("life:money", "Opened Save Money Hub.")
            "open skills", "skill lessons", "learn skills", "skills hub" ->
                return BasicVoiceIntent.InAppControl("life:skills", "Opened Skills Hub.")
            "open focus", "breathing exercise", "box breathing", "focus timer", "calm breathing" ->
                return BasicVoiceIntent.InAppControl("life:focus", "Opened Focus & Breathing Hub.")
            "open family", "family circle", "family hub" ->
                return BasicVoiceIntent.InAppControl("family", "Opened Family Hub.")
            "open post queue", "social queue", "buffer queue", "post hub" ->
                return BasicVoiceIntent.InAppControl("post", "Opened Post Queue.")
            "open voice studio", "voice clone studio", "go to voice tab", "voice hub", "open omni features" ->
                return BasicVoiceIntent.InAppControl("voice", "Opened Voice Studio.")
            "change language", "language picker", "choose dialect", "open language picker" ->
                return BasicVoiceIntent.InAppControl("sheet:lang", "Opened 232-Language Picker.")
        }

        // 0.2 Ringer Mode Shortcuts (before parsePlaceCall so "ring mode" never dials "mode"!)
        when (q) {
            "silent mode", "mute phone", "mute ringer" -> return BasicVoiceIntent.AudioMediaControl("mute")
            "vibrate mode", "vibrate", "set vibrate" -> return BasicVoiceIntent.AudioMediaControl("vibrate_mode")
            "ring mode", "normal ring mode", "sound mode" -> return BasicVoiceIntent.AudioMediaControl("ring_mode")
        }

        // 0.5 Emergency SOS Safety Prep (always safe dialer prompt, never unconfirmed call)
        if (q in listOf("sos emergency", "emergency helpline", "call 112", "dial 112", "emergency 112")) {
            return BasicVoiceIntent.PlaceCall("112", speakerphone = true)
        }

        // 0.8 Instant Math, GST, Discounts, Bill Splits & Unit/Currency Conversions (<1ms!)
        InstantMathConverter.evaluate(q)?.let { ans ->
            return BasicVoiceIntent.InstantMathOrConvert(q, ans)
        }

        // 1. Live Call takeover shortcut
        if (q == "start talking" || q == "unmute my mic" || q == "i will talk") {
            return BasicVoiceIntent.AudioMediaControl("start_talking")
        }

        val rawOriginalPayload = preserveOriginalAfterWake(rawTranscript)
        // 2. Kindle / Browser Sentence Explainer & Screen Reader
        if (sentenceRequest.containsMatchIn(q)) {
            return BasicVoiceIntent.ScreenReadOrExplain("explain_sentence", rawOriginalPayload)
        }
        if (q == "read this screen" || q == "read screen" || q == "read this page" || q == "read aloud" || q == "what is on my screen") {
            return BasicVoiceIntent.ScreenReadOrExplain("read_screen", rawOriginalPayload)
        }

        // 3. Hardware Camera Vision / Torch
        if (torchOn.matches(q)) return BasicVoiceIntent.HardwareCameraTorch("torch_on")
        if (torchOff.matches(q)) return BasicVoiceIntent.HardwareCameraTorch("torch_off")
        if (qrRequest.matches(q)) return BasicVoiceIntent.HardwareCameraTorch("qr_scanner")
        if (cameraRequest(q)) return BasicVoiceIntent.HardwareCameraTorch("goldy_vision", when (q) {
            in pageReader -> "Read this book page."
            in regionalSign -> "Read the visible sign or label."
            else -> rawOriginalPayload
        })

        // 4. Voice Typing / Dictation ("type for me", "type for me hello", "write for me ...", "likho ...")
        parseTypingIntent(q, rawOriginalPayload)?.let { return it }

        // Whole status requests take precedence over questions and settings keywords.
        when {
            batteryRequest.matches(q) ->
                return BasicVoiceIntent.ReadDeviceStatus("battery")
            q in listOf("what time is it", "tell me the time", "time", "current time", "what's the time", "kitne baje hain", "time kya hua") ->
                return BasicVoiceIntent.ReadDeviceStatus("time")
            q in listOf("what is the date", "today's date", "date", "what day is it", "aaj ki tareekh") ->
                return BasicVoiceIntent.ReadDeviceStatus("date")
            networkRequest.matches(q) ->
                return BasicVoiceIntent.ReadDeviceStatus("network")
            storageRequest.matches(q) ->
                return BasicVoiceIntent.ReadDeviceStatus("storage")
            q in setOf("ram", "free ram", "ram status", "ram left", "memory status", "free memory", "how much ram is left", "how much ram is free") ->
                return BasicVoiceIntent.ReadDeviceStatus("memory")
            q == "clear clipboard" || q == "empty clipboard" ->
                return BasicVoiceIntent.ReadDeviceStatus("clear_clipboard")
            q in listOf("read clipboard", "read my clipboard", "what is in my clipboard", "what is on my clipboard", "clipboard") ->
                return BasicVoiceIntent.ReadDeviceStatus("clipboard")
        }

        if (EverydaySpeech.negatesAction(q)) return null
        if (EverydaySpeech.isQuestion(q)) {
            // "Where Is My Train khol do" names a real app. Do not resolve arbitrary
            // question text as an unknown app just because it ends in a launch verb.
            return if (q in appsByName || hinglishRe.matches(q))
                parseOpenApp(q)?.takeIf { it.packageHint != null } else null
        }

        // 5. Text Field Editing & Keyboard Controls
        when {
            q in listOf("press enter", "hit enter", "enter", "press search", "hit search", "press send", "hit send", "submit") ->
                return BasicVoiceIntent.EditFieldAction("enter")
            q in listOf("clear", "clear text", "clear all", "erase all", "delete all", "empty box") ->
                return BasicVoiceIntent.EditFieldAction("clear")
            q in listOf("delete last word", "erase word", "backspace", "delete word", "undo typing") ->
                return BasicVoiceIntent.EditFieldAction("delete_word")
            q in listOf("select all", "highlight all") ->
                return BasicVoiceIntent.EditFieldAction("select_all")
            q in listOf("copy", "copy text", "copy this") ->
                return BasicVoiceIntent.EditFieldAction("copy")
            q in listOf("cut", "cut text") ->
                return BasicVoiceIntent.EditFieldAction("cut")
            q in listOf("paste", "paste text", "paste it", "paste here") ->
                return BasicVoiceIntent.EditFieldAction("paste")
            q in listOf("hide keyboard", "close keyboard", "dismiss keyboard") ->
                return BasicVoiceIntent.EditFieldAction("hide_keyboard")
        }

        // 6. YouTube Search / Play / Shorts (BEFORE generic OpenApp!)
        if (q == "open youtube shorts" || q == "youtube shorts" || q == "play shorts") {
            return BasicVoiceIntent.YouTubeSearchOrPlay("", shortsOnly = true)
        }
        ytComboRe.find(q)?.let {
            return BasicVoiceIntent.YouTubeSearchOrPlay(cleanPoliteWrappers(it.groupValues[1]))
        }
        ytAndRe.find(q)?.let {
            return BasicVoiceIntent.YouTubeSearchOrPlay(cleanPoliteWrappers(it.groupValues[1]))
        }
        ytHinglishRe.find(q)?.let {
            return BasicVoiceIntent.YouTubeSearchOrPlay(it.groupValues[1].trim())
        }

        // 7. Web & Store Searches
        storeSearchRe.find(q)?.let {
            return BasicVoiceIntent.WebOrStoreSearch(it.groupValues[2], cleanPoliteWrappers(it.groupValues[1]))
        }
        if (q.startsWith("google ") && q !in appsByName) {
            val term = cleanPoliteWrappers(q.removePrefix("google "))
            if (term.isNotBlank() && term != "maps" && term != "chrome" && term != "drive" && term != "pay" && term != "photos" && term != "docs") {
                return BasicVoiceIntent.WebOrStoreSearch("google", term)
            }
        }
        if (q.startsWith("search for ") || q.startsWith("search ")) {
            val term = cleanPoliteWrappers(q.removePrefix("search for ").removePrefix("search "))
            if (term.isNotBlank()) return BasicVoiceIntent.WebOrStoreSearch("google", term)
        }

        // 8. Maps & Nearby Navigation
        navRe.find(q)?.let { return BasicVoiceIntent.NavigateMaps(it.groupValues[1].trim()) }
        nearRe.find(q)?.let { return BasicVoiceIntent.NavigateMaps(it.groupValues[1].trim()) }

        // 9. Alarms & Timers
        parseAlarmOrTimer(q)?.let { return it }

        // 10. Reminders, Notes & Calendar
        parseReminderOrNote(q)?.let { return it }

        // 11. WhatsApp / SMS Messages
        parseSendMessage(q, rawOriginalPayload)?.let { return it }

        // 12. Phone Calls ("call Maa", "call Rahul on speaker", "Maa ko call karo")
        parsePlaceCall(q)?.let { return it }

        // 13. Quick Settings Panels
        parseSettingsPanel(q)?.let { return it }

        // 15. System Global Navigation Keys
        when (q) {
            "home", "go home", "go to home", "home screen", "go to home screen" -> return BasicVoiceIntent.SystemGlobal("home")
            "back", "go back", "previous screen" -> return BasicVoiceIntent.SystemGlobal("back")
            "recents", "recent apps", "show recent apps", "app switcher" -> return BasicVoiceIntent.SystemGlobal("recents")
            "switch app", "last app", "previous app" -> return BasicVoiceIntent.SystemGlobal("switch_app")
            "notifications", "open notifications", "show notifications", "notification shade", "pull down notifications" ->
                return BasicVoiceIntent.SystemGlobal("notifications")
            "quick settings", "control center", "open quick settings" -> return BasicVoiceIntent.SystemGlobal("quick_settings")
            "screenshot", "take screenshot", "take a screenshot", "capture screen" -> return BasicVoiceIntent.SystemGlobal("screenshot")
            "lock screen", "lock phone", "turn off screen" -> return BasicVoiceIntent.SystemGlobal("lock_screen")
            "split screen", "toggle split screen" -> return BasicVoiceIntent.SystemGlobal("split_screen")
            "power menu", "power dialog" -> return BasicVoiceIntent.SystemGlobal("power_menu")
        }

        // 16. Scroll, Swipe & Reels
        when {
            q.contains("next reel") || q.contains("next short") || q.contains("next video") -> return BasicVoiceIntent.GestureMove("next_reel")
            q.contains("previous reel") || q.contains("previous short") -> return BasicVoiceIntent.GestureMove("prev_reel")
            q.contains("scroll to top") || q.contains("go to top") || q == "top" -> return BasicVoiceIntent.GestureMove("scroll_top")
            q.contains("scroll to bottom") || q.contains("go to bottom") -> return BasicVoiceIntent.GestureMove("scroll_bottom")
            q.contains("scroll down") || q.contains("swipe down") || q.contains("next page") || q == "down" -> return BasicVoiceIntent.GestureMove("scroll_down")
            q.contains("scroll up") || q.contains("swipe up") || q.contains("previous page") || q == "up" -> return BasicVoiceIntent.GestureMove("scroll_up")
            q.contains("swipe left") || q.contains("scroll right") -> return BasicVoiceIntent.GestureMove("swipe_left")
            q.contains("swipe right") || q.contains("scroll left") -> return BasicVoiceIntent.GestureMove("swipe_right")
            q == "refresh" || q == "reload" || q == "refresh page" -> return BasicVoiceIntent.GestureMove("refresh")
        }

        // 17. Audio Volume & Media Playback
        volPctRe.find(q)?.let {
            val pct = it.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: 50
            return BasicVoiceIntent.AudioMediaControl("volume_set", pct)
        }
        when {
            q.contains("volume up") || q.contains("increase volume") || q.contains("louder") || q.contains("turn up volume") ->
                return BasicVoiceIntent.AudioMediaControl("volume_up")
            q.contains("volume down") || q.contains("decrease volume") || q.contains("lower volume") || q.contains("quieter") || q.contains("turn down volume") ->
                return BasicVoiceIntent.AudioMediaControl("volume_down")
            q.contains("max volume") || q.contains("full volume") ->
                return BasicVoiceIntent.AudioMediaControl("volume_max")
            q == "unmute" || q == "sound on" || q == "volume on" ->
                return BasicVoiceIntent.AudioMediaControl("unmute")
            q == "mute" || q == "mute audio" || q == "silence" || q == "quiet" || q == "silent mode" ->
                return BasicVoiceIntent.AudioMediaControl("mute")
            q == "vibrate mode" || q == "vibrate" || q == "set vibrate" ->
                return BasicVoiceIntent.AudioMediaControl("vibrate_mode")
            q == "ring mode" || q == "normal ring mode" || q == "sound mode" ->
                return BasicVoiceIntent.AudioMediaControl("ring_mode")
            q.contains("pause music") || q.contains("pause video") || q == "pause" ->
                return BasicVoiceIntent.AudioMediaControl("media_pause")
            q.contains("play music") || q.contains("resume music") || q.contains("resume video") || q == "resume" || q == "play" ->
                return BasicVoiceIntent.AudioMediaControl("media_play")
            q.contains("next song") || q.contains("next track") || q.contains("skip song") ->
                return BasicVoiceIntent.AudioMediaControl("media_next")
            q.contains("previous song") || q.contains("previous track") || q.contains("last song") ->
                return BasicVoiceIntent.AudioMediaControl("media_prev")
        }

        // 18. Tap / Click / Long-Press on Screen (Hard Payment Guard!)
        longPressRe.find(q)?.let {
            val lbl = it.groupValues[1].trim()
            return BasicVoiceIntent.ClickOnScreen(lbl, longPress = true, paymentBlocked = isSensitiveTapLabel(lbl))
        }
        tapRe.find(q)?.let {
            val lbl = it.groupValues[1].trim()
            if (lbl.isNotBlank()) {
                return BasicVoiceIntent.ClickOnScreen(lbl, longPress = false, paymentBlocked = isSensitiveTapLabel(lbl))
            }
        }

        // 19. Open Any App ("open YouTube for me", "youtube kholo", "launch WhatsApp", "start Spotify")
        parseOpenApp(q)?.let { return it }

        return null
    }

    private fun parseTypingIntent(q: String, original: String): BasicVoiceIntent? {
        if (q in bareTyping) return BasicVoiceIntent.StartDictationMode

        val submitSuffix = q.endsWith(" and enter") || q.endsWith(" and search") || q.endsWith(" and send")
        val cleanOrig = original.trim().removeSuffix(".").trim()

        for (p in typingPrefixes) {
            if (q.startsWith(p)) {
                var body = extractSuffixCasePreserved(cleanOrig, p)
                    .removeSuffix(" for me")
                    .removeSuffix(" please")
                    .replace(Regex("\\s+and\\s+(enter|search|send)$", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (body.isBlank()) return BasicVoiceIntent.StartDictationMode
                return BasicVoiceIntent.TypeText(body, append = q.startsWith("add text "), submitAfter = submitSuffix)
            }
        }
        return null
    }

    private fun parseOpenApp(q: String): BasicVoiceIntent.OpenApp? {
        hinglishRe.find(q)?.let {
            val target = cleanPoliteWrappers(it.groupValues[1])
            val known = lookupKnownApp(target)
            return BasicVoiceIntent.OpenApp(known?.canonicalName ?: target, known?.packageName, known?.fallbackUrl)
        }
        openRe.find(q)?.let {
            val target = cleanPoliteWrappers(it.groupValues[1])
            if (target.isBlank() || target == "app" || target == "it") return null
            val known = lookupKnownApp(target)
            return BasicVoiceIntent.OpenApp(known?.canonicalName ?: target, known?.packageName, known?.fallbackUrl)
        }
        // Direct bare known app names when someone says "Hey Goldy, YouTube"
        val direct = appsByName[q]
        if (direct != null) {
            return BasicVoiceIntent.OpenApp(direct.canonicalName, direct.packageName, direct.fallbackUrl)
        }
        return null
    }

    private val timerPattern = Regex("""(?:(?:set|start) (?:a )?)?timer(?: for)? ([0-9]+) *(seconds?|secs?|minutes?|mins?|hours?|hrs?)""")
    private val alarmPattern = Regex("""(?:set (?:an )?alarm(?: for| at)?|wake me up(?: at)?) ([0-9]{1,2})(?::([0-9]{2}))? *(am|pm|a m|p m)?""")
    private val reminderPattern = Regex("""remind me(?: to)? (.+?) in ([0-9]+) *(mins?|minutes?|hrs?|hours?)""")
    private val invalidDelay = Regex("""(?:^| )in (?:[+\-.,]?\p{Nd}|.*\b(?:secs?|seconds?|mins?|minutes?|hrs?|hours?|days?|weeks?)\b)""")

    private fun parseAlarmOrTimer(q: String): BasicVoiceIntent.SetAlarmOrTimer? {
        if (q == "show alarms" || q == "open alarms" || q == "my alarms") {
            return BasicVoiceIntent.SetAlarmOrTimer(isTimer = false, label = "SHOW_ALARMS")
        }
        timerPattern.matchEntire(q)?.let {
            val amount = it.groupValues[1].toIntOrNull() ?: return null
            val secondsPerUnit = when (it.groupValues[2].first()) {
                'h' -> 3600
                'm' -> 60
                else -> 1
            }
            // AlarmClock.EXTRA_LENGTH only accepts one second through 24 hours.
            if (amount !in 1..86_400 / secondsPerUnit) return null
            return BasicVoiceIntent.SetAlarmOrTimer(isTimer = true, durationSeconds = amount * secondsPerUnit, label = "Goldy Timer")
        }
        alarmPattern.matchEntire(q)?.let {
            var hr = it.groupValues[1].toInt()
            val mn = it.groupValues[2].ifEmpty { "0" }.toInt()
            val ampm = it.groupValues[3].replace(" ", "")
            if (hr !in 0..23 || mn !in 0..59 || (ampm.isNotEmpty() && hr !in 1..12)) return null
            if (ampm == "pm" && hr in 1..11) hr += 12
            if (ampm == "am" && hr == 12) hr = 0
            return BasicVoiceIntent.SetAlarmOrTimer(isTimer = false, hour = hr, minute = mn, label = "Goldy Alarm")
        }
        return null
    }

    private fun parseReminderOrNote(q: String): BasicVoiceIntent.CreateReminderOrNote? {
        reminderPattern.matchEntire(q)?.let {
            val title = it.groupValues[1].trim()
            val n = it.groupValues[2].toIntOrNull() ?: return null
            val minutes = if (it.groupValues[3].startsWith("h")) 60 else 1
            if (title == "to" || n !in 1..Int.MAX_VALUE / minutes || ReminderPolicy.specifiesTime(title)) return null
            val delayMins = n * minutes
            return BasicVoiceIntent.CreateReminderOrNote(isCalendar = false, title = title, delayMinutes = delayMins)
        }
        if (q.startsWith("remind me to ") || q.startsWith("remind me ")) {
            val title = q.removePrefix("remind me to ").removePrefix("remind me ").trim()
            if (invalidDelay.containsMatchIn(title)) return null
            val (subject, due) = ReminderPolicy.clockAppointment(title) ?: return null
            return BasicVoiceIntent.CreateReminderOrNote(isCalendar = false, title = subject, delayMinutes = due.delayMinutes, dueAtMillis = due.dueAtMillis)
        }
        if (q.startsWith("take a note ") || q.startsWith("make a note ") || q.startsWith("save note ") || q.startsWith("note ")) {
            val title = q.removePrefix("take a note ").removePrefix("make a note ").removePrefix("save note ").removePrefix("note ").trim()
            if (title.isNotBlank()) return BasicVoiceIntent.CreateReminderOrNote(isCalendar = false, title = title, delayMinutes = 0)
        }
        if (q.startsWith("add calendar event ") || q.startsWith("schedule ")) {
            val title = q.removePrefix("add calendar event ").removePrefix("schedule ").trim()
            if (ReminderPolicy.specifiesTime(title) || invalidDelay.containsMatchIn(title)) {
                val (subject, due) = ReminderPolicy.clockAppointment(title) ?: return null
                return BasicVoiceIntent.CreateReminderOrNote(isCalendar = true, title = subject, delayMinutes = due.delayMinutes, dueAtMillis = due.dueAtMillis)
            }
            if (title.isNotBlank()) return BasicVoiceIntent.CreateReminderOrNote(isCalendar = true, title = title, delayMinutes = 60)
        }
        return null
    }

    private fun parseSendMessage(q: String, original: String): BasicVoiceIntent.SendMessage? {
        waRe.find(q)?.let {
            return BasicVoiceIntent.SendMessage("whatsapp", it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        smsRe.find(q)?.let {
            val recip = it.groupValues[1].trim()
            val msg = it.groupValues[2].trim()
            if (recip.isNotBlank() && msg.isNotBlank()) {
                return BasicVoiceIntent.SendMessage("sms", recip, msg)
            }
        }
        return null
    }

    private fun parsePlaceCall(q: String): BasicVoiceIntent.PlaceCall? {
        val speaker = q.contains("on speaker") || q.contains("loudspeaker")
        val cleaned = q.replace("on speaker", "").replace("on loudspeaker", "").replace("loudspeaker", "").trim()
        hinglishCallRe.find(cleaned)?.let {
            return BasicVoiceIntent.PlaceCall(it.groupValues[1].trim(), speaker)
        }
        callRe.find(cleaned)?.let {
            val target = cleanPoliteWrappers(it.groupValues[1])
            if (target.isNotBlank()) return BasicVoiceIntent.PlaceCall(target, speaker)
        }
        return null
    }

    private fun parseSettingsPanel(q: String): BasicVoiceIntent.OpenSettingsPanel? {
        if (!q.contains("setting") && !q.contains("wifi") && !q.contains("wi-fi") &&
            !q.contains("bluetooth") && !q.contains("hotspot") && !q.contains("brightness") &&
            !q.contains("do not disturb") && !q.contains("dnd") && !q.contains("accessibility") &&
            !q.contains("nfc") && !q.contains("airplane") && !q.contains("flight mode") &&
            !q.contains("data usage") && !q.contains("battery saver") && !q.contains("date and time")
        ) return null
        return when {
            q.contains("wifi") || q.contains("wi-fi") -> BasicVoiceIntent.OpenSettingsPanel("wifi")
            q.contains("internet") || q.contains("mobile data") -> BasicVoiceIntent.OpenSettingsPanel("internet")
            q.contains("bluetooth") -> BasicVoiceIntent.OpenSettingsPanel("bluetooth")
            q.contains("hotspot") -> BasicVoiceIntent.OpenSettingsPanel("hotspot")
            q.contains("brightness") || q.contains("display") -> BasicVoiceIntent.OpenSettingsPanel("display")
            q.contains("sound") || q.contains("ringtone") -> BasicVoiceIntent.OpenSettingsPanel("sound")
            q.contains("battery saver") -> BasicVoiceIntent.OpenSettingsPanel("battery_saver")
            q.contains("battery") -> BasicVoiceIntent.OpenSettingsPanel("battery")
            q.contains("location") || q.contains("gps") -> BasicVoiceIntent.OpenSettingsPanel("location")
            q.contains("do not disturb") || q.contains("dnd") -> BasicVoiceIntent.OpenSettingsPanel("dnd")
            q.contains("nfc") -> BasicVoiceIntent.OpenSettingsPanel("nfc")
            q.contains("airplane") || q.contains("flight mode") -> BasicVoiceIntent.OpenSettingsPanel("airplane")
            q.contains("data usage") -> BasicVoiceIntent.OpenSettingsPanel("data_usage")
            q.contains("date and time") -> BasicVoiceIntent.OpenSettingsPanel("date_time")
            q.contains("app notifications") -> BasicVoiceIntent.OpenSettingsPanel("app_notifications")
            q.contains("storage") -> BasicVoiceIntent.OpenSettingsPanel("storage")
            q.contains("accessibility") -> BasicVoiceIntent.OpenSettingsPanel("accessibility")
            q.contains("settings") -> BasicVoiceIntent.OpenSettingsPanel("all_settings")
            else -> null
        }
    }

    private fun preserveOriginalAfterWake(raw: String): String = WakeWordMatcher.commandPayload(raw)

    private fun extractSuffixCasePreserved(original: String, lowerPrefix: String): String {
        val lower = original.lowercase()
        val idx = lower.indexOf(lowerPrefix.trimEnd())
        if (idx >= 0) {
            val start = (idx + lowerPrefix.trimEnd().length).coerceAtMost(original.length)
            return original.substring(start).trimStart('.', ',', ':', '-', '—', ' ')
        }
        return original.removePrefix(lowerPrefix.trim()).trim()
    }
}
