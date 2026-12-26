package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** A local tool and an optional, activity-specific voice lesson. No personal notes in the lesson. */
internal enum class CoachTool(val label: String, val phrase: String, val help: String, val lesson: String) {
    Checklist("Checklist", "make a checklist", "Tick off each step as you go.",
        "Give me a precise three-item readiness checklist, including one easy-to-forget detail."),
    Guide("Walkthrough", "walk me through", "See one instruction at a time.",
        "Demonstrate the first tricky step with one concrete example. Tell me how to spot a mistake."),
    Sprint("Quick start", "start a sprint", "Try just five minutes.",
        "Shrink this into a five-minute version. Give me a stopping point even if I am unfinished."),
    Stopwatch("Time trial", "time me", "Measure how long one attempt takes.",
        "Show me how to time a single attempt fairly, with observable start and stop cues."),
    Intervals("Intervals", "set up intervals", "Alternate work and short breaks.",
        "Split this across two short work intervals with a useful reset between them."),
    Tally("Counter", "count attempts", "Count attempts or finished items.",
        "Define one countable unit and give me an example of what does and does not count."),
    Week("Weekly rhythm", "track my week", "Mark the days you showed up.",
        "Propose two nonconsecutive practice days and one way to adjust around a busy weekend."),
    Target("Progress", "track my target", "Compare finished units with your goal.",
        "Suggest a small measurable milestone and a way to check its quality without a score."),
    Deadline("Work backwards", "work backwards", "Find the latest start for a deadline.",
        "Identify the main dependency and the last check to allow time for before a deadline."),
    Pace("Daily pace", "calculate pace", "Divide the remaining work over the days left.",
        "Give an example of spreading the effort across uneven days with a catch-up buffer."),
    Budget("Cost limit", "set a budget", "See what fits your budget in rupees.",
        "Suggest a no-cost approach and one hidden expense to watch for. No transactions or financial advice."),
    Decision("Decide", "help me decide", "Compare urgency and impact.",
        "Give me a decision rule for doing this today versus deferring it, with a concrete trade-off."),
    Anchor("Habit link", "link a habit", "Attach this to an everyday action.",
        "Pair this with a natural daily cue and a tiny reward. Phrase it as an if-then intention."),
    Barrier("Plan B", "make a backup plan", "Prepare for an interruption.",
        "Name a realistic interruption and a fallback that preserves the most important part of this activity."),
    Recall("Memory check", "quiz me", "Recall the next step before revealing it.",
        "Ask me one short practical question to check my understanding. Do not reveal the answer."),
    Explain("Teach it back", "help me explain", "Put the idea into your own words.",
        "Explain this to a beginner with a familiar analogy, then name one limit of that analogy."),
    Draft("Message draft", "draft a message", "Write a private update for someone.",
        "Draft a warm two-line message to a friend about my intention to do this. No names or claims of completion."),
    Reflect("Reflection", "help me reflect", "Capture a win and a change for next time.",
        "Give me two different reflection prompts about process and outcome. Do not assume I succeeded."),
    FollowUp("Next task", "plan a follow up", "Add one concrete next action to Focus.",
        "Suggest a concrete task for tomorrow and a clear definition of done."),
    Review("Review dates", "plan reviews", "Space out your next three reviews.",
        "Tell me what to revisit after one day, three days and one week. Give a different check each time.")
}

internal data class CoachAction(val routine: EverydayScenarios.Routine, val tool: CoachTool) {
    val id: Int get() = routine.ordinal * CoachTool.entries.size + tool.ordinal
    val speech: String get() = "${tool.phrase} to ${routine.trigger}"
    val prompt: String get() = "My activity is to ${routine.trigger}. ${routine.instruction} ${tool.lesson} Give guidance only. Never take an action or ask for private details."
    val steps: List<String> get() = routine.instruction.split(". ").map { it.removeSuffix(".") + "." } +
        when (routine.route) {
            "life:books" -> "Mark where to pick up next time."
            "life:gym" -> "Check how you feel before doing more."
            "life:money" -> "Note the cost or saving before making a decision."
            "life:skills" -> "Try one example without looking at your notes."
            "life:focus" -> "Write down where you stopped."
            "family" -> "Pick a good time for the next conversation."
            else -> "Review names, permissions and private details before sharing."
        }
    fun key(owner: String) = "coach_v1_${owner}_${tool.name}_${routine.trigger.replace(' ', '_')}"
}

internal object GoalCoach {
    val count get() = EverydayScenarios.routines.size * CoachTool.entries.size
    private val operations = CoachTool.entries.associateBy { it.phrase }
    private val activities by lazy { EverydayScenarios.routines.associateBy { normalize(it.trigger) } }
    private fun normalize(raw: String) = raw.lowercase().replace("’", "").replace("'", "")

    fun at(id: Int): CoachAction? {
        if (id !in 0 until count) return null
        return CoachAction(EverydayScenarios.routines[id / CoachTool.entries.size], CoachTool.entries[id % CoachTool.entries.size])
    }

    /** Only exact, complete activity names can open a tool. Untrusted free text never becomes a prompt. */
    fun parse(text: String): CoachAction? {
        val split = text.indexOf(" to ", ignoreCase = true)
        if (split !in 5..32) return null
        val tool = operations[text.take(split).lowercase()] ?: return null
        val activity = activities[normalize(text.substring(split + 4))] ?: return null
        return CoachAction(activity, tool)
    }

    fun daily(units: Int, days: Int): Int? =
        if (units in 0..999 && days in 1..365) (units + days - 1) / days else null

    fun latest(hour: Int, minute: Int, duration: Int): String? {
        if (hour !in 0..23 || minute !in 0..59 || duration !in 1..999) return null
        val start = hour * 60 + minute - duration
        val m = (start + 1440) % 1440
        return "${digits(m / 60)}:${digits(m % 60)}" + if (start < 0) " the previous day" else ""
    }

    fun decide(urgent: Boolean, impact: Boolean): String = when {
        urgent && impact -> "Start now. Protect time for the first step."
        urgent -> "Do the smallest useful version today."
        impact -> "Reserve a quiet block this week."
        else -> "Set this aside and reconsider at the end of the week."
    }

    fun reviewDates(start: LocalDate) = listOf(1, 3, 7).map { start.plus(it, DateTimeUnit.DAY) }
    fun week(today: LocalDate) = List(7) { today.minus(6 - it, DateTimeUnit.DAY) }
    private fun digits(n: Int) = n.toString().padStart(2, '0')
    fun time(seconds: Int) = "${digits(seconds / 60)}:${digits(seconds % 60)}"

    fun timer(tool: CoachTool, seconds: Int): String = when (tool) {
        CoachTool.Stopwatch -> time(seconds)
        CoachTool.Sprint -> time((300 - seconds).coerceAtLeast(0))
        CoachTool.Intervals -> when {
            seconds < 120 -> "Start · " + time(120 - seconds)
            seconds < 150 -> "Rest · " + time(150 - seconds)
            seconds < 270 -> "Finish · " + time(270 - seconds)
            else -> "Done"
        }
        else -> error("No timer for this tool")
    }
}
