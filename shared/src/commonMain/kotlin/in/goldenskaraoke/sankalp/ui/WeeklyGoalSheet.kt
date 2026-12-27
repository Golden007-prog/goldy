package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.GoalReply
import `in`.goldenskaraoke.sankalp.network.GoalStarterApi
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.*
import kotlinx.datetime.*

private data class SaveResult(val week: SavedWeek?)

@Composable
internal fun GoalEntry(bridge: PlatformBridge, open: (String) -> Unit) {
    val p = LocalGoldyPalette.current
    val revision by GoalStarter.revision.collectAsState()
    val owner = bridge.getLocalPref("auth_user_id")
    val weeks = remember(owner, revision) { WeekStore(bridge::getLocalPref, bridge::setLocalPref).all(owner) }
    val today = lifeToday()
    val next = weeks.mapNotNull { w -> w.next(today)?.let { d -> w to d } }
        .minByOrNull { (w,d) -> w.date(d.day).toString() + w.plan.settings.preferredTime }
    val first = weeks.isEmpty()
    Surface(color = p.ink, contentColor = p.onInk, shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            .cursorTarget(`in`.goldenskaraoke.sankalp.brain.CursorLabel.GoalSetup, first) { open("sheet:goal_setup"); true }
            .goldyClick {
            open(if (first) "sheet:goal_setup" else "sheet:week")
        }) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when {
                    first -> "Set up a goal with AI"
                    next == null -> "Review your week"
                    else -> "${next.first.plan.area.label} · ${next.first.date(next.second.day).label(today)} · ${next.first.plan.settings.preferredTime}"
                }, color = p.onInk, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 23.sp)
                Text(when {
                    first -> "Say what you’d like to change. Get a week you can edit."
                    next != null -> next.second.task
                    else -> "Check your progress or plan another week."
                }, fontSize = 15.sp, lineHeight = 21.sp, color = p.onInk)
            }
            Icon(Icons.Rounded.ArrowForward, null, tint = p.onInk)
        }
    }
}

private fun LocalDate.label(today: LocalDate) = when (this) {
    today -> "Today"
    today.plus(1, DateTimeUnit.DAY) -> "Tomorrow"
    else -> "${dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} $dayOfMonth"
}

