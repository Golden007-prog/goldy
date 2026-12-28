package `in`.goldenskaraoke.sankalp.model

import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.Serializable

@Serializable
data class UserOnboardingProfile(
    val userId: String = "",
    val email: String = "",
    val fullName: String = "",
    val gender: String = "Prefer not to say",
    val birthDate: String = "2000-01-01",
    val ageYears: Int = 26,
    val preferredLocale: String = "en-IN",
    val roleAmbition: String = "AI & ML",
    val scheduleStyle: String = "flexible", // flexible | fixed | shift
    val wakeTime: String = "07:00",
    val sleepTime: String = "23:00",
    val handsFreeMode: String = "everyday", // everyday | hands_busy | zero_touch_accessibility
    val monthlySavingsGoalInr: Int = 5000,
    val workoutDaysTarget: Int = 4,
    val onboardingCompleted: Boolean = false
)

@Serializable
data class VoiceCloneCreateResult(
    val ok: Boolean = false,
    val voiceId: String = "",
    val previewAudioBase64: String? = null,
    val usedClonedVoice: Boolean = false,
    val useRefFallback: Boolean = false,
    val note: String = ""
)

@Serializable
data class AuthSessionResult(
    val ok: Boolean = false,
    val access_token: String = "",
    val refresh_token: String = "",
    val userId: String = "",
    val email: String = "",
    val fullName: String = "",
    val avatarUrl: String = "",
    val error: String? = null
) {
    override fun toString() = "AuthSessionResult(ok=$ok)"
}

@Serializable
data class AssistantChatResult(
    val ok: Boolean = false,
    val replyText: String = "",
    val nativeSpokenText: String = "",
    val suggestedQuickAction: String = "Continue",
    val targetRoute: String = "goldy",
    val safetyPause: Boolean = false,
    val audioBase64: String? = null
)

@Serializable
data class SmartBuyAdviceResult(
    val ok: Boolean = false,
    val itemName: String = "",
    val onlinePriceInr: Int = 0,
    val impulseLevel: Int = 5,
    val verdictBadge: String = "Wait for Sale Drop",
    val verdictReason: String = "",
    val betterAlternative: String = "",
    val platformComparison: String = "",
    val offlineMarketAdvice: String = "",
    val recommendedTargetInr: Int = 0,
    val spokenAdvice: String = "",
    val audioBase64: String? = null
)

@Serializable
data class AdaptiveGymResult(
    val ok: Boolean = false,
    val planTitle: String = "",
    val guiltFreeNote: String = "",
    val exercises: List<String> = emptyList(),
    val eventTimeAdvice: String = "",
    val mealTip: String = "",
    val spokenCoach: String = "",
    val audioBase64: String? = null
)

@Serializable
data class RoleGoalNextStepResult(
    val ok: Boolean = false,
    val immediateNextStep: String = "",
    val durationMins: Int = 25,
    val whyRoleModelsDoThis: String = "",
    val threeMicroActions: List<String> = emptyList(),
    val antiScrollTip: String = "",
    val spokenCoach: String = "",
    val audioBase64: String? = null
)

@Serializable
data class FamilyGreetingDraftResult(
    val ok: Boolean = false,
    val messageText: String = "",
    val englishMeaning: String = "",
    val audioBase64: String? = null
)

@Serializable
data class BufferPostDraftResult(
    val ok: Boolean = false,
    val polishedContent: String = "",
    val shortXVersion: String = "",
    val bestTimeTip: String = "",
    val regionalCaption: String = ""
)

@Serializable
data class BookItem(
    val id: String,
    val title: String,
    val author: String,
    val currentPage: Int,
    val totalPages: Int,
    val takeaway: String = "",
    val reminderTime: String = "21:30"
)

@Serializable
data class UpcomingLifeEvent(
    val id: String,
    val title: String,
    val eventDate: String,
    val eventType: String, // match | wedding | exam | travel | shift
    val adjustmentNote: String
)

@Serializable
data class OfferReminderItem(
    val id: String,
    val itemName: String,
    val onlinePriceInr: Int,
    val targetPriceInr: Int,
    val channelNote: String,
    val savedFromImpulse: Boolean = false
)

@Serializable
data class SkillLesson(
    val id: String,
    val track: String,
    val title: String,
    val provider: String,
    val duration: String,
    val url: String,
    val completed: Boolean = false
)

@Serializable
data class FocusTaskItem(
    val id: String,
    val title: String,
    val estMinutes: Int = 25,
    val isDone: Boolean = false
)

