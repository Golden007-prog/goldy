package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.model.AssistantChatResult
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.VoiceToolContract
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.time.TimeSource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CoachSheet(
    id: Int?, bridge: PlatformBridge, repo: ConsumerRepository, locale: String, dialect: String,
    close: () -> Unit, signIn: (String) -> Unit, go: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
    val initial = remember(id) { id?.let(GoalCoach::at) }
    var activity by remember { mutableStateOf(initial?.routine) }
    var tool by remember { mutableStateOf(initial?.tool) }
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    var styles by remember { mutableStateOf(false) }
    var practice by remember { mutableStateOf(false) }
    var companion by remember { mutableStateOf<Boolean?>(null) }
    val forPractice = activity
    if (companion != null && forPractice != null) {
        GoalCompanionSheet(forPractice, companion == true, locale, bridge, repo, signIn = signIn) { companion = null }
        return
    }
    if (practice && forPractice != null) {
        PracticeSheet(forPractice, locale, bridge, repo) { practice = false }
        return
    }
    ModalBottomSheet(onDismissRequest = close, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val chosen = activity
        val mode = tool
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(mode?.label ?: chosen?.title ?: "Goal coach", color = p.text, fontWeight = FontWeight.Bold,
                    fontSize = 23.sp, lineHeight = 27.sp, modifier = Modifier.weight(1f))
                SelectPill(if (chosen == null) "Close" else "Back", false, {
                    when {
                        styles -> styles = false
                        mode != null -> tool = null
                        chosen != null -> activity = null
                        else -> close()
                    }
                })
            }
            if (chosen == null) {
                OutlinedTextField(query, { query = it.take(90) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("What do you want to do?", maxLines = 1) },
                    shape = RoundedCornerShape(16.dp), colors = goldyFieldColors())
                CoachRow {
                    (listOf("") + EverydayScenarios.goals).forEach { g ->
                        SelectPill(g.ifBlank { "All" }, group == g, { group = g })
                    }
                }
                val matches = remember(query, group) {
                    EverydayScenarios.routines.filter { r ->
                        (group.isBlank() || r.goal == group) &&
                            (r.trigger.contains(query.trim(), true) || r.title.contains(query.trim(), true))
                    }
                }
                key(query, group) {
                    LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(bottom = 24.dp)) {
                        if (matches.isEmpty()) item { Text("Try another activity or choose All.", color = p.muted) }
                        items(matches, key = { it.ordinal }) { r ->
                            CoachRowItem(r.trigger.replaceFirstChar { it.uppercase() }, r.goal) { activity = r }
                        }
                    }
                }
            } else if (styles) {
                Text("Choose a week to review. You can adjust the days, time and reminders.", color = p.muted, lineHeight = 22.sp)
                LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(WeekStyle.entries, key = { it.name }) { style ->
                        CoachRowItem(style.label, style.intent) { go(ActivityWeek(chosen, style).route) }
                    }
                }
            } else if (mode == null) {
                Text(chosen.instruction, color = p.muted, lineHeight = 20.sp, fontSize = 14.sp)
                CoachRow {
                    SelectPill("Plan a week", true, { styles = true })
                    SelectPill("Draft with AI", false, { companion = false })
                    SelectPill("Talk it through", false, { companion = true })
                    SelectPill("Guided practice", false, { practice = true })
                }
                LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(CoachTool.entries, key = { it.name }) { item ->
                        CoachRowItem(item.label, item.help) { tool = item }
                    }
                }
            } else key(chosen.ordinal, mode) {
                val action = remember { CoachAction(chosen, mode) }
                Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(chosen.trigger.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = p.text)
                    if (mode !in listOf(CoachTool.Checklist, CoachTool.Guide, CoachTool.Recall))
                        Text(chosen.instruction, fontSize = 15.sp, lineHeight = 21.sp, color = p.text)
                    CoachControls(action, bridge)
                    HorizontalDivider(color = p.border)
                    CoachLesson(action, initial == action, bridge, repo, locale, dialect)
                    Text("Say “Hey Goldy, ${action.speech}”", fontSize = 13.sp, lineHeight = 19.sp, color = p.muted)
                    SelectPill("Open ${chosen.goal}", false, { go(chosen.route) })
                }
            }
        }
    }
}

@Composable
private fun CoachRowItem(title: String, detail: String, select: () -> Unit) {
    val p = LocalGoldyPalette.current
    Column(Modifier.fillMaxWidth().goldyClick { select() }.padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        Text(detail, fontSize = 13.sp, lineHeight = 18.sp, color = p.muted)
    }
    HorizontalDivider(color = p.border)
}