@Composable
private fun ChoiceStrip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun WeekButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk,
            disabledContainerColor = p.surfaceSubtle, disabledContentColor = p.muted)) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun WeekHint(text: String) {
    Text(text, fontSize = 15.sp, lineHeight = 21.sp, color = LocalGoldyPalette.current.muted)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeeklyGoalSheet(
    bridge: PlatformBridge, repo: ConsumerRepository, locale: String, profile: UserOnboardingProfile,
    setup: Boolean, seed: String, initial: ActivityWeek? = null, study: Boolean = false, signIn: (String) -> Unit, onTargets: (UserOnboardingProfile) -> Unit, close: () -> Unit, navigate: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
    val owner = remember { bridge.getLocalPref("auth_user_id") }
    val store = remember { WeekStore(bridge::getLocalPref, bridge::setLocalPref) }
    val reminders = remember { WeekReminders({ bridge.getLocalPref("auth_user_id") },
        bridge::cancelGoalReminder, bridge::scheduleGoalReminder) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val revision by GoalStarter.revision.collectAsState()
    val saved = remember(revision, owner) { store.all(owner) }
    val studyArea = remember { if (study) listOf(GoalArea.Focus, GoalArea.Skills).firstOrNull { area ->
        saved.any { it.plan.area == area }
    } else null }
    val suggestStudy = study && studyArea == null
    var selected by remember { mutableStateOf(studyArea ?: saved.firstOrNull()?.plan?.area) }
    val current = saved.firstOrNull { it.plan.area == selected } ?: saved.firstOrNull()
    var adding by remember { mutableStateOf(setup || suggestStudy || saved.isEmpty()) }
    val ready = remember(initial, owner) {
        initial?.preview(readingGoal = LifeCommands.ledger.snapshot().readingGoal, savingsTarget = profile.monthlySavingsGoalInr)
    }
    var text by remember { mutableStateOf(if (initial != null && ready != null) initial.suggestion(ready) else if (suggestStudy) GoalArea.Focus.seed else seed) }
    var category by remember { mutableStateOf(if (suggestStudy) GoalArea.Focus else initial?.area) }
    val suggested = category ?: GoalStarter.suggest(text)
    var preview by remember { mutableStateOf(ready) }
    var alerts by remember { mutableStateOf(false) }
    var updateTargets by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf(if (suggestStudy) "No study week saved yet. Here’s an example to edit." else "") }
    var request by remember { mutableStateOf<Job?>(null) }
    var recording by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var deletion by remember { mutableStateOf(false) }
    val busy = recording || request != null || saving
    val scroll = rememberScrollState()
    val plan = preview
    val today = lifeToday()

    fun account() = owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id")
    fun leave() {
        if (saving) return
        request?.cancel()
        bridge.stopAudio()
        close()
    }

    fun back() {
        if (busy) return
        message = ""
        when {
            plan != null -> preview = null
            adding && saved.isNotEmpty() -> adding = false
            else -> leave()
        }
    }

    fun draft() {
        if (busy) return
        focus.clearFocus()
        if (text.trim().length < 3) {
            message = "Describe your goal or try an example below."
            return
        }
        if (!WeeklyGoals.safe(text.trim())) {
            message = GoalStarterApi.PRIVATE
            return
        }
        message = ""
        request = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = repo.draftGoal(bridge, owner, text, locale, category)
                ensureActive()
                if (!account()) return@launch
                when (result) {
                    is GoalReply.Draft -> {
                        preview = result.plan
                        updateTargets = false
                        alerts = false
                    }
                    is GoalReply.Error -> message = result.message
                }
            } finally { if (isActive) request = null }
        }
        request?.start()
    }

    fun save(next: SavedWeek?, old: SavedWeek?, withAlerts: Boolean, targets: Boolean = false) {
        if (busy || !account() || next?.valid() == false) return
        val area = next?.plan?.area ?: old?.plan?.area ?: return
        saving = true
        deletion = false
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default + NonCancellable) {
                    if (!account() || store.read(owner, area) != old) return@withContext null
                    val success = if (next == null) store.forget(owner, area) else store.save(owner, next.copy(alerts = emptySet()))
                    if (!success) return@withContext null
                    val updated = reminders.apply(owner, old, next, withAlerts)
                    if (updated != null && !store.save(owner, updated)) {
                        reminders.apply(owner, updated, null, false)
                        return@withContext null
                    }
                    GoalStarter.revision.value++
                    SaveResult(updated)
                }
                if (!account()) return@launch
                if (result == null) {
                    message = "This plan changed. Close it and reopen your week."
                    return@launch
                }
                val stored = result.week
                val notes = mutableListOf<String>()
                if (targets && stored != null) {
                    val ledger = LifeCommands.ledger
                    val settings = stored.plan.settings
                    when (area) {
                        GoalArea.Books -> notes.add(ledger.setReadingGoal(settings.pagesPerDay))
                        GoalArea.Gym -> notes.add(ledger.chooseWorkout(settings.minutesPerDay))
                        GoalArea.Focus -> notes.add(ledger.chooseDuration(settings.minutesPerDay))
                        else -> Unit
                    }
                    val updated = stored.plan.updatedProfile(profile)
                    if (updated != profile) onTargets(updated)
                }
                if (withAlerts && stored != null) {
                    val remaining = stored.plan.activeCount - stored.done.size
                    notes.add(if (stored.alerts.size < remaining) "${stored.alerts.size} reminders set. Check the time and notification access."
                        else "${stored.alerts.size} reminders set.")
                }
                selected = area
                preview = null
                text = ""
                category = null
                adding = stored == null && saved.size <= 1
                message = (listOf(if (stored == null) "Plan removed." else "Saved on this phone.") + notes).joinToString(" ")
            } finally { saving = false }
        }
    }

    LaunchedEffect(adding, plan?.goal, current?.plan?.goal) { scroll.scrollTo(0) }
    DisposableEffect(Unit) { onDispose { bridge.stopAudio() } }
    ModalBottomSheet(onDismissRequest = ::leave, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when { plan != null -> "Review your week"; adding -> "Your next goal"; else -> "Your week" },
                    modifier = Modifier.weight(1f), color = p.text, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                if (!busy) SelectPill(if (plan != null || adding && saved.isNotEmpty()) "Back" else "Close", false, ::back)
            }
            if (message.isNotBlank()) Text(message, Modifier.padding(bottom = 12.dp), color = p.text,
                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            Column(Modifier.fillMaxWidth().weight(1f, false).verticalScroll(scroll).padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when {
                    plan != null -> {
                        val old = saved.firstOrNull { it.plan.goal == plan.goal }
                        if (initial != null && plan == ready) {
                            WeekHint("On this phone · Say “Hey Goldy, ${initial.speech}” to open this plan again.")
                            SelectPill("Personalise with AI", false, {
                                preview = null
                                adding = true
                                message = "Edit the description, then choose Plan with AI. Your changes here haven’t been saved."
                            }, Modifier.fillMaxWidth())
                        }
                        PlanEditor(plan, bridge, old != null, updateTargets, alerts, saving, initial?.takeIf { plan == ready },
                            onChange = { preview = it }, onTargets = { updateTargets = it }, onAlerts = { alerts = it }) {
                            if (WeeklyGoals.valid(it)) {
                                val week = WeeklyGoals.start(it, Clock.System.now(), TimeZone.currentSystemDefault())
                                val aligned = if (initial != null && plan == ready)
                                    initial.alignStart(it, week.start.dayOfWeek.ordinal + 1) else it
                                if (aligned == it) save(week, old, alerts, updateTargets)
                                else message = "The start time just passed. Review the new dates before saving."
                            }
                        }
                    }
                    adding || current == null -> {
                        if (message == GoalStarterApi.SIGN_IN && !busy) {
                            WeekButton("Sign in again") { signIn(text) }
                            WeekHint("Choose the same account to return to this draft. Nothing is saved yet.")
                        }
                        if (!busy && text.isBlank()) {
                            SelectPill("Pick an activity without typing", false, {
                                leave()
                                navigate("sheet:coach")
                            }, Modifier.fillMaxWidth())
                        }
                        WeekHint("What would you like to do more often? A sentence is enough.")
                        OutlinedTextField(text, { text = it.take(500); message = "" }, enabled = !busy, minLines = 2, maxLines = if (initial == null) 5 else 10,
                            modifier = Modifier.fillMaxWidth(), colors = goldyFieldColors(), shape = RoundedCornerShape(18.dp),
                            placeholder = { Text("I want to learn video editing…", maxLines = 1) })
                        if (request == null) OwnedSpeechInput(bridge, repo, locale, "Say my goal", { recording = it },
                            { text = it.take(500); message = "" })
                        if (!busy) {
                            ChoiceStrip {
                                SelectPill("Auto", category == null, { category = null })
                                GoalArea.entries.forEach { area ->
                                    SelectPill(area.label, category == area, {
                                        if (text.isBlank() || text == category?.seed) text = area.seed
                                        category = area
                                        message = ""
                                    })
                                }
                            }
                        }
                        if (request != null) {
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.ink, trackColor = p.border)
                            WeekHint("Planning your week…")
                            SelectPill("Cancel", false, { request?.cancel(); request = null })
                        } else {
                            if (message != GoalStarterApi.SIGN_IN) WeekButton("Plan with AI", !busy && text.isNotBlank(), ::draft)
                            WeekHint("AI uses your description and language. Voice clips are checked on this phone before transcription. You review everything before saving.")
                            if (!busy && suggested != null) {
                                SelectPill("Use a ${suggested.label.lowercase()} starter plan", false, {
                                    preview = GoalStarter.starterWeek(suggested, text, Clock.System.now(), TimeZone.currentSystemDefault())
                                    alerts = false
                                    message = "On-device suggestion. Adjust anything that doesn’t fit."
                                }, Modifier.fillMaxWidth())
                            }
                        }
                        if (!busy) {
                            Text("Try an example", fontWeight = FontWeight.Bold, color = p.text, fontSize = 18.sp)
                            GoalArea.entries.forEach { area ->
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surfaceSubtle)
                                    .goldyClick { text = area.seed; category = area; message = ""; scope.launch { scroll.scrollTo(0) } }
                                    .padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(area.label, color = p.text, fontWeight = FontWeight.SemiBold)
                                    WeekHint(area.seed)
                                }
                            }
                        }
                    }
                    else -> SavedWeekPanel(current, saved, today, busy, deletion, bridge,
                        choose = { selected = it; message = ""; deletion = false },
                        add = { adding = true; text = ""; message = ""; category = null; deletion = false },
                        edit = {
                            preview = current.plan
                            alerts = current.alerts.isNotEmpty()
                            updateTargets = false
                            adding = false
                            message = ""
                        },
                        change = { next, notify -> save(next, current, notify) },
                        remove = { if (deletion) save(null, current, false) else deletion = true },
                        cancelRemove = { deletion = false },
                        openGoal = { leave(); navigate(current.plan.area.route) })
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun PlanEditor(
    plan: GoalPlan, bridge: PlatformBridge, replacing: Boolean, targets: Boolean, alerts: Boolean,
    saving: Boolean, activity: ActivityWeek?, onChange: (GoalPlan) -> Unit, onTargets: (Boolean) -> Unit, onAlerts: (Boolean) -> Unit, onSave: (GoalPlan) -> Unit
) {
    val p = LocalGoldyPalette.current
    val area = plan.area
    val s = plan.settings
    var edit by remember { mutableStateOf(false) }
    var editingDay by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf(plan.title) }
    var clock by remember { mutableStateOf(s.preferredTime) }
    var minutes by remember { mutableStateOf(s.minutesPerDay.toString()) }
    var pages by remember { mutableStateOf(s.pagesPerDay.toString()) }
    var money by remember { mutableStateOf(s.monthlySavingsGoalInr.toString()) }
    val configured = s.copy(minutesPerDay = minutes.toIntOrNull() ?: 0, preferredTime = clock.trim(),
        pagesPerDay = pages.toIntOrNull() ?: 0, monthlySavingsGoalInr = money.toIntOrNull() ?: 0)
    val updated = plan.copy(title = title.trim(), settings = configured)
    val valid = remember(updated) { WeeklyGoals.valid(updated) }
    val start = if (valid) WeeklyGoals.start(updated, Clock.System.now(), TimeZone.currentSystemDefault()).start else lifeToday()
    val displayed = activity?.alignStart(plan, start.dayOfWeek.ordinal + 1) ?: plan
    val sorted = SavedWeek(updated.copy(days = displayed.days), start)
    val today = lifeToday()
    val time = "${configured.minutesPerDay} min · ${plan.activeCount} days · ${configured.preferredTime}"
    Text(area.label, fontSize = 14.sp, color = p.muted, fontWeight = FontWeight.SemiBold)
    Text(title, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 26.sp, color = p.text)
    WeekHint(plan.summary)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(time, Modifier.weight(1f), color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        SelectPill(if (edit) "Done" else "Adjust", edit, { edit = !edit }, Modifier.padding(end = 32.dp))
    }
    if (edit) {
        PlanField("Goal name", title) { title = it.take(70) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlanField("Minutes", minutes, Modifier.weight(1f), true) { minutes = it.take(2) }
            PlanField("Time (24h)", clock, Modifier.weight(1f)) { clock = it.filter { c -> c.isDigit() || c == ':' }.take(5) }
        }
        if (area == GoalArea.Books) PlanField("Pages per day", pages, numbers = true) { pages = it.take(2) }
        if (area == GoalArea.Money) PlanField("Monthly target in ₹", money, numbers = true) { money = it.take(5) }
    }
    val summary = when (area) {
        GoalArea.Books -> "Set my reading target to $pages pages a day"
        GoalArea.Gym -> "Use ${plan.activeCount} workouts a week, $minutes minutes each"
        GoalArea.Money -> "Set my monthly savings target to ₹$money"
        GoalArea.Focus -> "Use $minutes minutes for my next focus session"
        else -> ""
    }
    if (summary.isNotBlank()) WeekSwitch(summary, targets, onTargets)
    HorizontalDivider(color = p.border)
    WeekHint("Starts ${start.label(today).lowercase()}. Tap a day to change its task or make it a rest day.")
    sorted.order().forEach { day ->
        val open = editingDay == day.day
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surfaceSubtle)
            .padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.fillMaxWidth().goldyClick { editingDay = if (open) 0 else day.day }.padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(EverydayScenarios.days[day.day - 1] + if (day.active) "" else " · Rest",
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                if (day.active && !open) Text(day.task, color = p.text, fontSize = 16.sp, lineHeight = 22.sp)
            }
            if (open) {
                WeekSwitch("Include this day", day.active) { onChange(displayed.change(day.copy(active = it))) }
                PlanField("Step for this day", day.task, lines = 4) { onChange(displayed.change(day.copy(task = it.take(140)))) }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
    if (bridge.isAndroid) {
        WeekSwitch("Remind me on active days this week", alerts, onAlerts)
        if (alerts) WeekHint("Up to ${plan.activeCount} alerts at $clock. Notifications show the goal category only.")
    }
    if (replacing) WeekHint("Saving replaces this goal’s current week and its alerts. Your previous activity log stays intact.")
    if (!valid) WeekHint(when {
        plan.activeCount < 1 -> "Choose at least one active day."
        configured.minutesPerDay !in 5..90 -> "Choose 5 to 90 minutes."
        !Regex("""(?:[01][0-9]|2[0-3]):[0-5][0-9]""").matches(configured.preferredTime) -> "Use a time such as 08:30 or 19:00."
        area == GoalArea.Books && configured.pagesPerDay !in 1..60 -> "Choose 1 to 60 pages."
        area == GoalArea.Money && configured.monthlySavingsGoalInr !in 100..99_999 -> "Choose a target between ₹100 and ₹99,999."
        else -> "Keep each step different, with no codes or private details."
    })
    WeekButton(when { saving -> "Saving…"; replacing -> "Replace this week"; else -> "Save this week" }, valid && !saving) {
        if (valid) {
            onSave(sorted.plan)
        }
    }
}

