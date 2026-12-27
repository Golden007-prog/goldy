package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.datetime.*

@Composable
internal fun GoalsScreen(profile: UserOnboardingProfile, bridge: PlatformBridge, onRoute: (String) -> Unit, schedule: (String) -> Unit) {
    val p = LocalGoldyPalette.current
    val life = rememberLifeState()
    val icons = remember { listOf(Icons.Rounded.MenuBook, Icons.Rounded.FitnessCenter, Icons.Rounded.Savings,
        Icons.Rounded.School, Icons.Rounded.Checklist, Icons.Rounded.Call, Icons.Rounded.Create) }
    val target = profile.workoutDaysTarget
    val details = listOf(
        "${life.pagesToday} of ${life.readingGoal} pages today",
        "${life.completedThisWeek} of $target sessions · ${life.glasses}/8 glasses",
        "₹${life.savedInr} saved this month",
        if (life.lessons.isEmpty()) "Choose a lesson" else "${life.lessons.size} lessons complete",
        "${life.tasks.count { !it.isDone }} open tasks · ${life.focusMinutes} min today",
        "Calls and WhatsApp greetings", "Drafts and posting reminders"
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("My goals", color = p.text, fontSize = 27.sp, letterSpacing = (-0.9).sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            SelectPill("Coach", false, { onRoute("sheet:coach") },
                Modifier.cursorTarget(CursorLabel.Coach) { onRoute("sheet:coach"); true })
            Spacer(Modifier.width(8.dp))
            SelectPill("Routines", false, { schedule("") },
                Modifier.cursorTarget(CursorLabel.Routines) { schedule(""); true })
        }
        GoalEntry(bridge, onRoute)
        EverydayScenarios.goals.forEachIndexed { i, goal ->
            val route = EverydayScenarios.routines.first { it.goal == goal }.route
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).goldyClick { onRoute(route) }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(icons[i], null, tint = p.text, modifier = Modifier.size(23.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(goal, color = p.text, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(details[i], color = p.muted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
                IconButton(onClick = { schedule(goal) }) {
                    Icon(Icons.Rounded.AddAlarm, "Remind me · $goal", tint = p.muted, modifier = Modifier.size(21.dp))
                }
            }
            if (i < icons.lastIndex) HorizontalDivider(color = p.border)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalRoutinesSheet(initialGoal: String, bridge: PlatformBridge, onClose: () -> Unit, onScheduled: (String, String) -> Unit) {
    val p = LocalGoldyPalette.current
    var goal by remember { mutableStateOf(initialGoal) }
    var selected by remember { mutableStateOf<EverydayScenarios.Routine?>(null) }
    var filter by remember { mutableStateOf("") }
    val now = remember { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()) }
    val defaultMinutes = (now.hour * 60 + now.minute + 34) / 5 * 5
    var weekday by remember { mutableStateOf((now.dayOfWeek.ordinal + defaultMinutes / 1440) % 7) }
    var clock by remember { mutableStateOf(EverydayScenarios.forTime(EverydayScenarios.routines.first(), weekday, defaultMinutes % 1440).time) }
    var error by remember { mutableStateOf("") }
    val matches = remember(goal, filter) {
        val q = filter.trim()
        EverydayScenarios.routines.filter { (goal.isEmpty() || it.goal == goal) &&
            (it.title.contains(q, true) || it.trigger.contains(q, true) || it.instruction.contains(q, true)) }
    }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val item = selected
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (item == null) "Choose a routine" else "Set a reminder", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = p.text, modifier = Modifier.weight(1f))
                SelectPill(if (item == null) "Close" else "Back", false, { if (item == null) onClose() else {selected = null; error = ""} })
            }
            Spacer(Modifier.height(16.dp))
            if (item == null) {
                OutlinedTextField(filter, { filter = it.take(120) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search routines", maxLines = 1) }, shape = RoundedCornerShape(18.dp), colors = goldyFieldColors())
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf("") + EverydayScenarios.goals).forEach { g ->
                        SelectPill(g.ifBlank { "All" }, g == goal, { goal = g })
                    }
                }
                key(goal, filter) {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 24.dp)) {
                        if (matches.isEmpty()) item { Text("Try a different word or choose All.", color = p.muted) }
                        items(matches, key = { it.ordinal }) { routine ->
                            Column(Modifier.fillMaxWidth().goldyClick { selected = routine }.padding(vertical = 14.dp)) {
                                Text(routine.title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(routine.instruction, color = p.muted, lineHeight = 18.sp, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            HorizontalDivider(color = p.border)
                        }
                    }
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(item.title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    Text(item.instruction, lineHeight = 21.sp, color = p.muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EverydayScenarios.days.forEachIndexed { i, label -> SelectPill(label.take(3), weekday == i, { weekday = i; error = "" }) }
                    }
                    OutlinedTextField(clock, { clock = it.take(5); error = "" }, label = { Text("Local time · 24 hour") },
                        placeholder = { Text("18:30") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), colors = goldyFieldColors())
                    val parsed = remember(clock) { runCatching {
                        val raw = clock.trim().let { if (it.length == 4 && it.all(Char::isDigit)) it.take(2) + ":" + it.takeLast(2) else it }
                        LocalTime.parse(raw.padStart(5, '0'))
                    }.getOrNull() }
                    val chosen = parsed?.let { EverydayScenarios.forTime(item, weekday, it.hour * 60 + it.minute) }
                    val plan = chosen?.let { EverydayScenarios.plan(it, Clock.System.now(), TimeZone.currentSystemDefault()) }
                    Text(if (chosen != null && plan != null) "Once on ${plan.localDate.brief()} around ${chosen.time}\nSay “${chosen.trigger}”"
                        else "Enter a time from 00:00 to 23:59.", fontSize = 14.sp, color = p.muted, lineHeight = 22.sp)
                    if (bridge.isAndroid && bridge.getPermissionChecklist().any { it.first == "Precise reminders" && !it.second }) {
                        Text("Android may delay reminders. For time-sensitive alerts, allow Alarms & reminders.", color = p.muted, fontSize = 13.sp)
                        SelectPill("Allow precise timing", false, { bridge.requestFeaturePermission("precise reminders") })
                    }
                    if (error.isNotEmpty()) Text(error, color = p.danger)
                    Button(onClick = {
                        val command = chosen?.trigger ?: return@Button
                        if (bridge.isAndroid && bridge.getPermissionChecklist().any { it.first == "Reminders" && !it.second }) {
                            bridge.requestFeaturePermission("reminders")
                            error = "Allow notifications, then tap Set reminder again."
                            return@Button
                        }
                        if (EverydayScenarios.plan(chosen, Clock.System.now(), TimeZone.currentSystemDefault())?.localDate != plan?.localDate) {
                            error = "That time has passed. Review the updated date before saving."
                            return@Button
                        }
                        val result = LocalCommands.handle(command) { null }.orEmpty()
                        if (result.startsWith(LocalCommands.NAV)) onScheduled(result.removePrefix(LocalCommands.NAV).substringBefore('|'), result.substringAfter('|'))
                        else error = result.ifEmpty { "Couldn’t set this reminder." }
                    }, enabled = plan != null, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) { Text("Set reminder") }
                }
            }
        }
    }
}
