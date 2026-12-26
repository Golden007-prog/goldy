package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.model.BookItem
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.FocusTaskItem
import `in`.goldenskaraoke.sankalp.model.OfferReminderItem
import `in`.goldenskaraoke.sankalp.model.UpcomingLifeEvent
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun lifeToday() = Clock.System.todayIn(TimeZone.currentSystemDefault())

internal data class LifeProgress(val ringXp: Map<String, Int>, val streakDays: Int)

@Serializable
internal data class LifeState(
    val date: LocalDate,
    val glasses: Int = 0,
    val savedInr: Int = 0,
    val books: List<BookItem> = emptyList(),
    val pagesToday: Int = 0,
    val tasks: List<FocusTaskItem> = emptyList(),
    val focusMinutes: Int = 0,
    val lessons: Set<String> = emptySet(),
    val events: List<UpcomingLifeEvent> = emptyList(),
    val offers: List<OfferReminderItem> = emptyList(),
    val splitIndex: Int = 0,
    val completedThisWeek: Int = 0,
    val missedThisWeek: Int = 0,
    val gymDoneToday: Boolean = false,
    val gymMissedToday: Boolean = false,
    val activeDays: Int = 0,
    val lastActive: LocalDate? = null,
    val streak: Int = 0
) {
    fun forDate(today: LocalDate): LifeState {
        if (date == today) return this
        // Comparing Mondays works even when the year changes mid-week.
        val sameWeek = date.toEpochDays() - date.dayOfWeek.ordinal == today.toEpochDays() - today.dayOfWeek.ordinal
        val sameMonth = date.year == today.year && date.month == today.month
        return copy(
            date = today, glasses = 0, pagesToday = 0, focusMinutes = 0,
            gymDoneToday = false, gymMissedToday = false,
            savedInr = if (sameMonth) savedInr else 0,
            completedThisWeek = if (sameWeek) completedThisWeek else 0,
            missedThisWeek = if (sameWeek) missedThisWeek else 0,
            activeDays = if (sameWeek) activeDays else 0,
            streak = if (lastActive?.toEpochDays() == today.toEpochDays() - 1) streak else 0
        )
    }

    fun recordActivity() = if (lastActive == date) this else copy(
        lastActive = date, streak = streak + 1, activeDays = (activeDays + 1).coerceAtMost(7)
    )

    fun progress(profile: UserOnboardingProfile): LifeProgress {
        fun percent(value: Int, goal: Int): Int =
            if (goal <= 0) 0 else (100L * value / goal).coerceIn(0, 100).toInt()
        val library = ConsumerHelpers.CURATED_SKILL_LESSONS
        return LifeProgress(
            linkedMapOf(
                "r01" to percent(pagesToday, 10),
                "r02" to percent(completedThisWeek, profile.workoutDaysTarget),
                "r03" to percent(savedInr, profile.monthlySavingsGoalInr),
                "r04" to percent(library.count { it.id in lessons }, library.size),
                "r05" to percent(tasks.count { it.isDone }, tasks.size),
                "r06" to percent(glasses, 8),
                "r07" to percent(focusMinutes, 25),
                "r08" to percent(activeDays, 7)
            ), streak
        )
    }
}

