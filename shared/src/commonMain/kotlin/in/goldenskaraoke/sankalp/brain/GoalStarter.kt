package `in`.goldenskaraoke.sankalp.brain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Offers a preview only. A sentence never silently replaces targets or schedules an alarm. */
object GoalStarter {
    private val start = Regex("""^(?:(?:can|could) you |please )?(?:help me (?:to )?(?:set up|start|plan)|set up|setup|start|create|plan|make)(?: a| my| new| a new)? (?:weekly (?:goal|plan)|goal(?:s| plan)?|plan for my goal|goal for the week)(?: (?:to |for |of )?(.+))?$""", RegexOption.IGNORE_CASE)
    private val direct = Regex("""^(?:i (?:want|would like|need) to|i'd like to|my goal is to|help me (?:to )?)(?: )?(read more books?|read [0-9]+ pages?|hit the gym|work out|save more money|save (?:₹|rs\.? ?)?[0-9]+|learn (?:a new skill|video editing|machine learning|ai|football|kotlin)|stop procrastinating|call my (?:family|parents)|post more online|study for [0-9]+ minutes)(?: .*)?$""", RegexOption.IGNORE_CASE)
    private val revisionRequest = Regex(
        """^(?:(?:can|could|would) you |please )?(?:help me )?plan (?:my )?(?:exam revision|exam preparation|study session)(?: for (?:today|tomorrow|this week)(?: morning| evening| afternoon)?)?$""",
        RegexOption.IGNORE_CASE
    )
    private val starterWords = setOf("plan my goals", "open goal setup", "set up my week", "help me set goals", "help me with my goals",
        "set my goals", "goal setup", "plan my week", "goal set karo", "mera goal banao", "मेरा लक्ष्य बनाओ",
        "लक्ष्य तय करो", "আমার লক্ষ্য ঠিক করো", "গোল সেট করো", "என் இலக்கை அமை", "నా లక్ష్యం పెట్టు")
    private val localStarts = listOf(
        "make an ai plan for", "make a plan with ai for", "plan my week with ai",
        "set up a goal with ai", "help me set up my goals", "set goals with ai",
        "मेरा लक्ष्य है", "मेरे लिए प्लान बनाओ", "मेरे लिए योजना बनाओ", "मुझे प्लान बनाकर दो", "mera goal hai",
        "mere liye plan banao", "goal banao", "আমার লক্ষ্য", "আমার জন্য প্ল্যান বানাও", "লক্ষ্য ঠিক করো",
        "என் இலக்கு", "నా లక్ష్యం", "माझे ध्येय", "મારું લક્ષ્ય", "ನನ್ನ ಗುರಿ", "എന്റെ ലക്ഷ്യം",
        "ਮੇਰਾ ਟੀਚਾ", "ମୋର ଲକ୍ଷ୍ୟ", "میرا مقصد"
    )
    private val seed = MutableStateFlow<Pair<String, String>?>(null)
    val revision = MutableStateFlow(0L)

    internal fun extract(raw: String): String? {
        if (raw.length !in 7..520) return null
        val phrase = WakeWordMatcher.commandPayload(raw)
        if (phrase.lowercase() in starterWords) return ""
        val prefix = localStarts.firstOrNull {
            phrase.equals(it, true) || phrase.startsWith("$it ", true) || phrase.startsWith("$it:", true)
        }
        val body = if (prefix != null) phrase.drop(prefix.length).trimStart(' ', ':', ',')
            else if (revisionRequest.matches(phrase)) phrase
            else start.matchEntire(phrase)?.groupValues?.get(1)?.takeUnless { it.equals("with AI", true) }
                ?: phrase.takeIf { direct.matches(it) } ?: return null
        return body.takeIf { (it.isEmpty() || WeeklyGoals.safe(it)) && !BasicActions90kEngine.isEmergencyStop(phrase) &&
            !it.contains(" and then ", true) && !it.contains('|') && !it.contains("__") }
    }

    fun route(raw: String, owner: String?): String? {
        if (owner.isNullOrBlank()) return null
        val phrase = extract(raw) ?: return null
        seed.value = owner to phrase
        return "${LocalCommands.NAV}sheet:goal_setup|Review your plan before saving."
    }

    internal fun take(owner: String): String {
        val current = seed.value ?: return ""
        return if (seed.compareAndSet(current, null) && current.first == owner) current.second else ""
    }
    fun discard() { seed.value = null }

