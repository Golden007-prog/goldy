package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** One-shot local reminders. Indexing, search and preview are independent of the device. */
object EverydayScenarios {
    const val ROUTINES_PER_GOAL = 60
    const val SLOTS_PER_DAY = 24 * 60 / 5
    const val TOTAL_SCENARIOS = 7 * ROUTINES_PER_GOAL * 7 * SLOTS_PER_DAY
    val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    data class Routine internal constructor(
        val ordinal: Int,
        val goal: String,
        val route: String,
        val title: String,
        val instruction: String,
        val trigger: String
    )

    // Append only. Existing routine ordinals form part of the reminder and Coach IDs.
    val routines: List<Routine> = goalRoutines().let { original -> original + moreGoalRoutines(original.size) }
    val goals: List<String> = routines.map { it.goal }.distinct()
    private val byTrigger = routines.associateBy { it.trigger.lowercase() }

    data class Scenario internal constructor(val routine: Routine, val day: Int, val minuteOfDay: Int) {
        // Non-grid times are also valid spoken requests but never inflate the indexed total.
        val index: Int get() = if (minuteOfDay % 5 == 0)
            (routine.ordinal * 7 + day) * SLOTS_PER_DAY + minuteOfDay / 5 else -1
        val time: String get() = "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"
        val trigger: String get() = "remind me to ${routine.trigger} on ${days[day]} at $time"
    }

    fun at(index: Int): Scenario {
        require(index in 0 until TOTAL_SCENARIOS)
        val dayIndex = index / SLOTS_PER_DAY
        return Scenario(routines[dayIndex / 7], dayIndex % 7, index % SLOTS_PER_DAY * 5)
    }

    fun forTime(routine: Routine, day: Int, minuteOfDay: Int): Scenario {
        require(day in days.indices && minuteOfDay in 0..1439)
        require(routines.getOrNull(routine.ordinal) == routine)
        return Scenario(routine, day, minuteOfDay)
    }

    fun parse(text: String): Scenario? = ScenarioSpeech.parse(text, byTrigger)

    internal data class Reminder(
        val id: Int, val title: String, val body: String, val route: String,
        val localDate: LocalDate, val delayMinutes: Int, val dueAtMillis: Long
    )

    /** Resolve a local weekday, not a fixed 24-hour offset. A skipped clock time uses the next valid week. */
    internal fun plan(
        scenario: Scenario,
        now: Instant,
        zone: TimeZone,
        life: LifeState? = null,
        workoutTarget: Int? = null
    ): Reminder? {
        val today = now.toLocalDateTime(zone).date
        val daysAhead = (scenario.day - today.dayOfWeek.ordinal + 7) % 7
        val time = LocalTime(scenario.minuteOfDay / 60, scenario.minuteOfDay % 60)
        val routine = scenario.routine
        for (weeks in 0..2) {
            val date = LocalDate.fromEpochDays(today.toEpochDays() + daysAhead + weeks * 7)
            val local = LocalDateTime(date, time)
            val first = local.toInstant(zone)
            if (first.toLocalDateTime(zone) != local) continue
            val next = when {
                first > now -> first
                // A repeated interval can be shorter than an hour, for example on Lord Howe Island.
                first + 30.minutes > now && (first + 30.minutes).toLocalDateTime(zone) == local -> first + 30.minutes
                first + 1.hours > now && (first + 1.hours).toLocalDateTime(zone) == local -> first + 1.hours
                else -> continue
            }
            // Keep the exact instant for Android. Rounded minutes are for relative descriptions.
            val delay = ((next.toEpochMilliseconds() - now.toEpochMilliseconds() + 59_999L) / 60_000L).toInt()
            if (delay <= 0) continue
            val id = 1_000_000 + (routine.ordinal * 7 + scenario.day) * 1440 + scenario.minuteOfDay
            return Reminder(id, routine.title, instructionFor(routine, date, life, workoutTarget), routine.route, date, delay, next.toEpochMilliseconds())
        }
        return null
    }

