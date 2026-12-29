package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.network.GoalStarterApi
import kotlinx.datetime.*
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.*

class ActivityWeekTest {
    private val monday = Instant.parse("2027-01-04T00:00:00Z")
    private val utc = TimeZone.UTC
    private val india = TimeZone.of("Asia/Kolkata")
    // Kotlin/Native's regex engine does not implement the aggregate number class.
    // Keep every Unicode letter, mark and number. Collapse punctuation runs exactly once.
    private fun instructionKey(text: String): String = buildString {
        var separator = false
        for (ch in text.lowercase()) {
            val keep = ch.isLetterOrDigit() || when (ch.category) {
                CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK,
                CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER -> true
                else -> false
            }
            if (keep) {
                if (separator) append(' ')
                append(ch)
                separator = false
            } else separator = isNotEmpty()
        }
    }


    @Test fun instructionComparisonKeepsMarksNumbersAndWordBoundaries() {
        assertEquals("café ২০ पढ़ाई", instructionKey(" Café, — ২০ / पढ़ाई! "))
        assertEquals("a b", instructionKey("A:::B"))
        assertTrue(instructionKey("a²") != instructionKey("a"))
    }

    private fun entry(id: Int) = assertNotNull(ActivityWeek.fromId(id), "Unknown plan $id")

    private fun selection(area: GoalArea, style: WeekStyle = WeekStyle.Tiny) =
        ActivityWeek(EverydayScenarios.routines.first { it.route == area.route }, style)

    private fun handle(raw: String) = LocalCommands.handleChecked(
        raw, life = { null }, unavailable = { error("Unexpected device check for $raw") }
    ) { error("Unexpected action for $raw") }

    @Test fun everyIdReconstructsTheExactActivityStyleAndVoiceRequest() {
        assertEquals(420, EverydayScenarios.routines.size)
        assertEquals(10, WeekStyle.entries.size)
        assertEquals(4_200, ActivityWeek.count)
        val routes = mutableSetOf<String>()
        val commands = mutableSetOf<String>()
        val coverage = mutableMapOf<Pair<GoalArea, WeekStyle>, Int>()
        for (id in 0 until ActivityWeek.count) {
            val selected = entry(id)
            assertEquals(id, selected.id)
            assertEquals(id / 10, selected.routine.ordinal)
            assertEquals(id % 10, selected.style.ordinal)
            assertEquals(selected.routine.route, selected.area.route)
            assertEquals("plan:$id", selected.route)
            assertTrue(routes.add(selected.route), selected.route)
            assertTrue(commands.add(selected.speech.lowercase()), selected.speech)
            assertEquals(selected, ActivityWeek.request(selected.speech), selected.speech)
            assertEquals(selected, ActivityWeek.request(selected.speech.uppercase()), selected.speech)
            assertEquals(LocalCommands.NAV + selected.route, handle(selected.speech)?.substringBefore('|'),
                selected.speech)
            val pair = selected.area to selected.style
            coverage[pair] = (coverage[pair] ?: 0) + 1
        }
        assertEquals(4_200, commands.size)
        assertEquals(4_200, routes.size)
        assertEquals(70, coverage.size)
        assertTrue(coverage.values.all { it == 60 })
        println("activity_week selections=${routes.size} spoken_requests=${commands.size} goal_style_pairs=${coverage.size}")
    }

