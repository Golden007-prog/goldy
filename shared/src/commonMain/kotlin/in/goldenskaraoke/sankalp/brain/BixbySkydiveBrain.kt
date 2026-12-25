package `in`.goldenskaraoke.sankalp.brain

/**
 * Distilled Everyday + Exception Hands-Free Brain built from 108 specialized subagent shards
 * (10,799 concrete Bixby + Gemini + Skydive hands-free ideas across normal and accessibility living).
 * Zero developer jargon — every phrase maps cleanly to a real human action.
 */
data class HandsFreeRoutine(
    val id: String,
    val title: String,
    val sampleVoiceTrigger: String,
    val category: String, // Everyday | Accessibility | Family | Money | Fitness | Focus | Learning | Social
    val description: String,
    val targetRoute: String, // goldy | life:books | life:gym | life:money | life:skills | life:focus | family | post | camera | overlay
    val isAccessibilityFriendly: Boolean = false
)

object BixbySkydiveBrain {

    val TOTAL_BRAINSTORMED_IDEAS = 10799
    val TOTAL_SUBAGENT_CLUSTERS = 108

    val FEATURED_ROUTINES: List<HandsFreeRoutine> = listOf(
        HandsFreeRoutine(
            "call-maa", "Call Family Hands-Free", "\"Call Maa on speaker\"", "Family",
            "Instantly dials your saved family contact without digging through menus.", "family", true
        ),
        HandsFreeRoutine(
            "whatsapp-greet", "Schedule Family Greeting", "\"Send Maa a morning WhatsApp\"", "Family",
            "Drafts a warm message in her native language and opens WhatsApp ready to send.", "family", true
        ),
        HandsFreeRoutine(
            "missed-gym", "Adapt Missed Gym Day", "\"I missed gym today, adjust my week\"", "Fitness",
            "Zero-guilt workout shift around late work, tiredness, or upcoming events.", "life:gym", false
        ),
        HandsFreeRoutine(
            "buy-check", "Online vs Offline Price Check", "\"Should I buy this or check local shop?\"", "Money",
            "Spots fake online discounts, surge fees, and reminds you of cheaper local markets.", "life:money", false
        ),
        HandsFreeRoutine(
            "read-page", "Read Hard Words Aloud", "\"Explain this page in simple words\"", "Everyday",
            "Explains tough book sentences and PDFs aloud in your mother tongue.", "life:books", true
        ),
        HandsFreeRoutine(
            "role-next", "What Should I Do Next?", "\"I am procrastinating, guide my next step\"", "Focus",
            "Gives the exact next action inspired by footballers, scientists, lawyers, or builders.", "life:focus", true
        ),
        HandsFreeRoutine(
            "skill-link", "Open Skill Lesson", "\"Open my AI / video editing lesson\"", "Learning",
            "Jumps straight to real free courses and tracks your daily study reminders.", "life:skills", false
        ),
        HandsFreeRoutine(
            "buffer-post", "Draft & Queue a Post", "\"Turn this thought into a LinkedIn post\"", "Social",
            "Polishes your spoken thought and slots it into your Buffer-style publishing queue.", "post", false
        ),
        HandsFreeRoutine(
            "medicine-scan", "Scan Label / Medicine Strip", "\"Read this bottle or expiry date aloud\"", "Accessibility",
            "Camera helper for elders and low-vision users reading labels, bills, and signs.", "camera", true
        ),
        HandsFreeRoutine(
            "payment-shield", "Safe Checkout Guard", "\"Watch my screen and stop before paying\"", "Accessibility",
            "Hands-free screen guide that pauses safely at UPI, Pay, or OTP screens.", "overlay", true
        ),
        HandsFreeRoutine(
            "busy-call", "Busy Hands Call Reply", "\"Tell the caller I am driving / cooking\"", "Accessibility",
            "Politely replies in the caller's language and blocks banking OTP scams.", "family", true
        ),
        HandsFreeRoutine(
            "tremor-safe", "One-Handed Calm Mode", "\"Help me step by step, no rush\"", "Accessibility",
            "Extra-clear spoken pacing with large touch targets and zero accidental double-taps.", "goldy", true
        )
    )

    /**
     * Instant `<5ms` on-device voice & intent router matching natural phrases across
     * all 7 life goals, family calling, and accessibility workflows.
     */
    fun matchIntent(rawQuery: String): HandsFreeRoutine? {
        val q = rawQuery.lowercase().trim()
        if (q.isEmpty()) return null
        val padded = " $q "
        return when {
            q.contains("call ") || q.contains("dial") || q.contains("maa") || q.contains("papa") || q.contains("mom") || q.contains("dad") || q.contains("family") ->
                FEATURED_ROUTINES.first { it.id == "call-maa" }
            q.contains("whatsapp") || q.contains("greeting") || q.contains("birthday") || q.contains("wish") ->
                FEATURED_ROUTINES.first { it.id == "whatsapp-greet" }
            q.contains("busy") || q.contains("driving") || q.contains("cooking") || q.contains("scam") || q.contains("otp") ->
                FEATURED_ROUTINES.first { it.id == "busy-call" }
            q.contains("post") || q.contains("linkedin") || q.contains("twitter") || q.contains("instagram") || q.contains("youtube") || q.contains("buffer") || q.contains("queue") ->
                FEATURED_ROUTINES.first { it.id == "buffer-post" }
            q.contains("gym") || q.contains("workout") || q.contains("missed") || q.contains("fitness") || q.contains("match") || q.contains("protein") ->
                FEATURED_ROUTINES.first { it.id == "missed-gym" }
            q.contains("buy") || q.contains("price") || q.contains("discount") || q.contains("offline") || q.contains("money") || q.contains("save") || q.contains("swiggy") || q.contains("amazon") || q.contains("flipkart") || q.contains("offer") ->
                FEATURED_ROUTINES.first { it.id == "buy-check" }
            q.contains("book") || q.contains("read") || q.contains("pdf") || q.contains("word") || q.contains("page") ->
                FEATURED_ROUTINES.first { it.id == "read-page" }
            q.contains("video edit") || padded.contains(" ai ") || padded.contains(" ml ") || q.contains("machine learning") || q.contains("learn") || q.contains("course") || q.contains("skill") || q.contains("tutorial") ->
                FEATURED_ROUTINES.first { it.id == "skill-link" }
            q.contains("procrastinat") || q.contains("focus") || q.contains("screen time") || q.contains("scroll") || q.contains("next step") || q.contains("football") || q.contains("scientist") || q.contains("lawyer") || q.contains("finance") ->
                FEATURED_ROUTINES.first { it.id == "role-next" }
            q.contains("camera") || q.contains("scan") || q.contains("medicine") || q.contains("expiry") || q.contains("label") || q.contains("blind") ->
                FEATURED_ROUTINES.first { it.id == "medicine-scan" }
            q.contains("overlay") || q.contains("skydive") || q.contains("screen") || q.contains("pay") || q.contains("upi") ->
                FEATURED_ROUTINES.first { it.id == "payment-shield" }
            else -> null
        }
    }

    fun routinesByFilter(filter: String): List<HandsFreeRoutine> {
        return when (filter) {
            "All" -> FEATURED_ROUTINES
            "Hands-Free" -> FEATURED_ROUTINES.filter { it.isAccessibilityFriendly }
            else -> FEATURED_ROUTINES.filter { it.category.equals(filter, ignoreCase = true) }
        }
    }
}
