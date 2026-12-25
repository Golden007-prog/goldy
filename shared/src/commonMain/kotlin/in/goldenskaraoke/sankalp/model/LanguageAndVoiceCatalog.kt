package `in`.goldenskaraoke.sankalp.model

import kotlinx.serialization.Serializable

@Serializable
data class ParticularLanguageOption(
    val id: String,
    val englishName: String,
    val nativeName: String,
    val category: String, // "Indian Languages" | "Regional & Dialects" | "Global & Accents"
    val sttCode: String,  // One of Sarvam's 23 STT codes
    val ttsCode: String,  // One of Sarvam's 11 Bulbul TTS codes
    val cloneCode: String, // One of Sarvam's 12 Instant Voice Clone codes
    val isRtl: Boolean = false
)

@Serializable
data class VoicePersonaOption(
    val id: String,            // "cloned_owner" or exact Sarvam speaker ID
    val displayName: String,   // Friendly consumer-facing title (no raw underscores)
    val model: String,         // "cloned" | "bulbul:v4-flash" | "bulbul:v3"
    val langCode: String,      // Base BCP-47 tag or "multi"
    val languageLabel: String, // "Bengali", "English", "Hindi", "Multi-Language", etc.
    val styleCategory: String  // "My Clone" | "Conversational" | "Companion" | "Narration & Books" | "Social & Energetic" | "Calm & Late Night" | "Professional" | "Studio Multi-Language"
)

data class CloneLanguageChip(
    val code: String,
    val shortName: String,
    val nativeName: String
)

object LanguageAndVoiceCatalog {

    val CLONE_LANGUAGES: List<CloneLanguageChip> = listOf(
        CloneLanguageChip("en-IN", "English", "English"),
        CloneLanguageChip("bn-IN", "Bengali", "বাংলা"),
        CloneLanguageChip("hi-IN", "Hindi", "हिन्दी"),
        CloneLanguageChip("ta-IN", "Tamil", "தமிழ்"),
        CloneLanguageChip("te-IN", "Telugu", "తెలుగు"),
        CloneLanguageChip("mr-IN", "Marathi", "मराठी"),
        CloneLanguageChip("gu-IN", "Gujarati", "ગુજરાતી"),
        CloneLanguageChip("kn-IN", "Kannada", "ಕನ್ನಡ"),
        CloneLanguageChip("ml-IN", "Malayalam", "മലയാളം"),
        CloneLanguageChip("pa-IN", "Punjabi", "ਪੰਜਾਬੀ"),
        CloneLanguageChip("od-IN", "Odia", "ଓଡ଼ିଆ"),
        CloneLanguageChip("as-IN", "Assamese", "অসমীয়া")
    )

    val LANGUAGE_CATEGORIES: List<String> = listOf(
        "All",
        "Indian Languages",
        "Regional & Dialects",
        "Global & Accents"
    )

    val VOICE_CATEGORIES: List<String> = listOf(
        "For Language",
        "All",
        "My Clone",
        "Conversational",
        "Companion",
        "Narration & Books",
        "Social & Energetic",
        "Calm & Late Night",
        "Professional",
        "Studio Multi-Language"
    )

    fun cloneSampleScript(cloneCode: String): String = when (cloneCode) {
        "bn-IN" -> "নমস্কার, আমি গোল্ডির জন্য আমার কণ্ঠস্বর রেকর্ড করছি। আমি ব্যস্ত থাকলে আমাকে এক মিনিট সময় দিতে বলুন, আমি এখনই ফিরে আসছি।"
        "hi-IN" -> "नमस्ते, मैं गोल्डी के लिए अपनी साफ़ आवाज़ रिकॉर्ड कर रहा हूँ। जब मैं व्यस्त रहूँ तो कृपया एक मिनट रुकने के लिए कहिए, मैं अभी बात करूँगा।"
        "ta-IN" -> "வணக்கம், கோல்டிக்காக என் குரலை பதிவு செய்கிறேன். நான் பிஸியாக இருந்தால் ஒரு நிமிடம் காத்திருக்க சொல்லுங்கள், உடனே பேசுகிறேன்."
        "te-IN" -> "నమస్కారం, నేను గోల్డీ కోసం నా గొంతును రికార్డ్ చేస్తున్నాను. నేను బిజీగా ఉంటే ఒక్క నిమిషం ఆగమని చెప్పండి, వెంటనే మాట్లాడతాను."
        "mr-IN" -> "नमस्कार, मी गोल्डीसाठी माझा आवाज रेकॉर्ड करत आहे. मी कामात असलो तर कृपया एक मिनिट थांबायला सांगा, मी लगेच बोलतो."
        "gu-IN" -> "નમસ્તે, હું ગોલ્ડી માટે મારો અવાજ રેકોર્ડ કરી રહ્યો છું. હું વ્યસ્ત હોઉં તો એક મિનિટ રાહ જોવા કહેજો, હું તરત જ વાત કરીશ."
        "kn-IN" -> "ನಮಸ್ಕಾರ, ನಾನು ಗೋಲ್ಡಿಗಾಗಿ ನನ್ನ ಧ್ವನಿಯನ್ನು ರೆಕಾರ್ಡ್ ಮಾಡುತ್ತಿದ್ದೇನೆ. ನಾನು ಬ್ಯುಸಿಯಾಗಿದ್ದರೆ ಒಂದು ನಿಮಿಷ ಕಾಯಿರಿ ಎಂದು ಹೇಳಿ, ತಕ್ಷಣ ಮಾತನಾಡುತ್ತೇನೆ."
        "ml-IN" -> "നമസ്കാരം, ഗോൾഡിക്കായി എന്റെ ശബ്ദം റെക്കോർഡ് ചെയ്യുകയാണ്. ഞാൻ തിരക്കിലാണെങ്കിൽ ഒരു മിനിറ്റ് കാത്തിരിക്കാൻ പറയൂ, ഞാൻ ഉടൻ സംസാരിക്കാം."
        "pa-IN" -> "ਸਤ ਸ੍ਰੀ ਅਕਾਲ, ਮੈਂ ਗੋਲਡੀ ਲਈ ਆਪਣੀ ਆਵਾਜ਼ ਰਿਕਾਰਡ ਕਰ ਰਿਹਾ ਹਾਂ। ਜੇ ਮੈਂ ਰੁੱਝਿਆ ਹੋਵਾਂ ਤਾਂ ਕਿਰਪਾ ਕਰਕੇ ਇੱਕ ਮਿੰਟ ਰੁਕਣ ਲਈ ਕਹਿਣਾ।"
        "od-IN" -> "ନମସ୍କାର, ମୁଁ ଗୋଲ୍ଡି ପାଇଁ ମୋର ସ୍ୱର ରେକର୍ଡ କରୁଛି। ମୁଁ ବ୍ୟସ୍ତ ଥିଲେ ଦୟାକରି ଗୋଟିଏ ମିନିଟ୍ ଅପେକ୍ଷା କରିବାକୁ କୁହନ୍ତୁ, ମୁଁ ଏବେ କଥା ହେଉଛି।"
        "as-IN" -> "নমস্কাৰ, মই গোল্ডিৰ বাবে মোৰ মাত ৰেকৰ্ড কৰি আছোঁ। মই ব্যস্ত থাকিলে অনুগ্ৰহ কৰি এক মিনিট ৰ'বলৈ কওক, মই এতিয়াই কথা পাতিম।"
        else -> "Hello, I am recording my clear natural voice sample for Goldy. Whenever I am busy, just ask the caller to give me a minute and I will be right with them."
    }