    @Test fun allPlansAreValidWithDistinctActiveTaskBodiesAndSafeSuggestionRequests() {
        val taskSets = mutableSetOf<List<String>>()
        val suggestions = mutableSetOf<String>()
        var activeTasks = 0
        for (id in 0 until ActivityWeek.count) {
            val selected = entry(id)
            val plan = selected.preview(monday, utc)
            val style = selected.style
            val routine = selected.routine
            assertEquals(selected.area, plan.area)
            assertTrue(WeeklyGoals.valid(plan), "Invalid week $id for ${routine.trigger}")
            assertEquals((1..7).toList(), plan.days.map { it.day })
            assertEquals(style.days.size, plan.activeCount)
            assertEquals(style.minutes, plan.settings.minutesPerDay)
            val active = plan.days.filter { it.active }
            assertEquals(style.days, active.map { it.day - 1 })
            assertEquals(style.prepare, active.first().task)
            assertEquals(style.checkpoint, active.last().task)
            // All the original actions must survive the split, including three-sentence routines.
            val execution = active.drop(1).take(2).joinToString(" ") { it.task }
            // Contact wording and the word "Verify" are deliberately rephrased
            // before a clock time so they cannot look like a private-code request.
            fun normalized(text: String) = text.replace("a saved name and phone number", "saved contact details")
                .replace("Verify ", "Check ").trimEnd('.')
            assertContains(normalized(execution), normalized(routine.instruction), message = selected.speech)
            activeTasks += active.size

            // Compare sets of actual instructions only. Discard dates, ordering,
            // IDs, titles, mode labels, calendar details, punctuation and rest days.
            val tasks = active.map { instructionKey(it.task) }.sorted()
            assertEquals(tasks.size, tasks.distinct().size, selected.speech)
            assertTrue(taskSets.add(tasks), "Duplicate activity instructions at $id")

            val suggestion = selected.suggestion(plan)
            assertTrue(suggestions.add(suggestion), "Duplicate goal request at $id")
            val payload = assertNotNull(GoalStarterApi.body(suggestion, "en-IN", selected.area),
                "Rejected goal request $id for ${routine.trigger}")
            assertEquals(setOf("description", "locale", "preferredGoal"), payload.keys)
            assertEquals(JsonPrimitive(suggestion), payload["description"])
            assertEquals(JsonPrimitive(selected.area.id), payload["preferredGoal"])
            assertEquals(JsonPrimitive("en-IN"), payload["locale"])
            assertContains(suggestion, routine.trigger)
            assertContains(suggestion, plan.settings.preferredTime)
            assertContains(suggestion, "${style.minutes} minutes")
            assertContains(suggestion, active.joinToString(", ") { EverydayScenarios.days[it.day - 1] })
        }
        assertEquals(4_200, taskSets.size)
        assertEquals(4_200, suggestions.size)
        assertEquals(18_060, activeTasks)
        println("activity_week distinct_task_sets=${taskSets.size} goal_request_bodies=${suggestions.size} active_days=$activeTasks")
    }

    @Test fun everyWeekdayPreservesPreparationExecutionAndCheckpointAcrossAllSevenAreas() {
        val start = LocalDate.parse("2027-01-04")
        for (area in GoalArea.entries) for (style in WeekStyle.entries) {
            val selected = selection(area, style)
            val original = selected.preview(monday, utc).days.map { it.active to it.task }
            for (offset in 0..6) {
                val date = start.plus(offset, DateTimeUnit.DAY)
                val at = date.atStartOfDayIn(utc)
                val preview = selected.preview(at, utc)
                val week = WeeklyGoals.start(preview, at, utc)
                assertEquals(date, week.start)
                assertEquals(date.plus(6, DateTimeUnit.DAY), week.end)
                assertEquals(original, week.order().map { it.active to it.task })
                assertEquals(style.prepare, week.next(date)?.task)
                assertTrue(week.done.isEmpty() && week.alerts.isEmpty())
                assertNull(week.next(week.end.plus(1, DateTimeUnit.DAY)))
                val days = week.order()
                for (i in days.indices) {
                    val day = days[i]
                    assertEquals(date.plus(i, DateTimeUnit.DAY), week.date(day.day))
                    if (!day.active) assertNull(week.due(day.day, utc))
                    else assertTrue(assertNotNull(week.due(day.day, utc)) > at)
                }
            }
        }
    }

    @Test fun exactLocalCutoffRollsToTheNextCalendarDay() {
        fun start(area: GoalArea, stamp: String): SavedWeek {
            val now = Instant.parse(stamp)
            val plan = selection(area).preview(now, india)
            return WeeklyGoals.start(plan, now, india)
        }
        val books = start(GoalArea.Books, "2026-12-31T12:59:59Z")
        assertEquals(LocalDate.parse("2026-12-31"), books.start)
        val rolled = start(GoalArea.Books, "2026-12-31T13:00:00Z")
        assertEquals(LocalDate.parse("2027-01-01"), rolled.start)
        assertEquals(LocalDate.parse("2027-01-07"), rolled.end)
        assertEquals(books.order().map { it.task }, rolled.order().map { it.task })
        val gym = start(GoalArea.Gym, "2028-02-28T02:00:00Z")
        assertEquals(LocalDate.parse("2028-02-29"), gym.start)
        assertEquals(LocalDate.parse("2028-03-06"), gym.end)
        assertEquals(Instant.parse("2028-02-29T02:00:00Z"), gym.due(gym.order().first().day, india))
    }