@Serializable
data class FamilyContact(
    val id: String,
    val name: String,
    val relation: String,
    val phone: String,
    val preferredLocale: String = "hi-IN",
    val birthdayMmDd: String = "",
    val lastCalledNote: String = "4 days ago"
)

@Serializable
data class ScheduledGreetingItem(
    val id: String,
    val contactName: String,
    val phone: String,
    val occasion: String,
    val messageText: String,
    val scheduledLabel: String,
    val sent: Boolean = false
)

@Serializable
data class SocialBufferItem(
    val id: String,
    val platforms: String,
    val content: String,
    val scheduledSlot: String,
    val status: String // idea | scheduled | published
)

object ConsumerHelpers {
    val ROLE_AMBITIONS = listOf(
        "Footballer / Athlete",
        "Scientist",
        "Lawyer",
        "Finance",
        "AI & ML",
        "Video Editor",
        "Student",
        "Working Pro",
        "Parent / Home",
        "Elder / Senior"
    )

    val GENDER_OPTIONS = listOf("Male", "Female", "Non-Binary", "Prefer not to say")

    val WORKOUT_SPLITS = listOf(
        "Full Body Strength & Mobility",
        "Upper Body Push & Core",
        "Lower Body Power & Agility",
        "Back, Arms & Posture",
        "Active Recovery, Walk & Stretch"
    )

    fun calculateAge(birthDate: String): Int {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        return calculateAge(birthDate, today.year, today.monthNumber, today.dayOfMonth)
    }

    /** A negative result means the supplied date cannot be used as a birthday. */
    fun calculateAge(birthDate: String, currentYear: Int, currentMonth: Int, currentDay: Int): Int {
        val dob = runCatching { LocalDate.parse(birthDate.trim()) }.getOrNull() ?: return -1
        val today = LocalDate(currentYear, currentMonth, currentDay)
        if (dob > today || dob.year < 1900) return -1
        val beforeBirthday = today.monthNumber < dob.monthNumber ||
            (today.monthNumber == dob.monthNumber && today.dayOfMonth < dob.dayOfMonth)
        return today.year - dob.year - if (beforeBirthday) 1 else 0
    }

    /**
     * Forgiving adaptive workout shift: missing a day NEVER zeroes out weekly progress.
     */
    fun adaptGymAfterMissedDay(currentSplitIndex: Int, completedThisWeek: Int, missedDays: Int): Pair<Int, Int> {
        val nextSplit = currentSplitIndex.coerceIn(0, WORKOUT_SPLITS.lastIndex)
        val keptProgress = completedThisWeek.coerceAtLeast(0)
        return nextSplit to (missedDays + 1)
    }

    fun buildEventGymAdjustment(eventType: String, title: String): String = when (eventType.lowercase()) {
        "match" -> "Taper heavy legs 2 days before '$title'; focus on mobility, core & hydration."
        "wedding" -> "Switch to quick 20-min morning bodyweight flow during '$title' — zero guilt."
        "exam" -> "Keep sessions 20-25 min brisk cardio/stretch around '$title' to sharpen memory."
        "travel" -> "Hotel/home no-equipment routine locked in while away for '$title'."
        "shift" -> "Flexible start time unlocked for '$title' — train whenever energy peaks."
        else -> "Goldy keeps your weekly count safe and scales session length around '$title'."
    }

