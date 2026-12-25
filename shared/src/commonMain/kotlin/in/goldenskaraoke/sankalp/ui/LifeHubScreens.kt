package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.model.AdaptiveGymResult
import `in`.goldenskaraoke.sankalp.model.BookItem
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.FocusTaskItem
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.OfferReminderItem
import `in`.goldenskaraoke.sankalp.model.RoleGoalNextStepResult
import `in`.goldenskaraoke.sankalp.model.SkillLesson
import `in`.goldenskaraoke.sankalp.model.SmartBuyAdviceResult
import `in`.goldenskaraoke.sankalp.model.UpcomingLifeEvent
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun lifeFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GoldyTokens.AuraCyan,
    unfocusedBorderColor = GoldyTokens.HairlineBorder,
    focusedTextColor = GoldyTokens.TextPrimary,
    unfocusedTextColor = GoldyTokens.TextPrimary,
    focusedLabelColor = GoldyTokens.AuraCyan,
    unfocusedLabelColor = GoldyTokens.TextMuted,
    cursorColor = GoldyTokens.AuraCyan,
    focusedContainerColor = Color(0x550E1320),
    unfocusedContainerColor = Color(0x330E1320)
)

@Composable
fun LifeHubScreen(
    initialSection: String,
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    legacyRepo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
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
    var activeSection by remember(initialSection) { mutableStateOf(initialSection.ifBlank { "gym" }) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sections.forEach { (id, label) ->
                SelectPill(
                    label = label,
                    selected = activeSection == id,
                    onClick = { activeSection = id }
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
    val books = remember { mutableStateListOf(*ConsumerHelpers.DEFAULT_BOOKS.toTypedArray()) }
    var newTitle by remember { mutableStateOf("") }
    var hardWord by remember { mutableStateOf("compound") }
    var sentence by remember { mutableStateOf("Good habits compound over time when you show up even on imperfect days.") }
    var meaningResult by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Text("Read More Books", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
    Text("Read a few pages a day, understand tough sentences aloud, and save what matters.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

    books.forEachIndexed { idx, book ->
        val progress = (book.currentPage.toFloat() / book.totalPages.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(book.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                    Text("${book.author} · Reminder ${book.reminderTime}", fontSize = 12.sp, color = GoldyTokens.TextMuted)
                }
                GoldyGlassBadge("${book.currentPage}/${book.totalPages}p", GoldyTokens.AuraCyan)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                color = GoldyTokens.AuraCyan,
                trackColor = Color(0x33F8FAFC)
            )
            if (book.takeaway.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("Key takeaway: ${book.takeaway}", fontSize = 12.sp, color = GoldyTokens.TextMuted, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectPill("+10 pages", false, onClick = {
                    books[idx] = book.copy(currentPage = (book.currentPage + 10).coerceAtMost(book.totalPages))
                    onFeedback("Saved progress on ${book.title}.")
                })
                SelectPill("Remind Me", false, onClick = {
                    bridge.scheduleLocalReminder(101 + idx, "Reading Time", "Read 10 calm pages of ${book.title}.", 1)
                    onFeedback("Reading reminder set for ${book.title}.")
                })
            }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp) {
        Text("Add a Book", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newTitle,
                onValueChange = { newTitle = it },
                placeholder = { Text("Book title") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = lifeFieldColors()
            )
            Button(
                onClick = {
                    if (newTitle.isNotBlank()) {
                        books.add(0, BookItem("bk-${books.size + 1}", newTitle.trim(), "Personal List", 0, 220, "", "21:30"))
                        newTitle = ""
                        onFeedback("Book added to your reading shelf.")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
            ) {
                Icon(Icons.Rounded.Add, null)
            }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.MenuBook, null, tint = GoldyTokens.AuraIndigo, modifier = Modifier.size(18.dp))
            Text("Explain Any Hard Word Aloud", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = hardWord, onValueChange = { hardWord = it }, label = { Text("Hard word") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = sentence, onValueChange = { sentence = it }, label = { Text("Sentence from your book") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(10.dp))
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
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraIndigo, contentColor = Color.White)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = Color.White)
            else Text("Explain in ${selectedLang.nativeName}", fontWeight = FontWeight.Bold)
        }
        if (meaningResult != null) {
            Spacer(Modifier.height(8.dp))
            Text(meaningResult!!, fontSize = 13.sp, lineHeight = 19.sp, color = GoldyTokens.TextPrimary)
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
    var splitIndex by remember { mutableIntStateOf(0) }
    var completedThisWeek by remember { mutableIntStateOf(2) }
    var missedAdapted by remember { mutableIntStateOf(0) }
    var availableMins by remember { mutableIntStateOf(35) }
    val events = remember { mutableStateListOf(*ConsumerHelpers.DEFAULT_EVENTS.toTypedArray()) }
    var eventTitle by remember { mutableStateOf("") }
    var eventDate by remember { mutableStateOf("2027-01-04") }
    var eventType by remember { mutableStateOf("match") }
    var coachPlan by remember { mutableStateOf<AdaptiveGymResult?>(null) }
    var busy by remember { mutableStateOf(false) }

    Text("Hit the Gym — Flexible & Forgiving", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
    Text("Same time every day isn't realistic. If you miss a day, nothing breaks — Goldy shifts your week cleanly.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Up Next: ${ConsumerHelpers.WORKOUT_SPLITS[splitIndex]}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                Text("$completedThisWeek of ${profile.workoutDaysTarget} flexible sessions done this week", fontSize = 12.sp, color = GoldyTokens.PrismEmerald)
                if (missedAdapted > 0) {
                    Text("$missedAdapted missed day(s) smoothly shifted — zero streak loss", fontSize = 11.sp, color = GoldyTokens.AuraGold)
                }
            }
            GoldyGlassBadge("${availableMins}m", GoldyTokens.PrismEmerald)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(20, 35, 50).forEach { m ->
                SelectPill("${m} min", availableMins == m, { availableMins = m }, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    val (ns, nm) = ConsumerHelpers.adaptGymAfterMissedDay(splitIndex, completedThisWeek, missedAdapted)
                    splitIndex = ns
                    missedAdapted = nm
                    onFeedback("Totally fine! Your workout stays ready whenever you are.")
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, GoldyTokens.AuraGold)
            ) {
                Text("Missed Today", fontSize = 12.sp, color = GoldyTokens.AuraGold, fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = {
                    completedThisWeek += 1
                    splitIndex = (splitIndex + 1) % ConsumerHelpers.WORKOUT_SPLITS.size
                    onFeedback("Awesome! Session logged — keep the momentum.")
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
            ) {
                Text("Mark Done", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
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
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = GoldyTokens.ObsidianBg)
            else Text("Build Today's Flexible Plan", fontWeight = FontWeight.Bold)
        }
    }

    coachPlan?.let { plan ->
        SmokedGlassCard(cornerRadius = 22.dp) {
            Text(plan.planTitle, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            Text(plan.guiltFreeNote, fontSize = 12.sp, color = GoldyTokens.PrismEmerald)
            Spacer(Modifier.height(6.dp))
            plan.exercises.forEach { ex ->
                Text("• $ex", fontSize = 13.sp, color = GoldyTokens.TextPrimary, lineHeight = 19.sp)
            }
            if (plan.eventTimeAdvice.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("Event timing: ${plan.eventTimeAdvice}", fontSize = 12.sp, color = GoldyTokens.AuraGold)
            }
            if (plan.mealTip.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("Protein meal: ${plan.mealTip}", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            }
        }
    }

    // Upcoming Events & Time Manager
    SmokedGlassCard(cornerRadius = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
            Text("Upcoming Events & Time Manager", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Text("Add matches, exams, weddings, or shifts so your workouts adapt automatically.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
        Spacer(Modifier.height(8.dp))
        events.forEach { ev ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color(0x55141B2D),
                border = BorderStroke(1.dp, GoldyTokens.HairlineBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(ev.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary, modifier = Modifier.weight(1f))
                        Text(ev.eventDate, fontSize = 11.sp, color = GoldyTokens.AuraCyan)
                    }
                    Text(ev.adjustmentNote, fontSize = 11.sp, color = GoldyTokens.TextMuted, lineHeight = 16.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(value = eventTitle, onValueChange = { eventTitle = it }, placeholder = { Text("e.g. Marathon / Exam Week / Wedding") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = eventDate, onValueChange = { eventDate = it }, label = { Text("Date") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
            Button(
                onClick = {
                    if (eventTitle.isNotBlank()) {
                        val note = ConsumerHelpers.buildEventGymAdjustment(eventType, eventTitle.trim())
                        events.add(0, UpcomingLifeEvent("ev-${events.size + 1}", eventTitle.trim(), eventDate.ifBlank { "Soon" }, eventType, note))
                        bridge.scheduleLocalReminder(201 + events.size, "Upcoming Event Adjusted", note, 1)
                        eventTitle = ""
                        onFeedback("Event added — workout time adapted automatically.")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraGold, contentColor = GoldyTokens.ObsidianBg)
            ) { Text("Add", fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
    var priceText by remember { mutableStateOf("2499") }
    var platform by remember { mutableStateOf("Amazon") }
    var savedTotal by remember { mutableIntStateOf(2199) }
    var advice by remember { mutableStateOf<SmartBuyAdviceResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val offers = remember { mutableStateListOf(*ConsumerHelpers.DEFAULT_OFFERS.toTypedArray()) }

    Text("Save More Money", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
    Text("Stop impulse buys, check real discounts across apps, compare offline local markets, and set offer reminders.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.HairlineRimBrush) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Saved From Impulse Buys", fontSize = 12.sp, color = GoldyTokens.TextMuted)
                Text(formatInr(savedTotal), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.PrismEmerald)
            }
            GoldyGlassBadge("Goal ${formatInr(profile.monthlySavingsGoalInr)}/mo", GoldyTokens.AuraGold)
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.ShoppingBag, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
            Text("Before You Buy — Ask Goldy", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = itemName, onValueChange = { itemName = it }, label = { Text("Item you're thinking of buying") }, placeholder = { Text("e.g. Earbuds, Sneakers, Swiggy") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = lifeFieldColors())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = priceText,
                onValueChange = { priceText = it.filter { c -> c.isDigit() } },
                label = { Text("Online Price (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = lifeFieldColors()
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Amazon", "Flipkart", "Myntra", "Blinkit/Zepto", "Swiggy/Zomato").forEach { p ->
                SelectPill(p, platform == p, { platform = p })
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val queryItem = itemName.trim().ifBlank { "Wireless Earbuds" }
                val price = priceText.toIntOrNull()?.coerceAtLeast(50) ?: 1999
                busy = true
                scope.launch {
                    val res = repo.analyzeSmartBuy(queryItem, price, platform, profile.monthlySavingsGoalInr, selectedLang.code)
                    advice = res
                    res.audioBase64?.let { bridge.playBase64Wav(it) }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraGold, contentColor = GoldyTokens.ObsidianBg)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = GoldyTokens.ObsidianBg)
            else Text("Check Discount vs Offline Market", fontWeight = FontWeight.Bold)
        }
    }

    advice?.let { res ->
        val badgeColor = when {
            res.verdictBadge.contains("Skip", true) -> GoldyTokens.AuraCoral
            res.verdictBadge.contains("Offline", true) -> GoldyTokens.AuraGold
            res.verdictBadge.contains("Good", true) -> GoldyTokens.PrismEmerald
            else -> GoldyTokens.AuraCyan
        }
        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(badgeColor, GoldyTokens.AuraIndigo))) {
            GoldyGlassBadge(res.verdictBadge, badgeColor)
            Spacer(Modifier.height(8.dp))
            Text(res.verdictReason, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text("Better choice: ${res.betterAlternative}", fontSize = 12.sp, color = GoldyTokens.TextMuted, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text("Platform check: ${res.platformComparison}", fontSize = 12.sp, color = GoldyTokens.TextMuted, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Storefront, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(16.dp))
                Text("Offline market: ${res.offlineMarketAdvice}", fontSize = 12.sp, color = GoldyTokens.AuraGold, lineHeight = 17.sp, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        savedTotal += res.onlinePriceInr
                        offers.add(0, OfferReminderItem("of-${offers.size + 1}", res.itemName, res.onlinePriceInr, res.recommendedTargetInr, "Skipped impulse — saved ₹${res.onlinePriceInr}", true))
                        onFeedback("Nice save! Added ₹${res.onlinePriceInr} to your savings.")
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
                ) { Text("Skip & Save ₹", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        offers.add(0, OfferReminderItem("of-${offers.size + 1}", res.itemName, res.onlinePriceInr, res.recommendedTargetInr, res.offlineMarketAdvice, false))
                        bridge.scheduleLocalReminder(301 + offers.size, "Price Drop Watch", "Wait for ${res.itemName} near ₹${res.recommendedTargetInr}.", 1)
                        onFeedback("Offer reminder set for ₹${res.recommendedTargetInr}.")
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.AuraCyan)
                ) { Text("Offer Reminder", fontSize = 12.sp, color = GoldyTokens.AuraCyan, fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    SmokedGlassCard(cornerRadius = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Alarm, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
            Text("Price-Drop & Offer Reminders", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Spacer(Modifier.height(8.dp))
        offers.forEach { of ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color(0x55141B2D),
                border = BorderStroke(1.dp, if (of.savedFromImpulse) GoldyTokens.PrismEmerald.copy(alpha = 0.45f) else GoldyTokens.HairlineBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(of.itemName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary, modifier = Modifier.weight(1f))
                        GoldyGlassBadge("Alert ${formatInr(of.targetPriceInr)}", if (of.savedFromImpulse) GoldyTokens.PrismEmerald else GoldyTokens.AuraGold)
                    }
                    Text(of.channelNote, fontSize = 11.sp, color = GoldyTokens.TextMuted, lineHeight = 16.sp)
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
    val completedIds = remember { mutableStateListOf<String>() }
    val lessons = remember(selectedTrack) { ConsumerHelpers.CURATED_SKILL_LESSONS.filter { it.track == selectedTrack } }

    Text("Learn a New Skill", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
    Text("Direct free courses & tutorials with study reminders so you actually finish what you start.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tracks.forEach { tr -> SelectPill(tr, selectedTrack == tr, { selectedTrack = tr }) }
    }

    lessons.forEachIndexed { idx, lesson ->
        val done = completedIds.contains(lesson.id)
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = "Mark lesson complete",
                    tint = if (done) GoldyTokens.PrismEmerald else GoldyTokens.TextSubtle,
                    modifier = Modifier.size(24.dp).clickable {
                        if (done) completedIds.remove(lesson.id) else completedIds.add(lesson.id)
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        lesson.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = GoldyTokens.TextPrimary,
                        textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None
                    )
                    Text("${lesson.provider} · ${lesson.duration}", fontSize = 11.sp, color = GoldyTokens.TextMuted)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { bridge.openExternalUrl(lesson.url) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
                ) {
                    Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Lesson", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        bridge.scheduleLocalReminder(401 + idx, "Study Reminder · $selectedTrack", "25 mins on: ${lesson.title}", 1)
                        onFeedback("Daily study reminder set for ${lesson.title}.")
                    },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                ) {
                    Icon(Icons.Rounded.Alarm, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Remind", fontSize = 12.sp, color = GoldyTokens.TextPrimary)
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
    var savedScreenMins by remember { mutableIntStateOf(45) }
    val tasks = remember { mutableStateListOf(*ConsumerHelpers.DEFAULT_TASKS.toTypedArray()) }
    var newTask by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(profile.roleAmbition.ifBlank { "Footballer / Athlete" }) }
    var nextStepResult by remember { mutableStateOf<RoleGoalNextStepResult?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(timerRunning) {
        while (timerRunning && remainingSecs > 0) {
            delay(1000)
            remainingSecs -= 1
            if (remainingSecs % 60 == 0) savedScreenMins += 1
        }
        if (remainingSecs == 0 && timerRunning) {
            timerRunning = false
            onFeedback("Focus block complete! Great discipline.")
        }
    }

    val mins = remainingSecs / 60
    val secs = remainingSecs % 60
    val timeLabel = "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"

    Text("Stop Procrastinating", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
    Text("Protect your screen time, work through today's list, and always know the exact next step for your goal.", fontSize = 13.sp, color = GoldyTokens.TextMuted)

    SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Focus Session", fontSize = 12.sp, color = GoldyTokens.TextMuted)
                Text(timeLabel, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            }
            Column(horizontalAlignment = Alignment.End) {
                GoldyGlassBadge("${savedScreenMins}m screen time saved", GoldyTokens.PrismEmerald)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SelectPill("25m", remainingSecs in 1..1500 && !timerRunning, onClick = { remainingSecs = 25 * 60; timerRunning = false })
                    SelectPill("45m", remainingSecs > 1500 && !timerRunning, onClick = { remainingSecs = 45 * 60; timerRunning = false })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { timerRunning = !timerRunning },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (timerRunning) GoldyTokens.AuraGold else GoldyTokens.AuraCyan,
                contentColor = GoldyTokens.ObsidianBg
            )
        ) {
            Icon(Icons.Rounded.Timer, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (timerRunning) "Pause Focus Timer" else "Start Focus Block", fontWeight = FontWeight.Bold)
        }
    }

    // Role-Model Next Step Coach
    SmokedGlassCard(cornerRadius = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.TrendingUp, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
            Text("What Should I Do Next?", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Text("Get concrete next steps tailored to how top performers in your chosen path train daily.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Footballer / Athlete", "Scientist", "Lawyer", "Finance", "AI & ML", "Video Editor").forEach { role ->
                SelectPill(role, selectedRole == role, { selectedRole = role })
            }
        }
        Spacer(Modifier.height(10.dp))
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
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraIndigo, contentColor = Color.White)
        ) {
            if (busy) FourPetalThinkingSpinner(size = 18.dp, color = Color.White)
            else Text("Tell Me My Next Step", fontWeight = FontWeight.Bold)
        }
        nextStepResult?.let { res ->
            Spacer(Modifier.height(10.dp))
            Text(res.immediateNextStep, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraCyan)
            Spacer(Modifier.height(4.dp))
            Text(res.whyRoleModelsDoThis, fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(6.dp))
            res.threeMicroActions.forEachIndexed { i, act ->
                Text("${i + 1}. $act", fontSize = 12.sp, color = GoldyTokens.TextPrimary, lineHeight = 18.sp)
            }
        }
    }

    // Everyday Work Checklist
    SmokedGlassCard(cornerRadius = 22.dp) {
        Text("Everyday Work List", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        Spacer(Modifier.height(8.dp))
        tasks.forEachIndexed { idx, task ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { tasks[idx] = task.copy(isDone = !task.isDone) }
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    if (task.isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    null,
                    tint = if (task.isDone) GoldyTokens.PrismEmerald else GoldyTokens.TextSubtle,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    task.title,
                    fontSize = 13.sp,
                    color = if (task.isDone) GoldyTokens.TextSubtle else GoldyTokens.TextPrimary,
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
                    modifier = Modifier.weight(1f)
                )
                Text("${task.estMinutes}m", fontSize = 11.sp, color = GoldyTokens.TextMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newTask,
                onValueChange = { newTask = it },
                placeholder = { Text("Add today's task") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = lifeFieldColors()
            )
            Button(
                onClick = {
                    if (newTask.isNotBlank()) {
                        tasks.add(0, FocusTaskItem("tk-${tasks.size + 1}", newTask.trim(), 20, false))
                        newTask = ""
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
            ) { Icon(Icons.Rounded.Add, null) }
        }
    }
}
