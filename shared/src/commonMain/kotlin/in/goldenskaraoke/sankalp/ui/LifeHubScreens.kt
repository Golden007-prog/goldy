package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.model.*
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

private val lifeNumbers = TextStyle(fontFeatureSettings = "tnum")
private const val privateNote = "Keep passwords, banking details and verification codes private."

private fun PlatformBridge.alertKey(id: Int) = "life_alert_${getLocalPref("auth_user_id")}_$id"

private fun PlatformBridge.cancelLifeAlert(id: Int, onlyOn: String? = null) {
    val key = alertKey(id)
    if (onlyOn != null && getLocalPref(key).substringBefore('T') != onlyOn) return
    cancelGoalReminder(id)
    setLocalPref(key, "")
}

@Composable
internal fun rememberLifeState(): LifeState {
    val ledger = LifeCommands.ledger
    val revision by ledger.revision.collectAsState()
    var date by remember { mutableStateOf(lifeToday()) }
    var tick by remember { mutableIntStateOf(0) }
    val state = remember(revision, date, tick) { ledger.snapshot() }
    LaunchedEffect(ledger) {
        ledger.refresh()
        while (true) {
            delay(60_000)
            val today = lifeToday()
            if (date != today) {
                date = today
                ledger.refresh()
            }
        }
    }
    // Foreground updates are only for display. The ledger reconciles elapsed time after an absence.
    LaunchedEffect(state.focusStartedAt != null) {
        if (state.focusStartedAt != null) while (true) {
            delay(1000)
            tick++
        }
    }
    return state
}

@Composable
internal fun rememberLifeProgress(profile: UserOnboardingProfile): LifeProgress {
    val state = rememberLifeState()
    return remember(state, profile) { state.progress(profile) }
}

@Composable
fun LifeHubScreen(
    initialSection: String,
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    legacyRepo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit,
    onSectionChange: (String) -> Unit = {}
) {
    val sections = remember { linkedMapOf("books" to "Books", "gym" to "Gym", "money" to "Save", "skills" to "Skills", "focus" to "Focus") }
    var active by remember(initialSection) { mutableStateOf(initialSection.takeIf { it in sections } ?: "gym") }
    val contentScroll = rememberScrollState()
    LaunchedEffect(active) { contentScroll.scrollTo(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sections.forEach { (id, title) ->
                SelectPill(title, active == id, { active = id; onSectionChange(id) })
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(contentScroll)
                .padding(horizontal = 16.dp, vertical = 8.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (active) {
                "books" -> BooksSection(selectedLang, legacyRepo, bridge, onFeedback)
                "gym" -> GymSection(profile, selectedLang, repo, bridge, onFeedback)
                "money" -> MoneySection(profile, selectedLang, repo, bridge, onFeedback)
                "skills" -> SkillsSection(profile, bridge, onFeedback)
                "focus" -> FocusSection(profile, selectedLang, repo, bridge, onFeedback)
            }
        }
    }
}

@Composable
private fun Heading(title: String, detail: String) {
    val p = LocalGoldyPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = p.text)
        Note(detail)
    }
}

@Composable
private fun Note(text: String) {
    if (text.isNotBlank()) Text(text, style = lifeNumbers, fontSize = 13.sp, lineHeight = 19.sp, color = LocalGoldyPalette.current.muted)
}

@Composable
private fun Label(text: String) {
    Text(text, style = lifeNumbers, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = LocalGoldyPalette.current.text)
}

@Composable
private fun LifeCard(content: @Composable ColumnScope.() -> Unit) {
    SmokedGlassCard {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun Expand(title: String, open: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalGoldyPalette.current
    var expanded by remember { mutableStateOf(open) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .goldyClick { expanded = !expanded }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = p.muted)
        }
        if (expanded) LifeCard(content)
    }
}

