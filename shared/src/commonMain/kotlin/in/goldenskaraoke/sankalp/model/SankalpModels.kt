package `in`.goldenskaraoke.sankalp.model

import kotlinx.serialization.Serializable

@Serializable
data class IndicLanguage(
    val code: String,
    val dictateCode: String,
    val englishName: String,
    val nativeName: String,
    val script: String,
    val isRtl: Boolean = false,
    val supportsMayura: Boolean = true,
    val supportsBulbul: Boolean = true,
    val bulbulPersona: String = "ritu_hi_edtech"
) {
    companion object {
        val ALL: List<IndicLanguage> = listOf(
            IndicLanguage("hi-IN", "hi-IN", "Hindi", "हिन्दी", "Devanagari", false, true, true, "ritu_hi_edtech"),
            IndicLanguage("bn-IN", "bn-IN", "Bengali", "বাংলা", "Eastern Nagari", false, true, true, "arnab_bn_conversation"),
            IndicLanguage("ta-IN", "ta-IN", "Tamil", "தமிழ்", "Tamil", false, true, true, "gokul_ta_narration"),
            IndicLanguage("te-IN", "te-IN", "Telugu", "తెలుగు", "Telugu", false, true, true, "kavitha_te_conversation"),
            IndicLanguage("mr-IN", "mr-IN", "Marathi", "मराठी", "Devanagari", false, true, true, "ishita_mr_conversational"),
            IndicLanguage("gu-IN", "gu-IN", "Gujarati", "ગુજરાતી", "Gujarati", false, true, true, "pooja_gu_conversational"),
            IndicLanguage("kn-IN", "kn-IN", "Kannada", "ಕನ್ನಡ", "Kannada", false, true, true, "chaitra_kn_conversation"),
            IndicLanguage("ml-IN", "ml-IN", "Malayalam", "മലയാളം", "Malayalam", false, true, true, "shubh_enhi_companion"),
            IndicLanguage("pa-IN", "pa-IN", "Punjabi", "ਪੰਜਾਬੀ", "Gurmukhi", false, true, true, "anand_pa_conversation"),
            IndicLanguage("od-IN", "or-IN", "Odia", "ଓଡ଼ିଆ", "Odia", false, true, true, "shubh_enhi_companion"),
            IndicLanguage("as-IN", "as-IN", "Assamese", "অসমীয়া", "Eastern Nagari", false, false, false, "arnab_bn_conversation"),
            IndicLanguage("ur-IN", "ur-IN", "Urdu", "اردو", "Nastaliq", true, false, false, "ritu_hi_edtech"),
            IndicLanguage("sa-IN", "sa-IN", "Sanskrit", "संस्कृतम्", "Devanagari", false, false, false, "ritu_hi_edtech"),
            IndicLanguage("ne-IN", "ne-IN", "Nepali", "नेपाली", "Devanagari", false, false, false, "ritu_hi_edtech"),
            IndicLanguage("kok-IN", "kok-IN", "Konkani", "कोंकणी", "Devanagari", false, false, false, "ishita_mr_conversational"),
            IndicLanguage("mai-IN", "mai-IN", "Maithili", "मैथिली", "Devanagari", false, false, false, "ritu_hi_edtech"),
            IndicLanguage("doi-IN", "doi-IN", "Dogri", "डोगरी", "Devanagari", false, false, false, "ritu_hi_edtech"),
            IndicLanguage("brx-IN", "brx-IN", "Bodo", "बड़ो", "Devanagari", false, false, false, "ritu_hi_edtech"),
            IndicLanguage("mni-IN", "mni-IN", "Manipuri", "মৈতৈলোন্", "Meitei", false, false, false, "arnab_bn_conversation"),
            IndicLanguage("sat-IN", "sat-IN", "Santali", "ᱥᱟᱱᱛᱟᱲᱤ", "Ol Chiki", false, false, false, "arnab_bn_conversation"),
            IndicLanguage("ks-IN", "ks-IN", "Kashmiri", "کٲشُر", "Perso-Arabic", true, false, false, "ritu_hi_edtech"),
            IndicLanguage("sd-IN", "sd-IN", "Sindhi", "سنڌي", "Perso-Arabic", true, false, false, "ritu_hi_edtech"),
            IndicLanguage("en-IN", "en-IN", "English (India)", "English", "Latin", false, true, true, "simran_en_edtech")
        )

        fun byCode(code: String): IndicLanguage = ALL.firstOrNull { it.code == code } ?: ALL.first()
    }
}

