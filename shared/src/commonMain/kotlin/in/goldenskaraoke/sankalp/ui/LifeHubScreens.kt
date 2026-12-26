package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.model.AdaptiveGymResult
import `in`.goldenskaraoke.sankalp.brain.LifeCommands
import `in`.goldenskaraoke.sankalp.brain.LifeProgress
import `in`.goldenskaraoke.sankalp.brain.LifeState
import `in`.goldenskaraoke.sankalp.brain.lifeToday
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.OfferReminderItem
import `in`.goldenskaraoke.sankalp.model.RoleGoalNextStepResult
import `in`.goldenskaraoke.sankalp.model.SmartBuyAdviceResult
import `in`.goldenskaraoke.sankalp.model.UpcomingLifeEvent
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun lifeFieldColors() = goldyFieldColors()

private val lifeNumbers = TextStyle(fontFeatureSettings = "tnum")

@Composable
private fun rememberLifeState(): LifeState {
    val ledger = LifeCommands.ledger
    val revision by ledger.revision.collectAsState()
    var date by remember { mutableStateOf(lifeToday()) }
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
    return remember(revision, date) { ledger.snapshot() }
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
    val sections = remember {
        listOf(
            "books" to "Books",
            "gym" to "Gym",
            "money" to "Save",
            "skills" to "Skills",
            "focus" to "Focus"
        )
    }
    var activeSection by remember(initialSection) {
        mutableStateOf(initialSection.takeIf { key -> sections.any { it.first == key } } ?: "gym")
    }
    val contentScroll = rememberScrollState()
    LaunchedEffect(activeSection) { contentScroll.scrollTo(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sections.forEach { (id, label) ->
                SelectPill(
                    label = label,
                    selected = activeSection == id,
                    onClick = { activeSection = id; onSectionChange(id) }
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(contentScroll)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (activeSection) {
                "books" -> BooksSection(selectedLang, legacyRepo, bridge, onFeedback)
                "gym" -> GymAdaptiveSection(profile, selectedLang, repo, bridge, onFeedback)
                "money" -> SaveMoneySection(profile, selectedLang, repo, bridge, onFeedback)
                "skills" -> LearnSkillsSection(profile, bridge, onFeedback)
                "focus" -> FocusAndGoalsSection(profile, selectedLang, repo, bridge, onFeedback)
            }
        }
    }
}

@Composable
private fun BooksSection(
    selectedLang: IndicLanguage,
    legacyRepo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val life = rememberLifeState()
    val books = life.books
    val activeBook = books.indexOfFirst { it.totalPages == 0 || it.currentPage < it.totalPages }
    val ledger = LifeCommands.ledger
    var newTitle by remember { mutableStateOf("") }
    var newPages by remember { mutableStateOf("") }
    var hardWord by remember { mutableStateOf("") }
    var sentence by remember { mutableStateOf("") }
    var meaningResult by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Text("Reading shelf", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
    Text("${life.pagesToday} pages today · Daily goal 10", style = lifeNumbers, fontSize = 13.sp, color = LocalGoldyPalette.current.muted)
    if (books.isEmpty()) {
        Text("Add your first book or say “Read 15 pages” to start a reading log.", fontSize = 14.sp, color = LocalGoldyPalette.current.text)
    }

    books.forEachIndexed { idx, book ->
        val progress = (book.currentPage.toFloat() / book.totalPages.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(book.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
                    if (idx == activeBook) {
                        Text("Current read", fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
                    }
                }
                GoldyGlassBadge(if (book.totalPages > 0) "${book.currentPage}/${book.totalPages}p" else "${book.currentPage} pages")
            }
            Spacer(Modifier.height(8.dp))
            if (book.totalPages > 0) LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                color = LocalGoldyPalette.current.ink,
                trackColor = LocalGoldyPalette.current.border
            )
            if (book.takeaway.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("Key takeaway: ${book.takeaway}", fontSize = 12.sp, color = LocalGoldyPalette.current.muted, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (book.totalPages == 0 || book.currentPage < book.totalPages) {
                    SelectPill("+10 pages", false, onClick = { onFeedback(ledger.read(10, book.id)) })
                }
                SelectPill("Remind me", false, onClick = {
                    val plan = ReminderSlot.Reading.plan()
                    bridge.scheduleLocalReminder(10_000 + idx, "Reading time", "Open Books to continue reading.", plan.delayMinutes)
                    onFeedback("Reading reminder · ${plan.label}")
                })
            }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp) {
        Text("Add a Book", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = newTitle,
            onValueChange = { newTitle = it.take(100) },
            placeholder = { Text("Book title", maxLines = 1) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = lifeFieldColors()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newPages,
                onValueChange = { newPages = it.filter(Char::isDigit).take(6) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                placeholder = { Text("Pages (optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = lifeFieldColors()
            )
            Button(
                onClick = {
                    val feedback = ledger.addBook(newTitle, newPages.toIntOrNull() ?: 0)
                    if (ledger.snapshot().books.size > books.size) {
                        newTitle = ""
                        newPages = ""
                    }
                    onFeedback(feedback)
                },
                enabled = newTitle.isNotBlank() && (newPages.isEmpty() || (newPages.toIntOrNull() ?: 0) in 1..100_000),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
            ) {
                Icon(Icons.Rounded.Add, "Add book")
            }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = LocalGoldyPalette.current.accentBrush) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
            Text("Explain Any Hard Word Aloud", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = hardWord, onValueChange = { hardWord = it }, label = { Text("Hard word") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = sentence, onValueChange = { sentence = it }, label = { Text("Sentence from your book") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                busy = true
                scope.launch {
                    runCatching {
                        legacyRepo.runZeroTouchRead(hardWord.trim(), sentence.trim(), hardWord.trim(), selectedLang.code)
                    }.onSuccess { res ->
                        meaningResult = "${res.contextualMeaning}\n${res.englishGloss}"
                        res.audioBase64?.let { bridge.playBase64Wav(it) }
                    }.onFailure {
                        meaningResult = "Could not load explanation right now."
                    }
                    busy = false
                }
            },
            enabled = !busy && hardWord.isNotBlank() && sentence.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = LocalGoldyPalette.current.onInk)
            else Text("Explain in ${selectedLang.nativeName}", fontWeight = FontWeight.Bold)
        }
        if (meaningResult != null) {
            Spacer(Modifier.height(8.dp))
            Text(meaningResult!!, fontSize = 13.sp, lineHeight = 19.sp, color = LocalGoldyPalette.current.text)
        }
    }
}

@Composable
private fun GymAdaptiveSection(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val ledger = LifeCommands.ledger
    val life = rememberLifeState()
    val splitIndex = life.splitIndex
    val completedThisWeek = life.completedThisWeek
    val missedAdapted = life.missedThisWeek
    var availableMins by remember { mutableIntStateOf(35) }
    val hydrationGlasses = life.glasses
    val p = LocalGoldyPalette.current
    val events = life.events
    var eventTitle by remember { mutableStateOf("") }
    var eventDate by remember { mutableStateOf("") }
    var eventType by remember { mutableStateOf("match") }
    var coachPlan by remember { mutableStateOf<AdaptiveGymResult?>(null) }
    var busy by remember { mutableStateOf(false) }

    Text("Your training week", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = p.text)

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = LocalGoldyPalette.current.accentBrush) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(ConsumerHelpers.WORKOUT_SPLITS[splitIndex], fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                Text("$completedThisWeek of ${profile.workoutDaysTarget} days this week", style = lifeNumbers, fontSize = 13.sp, color = p.muted)
                if (missedAdapted > 0) {
                    Text("Shifted $missedAdapted · Your next session stays ready.", style = lifeNumbers, fontSize = 12.sp, color = p.muted)
                }
            }
            GoldyGlassBadge(if (life.gymDoneToday) "Next up" else "Today")
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(20, 35, 50).forEach { m ->
                SelectPill("${m} min", availableMins == m, { availableMins = m }, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onFeedback(ledger.gym(done = false)) },
                enabled = !life.gymDoneToday && !life.gymMissedToday,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, p.border)
            ) {
                Text(if (life.gymMissedToday) "Shifted" else "Missed today", fontSize = 12.sp, color = p.text, fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = { onFeedback(ledger.gym(done = true)) },
                enabled = !life.gymDoneToday,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
            ) {
                Text(if (life.gymDoneToday) "Logged" else "Mark done", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                busy = true
                scope.launch {
                    val evSummary = events.joinToString("; ") { "${it.title} (${it.eventDate}, ${it.eventType})" }
                    val res = repo.getAdaptiveGymPlan(missedAdapted > 0, availableMins, evSummary, profile.roleAmbition, selectedLang.code)
                    coachPlan = res
                    res.audioBase64?.let { bridge.playBase64Wav(it) }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = LocalGoldyPalette.current.onInk)
            else Text("Build Today's Flexible Plan", fontWeight = FontWeight.Bold)
        }
    }

    coachPlan?.let { plan ->
        SmokedGlassCard(cornerRadius = 22.dp) {
            Text(plan.planTitle, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
            Text(plan.guiltFreeNote, fontSize = 12.sp, color = p.muted)
            Spacer(Modifier.height(6.dp))
            plan.exercises.forEach { ex ->
                Text("• $ex", fontSize = 13.sp, color = LocalGoldyPalette.current.text, lineHeight = 19.sp)
            }
            if (plan.eventTimeAdvice.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("Event timing: ${plan.eventTimeAdvice}", fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
            }
            if (plan.mealTip.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("Protein meal: ${plan.mealTip}", fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
            }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp) {
        Text("Daily hydration", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
        Text("$hydrationGlasses of 8 glasses today", style = lifeNumbers, fontSize = 13.sp, color = p.muted)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectPill("−1 glass", false, onClick = { onFeedback(ledger.water(-1)) })
            SelectPill("+1 glass", true, onClick = { onFeedback(ledger.water(1)) })
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { (hydrationGlasses / 8f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
            color = p.ink,
            trackColor = p.border
        )
    }

    // Upcoming Events & Time Manager
    SmokedGlassCard(cornerRadius = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
            Text("Upcoming events", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
        }
        Text("Add matches, exams, weddings, or shifts so your workouts adapt automatically.", fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
        Spacer(Modifier.height(8.dp))
        events.forEach { ev ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = LocalGoldyPalette.current.surfaceSubtle,
                border = BorderStroke(1.dp, LocalGoldyPalette.current.border)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(ev.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text, modifier = Modifier.weight(1f))
                        Text(ev.eventDate, fontSize = 11.sp, color = LocalGoldyPalette.current.ink)
                    }
                    Text(ev.adjustmentNote, fontSize = 11.sp, color = LocalGoldyPalette.current.muted, lineHeight = 16.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = eventTitle, onValueChange = { eventTitle = it.take(100) }, placeholder = { Text("Event name", maxLines = 1) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = eventDate, onValueChange = { eventDate = it.take(30) }, label = { Text("Date") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
            Button(
                onClick = {
                    if (eventTitle.isNotBlank()) {
                        val note = ConsumerHelpers.buildEventGymAdjustment(eventType, eventTitle.trim())
                        val event = UpcomingLifeEvent("ev-${events.size + 1}", eventTitle.trim(), eventDate.ifBlank { "Soon" }, eventType, note)
                        onFeedback(ledger.addEvent(event))
                        if (ledger.snapshot().events.firstOrNull() == event) {
                            bridge.scheduleLocalReminder(20_000 + events.size, "Training plan", "Open Gym to review your upcoming event.", 1)
                            eventTitle = ""
                            eventDate = ""
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
            ) { Text("Add", fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("match", "wedding", "exam", "travel", "shift").forEach { t ->
                SelectPill(t.replaceFirstChar { it.uppercase() }, eventType == t, { eventType = t })
            }
        }
    }
}

private fun formatInr(amount: Int): String {
    val s = amount.toString()
    if (s.length <= 3) return "₹$s"
    val last3 = s.takeLast(3)
    val rest = s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
    return "₹$rest,$last3"
}

@Composable
private fun SaveMoneySection(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var itemName by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var savedAmount by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("Amazon") }
    val p = LocalGoldyPalette.current
    val life = rememberLifeState()
    val ledger = LifeCommands.ledger
    val savedTotal = life.savedInr
    var advice by remember { mutableStateOf<SmartBuyAdviceResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val offers = life.offers

    Text("Monthly savings", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = p.text)

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = LocalGoldyPalette.current.hairlineBrush) {
        Text(formatInr(savedTotal), style = lifeNumbers, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.text)
        if (profile.monthlySavingsGoalInr > 0) {
            Text("Goal ${formatInr(profile.monthlySavingsGoalInr)}", style = lifeNumbers, fontSize = 13.sp, color = p.muted)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (savedTotal.toFloat() / profile.monthlySavingsGoalInr).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                color = p.ink, trackColor = p.border
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = savedAmount,
                onValueChange = { savedAmount = it.filter(Char::isDigit).take(9) },
                label = { Text("Saved (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = lifeFieldColors()
            )
            Button(
                onClick = {
                    val amount = savedAmount.toIntOrNull() ?: 0
                    onFeedback(ledger.savings(amount))
                    if (ledger.snapshot().savedInr > savedTotal) savedAmount = ""
                },
                enabled = (savedAmount.toIntOrNull() ?: 0) > 0,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
            ) { Text("Add", fontWeight = FontWeight.Bold) }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = LocalGoldyPalette.current.accentBrush) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.ShoppingBag, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
            Text("Before you buy", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = itemName, onValueChange = { itemName = it.take(100) }, label = { Text("Item") }, placeholder = { Text("e.g. Earbuds", maxLines = 1) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = priceText,
                onValueChange = { priceText = it.filter(Char::isDigit).take(9) },
                label = { Text("Online Price (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = lifeFieldColors()
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Amazon", "Flipkart", "Myntra", "Blinkit/Zepto", "Swiggy/Zomato").forEach { p ->
                SelectPill(p, platform == p, { platform = p })
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val queryItem = itemName.trim()
                val price = priceText.toIntOrNull() ?: return@Button
                busy = true
                scope.launch {
                    val res = repo.analyzeSmartBuy(queryItem, price, platform, profile.monthlySavingsGoalInr, selectedLang.code)
                    advice = res
                    res.audioBase64?.let { bridge.playBase64Wav(it) }
                    busy = false
                }
            },
            enabled = !busy && itemName.isNotBlank() && (priceText.toIntOrNull() ?: 0) > 0,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = LocalGoldyPalette.current.onInk)
            else Text("Compare prices", fontWeight = FontWeight.Bold)
        }
    }

    advice?.let { res ->
        val badgeColor = when {
            res.verdictBadge.contains("Skip", true) -> LocalGoldyPalette.current.danger
            else -> LocalGoldyPalette.current.ink
        }
        SmokedGlassCard(cornerRadius = 22.dp, emphasized = true) {
            GoldyGlassBadge(res.verdictBadge, badgeColor)
            Spacer(Modifier.height(8.dp))
            Text(res.verdictReason, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = LocalGoldyPalette.current.text)
            Spacer(Modifier.height(8.dp))
            Text("Better choice: ${res.betterAlternative}", fontSize = 12.sp, color = LocalGoldyPalette.current.muted, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text("Platform check: ${res.platformComparison}", fontSize = 12.sp, color = LocalGoldyPalette.current.muted, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Storefront, null, tint = p.ink, modifier = Modifier.size(16.dp))
                Text(res.offlineMarketAdvice, fontSize = 12.sp, color = p.muted, lineHeight = 17.sp, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val skipped = OfferReminderItem("of-${offers.size + 1}", res.itemName, res.onlinePriceInr, res.recommendedTargetInr, "Skipped · saved ₹${res.onlinePriceInr}", true)
                        onFeedback(ledger.savings(res.onlinePriceInr, skipped))
                        if (ledger.snapshot().offers.firstOrNull() == skipped) advice = null
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                ) { Text("Skip & Save ₹", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        val offer = OfferReminderItem("of-${offers.size + 1}", res.itemName, res.onlinePriceInr, res.recommendedTargetInr, res.offlineMarketAdvice, false)
                        onFeedback(ledger.addOffer(offer))
                        if (ledger.snapshot().offers.firstOrNull() == offer) {
                            val plan = ReminderSlot.TomorrowReview.plan()
                            bridge.scheduleLocalReminder(30_000 + offers.size, "Price watch", "Open Save to check the price again.", plan.delayMinutes)
                            onFeedback("Price reminder · ${plan.label}")
                            advice = null
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, LocalGoldyPalette.current.ink)
                ) { Text("Remind me", fontSize = 12.sp, color = p.ink, fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Alarm, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
            Text("Price watch", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
        }
        Spacer(Modifier.height(8.dp))
        if (offers.isEmpty()) Text("Items you skip or save for later appear here.", fontSize = 13.sp, color = p.muted)
        offers.forEach { of ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = LocalGoldyPalette.current.surfaceSubtle,
                border = BorderStroke(1.dp, p.border)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(of.itemName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text, modifier = Modifier.weight(1f))
                        GoldyGlassBadge(if (of.savedFromImpulse) "Skipped" else "Alert ${formatInr(of.targetPriceInr)}")
                    }
                    Text(of.channelNote, fontSize = 11.sp, color = LocalGoldyPalette.current.muted, lineHeight = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun LearnSkillsSection(
    profile: UserOnboardingProfile,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val tracks = remember { listOf("Video Editing", "AI & Machine Learning", "Coding & Apps", "Finance & Markets", "Law & Argumentation") }
    var selectedTrack by remember {
        mutableStateOf(
            when {
                profile.roleAmbition.contains("Video", true) -> "Video Editing"
                profile.roleAmbition.contains("AI", true) || profile.roleAmbition.contains("Scientist", true) -> "AI & Machine Learning"
                profile.roleAmbition.contains("Finance", true) -> "Finance & Markets"
                profile.roleAmbition.contains("Lawyer", true) -> "Law & Argumentation"
                else -> "Video Editing"
            }
        )
    }
    val completedIds = rememberLifeState().lessons
    val lessons = remember(selectedTrack) { ConsumerHelpers.CURATED_SKILL_LESSONS.filter { it.track == selectedTrack } }

    Text("Skills", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
    Text("${completedIds.size} of ${ConsumerHelpers.CURATED_SKILL_LESSONS.size} lessons completed", style = lifeNumbers, fontSize = 13.sp, color = LocalGoldyPalette.current.muted)

    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tracks.forEach { tr -> SelectPill(tr, selectedTrack == tr, { selectedTrack = tr }) }
    }

    lessons.forEach { lesson ->
        val done = completedIds.contains(lesson.id)
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (done) "Reopen lesson" else "Mark lesson complete",
                    tint = if (done) LocalGoldyPalette.current.ink else LocalGoldyPalette.current.muted,
                    modifier = Modifier.size(48.dp).goldyClick {
                        onFeedback(LifeCommands.ledger.toggleLesson(lesson.id))
                    }.padding(12.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        lesson.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = LocalGoldyPalette.current.text,
                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None
                    )
                    Text("${lesson.provider} · ${lesson.duration}", fontSize = 11.sp, color = LocalGoldyPalette.current.muted)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { bridge.openExternalUrl(lesson.url) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        val plan = ReminderSlot.TomorrowReview.plan()
                        val index = ConsumerHelpers.CURATED_SKILL_LESSONS.indexOf(lesson)
                        bridge.scheduleLocalReminder(40_000 + index, "Study reminder", "Continue ${lesson.title}.", plan.delayMinutes)
                        onFeedback("Study reminder · ${plan.label}")
                    },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, LocalGoldyPalette.current.border)
                ) {
                    Icon(Icons.Rounded.Alarm, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Remind", fontSize = 12.sp, color = LocalGoldyPalette.current.text)
                }
            }
        }
    }
}

@Composable
private fun FocusAndGoalsSection(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var timerRunning by remember { mutableStateOf(false) }
    var remainingSecs by remember { mutableIntStateOf(25 * 60) }
    var sessionMinutes by remember { mutableIntStateOf(25) }
    val ledger = LifeCommands.ledger
    val life = rememberLifeState()
    val tasks = life.tasks
    var newTask by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(profile.roleAmbition.ifBlank { "Footballer / Athlete" }) }
    var nextStepResult by remember { mutableStateOf<RoleGoalNextStepResult?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(timerRunning) {
        while (timerRunning && remainingSecs > 0) {
            delay(1000)
            remainingSecs -= 1
            if (remainingSecs % 60 == 0) ledger.completeMinute()
        }
        if (remainingSecs == 0 && timerRunning) {
            timerRunning = false
            onFeedback("Focus block complete! Great discipline.")
        }
    }

    val mins = remainingSecs / 60
    val secs = remainingSecs % 60
    val timeLabel = "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"

    Text("Focus", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
    Text("${life.focusMinutes} minutes today · ${tasks.count { it.isDone }} of ${tasks.size} tasks done", style = lifeNumbers, fontSize = 13.sp, color = LocalGoldyPalette.current.muted)

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = LocalGoldyPalette.current.accentBrush) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(timeLabel, style = lifeNumbers, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(25, 45).forEach { duration ->
                    SelectPill("${duration}m", sessionMinutes == duration, onClick = {
                        sessionMinutes = duration
                        remainingSecs = duration * 60
                        timerRunning = false
                    })
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (remainingSecs == 0) remainingSecs = sessionMinutes * 60
                timerRunning = !timerRunning
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = LocalGoldyPalette.current.ink,
                contentColor = LocalGoldyPalette.current.onInk
            )
        ) {
            Icon(Icons.Rounded.Timer, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(when {
                timerRunning -> "Pause"
                remainingSecs in 1 until sessionMinutes * 60 -> "Resume"
                else -> "Start focus"
            }, fontWeight = FontWeight.Bold)
        }
    }

    // Interactive Kinetic Monochrome Breathing Halo
    MonochromeBreathingHalo()

    // Everyday Work Checklist
    SmokedGlassCard(cornerRadius = 22.dp) {
        Text("My tasks", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
        Spacer(Modifier.height(8.dp))
        if (tasks.isEmpty()) {
            Text("Say “Add task buy groceries” or type below.", fontSize = 13.sp, color = LocalGoldyPalette.current.muted)
        }
        tasks.forEach { task ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .goldyClick { onFeedback(ledger.toggleTask(task.id)) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (task.isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    if (task.isDone) "Completed" else "Pending",
                    tint = if (task.isDone) LocalGoldyPalette.current.ink else LocalGoldyPalette.current.muted,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    task.title,
                    fontSize = 13.sp,
                    color = if (task.isDone) LocalGoldyPalette.current.muted else LocalGoldyPalette.current.text,
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Rounded.Delete,
                    "Remove ${task.title}",
                    tint = LocalGoldyPalette.current.muted,
                    modifier = Modifier.size(48.dp).goldyClick { onFeedback(ledger.removeTask(task.id)) }.padding(14.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newTask,
                onValueChange = { newTask = it.take(120) },
                placeholder = { Text("New task", maxLines = 1) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = lifeFieldColors()
            )
            Button(
                onClick = {
                    onFeedback(ledger.addTask(newTask))
                    if (ledger.snapshot().tasks.size > tasks.size) newTask = ""
                },
                enabled = newTask.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
            ) { Icon(Icons.Rounded.Add, "Add task") }
        }
    }

    // Role-Model Next Step Coach
    SmokedGlassCard(cornerRadius = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.AutoMirrored.Rounded.TrendingUp, null, tint = LocalGoldyPalette.current.ink, modifier = Modifier.size(18.dp))
            Text("What Should I Do Next?", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.text)
        }
        Text("Get concrete next steps tailored to how top performers in your chosen path train daily.", fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Footballer / Athlete", "Scientist", "Lawyer", "Finance", "AI & ML", "Video Editor").forEach { role ->
                SelectPill(role, selectedRole == role, { selectedRole = role })
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                busy = true
                scope.launch {
                    val pending = tasks.filter { !it.isDone }.joinToString(", ") { it.title }
                    val res = repo.getRoleGoalNextAction(selectedRole, "Build mastery steadily", pending, selectedLang.code)
                    nextStepResult = res
                    res.audioBase64?.let { bridge.playBase64Wav(it) }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LocalGoldyPalette.current.ink, contentColor = LocalGoldyPalette.current.onInk)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = LocalGoldyPalette.current.onInk)
            else Text("Tell Me My Next Step", fontWeight = FontWeight.Bold)
        }
        nextStepResult?.let { res ->
            Spacer(Modifier.height(8.dp))
            Text(res.immediateNextStep, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = LocalGoldyPalette.current.ink)
            Spacer(Modifier.height(4.dp))
            Text(res.whyRoleModelsDoThis, fontSize = 12.sp, color = LocalGoldyPalette.current.muted)
            Spacer(Modifier.height(6.dp))
            res.threeMicroActions.forEachIndexed { i, act ->
                Text("${i + 1}. $act", fontSize = 12.sp, color = LocalGoldyPalette.current.text, lineHeight = 18.sp)
            }
        }
    }
}