    private val names = listOf(
        GoalArea.Books to Regex("""\b(?:read|books?|pages?|kindle|novel)\b|किताब|पन्न|বই|পাতা|புத்தக|పుస్తక|પુસ્તક|ಪುಸ್ತಕ|പുസ്തക|ਪੁਸਤਕ|ବହି"""),
        GoalArea.Gym to Regex("""\b(?:fitness|exercis\w*|gym|work ?outs?|training|walk|run)\b|जिम|व्यायाम|জিম|ব্যায়াম|உடற்பயிற்சி|వ్యాయామ|કસરત|ವ್ಯಾಯಾಮ|വ്യായാമ|ਜਿਮ|ବ୍ୟାୟାମ"""),
        GoalArea.Money to Regex("""\b(?:save|saving\w*|budget|spend\w*|rupees?|paise|paisa)\b|₹|बचत|पैसे|रुपये|সঞ্চয়|টাকা|சேமி|పొదుపు|બચત|ಉಳಿತಾಯ|സമ്പാദ|ਬਚਤ|ସଞ୍ଚୟ"""),
        GoalArea.Family to Regex("""\b(?:parents|call|family|grandparents|maa|papa|mum|mother|dad|father)\b|परिवार|माता|পরিবার|বাবা|குடும்ப|కుటుంబ|પરિવાર|ಕುಟುಂಬ|കുടുംബ|ਪਰਿਵਾਰ|ପରିବାର"""),
        GoalArea.Post to Regex("""\b(?:post\w*|social media|instagram|publish|linkedin|reels?|youtube channel)\b|पोस्ट|পোস্ট|பதிவு|పోస్ట్|પોસ્ટ|ಪೋಸ್ಟ್|പോസ്റ്റ്|ਪੋਸਟ|ପୋଷ୍ଟ"""),
        GoalArea.Skills to Regex("""\b(?:learn\w*|edit\w*|code|skill|kotlin|ai|practice|football)\b|सीख|শিখ|கற்ற|నేర్చు|શીખ|ಕಲಿ|പഠി|ਸਿੱਖ|ଶିଖ"""),
        GoalArea.Focus to Regex("""\b(?:focus|procrastinat\w*|distract\w*|study|exam|revise|padhai|homework|productive)\b|पढ़|पढ|परीक्षा|পড়|পরীক্ষা|கவன|చదవ|અભ્યાસ|ಓದು|ശ്രദ്ധ|ਪੜ੍ਹ|ପଢ଼""")
    )
    internal fun suggest(text: String): GoalArea? {
        val s = text.lowercase()
        return names.firstOrNull { it.second.containsMatchIn(s) }?.first
    }

    private val duration = Regex("""\b([0-9]{1,2})\s*(?:minutes?|mins?|मिनट|মিনিট|நிமிட|నిమిష)""")
    private val pageGoal = Regex("""([0-9]{1,2})\s*(?:pages?|पन्ने|पेज|পাতা|পৃষ্ঠা)""")
    private val amount = Regex("""(?:₹|rs\.?|save|inr)\s*([0-9]{1,2},?[0-9]{3}|[0-9]{3})\b""")
    private val timing = Regex("""(?:\bat |\bby |^)([0-9]{1,2})(?::([0-9]{2}))?\s*(am|pm)?\b""")
    private val count = Regex("""([1-7]) (?:times|days|sessions|workouts) (?:a|each|per|every) week""")

    internal fun starterWeek(area: GoalArea, raw: String, now: Instant, zone: TimeZone): GoalPlan {
        val p = local(area, raw)
        val week = WeeklyGoals.start(p, now, zone)
        // Keep selected weekdays. Sequence the active tasks from the user's actual first day.
        val active = p.days.filter { it.active }.map { it.task }.iterator()
        val ordered = week.order().map { d -> if (d.active) d.copy(task = active.next()) else d }
        return p.copy(days = ordered.sortedBy { it.day })
    }