@Composable
private fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun Action(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk, disabledContainerColor = p.surfaceSubtle, disabledContentColor = p.muted)) {
        Text(label, style = lifeNumbers, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Field(label: String, value: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text, onEdit: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { input ->
            when (type) {
                KeyboardType.Number -> if (input.all(Char::isDigit)) onEdit(input.take(9))
                KeyboardType.Decimal -> if (input.all { it.isDigit() || it == '.' } && input.count { it == '.' } <= 1) onEdit(input.take(11))
                else -> onEdit(input.take(250))
            }
        },
        singleLine = true, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        keyboardOptions = KeyboardOptions(keyboardType = type), modifier = modifier.fillMaxWidth(),
        colors = goldyFieldColors(), shape = RoundedCornerShape(14.dp), textStyle = lifeNumbers
    )
}

@Composable
private fun Meter(value: Int, target: Int) {
    val p = LocalGoldyPalette.current
    if (target > 0) LinearProgressIndicator(
        progress = { (value.toFloat() / target).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
        color = p.ink, trackColor = p.border
    )
}

@Composable
private fun Reminder(
    id: Int, title: String, body: String, section: String, bridge: PlatformBridge, onFeedback: (String) -> Unit,
    day: LocalDate? = null, initial: String = "19:00", onScheduled: (String, Int) -> Unit = { _, _ -> }
) {
    var visible by remember(id) { mutableStateOf(false) }
    var time by remember(id, initial) { mutableStateOf(initial) }
    val previous = if (section == "money") "" else bridge.getLocalPref(bridge.alertKey(id))
    var confirmation by remember(id, day, previous) {
        mutableStateOf(customReminder(previous.substringBefore('T'), previous.substringAfter('T'))?.label.orEmpty())
    }
    if (!visible) {
        Strip {
            SelectPill(if (confirmation.isBlank()) "Remind me" else confirmation, false, { visible = true })
            if (confirmation.isNotBlank()) SelectPill("Cancel alert", false, {
                bridge.cancelLifeAlert(id)
                confirmation = ""
                onFeedback("Reminder canceled.")
            })
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Note(if (day == null) "Choose the next time for a one-off reminder." else "Reminder for ${day.brief()}")
        Strip {
            listOf("07:00", "13:00", "19:00", "21:30").forEach { t -> SelectPill(t, t == time, { time = t }) }
        }
        Field("Time · 24-hour HH:mm", time) { time = it.take(5) }
        val parsed = runCatching { LocalTime.parse(time) }.getOrNull()
        val plan = parsed?.let { lifeReminder(it, day) }
        if (plan == null) Note("Choose a future time in HH:mm format.")
        if (bridge.isAndroid && bridge.getPermissionChecklist().any { it.first == "Reminders" && !it.second }) {
            Note("Allow notifications to receive this reminder.")
            SelectPill("Allow reminders", false, { bridge.requestFeaturePermission("reminders") })
        }
        Strip {
            SelectPill("Cancel", false, { visible = false })
            if (plan != null) SelectPill("Set · ${plan.label}", true, {
                val current = lifeReminder(parsed ?: return@SelectPill, day)
                val alarmId = if (section == "money") bridge.allocateAppointment() else id
                if (current == null || current.date != plan.date) {
                    onFeedback("That time passed. Choose a new time.")
                } else if (alarmId != null && bridge.scheduleGoalReminder(alarmId, title, body, current.dueAtMillis, "life:$section")) {
                    bridge.setLocalPref(bridge.alertKey(alarmId), "${current.date}T${current.time}")
                    confirmation = if (section == "money") "" else "${current.date} · ${current.time}"
                    visible = false
                    onScheduled(current.label, alarmId)
                    onFeedback("Reminder set · ${current.label}")
                } else {
                    onFeedback(if (bridge.isAndroid) "Check notification permissions and try again." else "Use Reminders on your iPhone for this alert.")
                }
            })
        }
    }
}

@Composable
private fun BooksSection(lang: IndicLanguage, repo: SarvamSupabaseRepository, bridge: PlatformBridge, feedback: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val life = rememberLifeState()
    val ledger = LifeCommands.ledger
    val plan = life.todayReading()
    val current = plan.book
    var title by remember { mutableStateOf("") }
    var length by remember { mutableStateOf("") }
    var pages by remember(current?.id, plan.pagesLeftToday) { mutableStateOf(plan.pagesLeftToday.takeIf { it > 0 }?.toString().orEmpty()) }
    var word by remember { mutableStateOf("") }
    var sentence by remember { mutableStateOf("") }
    var meaning by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Heading("Read more books", "${life.pagesToday} of ${life.readingGoal} pages today")
    LifeCard {
        Meter(life.pagesToday, life.readingGoal)
        if (current != null) {
            Label(current.title)
            val page = current.currentPage + 1
            Note(when {
                plan.pagesLeftToday == 0 -> "Goal reached. Pick up at page $page tomorrow."
                plan.pagesLeftToday == 1 -> "Read page $page next."
                else -> "Next up · pages $page–${page + plan.pagesLeftToday - 1}"
            })
            if (plan.finish != null) Note("${current.currentPage} of ${current.totalPages} pages · Finish by ${plan.finish.brief()} at this pace")
        } else {
            Label(if (life.books.isEmpty()) "Start with a few pages" else "Your shelf is complete")
            Note("Log pages here or say “Read 15 pages”. Add a title below for a finish date.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Pages read", pages, Modifier.weight(1f), KeyboardType.Number) { pages = it.take(5) }
            SelectPill("Log pages", true, {
                val n = pages.toIntOrNull()
                if (n == null || n !in 1..10000) feedback("Enter a page count.") else {
                    feedback(ledger.read(n, current?.id))
                    if (ledger.snapshot().pagesToday >= life.readingGoal) bridge.cancelLifeAlert(10000, life.date.toString())
                    pages = ""
                }
            })
        }
        Reminder(10000, "Reading time", "Open Books to continue reading.", "books", bridge, feedback, initial = "21:30")
    }
    Expand("Add a book", open = life.books.isEmpty()) {
        Field("Book title", title) { title = it.take(100) }
        Field("Total pages (optional)", length, type = KeyboardType.Number) { length = it.take(6) }
        Action("Add to shelf", title.isNotBlank() && (length.isEmpty() || (length.toIntOrNull() ?: 0) in 1..100000)) {
            feedback(ledger.addBook(title, length.toIntOrNull() ?: 0))
            if (ledger.snapshot().books.size > life.books.size) {
                title = ""
                length = ""
            }
        }
    }
    Expand("Daily reading goal · ${life.readingGoal} pages") {
        Strip {
            listOf(5, 10, 15, 20, 30).forEach { n ->
                SelectPill("$n pages", n == life.readingGoal, { feedback(ledger.setReadingGoal(n)) })
            }
        }
        Note("For a custom target, say “Set reading goal to 12 pages”.")
    }
    if (life.books.isNotEmpty()) Expand("Your shelf · ${life.books.size}") {
        life.books.forEach { book ->
            Label(book.title)
            if (book.totalPages > 0) Meter(book.currentPage, book.totalPages)
            Note(if (book.totalPages > 0) "${book.currentPage} / ${book.totalPages} pages" else "${book.currentPage} pages")
            if (book.takeaway.isNotBlank()) Note(book.takeaway)
            if (book.totalPages == 0 || book.currentPage < book.totalPages) Strip {
                if (current != book) SelectPill("Read next", false, { feedback(ledger.makeCurrent(book.id)) })
                SelectPill("+10 pages", false, {
                    feedback(ledger.read(10, book.id))
                    if (ledger.snapshot().pagesToday >= life.readingGoal) bridge.cancelLifeAlert(10000, life.date.toString())
                })
            }
        }
    }
    Expand("Explain a word aloud") {
        Field("Word", word) { word = it }
        Field("Sentence from your book", sentence) { sentence = it }
        Note("Goldy sends the word and sentence for an online explanation and reads the answer aloud.")
        Action(if (busy) "Reading…" else "Explain in ${lang.nativeName}", !busy && word.isNotBlank() && sentence.isNotBlank()) {
            val target = word.trim()
            val excerpt = sentence.trim()
            if (!ReminderPolicy.cloudSafe(target, excerpt)) {
                feedback(privateNote)
                return@Action
            }
            busy = true
            scope.launch {
                val result = runCatching { repo.runZeroTouchRead(target, excerpt, target, lang.code) }.getOrNull()
                ensureActive()
                busy = false
                if (word.trim() != target || sentence.trim() != excerpt) return@launch
                meaning = when {
                    result == null -> "Try again when connected."
                    !ReminderPolicy.cloudSafe(result.contextualMeaning, result.englishGloss, result.whisperLine,
                        result.targetWord, result.fullSentence, result.nativeSyllables, result.romanPhonetic) -> privateNote
                    else -> {
                        if (result.whisperLine.isNotBlank() || result.contextualMeaning.isNotBlank()) {
                            result.audioBase64?.let { bridge.playBase64Wav(it) }
                        }
                        "${result.contextualMeaning}\n${result.englishGloss}"
                    }
                }
            }
        }
        Note(meaning)
    }
}

@Composable
private fun GymSection(
    profile: UserOnboardingProfile, lang: IndicLanguage, repo: ConsumerRepository,
    bridge: PlatformBridge, feedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val ledger = LifeCommands.ledger
    val life = rememberLifeState()
    val schedule = life.nextWorkout(profile.workoutDaysTarget)
    val events = life.events.filter { it.eventDate >= life.date.toString() }
    val next = schedule.next
    var title by remember { mutableStateOf("") }
    var eventDate by remember(life.date) { mutableStateOf(life.date.afterDays(1).toString()) }
    var kind by remember { mutableStateOf("match") }
    var coaching by remember { mutableStateOf<AdaptiveGymResult?>(null) }
    var busy by remember { mutableStateOf(false) }

    Heading("Hit the gym", "${life.completedThisWeek} of ${profile.workoutDaysTarget} training days this week")
    LifeCard {
        Meter(life.completedThisWeek, profile.workoutDaysTarget)
        Label(ConsumerHelpers.WORKOUT_SPLITS[life.splitIndex])
        Note(when {
            next == null -> "Your next two weeks are full. Choose a free day in Events."
            life.gymMissedToday -> "No catch-up needed. Continue on ${next.brief()}."
            life.completedThisWeek >= profile.workoutDaysTarget -> "Weekly goal reached. Next session · ${next.brief()}"
            schedule.savedForNextWeek -> "Pick this session up next week on ${next.brief()}."
            next == life.date -> "Next up · Today, whenever you have time."
            else -> "Next open day · ${next.brief()}"
        })
        if (schedule.days.size > 1) Note(schedule.days.joinToString("   ·   ") { it.brief() })
        Strip {
            listOf(10, 20, 35, 50).forEach { m ->
                SelectPill("$m min", m == life.workoutMinutes, { ledger.chooseWorkout(m); coaching = null })
            }
        }
        if (!life.gymDoneToday) Strip {
            SelectPill("Mark done", true, {
                feedback(ledger.gym(true))
                if (ledger.snapshot().gymDoneToday) bridge.cancelLifeAlert(20000, life.date.toString())
                coaching = null
            })
            if (!life.gymMissedToday) SelectPill("Missed today", false, {
                feedback(ledger.gym(false))
                if (ledger.snapshot().gymMissedToday) bridge.cancelLifeAlert(20000, life.date.toString())
            })
        }
        if (next != null) Reminder(20000, "Training time", "Open Gym for your next session.", "gym", bridge, feedback, day = next)
    }
    Expand("Upcoming events · ${events.size}") {
        Note("Keep a day free for travel, work or a match. Your next session moves to an open day.")
        events.forEach { event ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(event.title)
                    Note(event.eventDate)
                }
                IconButton(onClick = { feedback(ledger.removeEvent(event.id)); coaching = null }) {
                    Icon(Icons.Rounded.Delete, "Remove ${event.title}", tint = LocalGoldyPalette.current.muted)
                }
            }
        }
        Strip {
            listOf("match", "wedding", "exam", "travel", "shift").forEach { choice ->
                SelectPill(choice.replaceFirstChar { it.uppercase() }, choice == kind, { kind = choice })
            }
        }
        Field("Event name (optional)", title) { title = it.take(100) }
        Strip {
            (0..6).forEach { d ->
                val date = life.date.afterDays(d)
                SelectPill(when (d) { 0 -> "Today"; 1 -> "Tomorrow"; else -> date.brief() }, date.toString() == eventDate, { eventDate = date.toString() })
            }
        }
        Field("Date · YYYY-MM-DD", eventDate) { eventDate = it.take(10) }
        val valid = runCatching { LocalDate.parse(eventDate) >= life.date }.getOrDefault(false)
        if (!valid) Note("Choose today or a future date.")
        Action("Keep this day free", valid) {
            val name = title.trim().ifBlank { kind.replaceFirstChar { it.uppercase() } }
            val event = UpcomingLifeEvent("ev-${Clock.System.now().toEpochMilliseconds()}", name, eventDate, kind, "Reserved day")
            feedback(ledger.addEvent(event))
            if (event in ledger.snapshot().events) {
                bridge.cancelLifeAlert(20000, eventDate)
                title = ""
                coaching = null
            }
        }
    }
    Expand("Daily hydration · ${life.glasses} of 8 glasses") {
        Meter(life.glasses, 8)
        Strip {
            SelectPill("−1 glass", false, { feedback(ledger.water(-1)) })
            SelectPill("+1 glass", true, { feedback(ledger.water(1)) })
        }
    }
    Expand("Build a workout") {
        Note("For an online plan, Goldy shares your goal, available minutes, missed sessions and event types and dates. Event names stay on this device.")
        Action(if (busy) "Preparing…" else "Build a plan", !busy) {
            val dates = events.joinToString(", ") { "${it.eventType} on ${it.eventDate}" }
            if (!ReminderPolicy.cloudSafe(profile.roleAmbition, dates, "Workout")) {
                feedback(privateNote)
                return@Action
            }
            busy = true
            scope.launch {
                val result = repo.getAdaptiveGymPlan(life.missedThisWeek > 0, life.workoutMinutes, dates, profile.roleAmbition, lang.code)
                ensureActive()
                busy = false
                if (!ReminderPolicy.cloudSafe(result.planTitle, result.guiltFreeNote, result.mealTip, result.eventTimeAdvice,
                        result.spokenCoach, *result.exercises.toTypedArray())) {
                    feedback(privateNote)
                    return@launch
                }
                coaching = result
                if (result.spokenCoach.isNotBlank()) result.audioBase64?.let { bridge.playBase64Wav(it) }
            }
        }
        coaching?.let { plan ->
            Label(plan.planTitle)
            Note(plan.guiltFreeNote)
            plan.exercises.forEachIndexed { i, ex -> Note("${i + 1}. $ex") }
            Note(plan.eventTimeAdvice)
            Note(plan.mealTip)
        }
    }
}

private fun inr(amount: Long): String {
    val digits = (amount / 100).toString()
    val whole = if (digits.length <= 3) digits else digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + digits.takeLast(3)
    val tail = if (amount % 100 == 0L) "" else "." + (amount % 100).toString().padStart(2, '0')
    return "₹$whole$tail"
}

@Composable
private fun MoneySection(
    profile: UserOnboardingProfile, lang: IndicLanguage, repo: ConsumerRepository,
    bridge: PlatformBridge, feedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val life = rememberLifeState()
    val ledger = LifeCommands.ledger
    var amount by remember { mutableStateOf("") }
    var item by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var shop by remember { mutableStateOf("") }
    var shipping by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("1") }
    var shopCount by remember { mutableStateOf("1") }
    var platform by remember { mutableStateOf("Amazon") }
    var other by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var advice by remember { mutableStateOf<SmartBuyAdviceResult?>(null) }
    val goal = profile.monthlySavingsGoalInr
    val saved = life.savedInr
    Heading("Save more money", if (goal > 0) "Monthly goal · ${inr(goal * 100L)}" else "Saved this month")
    LifeCard {
        Text(inr(saved * 100L), style = lifeNumbers, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
        Meter(saved, goal)
        if (goal > 0) Note(if (saved >= goal) "Goal reached this month." else "${inr((goal - saved) * 100L)} to go this month.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Saved ₹", amount, Modifier.weight(1f), KeyboardType.Number) { amount = it }
            SelectPill("Log saving", true, {
                val rupees = amount.toIntOrNull()
                if (rupees == null || rupees <= 0) feedback("Enter a positive amount.") else {
                    feedback(ledger.savings(rupees))
                    if (ledger.snapshot().savedInr > saved) amount = ""
                }
            })
        }
    }
    Expand("Compare prices", open = true) {
        Field("Item (optional)", item) { item = it.take(100); advice = null }
        Strip {
            listOf("Amazon", "Flipkart", "Myntra", "Blinkit", "Zepto", "Other").forEach { store ->
                SelectPill(store, platform == store, { platform = store; advice = null })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Online ₹", price, Modifier.weight(1f), KeyboardType.Decimal) { price = it; advice = null }
            Field("Local shop ₹", shop, Modifier.weight(1f), KeyboardType.Decimal) { shop = it }
        }
        Expand("Discount, delivery & pack size") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Discount %", discount, Modifier.weight(1f), KeyboardType.Decimal) { discount = it; advice = null }
                Field("Delivery ₹", shipping, Modifier.weight(1f), KeyboardType.Decimal) { shipping = it; advice = null }
            }
            Note("Use the same units for both prices, such as grams or pieces.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Online units", count, Modifier.weight(1f), KeyboardType.Number) { count = it.take(6) }
                Field("Local units", shopCount, Modifier.weight(1f), KeyboardType.Number) { shopCount = it.take(6) }
            }
            Note("Compare the same online pack on a second site, including delivery.")
            Field("Other site ₹", other, type = KeyboardType.Decimal) { other = it }
        }
        val delivered = deliveredPrice(price, shipping, discount)
        val result = compareMarket(price, shop, shipping, discount, count, shopCount)
        val quoted = paise(other)
        val onlineName = if (platform == "Other") "Online" else platform
        if (result != null) {
            val alternate = quoted?.takeIf { it > 0 }?.let { (it + result.onlineCount / 2) / result.onlineCount }
            val offers = listOfNotNull(
                onlineName to result.onlinePerUnit,
                "Local shop" to result.localPerUnit,
                alternate?.let { "Other site" to it }
            ).sortedBy { it.second }
            Label(if (offers[0].second == offers[1].second) "Lowest prices match" else
                "${offers.first().first} saves ${inr(offers[1].second - offers[0].second)} per unit")
            Note(offers.joinToString("   ·   ") { "${it.first} ${inr(it.second)}" })
            Note("Delivered total for $onlineName · ${inr(result.delivered)}. Based on your prices.")
        } else if (shop.isBlank() && delivered != null) {
            Label("$onlineName · ${inr(delivered)} delivered")
            if (quoted != null && quoted > 0) Note(when {
                delivered == quoted -> "Both sites charge the same total."
                delivered < quoted -> "$onlineName costs ${inr(quoted - delivered)} less for this pack."
                else -> "The other site costs ${inr(delivered - quoted)} less for this pack."
            }) else Note("Add a local price to compare unit costs.")
        } else if (price.isNotBlank()) {
            Note("Check prices, quantities and the discount (0–100%).")
        } else Note("Enter both prices for an offline comparison.")
        if (delivered != null && delivered > 0) {
            val cost = ((delivered + 50) / 100).toInt()
            if (delivered % 100L != 0L) Note("Savings are logged to the nearest rupee.")
            Action("Skip & save ${inr(cost * 100L)}", cost > 0) {
                val skipped = OfferReminderItem("of-${Clock.System.now().toEpochMilliseconds()}", item.ifBlank { platform }, cost, cost, "Skipped · ${inr(cost * 100L)} saved", true)
                feedback(ledger.savings(cost, skipped))
                if (ledger.snapshot().savedInr > saved) {
                    price = ""
                    shop = ""
                    other = ""
                    advice = null
                }
            }
            if (item.isNotBlank()) {
                Note("For online advice, Goldy shares the item, delivered price, shop and your savings goal.")
                Action(if (busy) "Checking…" else "Ask Goldy before buying", !busy) {
                    val product = item.trim()
                    val store = platform
                    if (!ReminderPolicy.cloudSafe(product)) {
                        feedback(privateNote)
                        return@Action
                    }
                    busy = true
                    scope.launch {
                        val data = repo.analyzeSmartBuy(product, cost, store, goal, lang.code)
                        ensureActive()
                        busy = false
                        if (product != item.trim() || store != platform || delivered != deliveredPrice(price, shipping, discount)) return@launch
                        if (!ReminderPolicy.cloudSafe(data.verdictBadge, data.verdictReason, data.betterAlternative,
                                data.offlineMarketAdvice, data.platformComparison, data.spokenAdvice)) {
                            feedback(privateNote)
                            return@launch
                        }
                        advice = data
                        if (data.spokenAdvice.isNotBlank()) data.audioBase64?.let { bridge.playBase64Wav(it) }
                    }
                }
                advice?.let {
                    Label(it.verdictBadge)
                    Note(it.verdictReason)
                    Note(it.betterAlternative)
                    Note(it.platformComparison)
                    Note(it.offlineMarketAdvice)
                }
            }
            Expand("Wait for a better offer") {
                Note("Choose when to check the price yourself. Goldy won’t place an order.")
                Field("Target price ₹", target, type = KeyboardType.Number) { target = it }
                val wanted = target.toIntOrNull() ?: 0
                if (wanted > 0) Reminder(30000 + life.offers.size, "Price check", "Open Save to review your target price.",
                    "money", bridge, feedback, initial = "09:00") { whenDue, alertId ->
                    ledger.addOffer(OfferReminderItem("alert-$alertId", item.ifBlank { platform }, cost, wanted, "Check $platform · $whenDue", false))
                }
            }
        }
    }
    if (life.offers.isNotEmpty()) Expand("Offers & skipped purchases · ${life.offers.size}") {
        life.offers.forEach { offer ->
            Label(offer.itemName)
            if (!offer.savedFromImpulse) Note("Target ${inr(offer.targetPriceInr * 100L)}")
            Note(offer.channelNote)
            appointmentId(offer.id)?.let { alarmId ->
                var active by remember(alarmId) {
                    val due = bridge.getLocalPref(bridge.alertKey(alarmId))
                    mutableStateOf(customReminder(due.substringBefore('T'), due.substringAfter('T')) != null)
                }
                if (active) SelectPill("Cancel alert", false, {
                    bridge.cancelLifeAlert(alarmId)
                    active = false
                    feedback("Reminder canceled.")
                })
            }
        }
    }
}

