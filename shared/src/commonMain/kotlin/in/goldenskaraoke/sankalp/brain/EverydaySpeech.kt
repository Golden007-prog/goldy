package `in`.goldenskaraoke.sankalp.brain

/**
 * Translate whole requests into commands that the existing local routers understand.
 * Never search inside a message, a quoted phrase, a macro or an arbitrary sentence.
 * Returning the untouched original lets the normal privacy and stop checks run.
 */
object EverydaySpeech {
    private val requests = buildMap<String, String>(352) {
        fun hear(command: String, vararg phrases: String) {
            put(command, command)
            for (phrase in phrases) put(phrase, command)
        }

        hear("time",
            "what time is it now", "what's the time now", "what’s the time now", "what time is it",
            "tell me the time", "tell me the time now", "tell me what time it is", "time now", "what is the time",
            "time batao", "time bata do", "mujhe time batao", "abhi time kya hai", "abhi kya time hai",
            "kitna time hua", "kitna time hua hai", "kitne baje hai", "kitne baj rahe hain", "abhi kitne baje hain",
            "अभी कितने बजे हैं", "कितने बजे हैं", "समय बताओ", "टाइम बताओ", "टाइम बता दो",
            "अभी क्या समय है", "कितने बज रहे हैं", "अभी टाइम क्या है", "अभी time क्या है",
            "এখন কটা বাজে", "এখন কয়টা বাজে", "সময় বলো", "இப்போ மணி என்ன", "இப்போது மணி என்ன",
            "ఇప్పుడు టైమ్ ఎంత", "ఇప్పుడు సమయం ఎంత", "आता किती वाजले", "અત્યારે કેટલા વાગ્યા",
            "ಈಗ ಸಮಯ ಎಷ್ಟು", "ഇപ്പോൾ സമയം എത്രയായി", "ਹੁਣ ਕਿੰਨੇ ਵਜੇ ਹਨ", "ଏବେ କେତେ ବାଜିଲା", "ابھی کیا وقت ہے")
        hear("date",
            "what's today's date", "what is today's date", "what day is it today", "tell me today's date",
            "aaj kya tareekh hai", "aaj ki date batao", "aaj kaun sa din hai", "आज कौन सा दिन है", "आज की तारीख बताओ",
            "আজ কত তারিখ", "இன்று என்ன தேதி", "ఈ రోజు తేదీ ఎంత", "आज तारीख काय आहे", "આજે કઈ તારીખ છે",
            "ಇವತ್ತು ಯಾವ ತಾರೀಖು", "ഇന്ന് എത്രാം തീയതിയാണ്", "ਅੱਜ ਕੀ ਤਾਰੀਖ ਹੈ", "ଆଜି କେତେ ତାରିଖ")
        hear("battery",
            "how much charge is left", "how much battery is left", "how much battery do i have left", "battery left",
            "battery kitni bachi hai", "kitna charge hai", "phone mein kitni battery hai",
            "बैटरी कितनी बची है", "कितना चार्ज है", "ফোনে কত চার্জ আছে", "சார்ஜ் எவ்வளவு இருக்கு",
            "ఛార్జ్ ఎంత ఉంది", "किती चार्ज आहे", "કેટલો ચાર્જ છે", "ಚಾರ್ಜ್ ಎಷ್ಟಿದೆ",
            "ചാർജ് എത്രയുണ്ട്", "ਕਿੰਨਾ ਚਾਰਜ ਹੈ", "ଚାର୍ଜ କେତେ ଅଛି")

        hear("torch on",
            "switch my torch on", "turn my flashlight on", "turn on my flashlight", "switch on the torch",
            "turn on the torch", "turn on the flashlight", "switch on the flashlight", "put the torch on",
            "torch jalao", "torch jala do", "torch on karo", "torch chalu karo", "flashlight chalu karo",
            "टॉर्च जला दो", "टॉर्च ऑन करो", "टॉर्च जलाओ", "टॉर्च चालू कर दो", "torch जला दो",
            "টর্চ জ্বালাও", "টর্চ জ্বালিয়ে দাও", "டார்ச் ஆன் பண்ணு", "టార్చ్ ఆన్ చెయ్యి", "टॉर्च लाव",
            "ટોર્ચ ચાલુ કરી દો", "ಟಾರ್ಚ್ ಆನ್ ಮಾಡಿ", "ടോർച്ച് ഓണാക്കൂ", "ਟਾਰਚ ਜਗਾਓ", "ଟର୍ଚ୍ଚ ଜଳାଅ", "ٹارچ جلاؤ")
        hear("torch off",
            "switch my torch off", "turn my flashlight off", "turn off my flashlight", "switch off the torch",
            "turn off the torch", "turn off the flashlight", "switch off the flashlight", "put the torch off",
            "torch band kar do", "torch band karo", "torch off karo", "torch bujha do", "flashlight band karo",
            "टॉर्च बंद कर दो", "टॉर्च ऑफ करो", "टॉर्च बुझाओ", "टॉर्च बुझा दो", "torch बंद कर दो",
            "টর্চ নিভিয়ে দাও", "টর্চ বন্ধ করে দাও", "டார்ச் ஆஃப் பண்ணு", "టార్చ్ ఆఫ్ చెయ్యి", "टॉर्च बंद कर",
            "ટોર્ચ બંધ કરી દો", "ಟಾರ್ಚ್ ಆಫ್ ಮಾಡಿ", "ടോർച്ച് ഓഫാക്കൂ", "ਟਾਰਚ ਬੰਦ ਕਰ ਦਿਓ", "ଟର୍ଚ୍ଚ ବନ୍ଦ କର", "ٹارچ بند کرو")
        hear("open camera",
            "get my camera ready", "bring up my camera", "open my phone camera", "let me take a picture",
            "i want to take a photo", "camera chalao", "camera khol do", "camera kholo", "camera on karo",
            "कैमरा चालू करो", "कैमरा खोल दो", "कैमरा खोलो", "कैमरा ऑन करो", "camera खोलो",
            "ক্যামেরা চালু করো", "கேமரா ஓபன் பண்ணு", "కెమెరా ఓపెన్ చేయి", "कॅमेरा चालू कर", "કેમેરો ખોલો",
            "ಕ್ಯಾಮೆರಾ ತೆರೆಯಿರಿ", "ക്യാമറ തുറക്കൂ", "ਕੈਮਰਾ ਖੋਲ੍ਹ ਦਿਓ", "କ୍ୟାମେରା ଖୋଲିଦିଅ", "کیمرہ کھولو")
        hear("go home",
            "open home", "open home screen", "take me to my home screen", "take me to the home screen",
            "back to the home screen", "show my home screen", "home screen kholo", "home pe jao",
            "home screen pe le chalo", "होम स्क्रीन खोलो", "होम स्क्रीन पर ले चलो", "होम पे जाओ",
            "হোম স্ক্রিনে যাও", "ஹோம் ஸ்கிரீனுக்குப் போ", "హోమ్ స్క్రీన్ కి వెళ్ళు", "होम स्क्रीनवर जा",
            "હોમ સ્ક્રીન પર જાઓ", "ಹೋಮ್ ಸ್ಕ್ರೀನ್‌ಗೆ ಹೋಗು", "ഹോം സ്ക്രീനിലേക്ക് പോകൂ", "ਹੋਮ ਸਕ੍ਰੀਨ ਤੇ ਜਾਓ", "ହୋମ ସ୍କ୍ରିନକୁ ଯାଅ")

        hear("read this screen",
            "read my screen", "read my screen aloud", "read the screen to me", "read this screen aloud",
            "read what's on my screen", "read out what's on the screen", "read the text on my screen",
            "screen padho", "screen padh do", "screen padh ke sunao", "screen par kya likha hai",
            "स्क्रीन पढ़ो", "स्क्रीन पढ़कर सुनाओ", "स्क्रीन पर क्या लिखा है", "स्क्रीन पढ़ के सुनाओ",
            "স্ক্রিনে কী লেখা আছে", "স্ক্রিনটা পড়ে শোনাও", "திரையில் இருப்பதைப் படி", "స్క్రీన్ మీద ఉన్నది చదువు",
            "स्क्रीन वाचून दाखव", "સ્ક્રીન વાંચી સંભળાવો", "ಸ್ಕ್ರೀನ್ ಓದಿ ಹೇಳು", "സ്ക്രീൻ വായിക്കൂ",
            "ਸਕ੍ਰੀਨ ਪੜ੍ਹ ਕੇ ਸੁਣਾਓ", "ସ୍କ୍ରିନ ପଢ଼ି ଶୁଣାଅ", "سکرین پڑھ کر سناؤ")
        hear("explain this sentence",
            "explain this sentence on my screen", "explain this line on kindle", "explain this kindle sentence",
            "help me understand this sentence", "explain this sentence in my language",
            "ye line samjhao", "ye sentence samjhao", "is line ka matlab batao", "kindle ki ye line samjhao",
            "यह वाक्य समझाओ", "इस लाइन का मतलब बताओ", "ये लाइन समझाओ", "ये वाक्य समझाओ",
            "এই বাক্যটা বুঝিয়ে দাও", "இந்த வாக்கியத்தை விளக்கு", "ఈ వాక్యం అర్థం చెప్పు",
            "हे वाक्य समजावून सांग", "આ વાક્ય સમજાવો", "ಈ ವಾಕ್ಯದ ಅರ್ಥ ಹೇಳು", "ഈ വാക്യം വിശദീകരിക്കൂ",
            "ਇਸ ਵਾਕ ਦਾ ਮਤਲਬ ਦੱਸੋ", "ଏହି ବାକ୍ୟଟି ବୁଝାଅ")
        hear("open books",
            "show my reading list", "open my bookshelf", "show my books", "meri kitabein dikhao", "मेरी किताबें दिखाओ",
            "আমার বই দেখাও", "என் புத்தகங்களைக் காட்டு", "నా పుస్తకాలు చూపించు", "माझी पुस्तके दाखव",
            "મારા પુસ્તકો બતાવો", "ನನ್ನ ಪುಸ್ತಕಗಳನ್ನು ತೋರಿಸು", "എന്റെ പുസ്തകങ്ങൾ കാണിക്കൂ", "ਮੇਰੀਆਂ ਕਿਤਾਬਾਂ ਦਿਖਾਓ", "ମୋ ବହି ଦେଖାଅ")

        hear("start focus",
            "start a study session", "start my study timer", "start a focus session", "start my focus timer",
            "start a study timer", "focus shuru karo", "padhai ka timer lagao", "study timer chalu karo",
            "फोकस शुरू करो", "पढ़ाई का टाइमर लगाओ", "पढ़ाई शुरू करो", "पढ़ाई का टाइमर चालू करो",
            "পড়ার টাইমার চালু করো", "படிப்பு டைமரை தொடங்கு", "చదువు టైమర్ మొదలు పెట్టు",
            "अभ्यासाचा टाइमर लाव", "અભ્યાસનો ટાઇમર શરૂ કરો", "ಓದುವ ಟೈಮರ್ ಶುರು ಮಾಡು",
            "പഠന ടൈമർ തുടങ്ങൂ", "ਪੜ੍ਹਾਈ ਦਾ ਟਾਈਮਰ ਲਾਓ", "ପଢ଼ା ଟାଇମର ଆରମ୍ଭ କର")
        hear("pause focus",
            "pause my study timer", "pause my focus timer", "pause my study session", "pause the study timer",
            "focus pause karo", "padhai ka timer roko", "पढ़ाई का टाइमर रोक दो", "फोकस रोक दो",
            "পড়ার টাইমার থামাও", "படிப்பு டைமரை நிறுத்து", "చదువు టైమర్ ఆపు", "अभ्यासाचा टाइमर थांबव",
            "અભ્યાસનો ટાઇમર રોકો", "ಓದುವ ಟೈಮರ್ ನಿಲ್ಲಿಸು", "പഠന ടൈമർ നിർത്തൂ", "ਪੜ੍ਹਾਈ ਦਾ ਟਾਈਮਰ ਰੋਕੋ", "ପଢ଼ା ଟାଇମର ବନ୍ଦ କର")
        hear("list my tasks",
            "show my tasks", "show me my tasks", "read me my tasks", "read my tasks", "what do i need to do today", "what are my tasks today",
            "what's on my to do list", "show my to do list", "show my to-do list", "what's left to do today",
            "mere kaam batao", "aaj kya karna hai", "aaj ke kaam batao", "meri task list dikhao",
            "आज क्या करना है", "आज के काम बताओ", "मेरे काम दिखाओ", "मेरे काम बताओ", "मेरी लिस्ट दिखाओ",
            "আজ কী কী কাজ আছে", "আমার কাজগুলো দেখাও", "இன்று என்ன வேலை இருக்கிறது", "నా పనులు చూపించు",
            "आजची कामं दाखव", "મારા કામ બતાવો", "ನನ್ನ ಕೆಲಸಗಳನ್ನು ತೋರಿಸು", "എന്റെ ജോലികൾ കാണിക്കൂ",
            "ਮੇਰੇ ਕੰਮ ਦਿਖਾਓ", "ମୋ କାମ ଦେଖାଅ", "آج کیا کرنا ہے")
        hear("show my study plan",
            "my study plan", "show me my study plan", "open my study plan", "mera study plan dikhao",
            "मेरा study plan दिखाओ", "मेरा स्टडी प्लान दिखाओ", "मेरा पढ़ाई का प्लान दिखाओ", "मेरी पढ़ाई का प्लान दिखाओ",
            "আমার পড়ার প্ল্যান দেখাও", "என் படிப்பு திட்டத்தைக் காட்டு", "నా చదువు ప్లాన్ చూపించు",
            "माझा अभ्यासाचा प्लॅन दाखव", "મારો અભ્યાસ પ્લાન બતાવો", "ನನ್ನ ಓದಿನ ಯೋಜನೆ ತೋರಿಸು",
            "എന്റെ പഠന പദ്ധതി കാണിക്കൂ", "ਮੇਰਾ ਪੜ੍ਹਾਈ ਦਾ ਪਲਾਨ ਦਿਖਾਓ", "ମୋ ପଢ଼ା ପ୍ଲାନ ଦେଖାଅ")
        hear("open family",
            "show my family", "open my family list", "show my family list", "family list kholo", "परिवार की सूची दिखाओ",
            "পরিবারের তালিকা দেখাও", "குடும்பப் பட்டியலைக் காட்டு", "కుటుంబ జాబితా చూపించు")
        // This opens the user's card only. Never translate a request to dial or call a number.
        hear("open emergency card",
            "show my emergency card", "show my medical id card", "open my emergency card", "emergency card dikhao",
            "मेरा इमरजेंसी कार्ड दिखाओ", "इमरजेंसी कार्ड खोलो", "জরুরি কার্ড দেখাও", "அவசர அட்டையைக் காட்டு",
            "ఎమర్జెన్సీ కార్డు చూపించు", "आपत्कालीन कार्ड दाखव", "ઇમરજન્સી કાર્ડ બતાવો", "ತುರ್ತು ಕಾರ್ಡ್ ತೋರಿಸು",
            "അടിയന്തര കാർഡ് കാണിക്കൂ", "ਐਮਰਜੈਂਸੀ ਕਾਰਡ ਦਿਖਾਓ", "ଜରୁରୀ କାର୍ଡ ଦେଖାଅ")
    }