    @Test fun daylightSavingChangeDoesNotMoveThePreferredWallClockTime() {
        val london = TimeZone.of("Europe/London")
        val at = Instant.parse("2027-03-27T08:00:00Z")
        val preview = selection(GoalArea.Focus).preview(at, london)
        val week = WeeklyGoals.start(preview, at, london)
        val first = assertNotNull(week.due(week.order()[0].day, london))
        val second = assertNotNull(week.due(week.order()[1].day, london))
        assertEquals(first.toLocalDateTime(london).time, second.toLocalDateTime(london).time)
        assertEquals(23L, (second - first).inWholeHours)
    }

    @Test fun trackerTargetsAreBoundedAndDoNotLeakAcrossGoals() {
        for (area in GoalArea.entries) {
            val week = selection(area)
            for ((rawReading, rawSavings) in listOf(Int.MIN_VALUE to Int.MIN_VALUE, 24 to 4200,
                Int.MAX_VALUE to Int.MAX_VALUE)) {
                val preview = week.preview(monday, utc, rawReading, rawSavings)
                assertTrue(WeeklyGoals.valid(preview))
                assertEquals(if (area == GoalArea.Books) rawReading.coerceIn(1, 60) else 0,
                    preview.settings.pagesPerDay)
                assertEquals(if (area == GoalArea.Money) rawSavings.coerceIn(100, 99_999) else 0,
                    preview.settings.monthlySavingsGoalInr)
            }
        }
    }

    @Test fun missedGymTaskMovesOnceWithoutChangingCompletedWorkOrTheCount() {
        val choice = selection(GoalArea.Gym, WeekStyle.Restart)
        val week = WeeklyGoals.start(choice.preview(monday, utc), monday, utc)
        val first = week.order().first()
        val completed = week.toggle(first.day)
        val missed = completed.order().first { it.active && it.day != first.day }
        val moved = assertNotNull(completed.moveLater(missed.day, completed.date(missed.day)))
        assertTrue(moved.valid())
        assertEquals(completed.done, moved.done)
        assertEquals(week.plan.activeCount, moved.plan.activeCount)
        assertEquals(1, moved.plan.days.count { it.active && it.task == missed.task })
        assertFalse(moved.plan.days.single { it.day == missed.day }.active)
        assertNull(moved.moveLater(first.day, moved.start))
    }

    @Test fun voiceRoutingOpensOnlyTheExpectedPreviewWithoutExecutingActions() {
        for (area in GoalArea.entries) for (style in WeekStyle.entries) {
            val choice = selection(area, style)
            val result = assertNotNull(handle("Hey Goldy, please ${choice.speech}."), choice.speech)
            assertEquals(LocalCommands.NAV + choice.route, result.substringBefore('|'), choice.speech)
        }
        val apostrophe = EverydayScenarios.routines.first { '\'' in it.trigger }
        val choice = ActivityWeek(apostrophe, WeekStyle.Review)
        assertEquals(choice, ActivityWeek.request(choice.speech.replace('\'', '’')))
        assertEquals(LocalCommands.NAV + choice.route,
            handle(choice.speech.replace('\'', '’'))?.substringBefore('|'))
    }

    @Test fun invalidPlanIdsPhrasesAndInjectedStepsAreRejected() {
        for (id in listOf(Int.MIN_VALUE, -1, 4200, 4201, Int.MAX_VALUE)) assertNull(ActivityWeek.fromId(id))
        val command = entry(0).speech
        for (text in listOf("", "make a plan", "make a restart plan to something unknown",
            "type $command", "don't $command", "$command and open YouTube", "$command!", "make " + "x".repeat(151))) {
            assertNull(ActivityWeek.request(text), text)
        }
        assertNull(handle("type $command"))
        for (step in listOf("tap Pay", "enter PIN", "type OTP 123456", "click Checkout", "place order")) {
            assertEquals(LocalCommands.BLOCKED, handle("$command and then $step"))
        }
        assertEquals("__STOP__", handle("$command and then Goldy stop"))
    }
}