    val CURATED_SKILL_LESSONS: List<SkillLesson> = listOf(
        // Video Editing
        SkillLesson("ve-1", "Video Editing", "DaVinci Resolve Official Free Training", "Blackmagic Design", "Free Course", "https://www.blackmagicdesign.com/products/davinciresolve/training"),
        SkillLesson("ve-2", "Video Editing", "Color Grading & Cuts Guide", "DaVinci Resolve Docs", "30 min", "https://www.youtube.com/results?search_query=davinci+resolve+beginner+tutorial+hindi+english"),
        SkillLesson("ve-3", "Video Editing", "Short-Form Pacing & Story Hooks", "YouTube Creators", "20 min", "https://www.youtube.com/results?search_query=video+editing+pacing+storytelling+tutorial"),
        SkillLesson("ve-4", "Video Editing", "CapCut Mobile Reel Workflow", "Mobile Editing Lab", "25 min", "https://www.youtube.com/results?search_query=capcut+mobile+video+editing+full+guide"),
        // AI & Machine Learning
        SkillLesson("ai-1", "AI & Machine Learning", "Google Machine Learning Crash Course", "Google Developers", "Free Interactive", "https://developers.google.com/machine-learning/crash-course"),
        SkillLesson("ai-2", "AI & Machine Learning", "Neural Networks: Zero to Hero", "Andrej Karpathy", "Hands-On Video", "https://karpathy.ai/zero-to-hero.html"),
        SkillLesson("ai-3", "AI & Machine Learning", "Hugging Face LLM Course", "Hugging Face", "Free Course", "https://huggingface.co/learn/llm-course"),
        SkillLesson("ai-4", "AI & Machine Learning", "Practical Deep Learning for Coders", "fast.ai", "Free Book + Labs", "https://course.fast.ai/"),
        // Coding & Apps
        SkillLesson("cd-1", "Coding & Apps", "Kotlin Official Tour & Coroutines", "JetBrains", "Interactive", "https://kotlinlang.org/docs/kotlin-tour-welcome.html"),
        SkillLesson("cd-2", "Coding & Apps", "Android Compose Pathway", "Android Developers", "Free Labs", "https://developer.android.com/courses/android-basics-compose/course"),
        SkillLesson("cd-3", "Coding & Apps", "CS50x Introduction to Computer Science", "Harvard Free", "Full Course", "https://cs50.harvard.edu/x/"),
        // Finance & Markets
        SkillLesson("fn-1", "Finance & Markets", "Varsity: Personal Finance & Investing", "Zerodha Varsity", "Free India Guide", "https://zerodha.com/varsity/"),
        SkillLesson("fn-2", "Finance & Markets", "SEBI Investor Education Modules", "SEBI India", "Official Guide", "https://investor.sebi.gov.in/"),
        SkillLesson("fn-3", "Finance & Markets", "Financial Literacy & Index Funds", "Khan Academy", "Free Videos", "https://www.khanacademy.org/college-careers-more/personal-finance"),
        // Law & Argumentation
        SkillLesson("lw-1", "Law & Argumentation", "Constitution of India Bare Act & Guide", "India Code", "Official", "https://www.indiacode.nic.in/"),
        SkillLesson("lw-2", "Law & Argumentation", "Critical Reasoning & Legal Writing", "Coursera Audit", "Free Track", "https://www.youtube.com/results?search_query=indian+law+basics+constitutional+law+lecture"),
        SkillLesson("lw-3", "Law & Argumentation", "Clear Public Speaking & Debate", "Toastmasters Tips", "15 min", "https://www.youtube.com/results?search_query=public+speaking+argumentation+skills")
    )

    val DEFAULT_BOOKS = listOf(
        BookItem("bk-1", "Atomic Habits", "James Clear", 64, 320, "Small 1% daily systems beat sudden motivation.", "21:30"),
        BookItem("bk-2", "The Psychology of Money", "Morgan Housel", 40, 252, "Saving money gives you freedom over your time.", "22:00")
    )

    val DEFAULT_FAMILY = listOf(
        FamilyContact("fm-1", "Maa", "Mother", "+919800000001", "hi-IN", "08-14", "3 days ago"),
        FamilyContact("fm-2", "Papa", "Father", "+919800000002", "hi-IN", "11-04", "5 days ago")
    )

    val DEFAULT_EVENTS = listOf(
        UpcomingLifeEvent("ev-1", "Weekend 7-a-side Match", "2026-12-28", "match", buildEventGymAdjustment("match", "Weekend 7-a-side Match")),
        UpcomingLifeEvent("ev-2", "Family Wedding Trip", "2027-01-09", "wedding", buildEventGymAdjustment("wedding", "Family Wedding Trip"))
    )

    val DEFAULT_OFFERS = listOf(
        OfferReminderItem("of-1", "Running Shoes (Size 9)", 4299, 2999, "Check local sports dealer & Decathlon too — often ₹600 cheaper offline", false),
        OfferReminderItem("of-2", "RGB Mechanical Keyboard", 3499, 2199, "Skipped impulse buy — waited for real festival price drop", true)
    )

    val DEFAULT_TASKS = listOf(
        FocusTaskItem("tk-1", "Finish 25 min deep study / practice block", 25, false),
        FocusTaskItem("tk-2", "Call Maa or send evening WhatsApp check-in", 5, false),
        FocusTaskItem("tk-3", "Review today's spending before ordering food", 5, true)
    )

    val DEFAULT_POSTS = listOf(
        SocialBufferItem("ps-1", "LinkedIn,X", "Consistency beats perfection: missed a gym day this week, adapted my routine without guilt, and kept moving forward.", "Tomorrow 9:00 AM", "scheduled"),
        SocialBufferItem("ps-2", "Instagram,YouTube Shorts", "3 things I learned today using voice-first tools instead of staring at my phone for hours.", "Saved Idea", "idea")
    )
}