    fun clonePreviewSentence(cloneCode: String): String = when (cloneCode) {
        "bn-IN" -> "হ্যালো, আমাকে শুধু এক মিনিট সময় দিন, আমি এখনই ফোনটা ধরছি।"
        "hi-IN" -> "नमस्ते, बस एक मिनट रुकिए — मैं अभी फोन पर आ रहा हूँ।"
        "ta-IN" -> "வணக்கம், ஒரு நிமிடம் பொறுங்கள் — நான் உடனே போனில் வருகிறேன்."
        "te-IN" -> "హలో, ఒక్క నిమిషం ఆగండి — నేను ఇప్పుడే ఫోన్ తీసుకుంటున్నాను."
        "mr-IN" -> "नमस्कार, फक्त एक मिनिट थांबा — मी लगेच फोनवर येत आहे."
        "gu-IN" -> "નમસ્તે, બસ એક મિનિટ રાહ જુઓ — હું હમણાં જ ફોન પર આવું છું."
        "kn-IN" -> "ನಮಸ್ಕಾರ, ಒಂದು ನಿಮಿಷ ಕಾಯಿರಿ — ನಾನು ಈಗಲೇ ಫೋನ್‌ಗೆ ಬರುತ್ತಿದ್ದೇನೆ."
        "ml-IN" -> "ഹലോ, ഒരു മിനിറ്റ് കാത്തിരിക്കൂ — ഞാൻ ഇപ്പോൾ തന്നെ ഫോണിൽ വരാം."
        "pa-IN" -> "ਸਤ ਸ੍ਰੀ ਅਕਾਲ, ਬੱਸ ਇੱਕ ਮਿੰਟ ਰੁਕੋ — ਮੈਂ ਹੁਣੇ ਫ਼ੋਨ 'ਤੇ ਆ ਰਿਹਾ ਹਾਂ।"
        "od-IN" -> "ନମସ୍କାର, ଟିକିଏ ଗୋଟିଏ ମିନିଟ୍ ଅପେକ୍ଷା କରନ୍ତୁ — ମୁଁ ଏବେ ଫୋନ୍ ଧରୁଛି।"
        "as-IN" -> "নমস্কাৰ, মাত্ৰ এক মিনিট ৰওক — মই এতিয়াই ফোনটো লৈ আছোঁ।"
        else -> "Hey, just give me a minute — I am coming to the phone right now."
    }

    private fun core(id: String, en: String, native: String, tts: String, clone: String, rtl: Boolean = false) =
        ParticularLanguageOption(id, en, native, "Indian Languages", id, tts, clone, rtl)

    private fun reg(id: String, en: String, native: String, stt: String, tts: String, clone: String, rtl: Boolean = false) =
        ParticularLanguageOption(id, en, native, "Regional & Dialects", stt, tts, clone, rtl)

    private fun glob(id: String, en: String, native: String, stt: String = "en-IN", tts: String = "en-IN", clone: String = "en-IN", rtl: Boolean = false) =
        ParticularLanguageOption(id, en, native, "Global & Accents", stt, tts, clone, rtl)

    val CORE_INDIAN: List<ParticularLanguageOption> = listOf(
        core("en-IN", "English (India)", "English", "en-IN", "en-IN"),
        core("bn-IN", "Bengali", "বাংলা", "bn-IN", "bn-IN"),
        core("hi-IN", "Hindi", "हिन्दी", "hi-IN", "hi-IN"),
        core("ta-IN", "Tamil", "தமிழ்", "ta-IN", "ta-IN"),
        core("te-IN", "Telugu", "తెలుగు", "te-IN", "te-IN"),
        core("mr-IN", "Marathi", "मराठी", "mr-IN", "mr-IN"),
        core("gu-IN", "Gujarati", "ગુજરાતી", "gu-IN", "gu-IN"),
        core("kn-IN", "Kannada", "ಕನ್ನಡ", "kn-IN", "kn-IN"),
        core("ml-IN", "Malayalam", "മലയാളം", "ml-IN", "ml-IN"),
        core("pa-IN", "Punjabi", "ਪੰਜਾਬੀ", "pa-IN", "pa-IN"),
        core("od-IN", "Odia", "ଓଡ଼ିଆ", "od-IN", "od-IN"),
        core("as-IN", "Assamese", "অসমীয়া", "bn-IN", "as-IN"),
        core("ur-IN", "Urdu", "اردو", "hi-IN", "hi-IN", true),
        core("ne-IN", "Nepali", "नेपाली", "hi-IN", "hi-IN"),
        core("kok-IN", "Konkani", "कोंकणी", "mr-IN", "mr-IN"),
        core("mai-IN", "Maithili", "मैथिली", "hi-IN", "hi-IN"),
        core("doi-IN", "Dogri", "डोगरी", "hi-IN", "hi-IN"),
        core("brx-IN", "Bodo", "बड़ो", "hi-IN", "hi-IN"),
        core("mni-IN", "Manipuri (Meitei)", "মৈতৈলোন্", "bn-IN", "bn-IN"),
        core("sat-IN", "Santali", "ᱥᱟᱱᱛᱟᱲᱤ", "bn-IN", "bn-IN"),
        core("ks-IN", "Kashmiri", "کٲشُر", "hi-IN", "hi-IN", true),
        core("sd-IN", "Sindhi", "سنڌي", "hi-IN", "hi-IN", true),
        core("sa-IN", "Sanskrit", "संस्कृतम्", "hi-IN", "hi-IN")
    ) // 23

