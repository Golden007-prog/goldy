package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Fixed destinations. Generated prose is shown as data and never passed to the command interpreter. */
internal enum class GoalArea(val id: String, val label: String, val seed: String, val hint: String, val weekdays: Set<Int>) {
    Books("books", "Reading", "Help me read ten pages after dinner.", "Read a little each day", setOf(1, 2, 3, 4, 5, 6, 7)),
    Gym("gym", "Fitness", "Help me fit three short workouts around college.", "Make room for flexible workouts", setOf(1, 3, 6)),
    Money("money", "Saving", "I want to save ₹2000 a month by cutting impulse buys.", "Spend less on impulse buys", setOf(2, 5, 7)),
    Skills("skills", "Learning", "I want to learn video editing in 20 minutes a day.", "Learn a skill in short sessions", setOf(1, 2, 4, 6)),
    Focus("focus", "Focus", "I want to study for 25 minutes without checking my phone.", "Protect one study block", setOf(1, 2, 3, 4, 5)),
    Family("family", "Family", "I want to call my parents more often on weekends.", "Keep in touch on weekends", setOf(6, 7)),
    Post("post", "Posting", "Help me draft and review one useful post a week.", "Build a weekly posting habit", setOf(1, 4, 6));

    val route: String get() = if (this == Family || this == Post) id else "life:$id"
    companion object { fun find(id: String?) = entries.firstOrNull { it.id == id } }
}

@Serializable
internal data class GoalSettings(
    val minutesPerDay: Int, val daysPerWeek: Int, val preferredTime: String,
    val pagesPerDay: Int = 0, val monthlySavingsGoalInr: Int = 0
)

@Serializable
internal data class GoalDay(val day: Int, val active: Boolean, val task: String)

@Serializable
internal data class GoalPlan(
    val goal: String, val locale: String, val title: String, val summary: String,
    val settings: GoalSettings, val days: List<GoalDay>
) {
    val area: GoalArea get() = requireNotNull(GoalArea.find(goal))
    val activeCount: Int get() = days.count { it.active }
    fun change(day: GoalDay): GoalPlan {
        val next = days.map { if (it.day == day.day) day else it }
        return copy(days = next, settings = settings.copy(daysPerWeek = next.count { it.active }))
    }
    fun updatedProfile(profile: UserOnboardingProfile): UserOnboardingProfile = when (area) {
        GoalArea.Money -> profile.copy(monthlySavingsGoalInr = settings.monthlySavingsGoalInr)
        GoalArea.Gym -> profile.copy(workoutDaysTarget = settings.daysPerWeek)
        else -> profile
    }
}

@Serializable
internal data class SavedWeek(
    val plan: GoalPlan, val start: LocalDate, val done: Set<Int> = emptySet(),
    val alerts: Set<Int> = emptySet()
) {
    fun date(day: Int): LocalDate = start.plus((day - 1 - start.dayOfWeek.ordinal + 7) % 7, DateTimeUnit.DAY)
    val end: LocalDate get() = start.plus(6, DateTimeUnit.DAY)
    fun order() = plan.days.sortedBy { date(it.day) }
    fun next(today: LocalDate) = order().firstOrNull { it.active && it.day !in done && date(it.day) >= today }
    fun toggle(day: Int): SavedWeek {
        if (plan.days.none { it.day == day && it.active }) return this
        return copy(done = if (day in done) done - day else done + day, alerts = alerts - day)
    }

    /** Swap into a later free day only. Never double a missed workout or displace a completed session. */
    fun moveLater(day: Int, today: LocalDate): SavedWeek? {
        val task = plan.days.firstOrNull { it.active && it.day == day && day !in done } ?: return null
        val free = order().firstOrNull { !it.active && date(it.day) > date(day) && date(it.day) >= today } ?: return null
        val next = plan.change(task.copy(day = free.day)).change(free.copy(day = day))
        return copy(plan = next, alerts = alerts - day)
    }

    fun due(day: Int, zone: TimeZone): Instant? {
        if (plan.days.none { it.day == day && it.active } || day in done) return null
        val local = LocalDateTime(date(day), LocalTime.parse(plan.settings.preferredTime))
        return local.toInstant(zone).takeIf { it.toLocalDateTime(zone) == local }
    }

    fun valid() = WeeklyGoals.valid(plan) && done.all { d -> plan.days.any { it.active && it.day == d } } &&
        alerts.all { d -> d !in done && plan.days.any { it.active && it.day == d } }
}