@Composable
private fun CoachRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun CoachLesson(
    action: CoachAction, fromCommand: Boolean, bridge: PlatformBridge, repo: ConsumerRepository,
    locale: String, dialect: String
) {
    val p = LocalGoldyPalette.current
    val owner = remember { bridge.getLocalPref("auth_user_id") }
    var request by remember { mutableIntStateOf(if (fromCommand) 1 else 0) }
    var answer by remember { mutableStateOf<AssistantChatResult?>(null) }
    var error by remember { mutableStateOf(false) }
    val result = answer
    val busy = request > 0 && result == null && !error
    DisposableEffect(Unit) { onDispose { if (answer?.audioBase64 != null) bridge.stopAudio() } }
    LaunchedEffect(request) {
        if (request == 0) return@LaunchedEffect
        if (owner.isBlank() || owner != bridge.getLocalPref("auth_user_id") || !VoiceToolContract.safe(action.prompt)) {
            error = true
            return@LaunchedEffect
        }
        // Send only the curated lesson, never the open screen, typed answer, account, or recording.
        val speaker = bridge.getLocalPref("selected_voice_id")
        val response = repo.askGoldyAssistant(action.prompt, "", "", locale, true, dialect,
            speakerId = speaker.takeUnless { it == "cloned_owner" }.orEmpty(),
            ttsModel = bridge.getLocalPref("selected_voice_model"),
            pace = bridge.getLocalPref("voice_pace").toFloatOrNull()?.coerceIn(0.6f, 1.5f) ?: 1f)
        ensureActive()
        if (owner != bridge.getLocalPref("auth_user_id")) return@LaunchedEffect
        if (!coachReplyAllowed(response)) error = true
        else {
            answer = response
            response.audioBase64?.let(bridge::playBase64Wav)
        }
    }
    when {
        result != null -> {
            SelectionContainer { Text(result.replyText, color = p.text, fontSize = 16.sp, lineHeight = 23.sp) }
            result.audioBase64?.let { audio ->
                CoachRow {
                    SelectPill("Listen again", false, { bridge.playBase64Wav(audio) })
                    SelectPill("Stop", false, { bridge.stopAudio() })
                }
            }
        }
        busy -> CoachRow {
            Text("Preparing your guide…", color = p.muted)
            SelectPill("Cancel", false, { request = 0 })
        }
        else -> {
            if (error) Text("No guide available just now. You can still use this tool.", color = p.muted)
            SelectPill(if (error) "Try again" else "Ask Goldy for a guide", true, { error = false; request++ })
        }
    }
}

internal fun coachReplyAllowed(reply: AssistantChatResult): Boolean =
    reply.ok && reply.replyText.length in 3..1800 && !reply.replyText.startsWith("I am right here with you.") &&
        VoiceToolContract.safe(reply.replyText) && (reply.audioBase64 == null ||
            (reply.audioBase64.length in 8..4_000_000 && VoiceToolContract.safe(reply.nativeSpokenText)))