    internal fun local(area: GoalArea, raw: String = ""): GoalPlan {
        val input = buildString {
            for (c in raw.lowercase()) append(c.digitToIntOrNull()?.digitToChar() ?: c)
        }
        val time = timing.find(input)?.let {
            val h = it.groupValues[1].toInt()
            val m = it.groupValues[2].ifEmpty { "00" }.toInt()
            val ampm = it.groupValues[3]
            if (m > 59 || h > 23 || (ampm.isNotEmpty() && h !in 1..12) ||
                ampm.isEmpty() && it.groupValues[2].isEmpty()) null else {
                val hour = if (ampm.isEmpty()) h else (h % 12) + if (ampm == "pm") 12 else 0
                hour.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0')
            }
        } ?: when {
            "morning" in input || "breakfast" in input -> "08:00"
            "after dinner" in input -> "21:00"
            area == GoalArea.Gym -> "07:30"
            else -> "18:30"
        }
        val active = when {
            "weekend" in input -> setOf(6, 7)
            "weekday" in input -> setOf(1, 2, 3, 4, 5)
            "every day" in input || "daily" in input || "each day" in input -> (1..7).toSet()
            else -> {
                val named = EverydayScenarios.days.mapIndexedNotNull { i, day -> if (day.lowercase() in input) i + 1 else null }
                val times = count.find(input)?.groupValues?.get(1)?.toInt()
                when {
                    named.isNotEmpty() -> named.toSet()
                    times != null -> List(times) { 1 + it * 7 / times }.toSet()
                    else -> area.weekdays
                }
            }
        }
        val minutes = duration.find(input)?.groupValues?.get(1)?.toInt()?.takeIf { it in 5..90 }
            ?: when (area) { GoalArea.Focus -> 25; GoalArea.Family, GoalArea.Money -> 10; else -> 20 }
        val pages = if (area != GoalArea.Books) 0 else pageGoal.find(input)?.groupValues?.get(1)?.toInt()?.takeIf { it in 1..60 } ?: 10
        val saving = if (area != GoalArea.Money) 0 else amount.find(input)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 2000
        val tasks = when (area) {
            GoalArea.Books -> listOf("Choose a book and mark where you start.", "Read until the next natural pause. Note one idea.",
                "Describe a scene from memory.", "Read one difficult paragraph twice.", "Write a one-line summary of the chapter.",
                "Read aloud to practise a difficult passage.", "Choose a passage worth sharing.")
            GoalArea.Gym -> listOf("Pick a comfortable activity and set out what you need.", "Plan a route for an easy walk.",
                "Choose a familiar routine. Leave time to cool down.", "Practise a movement you know at an easy pace.",
                "Check your calendar and adjust the session to fit.", "Repeat the session you enjoyed most.",
                "Review how you felt and choose a manageable next step.")
            GoalArea.Money -> listOf("List three optional purchases from last week.", "Pick one nonessential item to wait on for a day.",
                "Compare a local quote with the full online cost.", "Check the renewal date of a subscription.",
                "Find a no-cost alternative to one convenience purchase.", "Review your wish list and remove an item you no longer need.",
                "Count the money you actually kept and log it.")
            GoalArea.Skills -> if ("video" in input || "editing" in input || "वीडियो" in input || "ভিডিও" in input)
                listOf("Create a project and import three short clips you own.", "Trim the start and end of each clip.",
                    "Arrange the clips so the first shot leads into the last.", "Balance the volume between clips.",
                    "Add clear captions and check their timing.", "Export a short draft and watch it on your phone.",
                    "Ask for one piece of feedback and try a second cut.")
            else listOf("Pick one small project and watch a short demonstration.", "Recreate the first step without copying.",
                "Write down one thing that still confuses you.", "Try one small variation and compare the result.",
                "Teach the easiest step aloud.", "Finish a small sample you can review tomorrow.",
                "Review your sample and choose one improvement.")
            GoalArea.Focus -> listOf("Pick one task and write its first action.", "Silence one distraction and finish a small piece.",
                "Try the hardest part while you have energy.", "Work through one example and check it.",
                "Review unfinished tasks and choose what can wait.", "Set a timer and finish a short draft.",
                "Choose your three most useful tasks for next week.")
            GoalArea.Family -> listOf("Choose a relative and ask when they are free.", "Think of a favourite shared memory.",
                "Check how an important event went.", "Draft a warm greeting in their language.",
                "Make a note of something to ask about.", "Call someone you miss when they are free.",
                "Follow up on something they mentioned.")
            GoalArea.Post -> listOf("Pick an audience and write one useful idea.", "Find one fact to support the idea.",
                "Turn that idea into an opening line.", "Write a short draft and add an example.",
                "Review any names and images for permission.", "Read the draft aloud and remove an unnecessary line.",
                "Choose when to share if you are happy with the draft.")
        }
        return GoalPlan(area.id, "en-IN", area.hint, "One small step at a time. Move a day if your plans change.",
            GoalSettings(minutes, active.size, time, pages, saving), tasks.mapIndexed { i, task -> GoalDay(i + 1, i + 1 in active, task) })
    }
}

/** Only generic text reaches the lock screen. Keep completed/scheduled state separate. */
internal class WeekReminders(
    private val current: () -> String, private val cancel: (Int) -> Unit,
    private val schedule: (Int, String, String, Long, String) -> Boolean
) {
    fun apply(owner: String, before: SavedWeek?, next: SavedWeek?, enable: Boolean,
              now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): SavedWeek? {
        if (owner.isBlank() || current() != owner) return null
        val area = next?.plan?.area ?: before?.plan?.area ?: return null
        require(before == null || before.plan.area == area)
        val made = mutableSetOf<Int>()
        for (day in 1..7) {
            if (current() != owner) return null
            val id = WeeklyGoals.alertId(area, day)
            val due = if (enable) next?.due(day, zone)?.takeIf { it > now } else null
            val scheduled = due != null && runCatching {
                schedule(id, "${area.label} · Your plan", "Open Goldy for your next step.", due.toEpochMilliseconds(), area.route)
            }.getOrDefault(false)
            if (scheduled) made.add(day)
            else if (before != null && day in before.alerts) cancel(id)
        }
        return next?.copy(alerts = made)
    }
}