@Composable
private fun PlanField(label: String, value: String, modifier: Modifier = Modifier, numbers: Boolean = false,
                      lines: Int = 1, update: (String) -> Unit) {
    OutlinedTextField(value, { v -> update(if (numbers) v.filter { it in '0'..'9' } else v.replace('\n', ' ')) },
        modifier = modifier.fillMaxWidth(), label = { Text(label, maxLines = 1) },
        colors = goldyFieldColors(), shape = RoundedCornerShape(14.dp), singleLine = lines == 1, maxLines = lines,
        keyboardOptions = KeyboardOptions(keyboardType = if (numbers) KeyboardType.Number else KeyboardType.Text))
}

@Composable
private fun WeekSwitch(label: String, enabled: Boolean, change: (Boolean) -> Unit) {
    val p = LocalGoldyPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).goldyClick { change(!enabled) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(enabled, null, colors = CheckboxDefaults.colors(checkedColor = p.ink,
            checkmarkColor = p.onInk, uncheckedColor = p.muted))
        Text(label, color = p.text, fontSize = 16.sp, lineHeight = 21.sp)
    }
}

@Composable
private fun SavedWeekPanel(
    week: SavedWeek, saved: List<SavedWeek>, today: LocalDate, busy: Boolean, deletion: Boolean,
    bridge: PlatformBridge, choose: (GoalArea) -> Unit, add: () -> Unit, edit: () -> Unit,
    change: (SavedWeek, Boolean) -> Unit, remove: () -> Unit, cancelRemove: () -> Unit, openGoal: () -> Unit
) {
    val p = LocalGoldyPalette.current
    val plan = week.plan
    val reminders = week.alerts.isNotEmpty()
    val expired = today > week.end
    ChoiceStrip {
        saved.forEach { item ->
            SelectPill(item.plan.area.label, item.plan.area == plan.area, { if (!busy) choose(item.plan.area) })
        }
        SelectPill("+ New goal", false, { if (!busy) add() })
    }
    Text(plan.title, color = p.text, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 27.sp)
    WeekHint("${week.done.size} of ${plan.activeCount} steps · ${plan.settings.minutesPerDay} min at ${plan.settings.preferredTime}")
    LinearProgressIndicator(progress = { week.done.size.toFloat() / plan.activeCount },
        modifier = Modifier.fillMaxWidth().height(5.dp), color = p.ink, trackColor = p.border)
    if (expired) WeekHint("This week has ended. You can keep it here or adjust a new week.")
    week.order().filter { it.active }.forEach { day ->
        val date = week.date(day.day)
        val done = day.day in week.done
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(date.label(today) + if (day.day in week.alerts && date >= today) " · Reminder" else "",
                color = p.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            WeekSwitch(day.task, done) { if (!busy) change(week.toggle(day.day), reminders) }
            if (!done && !expired && date <= today) {
                val moved = week.moveLater(day.day, today)
                if (moved != null) TextButton(onClick = { change(moved, reminders) }, enabled = !busy) {
                    Text("Move to the next free day", color = p.text, fontSize = 15.sp)
                }
            }
        }
        HorizontalDivider(color = p.border)
    }
    WeekButton("Open ${plan.area.label}", !busy, openGoal)
    if (!busy) {
        ChoiceStrip {
            SelectPill(if (expired) "Plan next week" else "Edit week", false, edit)
            if (bridge.isAndroid && !expired) SelectPill(if (reminders) "Cancel alerts" else "Add alerts", false, { change(week, !reminders) })
            if (!deletion) SelectPill("Remove", false, remove)
        }
    }
    if (deletion && !busy) {
        WeekHint("Remove this week and cancel its reminders? Your tracker targets and activity log will stay as they are.")
        ChoiceStrip {
            SelectPill("Keep plan", false, cancelRemove)
            SelectPill("Remove week", true, remove)
        }
    }
}