@Composable
private fun SkillsSection(profile: UserOnboardingProfile, bridge: PlatformBridge, feedback: (String) -> Unit) {
    val state = rememberLifeState()
    val tracks = remember { studyLibrary.map { it.track }.distinct() }
    val preferred = when {
        profile.roleAmbition.contains("video", true) -> tracks[0]
        profile.roleAmbition.contains("AI", true) || profile.roleAmbition.contains("scientist", true) -> tracks[1]
        profile.roleAmbition.contains("finance", true) -> tracks[3]
        profile.roleAmbition.contains("law", true) -> tracks[4]
        else -> tracks[0]
    }
    val track = state.skillTrack.takeIf { it in tracks } ?: preferred
    val lessons = studyLibrary.filter { it.track == track }
    val done = lessons.count { it.id in state.lessons }
    val current = lessons.firstOrNull { it.id !in state.lessons }
    fun toggle(lesson: SkillLesson) {
        feedback(LifeCommands.ledger.toggleLesson(lesson.id))
        if (lesson.id in LifeCommands.ledger.snapshot().lessons) bridge.cancelLifeAlert(40000 + studyLibrary.indexOf(lesson))
    }
    Heading("Learn a new skill", "$track · $done of ${lessons.size} lessons complete")
    Strip {
        tracks.forEach { option ->
            SelectPill(option, option == track, { LifeCommands.ledger.chooseTrack(option) })
        }
    }
    key(track, current?.id) {
        LifeCard {
            Meter(done, lessons.size)
            if (current == null) {
                Label("Track complete")
                Note("Pick another skill above, or revisit a lesson below.")
            } else {
                Note("Next up · ${current.provider}")
                Label(current.title)
                Action("Open lesson") { bridge.openExternalUrl(current.url) }
                SelectPill("Mark complete", false, { toggle(current) })
                Reminder(40000 + studyLibrary.indexOf(current), "Study time", "Open Skills for your next lesson.", "skills", bridge, feedback)
            }
        }
    }
    Expand("All lessons · ${lessons.size}") {
        lessons.forEach { lesson ->
            key(lesson.id) {
                val complete = lesson.id in state.lessons
                Label(lesson.title)
                Note("${lesson.provider} · ${lesson.duration}")
                Strip {
                    SelectPill("Open", false, { bridge.openExternalUrl(lesson.url) })
                    SelectPill(if (complete) "Reopen" else "Mark complete", complete, { toggle(lesson) })
                }
                if (lesson != current && !complete) Reminder(40000 + studyLibrary.indexOf(lesson), "Study reminder",
                    "Open Skills to review your lesson.", "skills", bridge, feedback)
            }
        }
    }
}

