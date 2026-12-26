package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.CommandSafety

internal object CameraPolicy {
    private val privateSubject = Regex(
        """(?i)\b(?:a+dha+r|passport|identity|id|pan card|voter card|licen[cs]e|banking|statement|atm|ssn|invoice|receipt|cheque)\b"""
    )
    private val pageSubject = Regex("""(?i)\b(?:book|page|document|chapter|textbook|handwriting)\b""")

    fun sensitive(question: String) = CommandSafety.isSensitiveLabel(question) ||
        CommandSafety.redactOtp(question).second || privateSubject.containsMatchIn(question)

    fun startsWithBook(question: String) = question == TouchlessCameraVisionActivity.BOOK_PAGE ||
        pageSubject.containsMatchIn(question)

    // A book always requires a fresh explicit review. A product question may use this foreground
    // session's voice consent. Consent never authorizes automatic background or periodic requests.
    fun authorized(
        book: Boolean, byVoice: Boolean, voiceAllowed: Boolean, pageReviewed: Boolean,
        foreground: Boolean, streaming: Boolean, sameOwner: Boolean, busy: Boolean
    ): Boolean {
        if (!foreground || !streaming || !sameOwner || busy) return false
        return if (book) pageReviewed && !byVoice else !byVoice || voiceAllowed
    }

    fun scale(width: Int, height: Int, book: Boolean): Float? {
        if (width !in 100..4096 || height !in 100..4096 || width * height > 8_400_000) return null
        return minOf(1f, (if (book) 1800f else 1024f) / maxOf(width, height))
    }

    // The resolver activity is not a camera. On some phones it handles STILL_IMAGE_CAMERA by default.
    fun preferredPackage(resolved: String?, cameras: List<String>): String? =
        resolved?.takeIf { it in cameras } ?: cameras.distinct().singleOrNull()
}