    private fun instructionFor(routine: Routine, date: LocalDate, life: LifeState?, workoutTarget: Int?): String {
        val base = routine.instruction
        if (life == null) return base
        // Keep notification details generic. Do not copy private event names, contact data or task text.
        if (routine.route == "life:money" && life.offers.isNotEmpty() &&
            routine.trigger in setOf("check an offer", "review a price drop", "check an offer expiry")
        ) return "Check your saved offer list first. $base"
        if (routine.route != "life:gym" || routine.trigger !in training) return base
        val sameWeek = date.toEpochDays() - date.dayOfWeek.ordinal == life.date.toEpochDays() - life.date.dayOfWeek.ordinal
        val targetMet = sameWeek && workoutTarget != null && workoutTarget in 1..7 && life.completedThisWeek >= workoutTarget
        val event = life.events.firstOrNull {
            val eventDate = runCatching { LocalDate.parse(it.eventDate) }.getOrNull() ?: return@firstOrNull false
            val before = eventDate.toEpochDays() - date.toEpochDays()
            if (it.eventType == "match") before in 0..2 else before == 0
        }
        val rest = when {
            date == life.date && life.gymDoneToday -> "Your workout is already logged today."
            targetMet -> "You reached this week's target."
            event?.eventType == "match" -> "A match is close."
            event?.eventType == "exam" -> "You have an exam on this date."
            event?.eventType == "travel" -> "This is a travel day."
            event != null -> "You have another event on this date."
            else -> null
        }
        return when {
            rest != null -> "$rest Plan this for your next free day. $base"
            life.gymMissedToday || life.missedThisWeek > 0 ->
                "Resume when you're ready. No need to double up. $base"
            else -> base
        }
    }

    private val training = setOf(
        "do my gym session", "resume my workout", "do a short workout", "practice football footwork",
        "track my walking route", "do my warmup"
    )
    private val json = Json { ignoreUnknownKeys = true }

    /** Called only by a deliberate voice command or the screen's schedule action. */
    fun execute(text: String): String? {
        if (text.length !in 8..220 || !ScenarioSpeech.mightMatch(text)) return null
        if (CommandSafety.blocksCommand(text)) return LocalCommands.BLOCKED
        val scenario = parse(text) ?: return if (ScenarioSpeech.reserved(text, byTrigger))
            "Choose a weekday and a clock time, like Monday at 7 pm." else null
        val bridge = PlatformBridge()
        if (!bridge.isAndroid) return "Use Reminders on your iPhone to set this alert."
        val owner = bridge.getLocalPref("auth_user_id")
        if (owner.isBlank()) return "Sign in before setting a reminder."
        val state = when (scenario.routine.route) {
            "life:gym", "life:money" -> LifeCommands.ledger.snapshot()
            else -> null
        }
        val target = if (scenario.routine.route == "life:gym") runCatching {
            json.decodeFromString<UserOnboardingProfile>(bridge.getLocalPref("user_profile_json"))
                .takeIf { it.userId == owner }?.workoutDaysTarget
        }.getOrNull() else null
        val reminder = plan(scenario, Clock.System.now(), TimeZone.currentSystemDefault(), state, target)
            ?: return "Choose a different time for this reminder."
        if (owner != bridge.getLocalPref("auth_user_id")) return "Account changed. Please ask again."
        return schedule(reminder, scenario.time) { item ->
            bridge.scheduleGoalReminder(item.id, item.title, item.body, item.dueAtMillis, item.route)
        }
    }

    internal fun schedule(reminder: Reminder, time: String, enqueue: (Reminder) -> Boolean): String {
        if (ReminderPolicy.destination(reminder.route) == null || reminder.delayMinutes <= 0 ||
            !ReminderPolicy.safeText(reminder.title) || !ReminderPolicy.safeText(reminder.body)
        ) return LocalCommands.BLOCKED
        val accepted = runCatching { enqueue(reminder) }.getOrDefault(false)
        if (!accepted) return "Couldn’t set this reminder. Check notification access and try again."
        return "${LocalCommands.NAV}${reminder.route}|${reminder.title} · reminder set for ${reminder.localDate} around $time."
    }
}