    private val study = Regex("""(?:study for|focus for|start a study timer for|start a focus session for) ([0-9]{1,3}) (?:min|mins|minutes?)""")
    private val studyHindi = Regex("""([0-9]{1,3}) (?:min|mins|minutes?|मिनट) (?:ka focus timer lagao|ka study timer lagao|padhai shuru karo|ke liye focus karo|का फोकस टाइमर लगाओ|पढ़ाई शुरू करो|के लिए फोकस करो)""")

    // Used only after exact local tools and privacy checks. A question about an
    // action is not permission to perform it, even if it names a button verbatim.
    private val questionLead = Regex(
        """^(?:what(?:['’]s)?|why|how|where|when|which|who|whose|can i|could i|should i|would it|""" +
            """is|are|am i|do|does|did|will|would|should|could|can|explain|describe|define|definition of|""" +
            """compare|difference between|tell me (?:about|how|why|what)|teach me|help me understand|""" +
            """i (?:can(?:not|['’]?t| not)|don['’]?t) understan[dt]|(?:cannot|can['’]?t) understand)(?: |$)"""
    )
    private val regionalQuestion = Regex(
        """(?:^| )(?:kya|kaise|kyun|kyu|kyon|kab|kaun|matlab|क्या|क्यों|कब|कौन|कैसे|कैसी|कैसा|मतलब|समझाओ|""" +
            """কী|কি|কেন|কখন|কোন|কেমন|কীভাবে|কিভাবে|মানে|বোঝাও|বুঝিয়ে)(?: |$)"""
    )
    private val literalOrAction = Regex(
        """^(?:type|write|dictate|enter|likho|add|note|save|remind|schedule|send|whatsapp|message|text|sms|""" +
            """open|launch|start|run|call|dial|play|watch|search|find|navigate|read|set|tap|click|press|hold) """
    )
    private val negative = Regex("""^(?:don['’]?t|do not(?! disturb)|never|please don['’]?t)(?: |$)""")

