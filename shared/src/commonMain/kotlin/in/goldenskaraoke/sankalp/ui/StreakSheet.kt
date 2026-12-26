package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.SnapList
import `in`.goldenskaraoke.sankalp.brain.SnapListStore
import `in`.goldenskaraoke.sankalp.brain.SnapStreak
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StreakSheet(bridge: PlatformBridge, onClose: () -> Unit) {
    val p = LocalGoldyPalette.current
    val owner = remember(bridge) { bridge.getLocalPref("auth_user_id") }
    val store = remember(owner) { SnapListStore(owner, bridge::getLocalPref, bridge::setLocalPref) }
    var state by remember(store) { mutableStateOf(store.load()) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var card by remember { mutableStateOf<SnapStreak?>(null) }
    var info by remember { mutableStateOf("") }
    var now by remember { mutableStateOf(Clock.System.now()) }
    val zone = TimeZone.currentSystemDefault()
    val today = now.toLocalDateTime(zone).date
    val focus = LocalFocusManager.current

    fun back() {
        focus.clearFocus()
        editing = null
        info = ""
    }
    fun failure() {
        state = store.load()
        info = "Couldn’t save that change. Please check the list again."
    }
    fun commit(before: SnapList, after: SnapList?, clearReminder: Int? = null): Boolean {
        if (after == null || !store.save(before, after)) {
            failure()
            return false
        }
        if (clearReminder != null && store.current()) bridge.cancelGoalReminder(clearReminder)
        state = after
        info = ""
        return true
    }

    LaunchedEffect(owner) {
        while (store.current()) {
            now = Clock.System.now()
            delay(30_000)
        }
        onClose()
    }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val list = state
        val id = editing
        val designing = card
        if (bridge.isAndroid && designing != null && store.current()) {
            key(designing.id) {
                SnapCardEditor(owner, designing) { card = null }
            }
            return@ModalBottomSheet
        }
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when (id) { null -> "Streaks"; 0 -> "Add a nickname"; else -> "Edit streak" },
                    Modifier.weight(1f), color = p.text, fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { if (id == null) onClose() else back() }) {
                    Text(if (id == null) "Close" else "Back", color = p.text, fontSize = 16.sp)
                }
            }
            if (info.isNotBlank()) Text(info, color = p.text, fontSize = 15.sp, lineHeight = 21.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (list == null || !store.current()) {
                Text("This list is unavailable. Check that you’re signed in to the right account.",
                    color = p.muted, modifier = Modifier.padding(bottom = 24.dp))
            } else if (id == null) {
                val people = remember(list, today) {
                    list.people.sortedWith(compareBy<SnapStreak>({ !it.due(today) }, { it.nickname.lowercase() }))
                }
                LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Text("Your own daily check-ins. Goldy doesn’t read your contacts or sync with Snapchat.",
                            color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                        Spacer(Modifier.height(14.dp))
                        if (bridge.isAndroid) {
                            StreakButton("Open Snapchat") {
                                if (store.current()) info = bridge.executeLocalVoiceCommand("open snapchat", "en-IN")
                                    ?: "Open Snapchat from your home screen."
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        if (people.size < SnapList.MAX_PEOPLE) {
                            OutlinedButton(onClick = { info = ""; editing = 0 },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                                Text("Add nickname", fontSize = 16.sp, color = p.text)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        if (people.isEmpty()) {
                            Text("After you exchange a snap, mark the day here. You can set a private reminder under Edit.",
                                color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                        } else {
                            val due = people.count { it.due(today) }
                            Text(if (due == 0) "No check-ins due" else "$due due today",
                                color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    items(people, key = { it.id }) { person ->
                        val count = person.count(today)
                        val kept = person.kept(today)
                        val due = person.due(today)
                        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = p.border)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(person.nickname, color = p.text, fontWeight = FontWeight.SemiBold,
                                    fontSize = 18.sp, lineHeight = 23.sp)
                                Text(when {
                                    kept -> "Kept today"
                                    due -> "Due today"
                                    else -> "Check your phone’s date"
                                } + when (count) { 0 -> ""; 1 -> " · 1 day"; else -> " · $count days" },
                                    color = p.muted, fontSize = 15.sp)
                            }
                            TextButton(onClick = { info = ""; editing = person.id }) {
                                Text("Edit", color = p.text, fontSize = 16.sp)
                            }
                        }
                        person.reminder(now)?.let { Text(alertLabel(it, zone), color = p.muted, fontSize = 14.sp) }
                        if (bridge.isAndroid && count > 0) {
                            OutlinedButton(
                                onClick = { info = ""; card = person },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { Text("Design a streak card", color = p.text, fontSize = 16.sp) }
                        }
                        if (kept || due) {
                            Spacer(Modifier.height(8.dp))
                            StreakButton(if (kept) "Undo today" else "Mark kept") {
                                now = Clock.System.now()
                                val day = now.toLocalDateTime(zone).date
                                if (day != today) {
                                    info = "The date changed. Check today’s list again."
                                } else {
                                    val changed = if (kept) person.undo(day) else person.mark(day, zone)
                                    val clear = person.id.takeIf { person.reminderAt != null && changed.reminderAt == null }
                                    if (commit(list, list.update(person.id) { changed }, clear) && clear != null)
                                        info = "Today’s reminder was cleared."
                                }
                            }
                        }
                    }
                }
            } else key(id) {
                val person = list.people.firstOrNull { it.id == id }
                var name by remember { mutableStateOf(person?.nickname.orEmpty()) }
                var remove by remember { mutableStateOf(false) }
                var clock by remember { mutableStateOf(
                    person?.reminder(now)?.toLocalDateTime(zone)?.time?.toString()?.take(5) ?: "20:00"
                ) }
                Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Choose a short nickname. Only this account can see it in Goldy.", color = p.muted,
                        fontSize = 15.sp, lineHeight = 21.sp)
                    OutlinedTextField(value = name, onValueChange = {
                        if (it.length <= 28) { name = it; info = ""; remove = false }
                    }, label = { Text("Nickname") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp), colors = goldyFieldColors())
                    val updated = list.putName(name, if (id == 0) null else id)
                    if (updated == null && name.isNotBlank()) {
                        Text("Use a different nickname with letters only.", color = p.muted, fontSize = 15.sp)
                    }
                    StreakButton(if (id == 0) "Add to my list" else "Save name",
                        enabled = updated != null && updated != list) {
                        if (commit(list, updated)) back()
                    }
                    if (person != null && bridge.isAndroid) {
                        HorizontalDivider(color = p.border)
                        Text("One-time reminder", fontWeight = FontWeight.SemiBold, color = p.text, fontSize = 18.sp)
                        val active = person.reminder(now)
                        if (active != null) {
                            Text(alertLabel(active, zone), color = p.text, fontSize = 15.sp)
                            TextButton(onClick = {
                                if (commit(list, list.update(id) { it.copy(reminderAt = null) }, id))
                                    info = "Reminder cancelled."
                            }) { Text("Cancel reminder", color = p.text) }
                        }
                        OutlinedTextField(clock, onValueChange = { clock = it.take(5); info = "" },
                            label = { Text("Time · 24 hour") }, placeholder = { Text("20:00", maxLines = 1) },
                            singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                            colors = goldyFieldColors())
                        val plan = SnapList.reminder(clock, now, zone)
                        Text(if (plan != null) "Around " + plan.label + ". The alert leaves out nicknames."
                            else "Enter a local time such as 20:00.", color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                        StreakButton(if (active == null) "Set reminder" else "Change reminder", plan != null) {
                            focus.clearFocus()
                            now = Clock.System.now()
                            when {
                                plan == null || plan.dueAtMillis <= now.toEpochMilliseconds() ->
                                    info = "That time passed. Check the new date before setting it."
                                bridge.getPermissionChecklist().any { it.first == "Reminders" && !it.second } -> {
                                    bridge.requestFeaturePermission("reminders")
                                    info = "Allow reminders, then choose the time again."
                                }
                                else -> {
                                    val saved = store.remind(list, id, plan.dueAtMillis) { alert, dueAt ->
                                        bridge.scheduleGoalReminder(alert, SnapList.ALERT_TITLE,
                                            SnapList.ALERT_BODY, dueAt, SnapList.ROUTE)
                                    }
                                    state = saved ?: store.load()
                                    info = if (saved == null) "Couldn’t set a reminder. Check notification access."
                                        else "Reminder set for " + plan.label + "."
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = p.border)
                    if (person != null) {
                        TextButton(onClick = {
                            if (!remove) remove = true
                            else if (commit(list, list.remove(id), id)) back()
                        }) {
                            Text(if (remove) "Confirm removal" else "Remove from this list",
                                fontSize = 16.sp, color = if (remove) p.danger else p.text)
                        }
                        if (remove) TextButton(onClick = { remove = false }) { Text("Keep nickname", color = p.text) }
                    }
                }
            }
        }
    }
}

private fun alertLabel(at: Instant, zone: TimeZone): String {
    val local = at.toLocalDateTime(zone)
    return "Reminder · " + local.date + " · " + local.time
}

@Composable
private fun StreakButton(label: String, enabled: Boolean = true, click: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk,
            disabledContainerColor = p.surfaceSubtle, disabledContentColor = p.muted)) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