@Composable
private fun FocusSection(
    profile: UserOnboardingProfile, lang: IndicLanguage, repo: ConsumerRepository,
    bridge: PlatformBridge, feedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val ledger = LifeCommands.ledger
    val life = rememberLifeState()
    val tasks = life.tasks
    val next = life.nextTask()
    val running = life.focusStartedAt != null
    val remaining = life.focusRemaining
    val timer = "${(remaining / 60).toString().padStart(2, '0')}:${(remaining % 60).toString().padStart(2, '0')}"
    var newTask by remember { mutableStateOf("") }
    var role by remember(profile.roleAmbition) { mutableStateOf(profile.roleAmbition) }
    var coach by remember { mutableStateOf<RoleGoalNextStepResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val p = LocalGoldyPalette.current

    Heading("Focus", "${life.focusMinutes} min focused today · ${tasks.count { it.isDone }} of ${tasks.size} tasks done")
    LifeCard {
        Note(if (next == null) "Next step · $role" else "Next up")
        Label(next?.title ?: careerStep(role))
        Text(timer, style = lifeNumbers, fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, color = p.text)
        Meter(life.focusDuration * 60 - remaining, life.focusDuration * 60)
        if (!running) Strip {
            listOf(5, 15, 25, 45).forEach { minutes ->
                SelectPill("${minutes}m", minutes == life.focusDuration, { ledger.chooseDuration(minutes) })
            }
        }
        Action(when {
            running -> "Pause"
            remaining in 1 until life.focusDuration * 60 -> "Resume"
            else -> "Start focus"
        }) {
            feedback(if (running) ledger.pauseFocus() else ledger.startFocus())
        }
        if (next != null) SelectPill("Mark task done", false, { feedback(ledger.toggleTask(next.id)) })
    }
    Expand("My tasks · ${tasks.count { !it.isDone }} open", open = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Add a task", newTask, Modifier.weight(1f)) { newTask = it.take(120) }
            SelectPill("Add", true, {
                feedback(ledger.addTask(newTask))
                if (ledger.snapshot().tasks.size > tasks.size) newTask = ""
            })
        }
        if (tasks.isEmpty()) Note("Try saying “Add task buy groceries”.")
        tasks.sortedBy { it.isDone }.forEach { task ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { feedback(ledger.toggleTask(task.id)) }) {
                    Icon(if (task.isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        if (task.isDone) "Reopen ${task.title}" else "Complete ${task.title}", tint = p.ink)
                }
                Text(task.title, fontSize = 14.sp, color = if (task.isDone) p.muted else p.text,
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None, modifier = Modifier.weight(1f))
                if (!task.isDone && task != next) IconButton(onClick = { feedback(ledger.prioritize(task.id)) }) {
                    Icon(Icons.Rounded.ArrowUpward, "Prioritize ${task.title}", tint = p.ink)
                }
                IconButton(onClick = { feedback(ledger.removeTask(task.id)) }) {
                    Icon(Icons.Rounded.Delete, "Remove ${task.title}", tint = p.muted)
                }
            }
        }
    }
    Expand("Career next steps") {
        Strip {
            ConsumerHelpers.ROLE_AMBITIONS.forEach { choice ->
                SelectPill(choice, role == choice, { role = choice; coach = null })
            }
        }
        Label(careerStep(role))
        SelectPill("Add to tasks", false, { feedback(ledger.addTask(careerStep(role))) })
        var includeTasks by remember { mutableStateOf(false) }
        Note("Goldy sends your chosen role and next step for an online plan.")
        if (tasks.any { !it.isDone }) SelectPill(
            if (includeTasks) "Sharing up to five open tasks" else "Include up to five open tasks",
            includeTasks, { includeTasks = !includeTasks }
        )
        Action(if (busy) "Preparing…" else "Ask for a step-by-step plan", !busy) {
            val chosenRole = role
            val pending = if (includeTasks) tasks.filterNot { it.isDone }.take(5).joinToString(", ") { it.title } else ""
            if (!ReminderPolicy.cloudSafe(chosenRole, pending, careerStep(chosenRole))) {
                feedback(privateNote)
                return@Action
            }
            busy = true
            scope.launch {
                val result = repo.getRoleGoalNextAction(chosenRole, careerStep(chosenRole), pending, lang.code)
                ensureActive()
                busy = false
                if (role != chosenRole) return@launch
                if (!ReminderPolicy.cloudSafe(result.immediateNextStep, result.whyRoleModelsDoThis, result.antiScrollTip,
                        result.spokenCoach, *result.threeMicroActions.toTypedArray())) {
                    feedback(privateNote)
                    return@launch
                }
                coach = result
                if (result.spokenCoach.isNotBlank()) result.audioBase64?.let { bridge.playBase64Wav(it) }
            }
        }
        coach?.let { result ->
            Label(result.immediateNextStep)
            Note(result.whyRoleModelsDoThis)
            result.threeMicroActions.forEachIndexed { i, action -> Note("${i + 1}. $action") }
        }
    }
    Expand("Take a breathing break") { MonochromeBreathingHalo() }
}
