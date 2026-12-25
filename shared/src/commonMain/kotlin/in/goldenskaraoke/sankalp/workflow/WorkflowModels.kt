package `in`.goldenskaraoke.sankalp.workflow

import `in`.goldenskaraoke.sankalp.engine.PhoneticWordResolver
import `in`.goldenskaraoke.sankalp.engine.ViewportWord
import kotlinx.serialization.Serializable

enum class TriggerKind(val id: String, val shortLabel: String) {
    ZERO_TOUCH_SCREEN_VAD("ZERO_TOUCH_SCREEN_VAD", "Zero-Touch VAD"),
    CROSS_APP_VOICE_INTENT("CROSS_APP_VOICE_INTENT", "Cross-App Agent"),
    INCOMING_CALL_INTERCEPT("INCOMING_CALL_INTERCEPT", "Call Relay"),
    ANY_CAMERA_VIEWFINDER("ANY_CAMERA_VIEWFINDER", "Camera AR"),
    GOOGLE_DRIVE_MEDIA("GOOGLE_DRIVE_MEDIA", "Drive Media"),
    PROACTIVE_CRON_NUDGE("PROACTIVE_CRON_NUDGE", "Cron Nudge");

    companion object {
        fun fromId(id: String): TriggerKind =
            entries.firstOrNull { it.id == id } ?: ZERO_TOUCH_SCREEN_VAD
    }
}

enum class ScreenArchetype(val id: String, val label: String) {
    PEARL_READER_HALO("PEARL_READER_HALO", "Pearl Reader Halo"),
    CROSS_APP_PAYMENT_NOTCH("CROSS_APP_PAYMENT_NOTCH", "Cross-App Payment Notch"),
    CALL_SCREENING_RELAY("CALL_SCREENING_RELAY", "Call Screening Busy Relay"),
    ALABASTER_RHYTHM_RINGS("ALABASTER_RHYTHM_RINGS", "Alabaster Rhythm Rings"),
    CAMERA_164DP_AR_LENS("CAMERA_164DP_AR_LENS", "164dp Shutter-Clear AR"),
    DRIVE_KARAOKE_STAGE("DRIVE_KARAOKE_STAGE", "Drive & Karaoke Stage"),
    VOXA_SAPPHIRE_BENTO("VOXA_SAPPHIRE_BENTO", "VOXA Sapphire Bento");

    companion object {
        fun fromId(id: String): ScreenArchetype =
            entries.firstOrNull { it.id == id } ?: VOXA_SAPPHIRE_BENTO
    }
}

@Serializable
data class AmbientWorkflowSpec(
    val id: String,
    val trackNum: Int,
    val title: String,
    val trigger: TriggerKind,
    val targetContext: String,
    val sarvamPipeline: String,
    val uxBehavior: String,
    val archetype: ScreenArchetype,
    val requiresPrismNoul90: Boolean = false
)

data class ExtractedSentenceMatch(
    val targetWord: String,
    val fullSentence: String,
    val normX: Float,
    val normY: Float,
    val matchScore: Double
)

/**
 * Extracts BOTH the hesitated/queried target word AND its full surrounding sentence
 * so Sarvam 105B + Mayura explain true contextual meaning rather than a literal dictionary word.
 */
object ViewportSentenceExtractor {
    private val SENTENCE_SPLIT_RE = Regex("(?<=[.!?।\\n])\\s+")

    fun extractSentenceForWord(passage: String, targetWord: String): String {
        val cleanTarget = targetWord.trim().lowercase()
        if (passage.isBlank() || cleanTarget.isBlank()) return passage.trim()
        val sentences = passage.split(SENTENCE_SPLIT_RE).map { it.trim() }.filter { it.isNotEmpty() }
        return sentences.firstOrNull { it.lowercase().contains(cleanTarget) }
            ?: sentences.firstOrNull()
            ?: passage.trim()
    }

    fun resolveSpokenTarget(
        spokenAttempt: String,
        viewportWords: List<ViewportWord>,
        fullPassage: String = ""
    ): ExtractedSentenceMatch? {
        if (viewportWords.isEmpty()) return null
        val stumbled = PhoneticWordResolver.detectStumbledViewportWord(spokenAttempt, viewportWords)
        val chosen = stumbled?.target
            ?: viewportWords.firstOrNull { spokenAttempt.lowercase().contains(it.word.lowercase()) }
            ?: viewportWords.first()
        val sentence = chosen.sentenceContext.ifBlank {
            extractSentenceForWord(fullPassage, chosen.word)
        }
        return ExtractedSentenceMatch(
            targetWord = chosen.word,
            fullSentence = sentence,
            normX = chosen.normX,
            normY = chosen.normY,
            matchScore = stumbled?.surfaceDistance ?: 0.0
        )
    }
}

/**
 * Declarative execution guard shared by Android and iOS for all 1,040 workflows.
 * Strictly enforces PAYMENT_GUARD_STOP on any checkout, UPI, PIN, CVV, or OTP screen
 * or whenever Prism safe_to_click noul probability < 0.90.
 */
object WorkflowEngine {
    private val PAYMENT_GUARD_RE = Regex(
        "\\b(upi|pin|pay now|proceed to pay|place order|checkout|bank|cvv|otp|razorpay|gpay|phonepe|paytm|netbanking|debit card|credit card|book & pay)\\b",
        RegexOption.IGNORE_CASE
    )
    private val OTP_DIGITS_RE = Regex("\\b\\d{4,8}\\b")

    fun isPaymentOrSensitiveScreen(screenText: String, buttonLabel: String = ""): Boolean =
        PAYMENT_GUARD_RE.containsMatchIn("$screenText $buttonLabel")

    fun shouldAllowAutoTap(
        spec: AmbientWorkflowSpec?,
        screenText: String,
        buttonLabel: String,
        prismNoulProb: Double
    ): Boolean {
        if (isPaymentOrSensitiveScreen(screenText, buttonLabel)) return false
        if (spec?.requiresPrismNoul90 == true && prismNoulProb < 0.90) return false
        return prismNoulProb >= 0.90
    }

    fun redactSensitiveOtp(text: String): Pair<String, Boolean> {
        val hasDigits = OTP_DIGITS_RE.containsMatchIn(text) &&
            Regex("\\b(otp|pin|code|cvv|bank|kyc|verify|verification)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        return if (hasDigits) {
            text.replace(OTP_DIGITS_RE, "[BLOCKED_OTP]") to true
        } else {
            text to false
        }
    }
}