    internal fun isQuestion(text: String): Boolean {
        val q = text.lowercase()
        if (q.startsWith("how to go to ") || q == "do not disturb" || q == "do not disturb settings") return false
        if (questionLead.containsMatchIn(q)) return true
        return !literalOrAction.containsMatchIn(q) && regionalQuestion.containsMatchIn(q)
    }

    internal fun negatesAction(q: String): Boolean = negative.containsMatchIn(q) ||
        (!literalOrAction.containsMatchIn(q) && (" मत " in q || " mat " in q || q.endsWith(" না")))

    fun canonical(text: String): String {
        if (text.length !in 2..112) return text
        requests[text]?.let { return it }
        val request = WakeWordMatcher.commandPayload(text).lowercase()
            .removePrefix("can you ").removePrefix("could you ").removePrefix("please ")
            .removePrefix("कृपया ").removePrefix("ज़रा ").removePrefix("जरा ").removePrefix("zara ")
            .removeSuffix(" please").removeSuffix(" for me")
        requests[request]?.let { return it }
        if (request.none { it.isDigit() }) return text
        val normalized = if (request.none { it > '9' && it.isDigit() }) request else buildString {
            for (c in request) append(c.digitToIntOrNull()?.digitToChar() ?: c)
        }
        val match = study.matchEntire(normalized) ?: studyHindi.matchEntire(normalized) ?: return text
        val minutes = match.groupValues[1].toInt()
        return if (minutes in 1..180) "start focus for $minutes minutes" else text
    }
}