/** Touch, manual voice and the overlay all write through the same account-scoped ledger. */
internal class LifeLedger(
    private val get: (String, String) -> String,
    private val put: (String, String) -> Unit,
    private val today: () -> LocalDate = ::lifeToday
) {
    val revision = MutableStateFlow(0L)
    private val json = Json { ignoreUnknownKeys = true }
    private val writer = Mutex()

    private fun account() = get("auth_user_id", "")

    private fun load(owner: String): LifeState {
        val date = today()
        if (owner.isBlank()) return LifeState(date)
        val raw = get("life_v1_$owner", "")
        if (raw.isNotBlank()) {
            val state = json.decodeFromString<LifeState>(raw)
            require(state.splitIndex in ConsumerHelpers.WORKOUT_SPLITS.indices)
            require(state.glasses in 0..20 && state.savedInr >= 0 && state.pagesToday in 0..100_000)
            require(state.books.all { it.currentPage in 0..10_000_000 && it.totalPages in 0..10_000_000 })
            return state.forDate(date)
        }
        if (get("life_counter_owner", "").isNotEmpty()) return LifeState(date)
        // Older versions only persisted these two counters, without a date or account.
        val water = get("hydration_glasses", "").toIntOrNull()?.takeIf { it in 0..20 } ?: 0
        val saved = get("saved_total_inr", "").toIntOrNull()?.coerceAtLeast(0) ?: 0
        return LifeState(date, glasses = water, savedInr = saved)
    }

    private fun persist(owner: String, next: LifeState) {
        val key = "life_v1_$owner"
        val raw = json.encodeToString(next)
        put(key, raw)
        check(get(key, "") == raw)
        if (get("life_counter_owner", "") != owner) put("life_counter_owner", owner)
        if (get("hydration_glasses", "") != next.glasses.toString()) put("hydration_glasses", next.glasses.toString())
        if (get("saved_total_inr", "") != next.savedInr.toString()) put("saved_total_inr", next.savedInr.toString())
        revision.value += 1
    }

    fun snapshot(): LifeState = runCatching { load(account()) }.getOrElse { LifeState(today()) }

    fun refresh() = update { this to "" }

    private fun update(change: LifeState.() -> Pair<LifeState, String>): String {
        if (!writer.tryLock()) return "Another update is finishing. Please try again."
        try {
            val owner = account()
            if (owner.isBlank()) return "Sign in to use your Life log."
            val state = load(owner)
            val (next, message) = state.change()
            if (account() != owner) return "Your account changed. Please try again."
            if (next != state || get("life_counter_owner", "") != owner ||
                get("hydration_glasses", "") != next.glasses.toString() ||
                get("saved_total_inr", "") != next.savedInr.toString()
            ) persist(owner, next)
            return message
        } catch (_: Exception) {
            return "I couldn't update your Life log. Please try again."
        } finally {
            writer.unlock()
        }
    }

    fun water(delta: Int) = update {
        val n = glasses + delta
        when {
            delta == 0 -> this to "$glasses of 8 glasses today."
            n !in 0..20 -> this to "The daily counter goes from 0 to 20 glasses."
            else -> copy(glasses = n).let { if (delta > 0) it.recordActivity() else it } to "$n of 8 glasses today."
        }
    }

    fun savings(amount: Int = 0, skipped: OfferReminderItem? = null) = update {
        when {
            amount == 0 -> this to "You've saved ₹$savedInr this month."
            amount < 0 || amount > Int.MAX_VALUE - savedInr -> this to "That amount can't be added."
            else -> copy(
                savedInr = savedInr + amount,
                offers = if (skipped == null) offers else (listOf(skipped) + offers).take(50)
            ).recordActivity() to "Saved ₹$amount. That's ₹${savedInr + amount} this month."
        }
    }

    fun addBook(raw: String, pages: Int) = update {
        val name = raw.trim()
        when {
            name.isEmpty() || name.length > 100 -> this to "Enter a book title up to 100 characters."
            pages !in 0..100_000 -> this to "Check the page count."
            books.size >= 100 -> this to "Your shelf is full."
            else -> {
                val book = BookItem("bk-${books.size + 1}", name, "", 0, pages)
                copy(books = listOf(book) + books) to "Added to your reading shelf."
            }
        }
    }

    fun read(pages: Int, bookId: String? = null) = update {
        val book = if (bookId != null) books.find { it.id == bookId } else
            books.firstOrNull { it.totalPages == 0 || it.currentPage < it.totalPages }
        val active = book ?: BookItem("journal", "Reading log", "", 0, 0)
        val limit = active.totalPages.takeIf { it > 0 } ?: 10_000_000
        val added = minOf(pages, limit - active.currentPage)
        when {
            bookId != null && book == null -> this to "Choose a book from your shelf."
            pages !in 1..10_000 || pagesToday + pages > 100_000 -> this to "Check the page count."
            added <= 0 -> this to "You've finished this book."
            else -> {
                val advanced = active.copy(currentPage = active.currentPage + added)
                val shelf = if (book == null) books + advanced else books.map { if (it.id == active.id) advanced else it }
                copy(books = shelf, pagesToday = pagesToday + added).recordActivity() to
                    "Logged $added ${if (added == 1) "page" else "pages"}. ${pagesToday + added} today."
            }
        }
    }

    fun addTask(raw: String) = update {
        val name = raw.trim()
        when {
            !safeTask(name) -> this to "Use a short task name without private codes."
            tasks.size >= 100 -> this to "Remove a task before adding another."
            tasks.any { !it.isDone && it.title.equals(name, true) } -> this to "That task is already on your list."
            else -> {
                val id = (tasks.maxOfOrNull { it.id.removePrefix("tk-").toIntOrNull() ?: 0 } ?: 0) + 1
                copy(tasks = listOf(FocusTaskItem("tk-$id", name)) + tasks) to "Added to your focus list."
            }
        }
    }

    fun toggleTask(id: String? = null) = update {
        val task = tasks.firstOrNull { if (id == null) !it.isDone else it.id == id }
        if (task == null) this to "You have no open tasks."
        else {
            val next = copy(tasks = tasks.map { if (it.id == task.id) it.copy(isDone = !it.isDone) else it })
            if (task.isDone) next to "Task reopened." else next.recordActivity() to "Task completed."
        }
    }

    fun removeTask(id: String) = update { copy(tasks = tasks.filterNot { it.id == id }) to "Task removed." }

    fun listTasks() = update {
        val open = tasks.filterNot { it.isDone }
        val titles = open.take(5).joinToString(". ") { if (safeTask(it.title)) it.title else "Private task" }
        this to when {
            open.isEmpty() -> "You have no open tasks."
            open.size > 5 -> "$titles. Plus ${open.size - 5} more in Focus."
            else -> titles
        }
    }

    fun gym(done: Boolean) = update {
        when {
            gymDoneToday -> this to "Today's workout is already logged."
            done -> copy(
                splitIndex = (splitIndex + 1) % ConsumerHelpers.WORKOUT_SPLITS.size,
                completedThisWeek = completedThisWeek + 1,
                missedThisWeek = if (gymMissedToday) missedThisWeek - 1 else missedThisWeek,
                gymDoneToday = true, gymMissedToday = false
            ).recordActivity() to "Workout logged. ${completedThisWeek + 1} this week."
            gymMissedToday -> this to "Your next workout is still ready."
            else -> {
                val (split, missed) = ConsumerHelpers.adaptGymAfterMissedDay(splitIndex, completedThisWeek, missedThisWeek)
                copy(splitIndex = split, missedThisWeek = missed, gymMissedToday = true) to
                    "Your next workout stays ready for another day."
            }
        }
    }

    fun completeMinute() = update { copy(focusMinutes = (focusMinutes + 1).coerceAtMost(1440)).recordActivity() to "" }

    fun toggleLesson(id: String) = update {
        if (id in lessons) copy(lessons = lessons - id) to "Lesson reopened."
        else copy(lessons = lessons + id).recordActivity() to "Lesson completed."
    }

    fun addEvent(event: UpcomingLifeEvent) = update {
        copy(events = (listOf(event) + events).take(50)) to "Event added."
    }

    fun addOffer(offer: OfferReminderItem) = update {
        copy(offers = (listOf(offer) + offers).take(50)) to "Price watch saved."
    }
}