@Serializable
data class TrackRing(
    val num: Int,
    val slug: String,
    val shortName: String,
    val title: String,
    val ringName: String,
    val colorHex: Long,
    val pipelineSummary: String,
    val sandboxTitle: String,
    val sandboxScreenText: String,
    val sandboxVoicePrompt: String
) {
    val xpKey: String get() = "r${num.toString().padStart(2, '0')}"

    companion object {
        val ALL: List<TrackRing> = listOf(
            TrackRing(
                1, "01_read_books", "Books", "Read More Books", "Mind Ring", 0xFF3186FF,
                "Document AI → Mayura → Bulbul → Prism",
                "NCERT Physics & Constitution Page",
                "Chapter 4: The Constitution is the epitome of democratic accountability. Article 21 protects life and liberty. Key term: amortization of sovereign debt obligations.",
                "Explain 'epitome' and summarize this page in my mother tongue."
            ),
            TrackRing(
                2, "02_hit_gym", "Gym", "Hit the Gym", "Body Ring", 0xFF10B981,
                "Document AI → Dictate → 105B → Voice Agents",
                "Bengaluru Mess Thali & Workout Chart",
                "Lunch Plate: 2 Ragi Mudde, Dal Tadka (150g), Paneer Bhurji (100g), Curd (1 bowl), Ghee (1 tbsp). Workout: Squat 60kg x 8, Bench 50kg x 10.",
                "Count protein macros and suggest one swap for 35g protein."
            ),
            TrackRing(
                3, "03_save_money", "Save", "Save More Money", "Wealth Ring", 0xFFEF4444,
                "Prism (score + noul) → Document AI → 105B",
                "Swiggy Rain-Surge Checkout & UPI Guard",
                "Checkout Cart: Masala Dosa Combo INR 280 | Rain Surge Fee INR 95 | Platform Fee INR 15 | Packaging INR 40 | Pre-ticked Donation INR 10 | Total INR 640 | Pay via UPI.",
                "Should I pay right now or skip this impulse order?"
            ),
            TrackRing(
                4, "04_learn_skill", "Skill", "Learn a New Skill", "Craft Ring", 0xFFF59E0B,
                "Saaras v4 → 105B → Mayura → Bulbul → Prism",
                "Kotlin Compose & Stitch Layout Inspector",
                "Screen: SkydiveOverlayService.kt Line 42 — WindowManager.LayoutParams FLAG_NOT_TOUCHABLE missing causes frozen touches on underlying Swiggy app. [BTN] Apply Fix.",
                "Show me where to fix the frozen overlay bug step by step."
            ),
            TrackRing(
                5, "05_stop_procrastinating", "Focus", "Stop Procrastinating", "Action Ring", 0xFF3186FF,
                "Prism (noul) → 105B → Cowork → Bulbul",
                "DigiLocker / Tax Portal Unsticker",
                "Income Tax / Scholarship Portal: Step 1 Aadhaar e-KYC Pending | Step 2 Upload Signature (<50KB JPEG) | Step 3 Bank Mandate Verification | Status: Stalled 9 days.",
                "Unstick me with one easy 2-minute first click."
            ),
            TrackRing(
                6, "06_call_family", "Family", "Call Family More", "Bond Ring", 0xFF10B981,
                "Voice Agents → Dictate → Mayura → Content Studio",
                "Medicine Strip & Family Check-In Squad",
                "Prescription Strip: Metformin 500mg SR — 1 tablet after dinner daily. Vitamin D3 60000 IU — once weekly Sunday morning after breakfast. Last called Maa: 5 days ago.",
                "Read dosage simply for elders and remind me to call Maa tonight."
            ),
            TrackRing(
                7, "07_post_online", "Post", "Post More Online", "Creator Ring", 0xFFF59E0B,
                "105B → Mayura → Content Studio → OG Card",
                "Daily Git Diff & Build-in-Public Draft",
                "Commit today: feat(kmp): Dual-Window Split Overlay + 64-bit pHash delta gate saving 88% credits across all 11 Sarvam APIs on Android 15 & iOS.",
                "Turn today's commit into an authentic @SarvamForDevs build post."
            ),
            TrackRing(
                8, "08_beta_arena", "Arena", "Beta Testers Arena", "Arena Ring", 0xFF3186FF,
                "Sarvam Preview vs 105B / Token Factory",
                "Blind A/B Evaluation & Telemetry Harness",
                "Prompt: Explain UPI AutoPay vs standing instruction to a first-time user in Hinglish. Candidates: sarvam-105b-conversations vs gemma4 (position randomized).",
                "Run blind A/B comparison and log latency telemetry."
            )
        )
    }
}