internal object WeeklyGoals {
    val json = Json { ignoreUnknownKeys = true }
    private val moment = Regex("""(?:[01][0-9]|2[0-3]):[0-5][0-9]""")
    private val nonGoal = Regex("""(?:[<>{}@]|://|www\.|__nav__|system prompt|ignore (?:all )?(?:prior|previous) instructions|\b(?:password|passcode|account number|ifsc|aadhaar|passport|phone number|my address|my name is|date of birth|dosage|prescription)\b)""", RegexOption.IGNORE_CASE)
    private val amounts = Regex("""(?:₹|\b(?:rs\.?|inr|save|saving|savings|budget)\s*(?:of |is )?)\s*[0-9]{1,2},?[0-9]{3}(?![0-9])|(?<![0-9])[0-9]{1,2},?[0-9]{3}\s*(?:rupees|inr|per month|monthly|a month|रुपये|रुपए|প্রতি মাসে|টাকা|ரூபாய்)""", RegexOption.IGNORE_CASE)
    private val deadline = Regex("""\b(?:before|by|in|until|during|for|deadline|end of|year)\s+(?:19|20)[0-9]{2}\b""", RegexOption.IGNORE_CASE)
    private val calendarDate = Regex("""\b(?:19|20)[0-9]{2}(?:[-/](?:0?[1-9]|1[012])[-/][0-9]{1,2}\b|(?=\s+(?:goal|target|deadline|exam)\b))""", RegexOption.IGNORE_CASE)
    private val digits = Regex("""(?:[0-9][ ().,\-–—]*){4}""")

    fun safe(text: String, max: Int = 500): Boolean {
        if (text.isBlank() || text.length > max || text.any { it.isISOControl() } || text.none { it.isLetter() }) return false
        val normalized = buildString {
            for (ch in text) if (ch.category != CharCategory.FORMAT) append(ch.digitToIntOrNull()?.digitToChar() ?: ch)
        }
        if (nonGoal.containsMatchIn(normalized) || CommandSafety.isSensitiveLabel(normalized) ||
            CommandSafety.redactOtp(normalized).second || CommandSafety.blocksCommand(normalized)) return false
        return !digits.containsMatchIn(normalized.replace(amounts, " ").replace(calendarDate, " ").replace(deadline, " "))
    }

    fun valid(p: GoalPlan): Boolean {
        val area = GoalArea.find(p.goal) ?: return false
        val s = p.settings
        if (p.locale.length !in 2..20 || p.locale.any { !it.isLetter() && it != '-' && it != '_' } ||
            !safe(p.title, 70) || !safe(p.summary, 180) || !moment.matches(s.preferredTime) ||
            s.minutesPerDay !in 5..90 || s.daysPerWeek !in 1..7 || p.activeCount != s.daysPerWeek ||
            p.days.map { it.day } != (1..7).toList()) return false
        if (area == GoalArea.Books && s.pagesPerDay !in 1..60 || area != GoalArea.Books && s.pagesPerDay != 0 ||
            area == GoalArea.Money && s.monthlySavingsGoalInr !in 100..99_999 ||
            area != GoalArea.Money && s.monthlySavingsGoalInr != 0) return false
        return p.days.all { safe(it.task, 140) } &&
            p.days.filter { it.active }.map { it.task.trim().lowercase() }.distinct().size == p.activeCount
    }

    fun start(p: GoalPlan, now: Instant, zone: TimeZone): SavedWeek {
        require(valid(p))
        val local = now.toLocalDateTime(zone)
        val start = if (local.time >= LocalTime.parse(p.settings.preferredTime))
            local.date.plus(1, DateTimeUnit.DAY) else local.date
        return SavedWeek(p, start)
    }

    // Distinct from the routine alarms and user-created appointments.
    fun alertId(area: GoalArea, day: Int): Int {
        require(day in 1..7)
        return 6_100_000 + area.ordinal * 7 + day
    }
}

internal class WeekStore(private val get: (String, String) -> String, private val put: (String, String) -> Unit) {
    private fun belongs(owner: String) = owner.isNotBlank() && get("auth_user_id", "") == owner
    private fun key(owner: String, area: GoalArea) = "goldy_week_v1_${area.id}_$owner"

    fun read(owner: String, area: GoalArea): SavedWeek? {
        if (!belongs(owner)) return null
        val stored = get(key(owner, area), "")
        if (stored.length !in 5..10_000) return null
        return runCatching { WeeklyGoals.json.decodeFromString<SavedWeek>(stored) }.getOrNull()
            ?.takeIf { it.valid() && it.plan.goal == area.id && belongs(owner) }
    }

    fun all(owner: String) = GoalArea.entries.mapNotNull { read(owner, it) }

    fun save(owner: String, week: SavedWeek): Boolean {
        if (!belongs(owner) || !week.valid()) return false
        val area = week.plan.area
        return runCatching {
            put(key(owner, area), WeeklyGoals.json.encodeToString(week))
            read(owner, area) == week
        }.getOrDefault(false)
    }

    fun forget(owner: String, area: GoalArea): Boolean {
        if (!belongs(owner)) return false
        val key = key(owner, area)
        put(key, "")
        return belongs(owner) && get(key, "missing").isEmpty()
    }
}