private fun safeTask(title: String) = title.length in 1..120 && title.isNotBlank() &&
    !title.startsWith("__") && title.none { it.isISOControl() } &&
    !CommandSafety.isSensitiveField(title) && !CommandSafety.blocksCommand(title) &&
    !CommandSafety.redactOtp(title).second && title.count { it.isDigit() } < 4

object LifeCommands {
    internal val ledger by lazy {
        val bridge = PlatformBridge()
        LifeLedger(bridge::getLocalPref, bridge::setLocalPref)
    }

    private val wake = Regex("""^(?:(?:hey|hi|ok|okay|suno)\s+)?(?:goldy|goldie|गोल्डी)[,\s]+""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""\s+""")
    private val water = Regex("""(?:i )?(?:log|drank|add) (a|one|[0-9]{1,2}) (?:glass|glasses)(?: of)? water(?: today)?""")
    private val savings = Regex("""(?:i )?(?:saved|skipped coffee) (?:₹\s*|rs\.? |inr )?([0-9]{1,9})(?: rupees?| rs| inr)?""")
    private val reading = Regex("""(?:i )?(?:read|log) ([0-9]{1,5}) pages?(?: today)?""")

    /** A parse never touches preferences. Macro callers can validate the entire sequence first. */
    private fun parse(command: String): (LifeLedger.() -> String)? {
        if (command.length !in 1..512) return null
        val text = command.trim().replace(wake, "").replace(spaces, " ").trimEnd('?', '!', '.', '।', ' ')
        val q = text.lowercase().removePrefix("please ").removeSuffix(" please")
        when (q) {
            "drank water", "i drank water", "log water", "paani piya", "pani piya", "पानी पिया",
            "জল খেলাম", "தண்ணீர் குடித்தேன்", "నీళ్లు తాగాను", "पाणी प्यायलो", "પાણી પીધું",
            "ನೀರು ಕುಡಿದೆ", "വെള്ളം കുടിച്ചു", "ਪਾਣੀ ਪੀਤਾ", "ପାଣି ପିଇଲି" -> return { water(1) }
            "how much water today", "how much water did i drink today", "aaj kitna pani", "आज कितना पानी" ->
                return { water(0) }
            "how much have i saved", "how much have i saved this month", "kitna bachaya", "कितना बचाया" ->
                return { savings() }
            "log reading" -> return { read(10) }
            "mark task done", "complete task", "काम पूरा हुआ" -> return { toggleTask() }
            "list my tasks", "list tasks", "मेरे काम बताओ" -> return { listTasks() }
            "completed gym", "completed gym today", "workout done", "gym ho gaya", "जिम हो गया" ->
                return { gym(true) }
            "missed gym", "missed gym today", "gym miss ho gaya", "आज जिम छूट गया" -> return { gym(false) }
        }
        if (q.startsWith("add task ")) {
            val title = text.substring(text.indexOf("task ", ignoreCase = true) + 5).trim()
            if (safeTask(title)) return { addTask(title) }
        }
        water.matchEntire(q)?.let {
            val n = it.groupValues[1].toIntOrNull() ?: 1
            if (n in 1..20) return { water(n) }
        }
        if (q.startsWith("saved ") || q.startsWith("i saved ") || q.startsWith("skipped coffee ") || q.startsWith("i skipped coffee ")) {
            val expanded = IndianNumbers.expand(IndianNumbers.ungroup(q) ?: return null)
            savings.matchEntire(expanded)?.let {
                val value = it.groupValues[1].toInt()
                if (value > 0) return { savings(value) }
            }
        }
        reading.matchEntire(q)?.let {
            val pages = it.groupValues[1].toInt()
            if (pages in 1..10_000) return { read(pages) }
        }
        return null
    }

    fun matches(command: String): Boolean = parse(command) != null

    fun execute(command: String): String? = execute(command, null)

    private fun isTaskRequest(command: String): Boolean =
        command.take(512).trim().replace(wake, "").replace(spaces, " ").lowercase()
            .removePrefix("please ").let { it == "add task" || it.startsWith("add task ") }

    internal fun execute(command: String, target: LifeLedger?): String? =
        parse(command)?.invoke(target ?: ledger)
            ?: if (isTaskRequest(command)) "Use a short task name without private codes." else null
}
