package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

/** Different ways to carry an activity through a week. Each plan has a concrete preparation,
 * the actual activity and a check that is appropriate for the goal. Dates are never counted. */
internal enum class WeekStyle(
    val label: String, val phrase: String, val intent: String, val minutes: Int, val days: List<Int>,
    val prepare: String, val checkpoint: String
) {
    Tiny("Start small", "a small start", "Find the smallest useful step, try it and keep the part that works.", 5, listOf(0,1,3,6),
        "Pick just one part of this activity that fits in five minutes.", "Choose a small repeatable version to keep next week."),
    Example("Learn by example", "an example", "Study a good example and try the technique yourself.", 15, listOf(0,2,4,5),
        "Find one finished example. Identify what makes it useful.", "Compare your attempt with the example and keep one improvement."),
    Restart("Get back on track", "a restart", "Restart from the last useful step without trying to make up lost time.", 10, listOf(0,2,3,6),
        "Find the last point that went well. Decide what can wait.", "Choose a realistic restart cue for the next time you miss a day."),
    Free("Use what I have", "a no cost", "Try the activity without buying equipment or starting a subscription.", 15, listOf(0,1,4,6),
        "Choose a free resource or something you already own.", "List what you achieved with the free option and one limitation."),
    Help("With a partner", "a partner", "Decide together what to try, then ask for one specific observation.", 20, listOf(0,2,5,6),
        "Choose a willing partner. Agree on a small role, or practise both roles alone.", "Ask what was clearest. Compare it with your own notes."),
    Review("Check my progress", "a progress", "Record a starting point and compare the same measure at the end.", 15, listOf(0,1,3,5,6),
        "Write down one baseline you can observe again in a few days.", "Repeat the original check. Write one change you can verify."),
    Access("Make it easier", "an accessible", "Reduce strain by adjusting the surroundings, pace and instructions.", 10, listOf(0,1,3,5),
        "Choose a comfortable place. Read the next instructions aloud or enlarge them.", "Keep the most helpful adjustment and note one remaining difficulty."),
    Deadline("Work to a deadline", "a deadline", "Define what finished means, work backwards and leave room for a final check.", 25, listOf(0,1,2,4,5),
        "Name the result you need by the end of this week. Remove one optional step.", "Do a final quality check and save the result for your own review."),
    Explain("Teach it back", "a teach back", "Turn the activity into an explanation that someone new could follow.", 15, listOf(0,2,3,6),
        "Choose a beginner. List the two words or ideas they might not recognise.", "Explain the activity without notes and simplify the hardest part."),
    Barrier("Fix a blocker", "a problem solving", "Identify one obstacle, test a change and decide whether it helped.", 20, listOf(0,1,3,4,6),
        "Name one concrete obstacle. Describe what would happen if it were gone.", "Compare the result with your prediction. Keep or revise the change.")
}

internal data class ActivityWeek(val routine: EverydayScenarios.Routine, val style: WeekStyle) {
    val id get() = routine.ordinal * WeekStyle.entries.size + style.ordinal
    val route get() = "plan:$id"
    val speech get() = "make ${style.phrase} plan to ${routine.trigger}"
    val area get() = GoalArea.entries.first { it.route == routine.route }

    // These are also the quality checks for an incomplete, one-sentence activity.
    private val outcome get() = when (area) {
        GoalArea.Books -> "Close the text and recall one detail without looking."
        GoalArea.Gym -> "Record how the session felt. Leave recovery time before another workout."
        GoalArea.Money -> "Compare the full cost with what you had planned. No decision is needed yet."
        GoalArea.Skills -> "Try one part on a new example and keep the result."
        GoalArea.Focus -> "Compare your result with the finish line you set."
        GoalArea.Family -> "Think of one thing you learned and a kind follow-up question."
        GoalArea.Post -> "Read the draft aloud and remove any identifying details."
    }