// Store only non-sensitive tool state. Free-form text stays in the sheet unless explicitly added to Focus.
@Composable
private fun CoachControls(action: CoachAction, bridge: PlatformBridge) {
    val p = LocalGoldyPalette.current
    val owner = remember { bridge.getLocalPref("auth_user_id") }
    val pref = remember { action.key(owner) }
    var state by remember { mutableStateOf(if (owner.isBlank()) "" else bridge.getLocalPref(pref).take(100)) }
    fun save(value: String) {
        state = value
        if (owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id")) bridge.setLocalPref(pref, value)
    }
    val tool = action.tool
    val steps = remember { action.steps }
    var detail by remember { mutableStateOf("") }
    var other by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var index by remember { mutableIntStateOf(0) }
    val today = remember { lifeToday() }
    Text(tool.help, color = p.muted, fontSize = 14.sp)
    when (tool) {
        CoachTool.Checklist -> {
            val mask = state.toIntOrNull() ?: 0
            steps.forEachIndexed { i, line ->
                CoachTick(line, (mask and (1 shl i)) != 0) { save((mask xor (1 shl i)).toString()) }
            }
            if (mask != 0) SelectPill("Clear checks", false, { save("") })
        }
        CoachTool.Guide -> {
            Text("Step ${index + 1} of ${steps.size}", fontSize = 14.sp, color = p.muted)
            Text(steps[index], color = p.text, fontSize = 22.sp, lineHeight = 28.sp)
            CoachRow {
                if (index > 0) SelectPill("Previous", false, { index-- })
                SelectPill(if (index < steps.lastIndex) "Next" else "Start over", true, { index = (index + 1) % steps.size })
            }
        }
        CoachTool.Sprint, CoachTool.Intervals, CoachTool.Stopwatch -> CoachClock(tool)
        CoachTool.Tally -> {
            val n = state.toIntOrNull()?.coerceIn(0, 999) ?: 0
            Text(n.toString(), color = p.text, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            CoachRow {
                SelectPill("Add one", true, { if (n < 999) save((n + 1).toString()) })
                if (n > 0) SelectPill("Undo one", false, { save((n - 1).toString()) })
                if (n > 1) SelectPill("Reset", false, { save("") })
            }
        }
        CoachTool.Week -> {
            val days = GoalCoach.week(today).map { it.toString() }
            val checked = state.split(',').intersect(days.toSet())
            Text("${checked.size} of the last 7 days", fontSize = 19.sp, color = p.text)
            CoachRow {
                days.forEach { day ->
                    val on = day in checked
                    SelectPill(if (day == today.toString()) "Today" else day.drop(5), on, {
                        save((if (on) checked - day else checked + day).joinToString(","))
                    })
                }
            }
        }
        CoachTool.Target -> {
            val units = state.substringBefore('/').toIntOrNull()?.coerceIn(0, 999) ?: 0
            val target = state.substringAfter('/', "5").toIntOrNull()?.coerceIn(1, 999) ?: 5
            Text("$units of $target · ${units * 100 / target}%", color = p.text, fontSize = 23.sp)
            LinearProgressIndicator(progress = { (units.toFloat() / target).coerceAtMost(1f) },
                modifier = Modifier.fillMaxWidth(), color = p.ink, trackColor = p.border)
            CoachRow {
                SelectPill("Done one", true, { if (units < 999) save("${units + 1}/$target") })
                if (units > 0) SelectPill("Undo", false, { save("${units - 1}/$target") })
                SelectPill("Goal +", false, { if (target < 999) save("$units/${target + 1}") })
                SelectPill("Goal −", false, { if (target > 1) save("$units/${target - 1}") })
            }
        }
        CoachTool.Deadline, CoachTool.Pace, CoachTool.Budget -> {
            val labels = when (tool) {
                CoachTool.Deadline -> "Finish by (24h, e.g. 1730)" to "Minutes needed"
                CoachTool.Pace -> "Units left" to "Days left"
                else -> "Limit in ₹" to "Estimated cost in ₹"
            }
            CoachField(labels.first, detail, if (tool == CoachTool.Deadline) 4 else 6) { detail = it }
            CoachField(labels.second, other, 6) { other = it }
            val a = detail.toIntOrNull()
            val b = other.toIntOrNull()
            if (a != null && b != null) {
                val result = when (tool) {
                    CoachTool.Deadline -> if (detail.length in 3..4)
                        GoalCoach.latest(a / 100, a % 100, b)?.let { "Start by $it" } else null
                    CoachTool.Pace -> GoalCoach.daily(a, b)?.let { "$it per day to finish on time" }
                    else -> if (a >= b) "₹${a - b} left" else "₹${b - a} over budget"
                }
                Text(result ?: "Check the time or amount and try again.", color = p.text, fontSize = 18.sp)
            }
        }
        CoachTool.Decision -> {
            var urgent by remember { mutableStateOf(false) }
            var important by remember { mutableStateOf(false) }
            CoachTick("There’s a deadline today", urgent) { urgent = !urgent }
            CoachTick("It makes a real difference to my goal", important) { important = !important }
            Text(GoalCoach.decide(urgent, important), color = p.text, fontSize = 18.sp)
        }
        CoachTool.Anchor -> {
            val cues = listOf("breakfast", "lunch", "work", "dinner")
            CoachRow { cues.forEach { cue -> SelectPill(cue, cue == state, { save(cue) }) } }
            if (state in cues) Text("After $state, I’ll ${action.routine.trigger}.", color = p.text, fontSize = 18.sp)
        }
        CoachTool.Barrier -> {
            val problems = listOf("No time", "Low energy", "Interrupted")
            CoachRow { problems.forEachIndexed { i, problem -> SelectPill(problem, i == index, { index = i }) } }
            Text(when (index) {
                0 -> "Start with this and leave the rest for later. ${steps.first()}"
                1 -> "Get ready for ${action.routine.title.lowercase()} and set a reminder for a better time."
                else -> "Before stepping away, make a note of where to resume. ${steps.last()}"
            }, color = p.text)
        }
        CoachTool.Recall -> {
            Text(if (index == 0) "How would you start?" else "What comes after “${steps[index - 1]}”?", color = p.text)
            if (detail.isBlank()) SelectPill("Reveal", true, { detail = steps[index] })
            else {
                Text(detail, color = p.text)
                SelectPill(if (index == steps.lastIndex) "Try again" else "Next question", false, {
                    detail = ""; index = (index + 1) % steps.size
                })
            }
        }
        CoachTool.Explain, CoachTool.Draft, CoachTool.Reflect, CoachTool.FollowUp -> {
            val label = when (tool) {
                CoachTool.Explain -> "Explain this to a beginner"
                CoachTool.Draft -> "Your message"
                CoachTool.Reflect -> "What went well?"
                else -> "Next step"
            }
            CoachField(label, detail) { detail = it; info = "" }
            if (tool == CoachTool.Reflect) CoachField("What will you change?", other) { other = it }
            if (tool == CoachTool.FollowUp) {
                val title = detail.trim().ifEmpty { action.routine.trigger }
                SelectPill("Add to Focus", true, {
                    info = if (owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id") && title.length <= 120 &&
                        VoiceToolContract.safe(title)) LifeCommands.ledger.addTask(title)
                    else "Use a short task without private details."
                })
                if (info.isNotBlank()) Text(info, color = p.text)
            } else if (detail.isNotBlank()) {
                val summary = when (tool) {
                    CoachTool.Draft -> "I’m planning to ${action.routine.trigger}. ${detail.trim()}"
                    CoachTool.Explain -> "Compare your explanation with this first step. ${steps.first()}"
                    else -> "Keep · $detail\nChange · $other"
                }
                SelectionContainer { Text(summary, color = p.text) }
            }
            Text("Unsaved writing clears when you leave this tool.", fontSize = 13.sp, color = p.muted)
        }
        CoachTool.Review -> {
            val dates = GoalCoach.reviewDates(today)
            listOf("Recall the first step", "Try it on your own", "Adjust your approach").forEachIndexed { i, line ->
                Text("${dates[i]}  ·  $line", color = p.text)
            }
            SelectPill("Add review dates to Focus", true, {
                info = if (owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id"))
                    LifeCommands.ledger.addTask("${action.routine.title} · Review " + dates.joinToString { "${it.month.name.lowercase().take(3)} ${it.dayOfMonth}" })
                else "Sign in to add a task."
            })
            if (info.isNotBlank()) Text(info, color = p.text)
        }
    }
}

@Composable
private fun CoachField(label: String, text: String, digits: Int = 0, update: (String) -> Unit) {
    OutlinedTextField(text, { update(if (digits > 0) it.filter(Char::isDigit).take(digits) else it.take(480)) },
        label = { Text(label, maxLines = 1) }, singleLine = digits > 0, maxLines = if (digits > 0) 1 else 4,
        keyboardOptions = KeyboardOptions(keyboardType = if (digits > 0) KeyboardType.Number else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = goldyFieldColors())
}

@Composable
private fun CoachTick(label: String, checked: Boolean, change: () -> Unit) {
    val p = LocalGoldyPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).goldyClick { change() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = p.ink, checkmarkColor = p.onInk, uncheckedColor = p.muted))
        Text(label, color = if (checked) p.muted else p.text, fontSize = 16.sp, lineHeight = 21.sp)
    }
}

@Composable
private fun CoachClock(tool: CoachTool) {
    val p = LocalGoldyPalette.current
    var elapsed by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    val limit = when (tool) { CoachTool.Sprint -> 300; CoachTool.Intervals -> 270; else -> 86_400 }
    LaunchedEffect(running) {
        if (running) {
            val mark = TimeSource.Monotonic.markNow()
            val start = elapsed
            while (elapsed < limit) {
                delay(1000 - mark.elapsedNow().inWholeMilliseconds % 1000)
                elapsed = (start + mark.elapsedNow().inWholeSeconds.toInt()).coerceAtMost(limit)
            }
            running = false
        }
    }
    Text(GoalCoach.timer(tool, elapsed), fontWeight = FontWeight.Bold, fontSize = 32.sp, color = p.text)
    CoachRow {
        if (elapsed < limit) SelectPill(if (running) "Pause" else if (elapsed == 0) "Start" else "Resume", true, { running = !running })
        SelectPill("Reset", false, { running = false; elapsed = 0 })
    }
    Text("Closing the tool ends this timer.", color = p.muted, fontSize = 13.sp)
}