    val REGIONAL_DIALECTS: List<ParticularLanguageOption> = listOf(
        // Bengali & Eastern (14)
        reg("bn-IN-kolkata", "Bengali (Kolkata Urban)", "বাংলা · কলকাতা", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-banglish", "Banglish (Bengali + English)", "বাংলা + English", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-north", "Bengali (Siliguri / North Bengal)", "বাংলা · উত্তরবঙ্গ", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-radhi", "Bengali (Radhi / Burdwan)", "বাংলা · রাঢ়ী", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-varendri", "Bengali (Varendri / Malda)", "বাংলা · বারেন্দ্রী", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-midnapore", "Bengali (Midnapore)", "বাংলা · মেদিনীপুর", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-nadia", "Bengali (Nadia / Shantipuri)", "বাংলা · নদিয়া", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-murshidabad", "Bengali (Murshidabad)", "বাংলা · মুর্শিদাবাদ", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-tripura", "Bengali (Tripura / Agartala)", "বাংলা · ত্রিপুরা", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-barak", "Bengali (Barak Valley / Silchar)", "বাংলা · বরাক", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-sylheti", "Sylheti", "ছিলটি / সিলেটি", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-chittagonian", "Chittagonian", "চাটগাঁইয়া", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-rajbongshi", "Rajbongshi / Kamtapuri", "রাজবংশী", "bn-IN", "bn-IN", "bn-IN"),
        reg("bn-IN-bishnupriya", "Bishnupriya Manipuri", "বিষ্ণুপ্রিয়া", "bn-IN", "bn-IN", "bn-IN"),
        // Hindi Belt & Northern Dialects (28)
        reg("hi-IN-hinglish", "Hinglish (Hindi + English)", "Hinglish · हिन्दी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-delhi", "Hindi (Delhi NCR)", "हिन्दी · दिल्ली", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-mumbai", "Mumbaiya Hindi (Bambaiyya)", "मुंबईया हिन्दी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-bhojpuri", "Bhojpuri", "भोजपुरी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-awadhi", "Awadhi (Lucknow / Prayagraj)", "अवधी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-braj", "Braj Bhasha (Mathura / Agra)", "ब्रजभाषा", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-haryanvi", "Haryanvi", "हरियाणवी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-rajasthani", "Rajasthani", "राजस्थानी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-marwari", "Marwari", "मारवाड़ी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-mewari", "Mewari (Udaipur)", "मेवाड़ी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-shekhawati", "Shekhawati", "शेखावाटी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-dhundhari", "Dhundhari (Jaipur)", "ढूंढाड़ी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-hadoti", "Hadoti (Kota)", "हाड़ौती", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-bagri", "Bagri", "बागड़ी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-bundeli", "Bundeli", "बुंदेली", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-bagheli", "Bagheli", "बघेली", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-chhattisgarhi", "Chhattisgarhi", "छत्तीसगढ़ी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-magahi", "Magahi (Patna / Gaya)", "मगही", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-angika", "Angika (Bhagalpur)", "अंगिका", "mai-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-bajjika", "Bajjika (Muzaffarpur)", "बज्जिका", "mai-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-garhwali", "Garhwali (Uttarakhand)", "गढ़वाली", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-kumaoni", "Kumaoni (Nainital / Almora)", "कुमाऊँनी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-pahadi-hp", "Himachali / Pahadi", "पहाड़ी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-kangri", "Kangri", "कांगड़ी", "doi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-malvi", "Malvi (Indore / Ujjain)", "मालवी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-nimadi", "Nimadi", "निमाड़ी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-kannauji", "Kannauji", "कन्नौजी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-khari", "Khari Boli", "खड़ी बोली", "hi-IN", "hi-IN", "hi-IN"),
        // Tamil & Southern Varieties (38)
        reg("ta-IN-tanglish", "Tanglish (Tamil + English)", "தமிழ் + English", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-chennai", "Tamil (Chennai / Madras)", "தமிழ் · சென்னை", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-madurai", "Tamil (Madurai)", "தமிழ் · மதுரை", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-kongu", "Tamil (Kongu / Coimbatore)", "தமிழ் · கொங்கு", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-nellai", "Tamil (Tirunelveli / Nellai)", "தமிழ் · நெல்லை", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-kumari", "Tamil (Kanyakumari)", "தமிழ் · குமரி", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-thanjavur", "Tamil (Thanjavur / Delta)", "தமிழ் · தஞ்சை", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-jaffna", "Tamil (Sri Lankan / Jaffna)", "தமிழ் · யாழ்ப்பாணம்", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-sg", "Tamil (Singapore)", "தமிழ் · சிங்கப்பூர்", "ta-IN", "ta-IN", "ta-IN"),
        reg("ta-IN-my", "Tamil (Malaysia)", "தமிழ் · மலேசியா", "ta-IN", "ta-IN", "ta-IN"),
        reg("te-IN-tenglish", "Tenglish (Telugu + English)", "తెలుగు + English", "te-IN", "te-IN", "te-IN"),
        reg("te-IN-telangana", "Telugu (Telangana / Hyderabad)", "తెలుగు · తెలంగాణ", "te-IN", "te-IN", "te-IN"),
        reg("te-IN-andhra", "Telugu (Coastal Andhra)", "తెలుగు · ఆంధ్ర", "te-IN", "te-IN", "te-IN"),
        reg("te-IN-rayalaseema", "Telugu (Rayalaseema)", "తెలుగు · రాయలసీమ", "te-IN", "te-IN", "te-IN"),
        reg("te-IN-uttarandhra", "Telugu (Uttarandhra / Vizag)", "తెలుగు · ఉత్తరాంధ్ర", "te-IN", "te-IN", "te-IN"),
        reg("te-IN-godavari", "Telugu (Godavari)", "తెలుగు · గోదావరి", "te-IN", "te-IN", "te-IN"),
        reg("te-IN-nellore", "Telugu (Nellore)", "తెలుగు · నెల్లూరు", "te-IN", "te-IN", "te-IN"),
        reg("kn-IN-kanglish", "Kanglish (Kannada + English)", "ಕನ್ನಡ + English", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-bengaluru", "Kannada (Bengaluru)", "ಕನ್ನಡ · ಬೆಂಗಳೂರು", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-mysuru", "Kannada (Mysuru)", "ಕನ್ನಡ · ಮೈಸೂರು", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-uttara", "Kannada (North Karnataka / Hubballi)", "ಕನ್ನಡ · ಉತ್ತರ", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-coastal", "Kannada (Karavali / Mangaluru)", "ಕನ್ನಡ · ಕರಾವಳಿ", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-tulu", "Tulu (Mangaluru / Udupi)", "ತುಳು", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-kodava", "Kodava (Coorg)", "ಕೊಡವ", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-havyaka", "Havyaka Kannada", "ಹವ್ಯಕ", "kn-IN", "kn-IN", "kn-IN"),
        reg("kn-IN-beary", "Beary Bashe", "ಬ್ಯಾರಿ", "kn-IN", "kn-IN", "kn-IN"),
        reg("ml-IN-manglish", "Manglish (Malayalam + English)", "മലയാളം + English", "ml-IN", "ml-IN", "ml-IN"),
        reg("ml-IN-kochi", "Malayalam (Kochi / Central)", "മലയാളം · കൊച്ചി", "ml-IN", "ml-IN", "ml-IN"),
        reg("ml-IN-malabar", "Malayalam (Malabar / Kozhikode)", "മലയാളം · മലബാർ", "ml-IN", "ml-IN", "ml-IN"),
        reg("ml-IN-travancore", "Malayalam (Thiruvananthapuram)", "മലയാളം · തിരുവനന്തപുരം", "ml-IN", "ml-IN", "ml-IN"),
        reg("ml-IN-thrissur", "Malayalam (Thrissur)", "മലയാളം · തൃശ്ശൂർ", "ml-IN", "ml-IN", "ml-IN"),
        reg("ml-IN-kannur", "Malayalam (Kannur / Kasaragod)", "മലയാളം · കണ്ണൂർ", "ml-IN", "ml-IN", "ml-IN"),
        reg("ml-IN-kottayam", "Malayalam (Kottayam)", "മലയാളം · കോട്ടയം", "ml-IN", "ml-IN", "ml-IN"),
        reg("ml-IN-palakkad", "Malayalam (Palakkad)", "മലയാളം · പാലക്കാട്", "ml-IN", "ml-IN", "ml-IN"),
        reg("ta-IN-badaga", "Badaga (Nilgiris)", "படகா", "ta-IN", "ta-IN", "ta-IN"),
        reg("kn-IN-konkani-karwar", "Konkani (Karwar / Coastal)", "कोंकणी · कारवार", "kok-IN", "mr-IN", "mr-IN"),
        reg("te-IN-lambadi", "Lambadi / Banjara", "లம்பాడీ", "te-IN", "te-IN", "te-IN"),
        reg("ta-IN-irula", "Irula", "இருளா", "ta-IN", "ta-IN", "ta-IN"),
        // Western & Central (26)
        reg("mr-IN-marathinglish", "Marathinglish (Marathi + English)", "मराठी + English", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-pune", "Marathi (Puneri)", "मराठी · पुणेरी", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-mumbai", "Marathi (Mumbai)", "मराठी · मुंबई", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-varhadi", "Marathi (Varhadi / Vidarbha)", "वऱ्हाडी", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-malvani", "Malvani (Sindhudurg)", "मालवणी", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-kolhapuri", "Marathi (Kolhapuri)", "कोल्हापुरी", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-ahirani", "Ahirani (Khandeshi)", "अहिराणी", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-marathwada", "Marathi (Marathwada)", "मराठवाडी", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-nagpuri", "Marathi (Nagpuri)", "नागपुरी", "mr-IN", "mr-IN", "mr-IN"),
        reg("mr-IN-agri", "Agri (Konkan)", "आगरी", "mr-IN", "mr-IN", "mr-IN"),
        reg("kok-IN-goan", "Konkani (Goan)", "कोंकणी · गोवा", "kok-IN", "mr-IN", "mr-IN"),
        reg("kok-IN-mangalore", "Konkani (Mangalorean)", "कोंकणी · मंगळूर", "kok-IN", "mr-IN", "mr-IN"),
        reg("gu-IN-gujlish", "Gujlish (Gujarati + English)", "ગુજરાતી + English", "gu-IN", "gu-IN", "gu-IN"),
        reg("gu-IN-kathiyawadi", "Gujarati (Kathiyawadi)", "કાઠિયાવાડી", "gu-IN", "gu-IN", "gu-IN"),
        reg("gu-IN-surati", "Gujarati (Surati)", "સુરતી", "gu-IN", "gu-IN", "gu-IN"),
        reg("gu-IN-charotari", "Gujarati (Charotari)", "ચરોતરી", "gu-IN", "gu-IN", "gu-IN"),
        reg("gu-IN-mehsani", "Gujarati (Mehsani / North)", "મહેસાણી", "gu-IN", "gu-IN", "gu-IN"),
        reg("gu-IN-kutchi", "Kutchi", "કચ્છી", "gu-IN", "gu-IN", "gu-IN"),
        reg("gu-IN-ahmedabad", "Gujarati (Ahmedabadi)", "અમદાવાદી", "gu-IN", "gu-IN", "gu-IN"),
        reg("gu-IN-parsi", "Parsi Gujarati", "પારસી ગુજરાતી", "gu-IN", "gu-IN", "gu-IN"),
        reg("sd-IN-dev", "Sindhi (Devanagari)", "सिंधी", "sd-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-bhili", "Bhili / Wagdi", "भीली", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-gondi", "Gondi", "गोंडी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-halbi", "Halbi (Bastar)", "हल्बी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-surgujia", "Surgujia", "सरगुजिया", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-korku", "Korku", "कोरकू", "hi-IN", "hi-IN", "hi-IN"),
        // Odia, Punjabi, Urdu, North & Northeast (28)
        reg("od-IN-odiaenglish", "Odia + English (Odia-English)", "ଓଡ଼ିଆ + English", "od-IN", "od-IN", "od-IN"),
        reg("od-IN-sambalpuri", "Sambalpuri / Kosli", "ସମ୍ବଲପୁରୀ", "od-IN", "od-IN", "od-IN"),
        reg("od-IN-cuttack", "Odia (Cuttack / Puri)", "ଓଡ଼ିଆ · କଟକ", "od-IN", "od-IN", "od-IN"),
        reg("od-IN-desia", "Desia Odia (Koraput)", "ଦେଶିଆ", "od-IN", "od-IN", "od-IN"),
        reg("od-IN-baleswari", "Odia (Baleswari / North)", "ବାଲେଶ୍ୱରୀ", "od-IN", "od-IN", "od-IN"),
        reg("od-IN-berhampuri", "Odia (Berhampuri / Ganjam)", "ବ୍ରହ୍ମପୁରୀ", "od-IN", "od-IN", "od-IN"),
        reg("pa-IN-punglish", "Punglish (Punjabi + English)", "ਪੰਜਾਬੀ + English", "pa-IN", "pa-IN", "pa-IN"),
        reg("pa-IN-majhi", "Punjabi (Majhi / Amritsar)", "ਮਾਝੀ", "pa-IN", "pa-IN", "pa-IN"),
        reg("pa-IN-malwai", "Punjabi (Malwai / Ludhiana)", "ਮਲਵਈ", "pa-IN", "pa-IN", "pa-IN"),
        reg("pa-IN-doabi", "Punjabi (Doabi / Jalandhar)", "ਦੋਆਬੀ", "pa-IN", "pa-IN", "pa-IN"),
        reg("pa-IN-puadhi", "Punjabi (Puadhi / Chandigarh)", "ਪੁਆਧੀ", "pa-IN", "pa-IN", "pa-IN"),
        reg("pa-IN-saraiki", "Saraiki / Multani", "سرائیکی", "pa-IN", "pa-IN", "pa-IN", true),
        reg("pa-IN-shahmukhi", "Punjabi (Shahmukhi Script)", "پنجابی", "pa-IN", "pa-IN", "pa-IN", true),
        reg("ur-IN-deccani", "Deccani Urdu (Hyderabad)", "دکنی اردو", "ur-IN", "hi-IN", "hi-IN", true),
        reg("ur-IN-lucknowi", "Lucknowi Urdu", "لکھنوی اردو", "ur-IN", "hi-IN", "hi-IN", true),
        reg("ur-IN-hinglish", "Roman Urdu (Urdu + English)", "Roman Urdu", "ur-IN", "hi-IN", "hi-IN"),
        reg("as-IN-kamrupi", "Assamese (Kamrupi)", "কামৰূপী", "as-IN", "bn-IN", "as-IN"),
        reg("as-IN-goalpariya", "Goalpariya", "গোৱালপাৰীয়া", "as-IN", "bn-IN", "as-IN"),
        reg("as-IN-nagamese", "Nagamese", "Nagamese", "as-IN", "bn-IN", "as-IN"),
        reg("as-IN-khasi", "Khasi (Meghalaya)", "Khasi", "en-IN", "en-IN", "en-IN"),
        reg("as-IN-garo", "Garo (Meghalaya)", "A·chik", "en-IN", "en-IN", "en-IN"),
        reg("as-IN-mizo", "Mizo (Mizoram)", "Mizo ṭawng", "en-IN", "en-IN", "en-IN"),
        reg("bn-IN-kokborok", "Kokborok (Tripura)", "Kokborok", "bn-IN", "bn-IN", "bn-IN"),
        reg("as-IN-mising", "Mising", "Mising", "as-IN", "bn-IN", "as-IN"),
        reg("as-IN-karbi", "Karbi", "Karbi", "as-IN", "bn-IN", "as-IN"),
        reg("as-IN-dimasa", "Dimasa", "Dimasa", "as-IN", "bn-IN", "as-IN"),
        reg("hi-IN-mundari", "Mundari", "मुंडारी", "hi-IN", "hi-IN", "hi-IN"),
        reg("hi-IN-kurukh", "Kurukh / Oraon", "कुड़ुख़", "hi-IN", "hi-IN", "hi-IN")
    ) // 14 + 28 + 38 + 26 + 28 = 134

    val GLOBAL_LANGUAGES: List<ParticularLanguageOption> = listOf(
        glob("en-US", "English (United States)", "US English"),
        glob("en-GB", "English (United Kingdom)", "UK English"),
        glob("en-AU", "English (Australia)", "Australian English"),
        glob("en-CA", "English (Canada)", "Canadian English"),
        glob("en-SG", "English (Singapore)", "Singapore English"),
        glob("en-IE", "English (Ireland)", "Irish English"),
        glob("en-NZ", "English (New Zealand)", "NZ English"),
        glob("en-ZA", "English (South Africa)", "SA English"),
        glob("en-PH", "English (Philippines)", "PH English"),
        glob("en-NG", "English (Nigeria)", "Nigerian English"),
        glob("en-KE", "English (Kenya)", "Kenyan English"),
        glob("en-AE", "English (UAE / Gulf)", "Gulf English"),
        glob("es-ES", "Spanish (Spain)", "Español"),
        glob("es-MX", "Spanish (Mexico)", "Español · México"),
        glob("es-AR", "Spanish (Argentina)", "Español · Argentina"),
        glob("es-CO", "Spanish (Colombia)", "Español · Colombia"),
        glob("fr-FR", "French (France)", "Français"),
        glob("fr-CA", "French (Canada)", "Français · Canada"),
        glob("de-DE", "German (Germany)", "Deutsch"),
        glob("de-CH", "German (Switzerland)", "Schweizerdeutsch"),
        glob("de-AT", "German (Austria)", "Österreichisch"),
        glob("it-IT", "Italian", "Italiano"),
        glob("pt-BR", "Portuguese (Brazil)", "Português · Brasil"),
        glob("pt-PT", "Portuguese (Portugal)", "Português"),
        glob("nl-NL", "Dutch", "Nederlands"),
        glob("ru-RU", "Russian", "Русский"),
        glob("uk-UA", "Ukrainian", "Українська"),
        glob("pl-PL", "Polish", "Polski"),
        glob("cs-CZ", "Czech", "Čeština"),
        glob("sk-SK", "Slovak", "Slovenčina"),
        glob("hu-HU", "Hungarian", "Magyar"),
        glob("ro-RO", "Romanian", "Română"),
        glob("bg-BG", "Bulgarian", "Български"),
        glob("el-GR", "Greek", "Ελληνικά"),
        glob("tr-TR", "Turkish", "Türkçe"),
        glob("sv-SE", "Swedish", "Svenska"),
        glob("no-NO", "Norwegian", "Norsk"),
        glob("da-DK", "Danish", "Dansk"),
        glob("fi-FI", "Finnish", "Suomi"),
        glob("is-IS", "Icelandic", "Íslenska"),
        glob("ga-IE", "Irish", "Gaeilge"),
        glob("cy-GB", "Welsh", "Cymraeg"),
        glob("ca-ES", "Catalan", "Català"),
        glob("hr-HR", "Croatian", "Hrvatski"),
        glob("sr-RS", "Serbian", "Српски"),
        glob("sl-SI", "Slovenian", "Slovenščina"),
        glob("et-EE", "Estonian", "Eesti"),
        glob("lv-LV", "Latvian", "Latviešu"),
        glob("lt-LT", "Lithuanian", "Lietuvių"),
        glob("ar-AE", "Arabic (UAE / Gulf)", "العربية", "ur-IN", "hi-IN", "hi-IN", true),
        glob("ar-SA", "Arabic (Saudi Arabia)", "العربية · السعودية", "ur-IN", "hi-IN", "hi-IN", true),
        glob("ar-EG", "Arabic (Egypt)", "العربية · مصر", "ur-IN", "hi-IN", "hi-IN", true),
        glob("he-IL", "Hebrew", "עברית", "en-IN", "en-IN", "en-IN", true),
        glob("fa-IR", "Persian (Farsi)", "فارسی", "ur-IN", "hi-IN", "hi-IN", true),
        glob("zh-CN", "Chinese (Simplified Mandarin)", "简体中文"),
        glob("zh-TW", "Chinese (Traditional)", "繁體中文"),
        glob("zh-HK", "Cantonese (Hong Kong)", "廣東話"),
        glob("ja-JP", "Japanese", "日本語"),
        glob("ko-KR", "Korean", "한국어"),
        glob("th-TH", "Thai", "ไทย"),
        glob("vi-VN", "Vietnamese", "Tiếng Việt"),
        glob("id-ID", "Indonesian", "Bahasa Indonesia"),
        glob("ms-MY", "Malay", "Bahasa Melayu"),
        glob("tl-PH", "Filipino (Tagalog)", "Filipino"),
        glob("my-MM", "Burmese (Myanmar)", "မြန်မာ"),
        glob("km-KH", "Khmer (Cambodia)", "ខ្មែរ"),
        glob("lo-LA", "Lao", "ລາວ"),
        glob("si-LK", "Sinhala (Sri Lanka)", "සිංහල"),
        glob("dz-BT", "Dzongkha (Bhutan)", "རྫོང་ཁ"),
        glob("ne-NP", "Nepali (Nepal)", "नेपाली · नेपाल", "ne-IN", "hi-IN", "hi-IN"),
        glob("bn-BD", "Bengali (Bangladesh)", "বাংলা · বাংলাদেশ", "bn-IN", "bn-IN", "bn-IN"),
        glob("sw-KE", "Swahili", "Kiswahili"),
        glob("am-ET", "Amharic", "አማርኛ"),
        glob("af-ZA", "Afrikaans", "Afrikaans"),
        glob("uz-UZ", "Uzbek", "Oʻzbek")
    ) // 75

    val ALL_LANGUAGES: List<ParticularLanguageOption> = CORE_INDIAN + REGIONAL_DIALECTS + GLOBAL_LANGUAGES // 232

    fun findLanguage(idOrCode: String): ParticularLanguageOption {
        val clean = idOrCode.trim()
        return ALL_LANGUAGES.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: ALL_LANGUAGES.firstOrNull { it.sttCode.equals(clean, ignoreCase = true) }
            ?: CORE_INDIAN.first()
    }

    fun searchLanguages(query: String, category: String = "All"): List<ParticularLanguageOption> {
        val q = query.trim().lowercase()
        return ALL_LANGUAGES.filter { opt ->
            val catOk = category == "All" || opt.category == category
            val qOk = q.isEmpty() ||
                opt.englishName.lowercase().contains(q) ||
                opt.nativeName.lowercase().contains(q) ||
                opt.id.lowercase().contains(q) ||
                opt.category.lowercase().contains(q)
            catOk && qOk
        }
    }

    // Verified 222 bulbul:v4-flash persona IDs
    private val V4_FLASH_IDS: List<String> = listOf(
        "aayan_hi_conversational", "amit_hi_conversational", "ashutosh_hi_conversational", "kabir_hi_conversational",
        "kavya_hi_conversational", "manan_hi_conversational", "rahul_hi_conversational", "sumit_hi_conversational",
        "arnab_bn_conversation", "roopa_bn_conversational", "aditi_en_stories", "aparna_en_companion",
        "aparna_en_edtech", "ashwin_en_sports", "ashwin_en_sports_energetic", "chandrika_en_stories",
        "dev_en_recovery", "dev_en_conversational", "deven_en_conversation", "ishita_en_customer",
        "ishita_en_medical", "ishita_en_numbers", "ishita_en_social", "ishita_en_stories",
        "kalpit_en_edtech", "nachiket_en_ads", "neha_en_customer", "neha_en_latenight",
        "nupur_en_kids", "ojas_en_social", "ritu_en_edtech", "ritu_en_latenight",
        "ritu_en_medical", "ritu_en_reels", "rohan_en_recovery", "roopa_en_conversational",
        "rustom_en_suspense", "sanchita_en_companion", "sanchita_en_insurance", "sanchita_en_recovery",
        "sanchita_en_market", "sanchita_en_social", "shabana_en_edtech", "shalini_en_companion",
        "shalini_en_customer", "shubh_en_narration", "shubh_en_numbers", "shubh_en_ads",
        "shubh_en_recovery", "shubh_en_audiobook", "shubh_en_narration_gentle", "shubh_en_sports",
        "simran_en_narration", "simran_en_automobile", "simran_en_conversation", "simran_en_customer",
        "simran_en_edtech", "simran_en_edtech_bot", "simran_en_sales", "simran_en_recovery",
        "simran_en_ads", "simran_en_therapist", "sunny_en_social", "varun_en_ads",
        "varun_en_suspense", "zarina_en_conversation", "ishita_enhi_companion", "ishita_enhi_customer",
        "ishita_enhi_customer_expressive", "sanchita_enhi_companion", "shalini_enhi_companion", "shalini_enhi_customer",
        "shubh_enhi_companion", "shubh_enhi_ads", "shubh_enhi_banking", "simran_enhi_companion",
        "simran_enhi_customer", "simran_enhi_banking_expressive", "sunny_enhi_customer", "bhavik_gu_conversation",
        "pooja_gu_conversational", "pooja_gu_customer", "aditya_hi_conversational", "aditya_hi_sales",
        "anand_hi_documentary", "anand_hi_news", "aparna_hi_customer", "aparna_hi_kyc",
        "ashok_hi_character", "ashok_hi_news", "chhavi_hi_kids", "ishita_hi_ads",
        "ishita_hi_edtech", "ishita_hi_banking", "ishita_hi_ads_informal", "ishita_hi_devotional",
        "ishita_hi_numbers", "ishita_hi_social", "kunal_hi_kids", "mahesh_hi_documentary",
        "mani_hi_devotional", "mani_hi_conversational", "mohit_hi_conversational", "nachiket_hi_devotional",
        "priya_hi_recovery", "ratan_hi_latenight", "ratan_hi_customer_expressive", "ratan_hi_documentary",
        "ratan_hi_devotional", "ratan_hi_recovery", "ratan_hi_social", "ratan_hi_sports",
        "ratan_hi_latenight_warm", "rehan_hi_social", "ritu_hi_customer_utility", "ritu_hi_kids",
        "ritu_hi_conversation", "ritu_hi_customer", "ritu_hi_edtech", "ritu_hi_ads_formal",
        "ritu_hi_banking", "ritu_hi_ads_informal", "ritu_hi_insurance", "ritu_hi_edtech_bot",
        "ritu_hi_medical", "ritu_hi_sales", "ritu_hi_reels", "ritu_hi_social",
        "ritu_hi_customer_warm", "ritu_hi_social_lively", "roopa_hi_companion", "roopa_hi_narration",
        "roopa_hi_recovery", "roopa_hi_market", "roopa_hi_conversational", "sanchita_hi_assistant",
        "sanchita_hi_edtech", "sanchita_hi_banking", "sanchita_hi_feedback", "sanchita_hi_ads_formal",
        "sanchita_hi_ads_informal", "sanchita_hi_interview", "sanchita_hi_romantic", "sanchita_hi_market",
        "sanchita_hi_social", "sanchita_hi_kyc", "sarika_hi_conversation", "shalini_hi_companion",
        "shalini_hi_social", "shreya_hi_conversational", "shreya_hi_news", "shruti_hi_edtech",
        "shubh_hi_customer", "shubh_hi_ecomm", "shubh_hi_stories_mixed", "shubh_hi_devotional",
        "shubh_hi_ads", "shubh_hi_recovery", "shubh_hi_stories_dramatic", "simran_hi_assistant",
        "simran_hi_narration", "simran_hi_automobile", "simran_hi_conversation", "simran_hi_news_breaking",
        "simran_hi_social_energetic", "simran_hi_social_excited", "simran_hi_latenight", "simran_hi_news",
        "simran_hi_recovery", "simran_hi_sales", "suchitra_hi_ecomm", "suhani_hi_social",
        "sunny_hi_ads", "sunny_hi_reels", "tarun_hi_conversational", "tarun_hi_sales",
        "chaitra_hi_customer", "shilpa_hi_narration", "tanya_hi_narration", "chaitra_kn_conversation",
        "chaitra_kn_narration", "chetan_kn_conversation", "suchitra_kn_narration", "ishita_mr_conversational",
        "mrunal_mr_narration", "neha_mr_narration", "nilesh_mr_conversation", "ritu_mr_insurance",
        "ritu_mr_narration", "rupali_mr_stories", "soham_mr_narration", "anand_pa_conversation",
        "anand_pa_customer", "harpreet_pa_narration", "jaspal_pa_banking", "gokul_ta_narration",
        "aravind_ta_ads", "aravind_ta_suspense", "vijay_ta_narration", "kavitha_te_conversation",
        "kavitha_te_narration", "pooja_te_conversation", "tarun_te_narration", "amelia_en_conversational",
        "sophia_en_conversational", "bimal_bn_suspense", "girish_en_documentary", "girish_en_devotional",
        "payal_en_edtech", "sarang_en_narration", "aarti_hi_customer", "advait_hi_character",
        "aryaman_hi_ads", "chirag_hi_social", "girish_hi_devotional", "mukul_hi_ads",
        "mukul_hi_suspense", "suman_hi_companion", "vaibhav_hi_social", "vandana_hi_ecomm",
        "vipul_hi_social", "mukul_mr_stories"
    )

    // Verified 37 bulbul:v3 studio voices
    private val V3_STUDIO_IDS: List<String> = listOf(
        "aditya", "ritu", "ashutosh", "priya", "neha", "rahul", "pooja", "rohan", "simran",
        "kavya", "amit", "dev", "ishita", "shreya", "ratan", "varun", "manan", "sumit",
        "roopa", "kabir", "aayan", "shubh", "advait", "anand", "tanya", "tarun", "sunny",
        "mani", "gokul", "vijay", "shruti", "suhani", "mohit", "kavitha", "rehan", "soham", "rupali"
    )

    private fun parseV4Voice(id: String): VoicePersonaOption {
        val parts = id.split("_")
        val name = parts.firstOrNull().orEmpty().replaceFirstChar { it.uppercase() }
        val rawLang = parts.getOrNull(1) ?: "en"
        val styleWords = parts.drop(2).joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        val (langCode, langLabel) = when (rawLang) {
            "bn" -> "bn-IN" to "Bengali"
            "en" -> "en-IN" to "English"
            "enhi" -> "en-IN" to "Hinglish"
            "gu" -> "gu-IN" to "Gujarati"
            "hi" -> "hi-IN" to "Hindi"
            "kn" -> "kn-IN" to "Kannada"
            "mr" -> "mr-IN" to "Marathi"
            "pa" -> "pa-IN" to "Punjabi"
            "ta" -> "ta-IN" to "Tamil"
            "te" -> "te-IN" to "Telugu"
            else -> "hi-IN" to "Hindi"
        }
        val lowStyle = styleWords.lowercase()
        val styleCategory = when {
            lowStyle.contains("companion") || lowStyle.contains("assistant") || lowStyle.contains("therapist") || lowStyle.contains("romantic") -> "Companion"
            lowStyle.contains("conversat") || lowStyle.contains("interview") -> "Conversational"
            lowStyle.contains("narrat") || lowStyle.contains("stor") || lowStyle.contains("audiobook") || lowStyle.contains("documentary") || lowStyle.contains("devotional") || lowStyle.contains("suspense") || lowStyle.contains("kids") || lowStyle.contains("character") -> "Narration & Books"
            lowStyle.contains("social") || lowStyle.contains("reels") || lowStyle.contains("sports") || lowStyle.contains("ads") || lowStyle.contains("excited") || lowStyle.contains("energetic") || lowStyle.contains("market") -> "Social & Energetic"
            lowStyle.contains("latenight") || lowStyle.contains("gentle") || lowStyle.contains("warm") -> "Calm & Late Night"
            else -> "Professional"
        }
        val prettyStyle = styleWords.replace("Edtech", "Study Tutor")
            .replace("Kyc", "Verification")
            .replace("Ecomm", "Shopping")
            .replace("Latenight", "Late Night")
            .replace("Ads", "Promo")
            .replace("Bot", "Quick Guide")
        return VoicePersonaOption(
            id = id,
            displayName = "$name · $langLabel $prettyStyle",
            model = "bulbul:v4-flash",
            langCode = langCode,
            languageLabel = langLabel,
            styleCategory = styleCategory
        )
    }

    val ALL_VOICES: List<VoicePersonaOption> = buildList {
        add(
            VoicePersonaOption(
                id = "cloned_owner",
                displayName = "My Cloned Voice",
                model = "cloned",
                langCode = "multi",
                languageLabel = "Your Recorded Voice",
                styleCategory = "My Clone"
            )
        )
        V4_FLASH_IDS.forEach { add(parseV4Voice(it)) }
        V3_STUDIO_IDS.forEach { id ->
            val name = id.replaceFirstChar { it.uppercase() }
            val styleHint = if (id == "varun") "Dramatic Multi-Lang" else "Classic Multi-Lang"
            add(
                VoicePersonaOption(
                    id = id,
                    displayName = "$name · $styleHint",
                    model = "bulbul:v3",
                    langCode = "multi",
                    languageLabel = "All 11 Speech Languages",
                    styleCategory = "Studio Multi-Language"
                )
            )
        }
    } // 1 + 222 + 37 = 260

    fun findVoice(id: String): VoicePersonaOption =
        ALL_VOICES.firstOrNull { it.id == id } ?: ALL_VOICES.first()

    fun searchVoices(query: String, category: String = "All", preferredLangCode: String = "en-IN"): List<VoicePersonaOption> {
        val q = query.trim().lowercase()
        val baseLang = preferredLangCode.ifBlank { "en-IN" }
        return ALL_VOICES.filter { v ->
            val catOk = when (category) {
                "All" -> true
                "For Language" -> v.id == "cloned_owner" || v.langCode == baseLang || v.langCode == "multi"
                else -> v.styleCategory == category
            }
            val qOk = q.isEmpty() ||
                v.displayName.lowercase().contains(q) ||
                v.languageLabel.lowercase().contains(q) ||
                v.styleCategory.lowercase().contains(q)
            catOk && qOk
        }
    }
}