    // The plan only discusses the check. Contact values always stay in the address book.
    private val instruction get() = routine.instruction.replace("a saved name and phone number", "saved contact details").replace("Verify ", "Check ")

    private fun actionSteps(): List<String> {
        val original = instruction.trimEnd('.').split(". ")
        val first = original.first() + "."
        val second = original.drop(1).joinToString(". ").let { if (it.isBlank()) outcome else "$it." }
        val followUp = when (style) {
            WeekStyle.Review -> "Check the same measure halfway through. Note what changed."
            WeekStyle.Deadline -> "Make a list of anything unfinished. Reserve time for one correction."
            WeekStyle.Barrier -> "Test one different way around the obstacle. Change only one thing."
            else -> outcome
        }
        return buildList {
            add(style.prepare)
            add(first)
            add(second)
            if (style.days.size == 5) add(followUp)
            add(style.checkpoint)
        }
    }

    /** A blank or incomplete profile never makes up tracker progress. Existing goals are optional inputs. */
    fun preview(
        now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault(),
        readingGoal: Int = 10, savingsTarget: Int = 2000
    ): GoalPlan {
        val base = GoalStarter.local(area)
        val settings = base.settings.copy(
            minutesPerDay = style.minutes,
            daysPerWeek = style.days.size,
            pagesPerDay = if (area == GoalArea.Books) readingGoal.coerceIn(1,60) else 0,
            monthlySavingsGoalInr = if (area == GoalArea.Money) savingsTarget.coerceIn(100,99999) else 0
        )
        val start = WeeklyGoals.start(base, now, zone).start.dayOfWeek.ordinal
        val steps = actionSteps()
        val days = List(7) { i ->
            val slot = style.days.indexOf(i)
            GoalDay((start + i) % 7 + 1, slot >= 0,
                if (slot >= 0) steps[slot] else "Rest or move one missed step here.")
        }.sortedBy { it.day }
        return GoalPlan(area.id, "en-IN", "${routine.title} · ${style.label}", style.intent, settings, days)
    }

    /** Changing the clock across today's start must keep preparation before practice.
     * Explicitly edited weekdays are left alone by the editor. */
    fun alignStart(plan: GoalPlan, firstDay: Int): GoalPlan {
        require(firstDay in 1..7)
        val original = plan.days.firstOrNull { it.active && it.task == style.prepare } ?: return plan
        val delta = firstDay - original.day
        if (delta == 0) return plan
        return plan.copy(days = plan.days.map { it.copy(day = (it.day + delta + 6) % 7 + 1) }.sortedBy { it.day })
    }

    fun suggestion(plan: GoalPlan): String {
        val weekdayNames = plan.days.filter { it.active }.joinToString(", ") { EverydayScenarios.days[it.day - 1] }
        return "I want to ${routine.trigger}. ${style.intent} $instruction " +
            "Plan $weekdayNames at ${plan.settings.preferredTime} for ${style.minutes} minutes."
    }

    companion object {
        private val modes by lazy { WeekStyle.entries.associateBy { "make ${it.phrase} plan" } }
        private val activities by lazy { EverydayScenarios.routines.associateBy { it.trigger.lowercase() } }
        val count get() = EverydayScenarios.routines.size * WeekStyle.entries.size
        fun fromId(id: Int): ActivityWeek? {
            if (id !in 0 until count) return null
            return ActivityWeek(EverydayScenarios.routines[id / WeekStyle.entries.size], WeekStyle.entries[id % WeekStyle.entries.size])
        }
        fun request(text: String): ActivityWeek? {
            if (!text.startsWith("make ", true) || text.length > 150) return null
            val q = text.lowercase().replace('’', '\'')
            val split = q.indexOf(" to ")
            if (split < 0) return null
            val style = modes[q.take(split)] ?: return null
            return ActivityWeek(activities[q.substring(split + 4)] ?: return null, style)
        }
    }
}