enum class ExclusiveCameraMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val trackNum: Int,
    val description: String
) {
    LIVE_SIGN_MENU_AR("LIVE_SIGN_MENU_AR", "Live Sign & Book AR", "Book AR", 1, "Overlays mother-tongue labels over paper books, menus & notices."),
    GYM_POSTURE_REP_HUD("GYM_POSTURE_REP_HUD", "Gym & Thali Macros", "Macros", 2, "Estimates protein, carbs, ghee & posture cues over live viewfinder."),
    MRP_SHRINKFLATION_SCAN("MRP_SHRINKFLATION_SCAN", "MRP Value Guard", "MRP", 3, "Computes INR per 100g across packs to spot shrinkflation."),
    SELFIE_KARAOKE_PROMPTER("SELFIE_KARAOKE_PROMPTER", "Selfie Teleprompter", "Prompt", 4, "Scrolls dual-script cues 12mm under the front camera lens."),
    DOCUMENT_KHATA_SNAP("DOCUMENT_KHATA_SNAP", "Khata & Sticky Snap", "Khata", 5, "Digitizes handwritten slips & sticky notes into 2-minute tasks."),
    ELDER_VOICE_POSTCARD("ELDER_VOICE_POSTCARD", "Elder Voice Postcard", "Postcard", 6, "Guided framing with warm vernacular audio postcard captions."),
    LIVE_INDIC_CAPTION_BURN("LIVE_INDIC_CAPTION_BURN", "Live Indic Captions", "Captions", 7, "Renders real-time vernacular captions inside camera framing."),
    VISION_MODEL_AB_LENS("VISION_MODEL_AB_LENS", "Vision A/B Lens", "A/B Lens", 8, "Benchmarks OCR clarity and latency across vision models.")
}

@Serializable
data class InkOverlayOp(
    val type: String = "circle",
    val x: Float = 0.5f,
    val y: Float = 0.45f,
    val color: String = "blue",
    val label: String = "Target"
)

@Serializable
data class BlindSlot(
    val slot: String = "",
    val text: String = "",
    val latencyMs: Int = 0,
    val modelId: String = ""
)

@Serializable
data class BlindAbPair(
    val evalId: String? = null,
    val slotSeed: String = "",
    val left: BlindSlot = BlindSlot(),
    val right: BlindSlot = BlindSlot()
)

@Serializable
data class SkydiveResponse(
    val trackNum: Int = 5,
    val trackLabel: String = "05_stop_procrastinating",
    val execState: String = "taught_only",
    val isFinancialGuard: Boolean = false,
    val prismNoulProb: Double = 0.0,
    val prismScore10: Int = 0,
    val prismLatencyMs: Int = 0,
    val prismOutputTokens: Int = 0,
    val inkOps: List<InkOverlayOp> = emptyList(),
    val spokenText: String = "",
    val englishSummary: String = "",
    val microSteps: List<String> = emptyList(),
    val xpGain: Int = 0,
    val ringXp: Map<String, Int>? = null,
    val audioBase64: String? = null,
    val latencyMs: Int = 0,
    val requestId: String? = null,
    val apisUsed: List<String> = emptyList(),
    val arenaActive: Boolean = false,
    val abPair: BlindAbPair? = null,
    val keySource: String = "system_vault",
    val breakerMode: String = "live_api",
    val cacheHit: Boolean = false,
    val cacheLatencyMs: Int = 0
)

@Serializable
data class PronunciationCard(
    val native_meaning: String = "",
    val native_syllable_guide: String = "",
    val everyday_example: String = "",
    val voice_coach_line: String = ""
)

@Serializable
data class MispronunciationResult(
    val word: String = "",
    val attempted: String = "",
    val motherTongue: String = "hi-IN",
    val card: PronunciationCard = PronunciationCard(),
    val audioBase64: String? = null,
    val requestId: String? = null
)

@Serializable
data class KaraokeLine(
    val id: Int,
    val deckName: String,
    val englishPrompt: String,
    val indicScript: String = "",
    val romanPhonetic: String = "",
    val audioBase64: String? = null
)

@Serializable
data class KaraokePrepResult(
    val englishPrompt: String = "",
    val indicScript: String = "",
    val romanPhonetic: String = "",
    val translationModel: String = "mayura:v1",
    val audioBase64: String? = null,
    val requestId: String? = null
)

@Serializable
data class CoworkStep(
    val step: Int = 1,
    val title: String = "",
    val duration: String = "2 min",
    val owner: String = "user",
    val artifact: String = ""
)

@Serializable
data class CoworkRunResult(
    val ok: Boolean = false,
    val taskTitle: String = "",
    val locale: String = "hi-IN",
    val latencyMs: Int = 0,
    val summary: String = "",
    val steps: List<CoworkStep> = emptyList(),
    val requestId: String? = null
)

@Serializable
data class CameraVisionResult(
    val ok: Boolean = false,
    val mode: String = "",
    val locale: String = "hi-IN",
    val caption: String = "",
    val latencyMs: Int = 0,
    val audioBase64: String? = null,
    val model: String = "gemma4",
    val requestId: String? = null
)

@Serializable
data class ArenaLeaderboardRow(
    val track_num: Int = 8,
    val model_a_id: String = "",
    val model_b_id: String = "",
    val total_blind_battles: Int = 0,
    val model_a_wins: Int = 0,
    val model_b_wins: Int = 0,
    val ties: Int = 0,
    val avg_model_a_ms: Int = 0,
    val avg_model_b_ms: Int = 0
)

@Serializable
data class PronunciationDeckRow(
    val deck_id: String = "",
    val word: String = "",
    val attempted_spoken: String? = null,
    val mother_tongue: String = "hi-IN",
    val native_syllables: String? = null,
    val native_meaning: String? = null,
    val prism_score: Int = 5
)

@Serializable
data class SmokeProbe(
    val productNum: Int = 0,
    val name: String = "",
    val ok: Boolean = false,
    val status: Int = 0,
    val detail: String = "",
    val latencyMs: Int = 0,
    val requestId: String? = null
)

@Serializable
data class SmokeMatrixResult(
    val ok: Boolean = false,
    val liveProbes: List<SmokeProbe> = emptyList(),
    val mediaAdapters: List<SmokeProbe> = emptyList(),
    val checkedAt: String = ""
)

@Serializable
data class PrismInvarianceResult(
    val forwardChoice: String? = null,
    val reversedChoice: String? = null,
    val maxProbabilityDelta: Double = 0.0,
    val outputTokens: Int = 0
)

@Serializable
data class SocialDraft(
    val x_post: String = "",
    val linkedin_post: String = "",
    val vernacular_caption: String = ""
)

@Serializable
data class SocialDraftResult(
    val ok: Boolean = false,
    val draft: SocialDraft = SocialDraft(),
    val requestId: String? = null
)

@Serializable
data class DailyRingSnapshot(
    val ring_xp_json: Map<String, Int> = emptyMap(),
    val streak_days: Int = 5,
    val ring_date: String = ""
)

data class VernacularFeature(
    val id: String,
    val trackNum: Int,
    val title: String,
    val surface: String,
    val sarvamPipeline: String,
    val uxBehavior: String,
    val livePromptPreset: String
)

@Serializable
data class ZeroTouchReadResult(
    val ok: Boolean = false,
    val workflowId: String = "W-0001",
    val targetWord: String = "",
    val fullSentence: String = "",
    val contextualMeaning: String = "",
    val nativeSyllables: String = "",
    val romanPhonetic: String = "",
    val whisperLine: String = "",
    val englishGloss: String = "",
    val prismScore10: Int = 7,
    val prismOutputTokens: Int = 0,
    val audioBase64: String? = null,
    val latencyMs: Int = 0
)

@Serializable
data class CrossAppStepResult(
    val ok: Boolean = false,
    val workflowId: String = "W-0521",
    val appKey: String = "bookmyshow",
    val stepIndex: Int = 1,
    val actionType: String = "PAYMENT_GUARD_STOP",
    val isPaymentGuard: Boolean = true,
    val prismNoulProb: Double = 0.0,
    val prismOutputTokens: Int = 0,
    val targetX: Float = 0.5f,
    val targetY: Float = 0.78f,
    val targetLabel: String = "Confirm Personally",
    val spokenText: String = "",
    val englishSummary: String = "",
    val feeAlert: String = "",
    val audioBase64: String? = null,
    val latencyMs: Int = 0
)

@Serializable
data class CallBusyRelayResult(
    val ok: Boolean = false,
    val workflowId: String = "W-0750",
    val callerName: String = "",
    val detectedCallerLang: String = "hi-IN",
    val lidLatencyMs: Int = 0,
    val otpScamBlocked: Boolean = false,
    val scamWarning: String = "",
    val relaySpokenToCaller: String = "",
    val callerTranslatedForUser: String = "",
    val smsFallbackText: String = "",
    val audioBase64: String? = null
)
