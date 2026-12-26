package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.AppShortcut
import `in`.goldenskaraoke.sankalp.brain.AppShortcuts
import `in`.goldenskaraoke.sankalp.brain.DiscoveryRoutes
import `in`.goldenskaraoke.sankalp.brain.ShortcutLaunch
import `in`.goldenskaraoke.sankalp.brain.ShortcutForm
import `in`.goldenskaraoke.sankalp.brain.ShortcutGroup
import `in`.goldenskaraoke.sankalp.brain.ShortcutTravel
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.platform.launchAppShortcut
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppShortcutsSheet(
    bridge: PlatformBridge, onClose: () -> Unit, initialSearch: String = "", initialRoute: String = ""
) {
    val p = LocalGoldyPalette.current
    val owner = remember { bridge.getLocalPref("auth_user_id") }
    val close by rememberUpdatedState(onClose)
    var selected by remember { mutableStateOf<AppShortcut?>(null) }
    var library by remember(initialRoute) {
        mutableStateOf(initialRoute == DiscoveryRoutes.LIBRARY || DiscoveryRoutes.fromRoute(initialRoute) != null)
    }
    var query by remember(initialSearch) { mutableStateOf(initialSearch.takeIf { AppShortcuts.safe(it, 90) }.orEmpty()) }
    var group by remember { mutableStateOf<ShortcutGroup?>(null) }
    val list = rememberLazyListState()
    val options = remember(query, group, bridge.isAndroid) { AppShortcuts.search(query, bridge.isAndroid, group) }
    LaunchedEffect(query, group) { list.scrollToItem(0) }
    LaunchedEffect(Unit) { VoiceLevel.stops.collect { close() } }
    fun handoff(plan: ShortcutLaunch, unavailable: () -> Unit) {
        if (bridge.getLocalPref("auth_user_id") != owner) close()
        else launchAppShortcut(plan) { opened -> if (opened) close() else unavailable() }
    }

    ModalBottomSheet(
        onDismissRequest = onClose, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (library) {
                DiscoveryPanel(
                    initialRoute, if (initialRoute.isEmpty() || initialRoute == "sheet:apps") query else "", bridge.isAndroid,
                    back = { library = false }, handoff = ::handoff
                )
                return@Column
            }
            val action = selected
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    if (action != null) Text(action.app, color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                    Text(action?.title ?: "App shortcuts", color = p.text, fontWeight = FontWeight.Bold,
                        fontSize = 24.sp, lineHeight = 29.sp)
                }
                TextButton(onClick = { if (action == null) close() else selected = null }) {
                    Text(if (action == null) "Close" else "Back", color = p.text, fontSize = 16.sp)
                }
            }
            if (action == null) {
                OutlinedTextField(
                    value = query, onValueChange = { if (it.length <= 90) query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = goldyFieldColors(), shape = RoundedCornerShape(16.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = p.muted) },
                    placeholder = { Text("Search apps or actions", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = if (query.isEmpty()) null else ({
                        IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search", tint = p.text) }
                    })
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectPill("All", group == null, { group = null })
                    for (item in ShortcutGroup.entries) {
                        if (bridge.isAndroid || item != ShortcutGroup.Write) {
                            SelectPill(item.label, group == item, { group = item })
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f, false), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (group == null || group == ShortcutGroup.Study) item {
                        DiscoveryEntry { library = true }
                    }
                    if (options.isEmpty()) item {
                        Text("No matching shortcut. Try a different app or action.", color = p.muted, fontSize = 16.sp)
                        TextButton(onClick = { query = ""; group = null }) { Text("Show all", color = p.text) }
                    }
                    items(options, key = { it.name }) { item ->
                        HorizontalDivider(color = p.border)
                        Row(
                            Modifier.fillMaxWidth().goldyClick { selected = item }.padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(when (item.group) {
                                ShortcutGroup.Write -> Icons.Rounded.Edit
                                ShortcutGroup.Travel -> Icons.Rounded.Map
                                ShortcutGroup.Study -> Icons.AutoMirrored.Rounded.MenuBook
                                ShortcutGroup.Media -> Icons.Rounded.Headphones
                                ShortcutGroup.Phone -> Icons.Rounded.Tune
                            }, null, tint = p.text)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(item.title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                Text(item.app, fontSize = 15.sp, lineHeight = 20.sp, color = p.muted)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = p.muted)
                        }
                    }
                }
            } else key(action) {
                Column(Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ShortcutEditor(action, launch = ::handoff)
                }
            }
        }
    }
}

@Composable
internal fun ShortcutEditor(
    action: AppShortcut, initialInput: String = "", initialSubject: String = "",
    launch: (ShortcutLaunch, () -> Unit) -> Unit
) {
    val p = LocalGoldyPalette.current
    val zone = remember { TimeZone.currentSystemDefault() }
    val now = remember { Clock.System.now().toLocalDateTime(zone) }
    val form = action.form
    val needsText = form !in setOf(ShortcutForm.Agenda, ShortcutForm.Settings, ShortcutForm.Section)
    val multiline = form in setOf(ShortcutForm.Message, ShortcutForm.Mail, ShortcutForm.Note)
    var input by remember { mutableStateOf(initialInput) }
    var extra by remember { mutableStateOf(initialSubject) }
    var travel by remember { mutableStateOf(ShortcutTravel.Transit) }
    var offset by remember { mutableIntStateOf(if (form == ShortcutForm.Event && now.hour == 23) 1 else 0) }
    var time by remember { mutableStateOf(((now.hour + 1) % 24).toString().padStart(2, '0') + ":00") }
    var duration by remember { mutableIntStateOf(30) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val day = now.date.plus(offset, DateTimeUnit.DAY)
    val notice = when (form) {
        ShortcutForm.Message, ShortcutForm.Mail -> "Choose the recipient and review your words in " + action.app + " before sending."
        ShortcutForm.Note -> "Check your note here. Opening " + action.app + " shares the text with that app."
        ShortcutForm.Directions -> "Use public places. If you leave the start blank, Maps may use your current location."
        ShortcutForm.Event -> "Choose a time this week. Review the details in Calendar before saving."
        ShortcutForm.Agenda -> "Pick a day to view in your calendar."
        ShortcutForm.Section -> "Open your saved playlist in YouTube or your browser. You may need to sign in."
        ShortcutForm.Search -> "Your search goes to " + action.app + " in the app or your browser."
        ShortcutForm.Settings -> "Review this setting on your phone. You choose whether to change it."
    }
    Text(notice, color = p.muted, fontSize = 15.sp, lineHeight = 22.sp)

    @Composable
    fun field(label: String, hint: String, value: String, max: Int, many: Boolean = false, change: (String) -> Unit) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                if (it.length <= max) { change(it); problem = "" }
                else problem = "Use up to " + max + " characters."
            },
            enabled = !busy, singleLine = !many, minLines = if (many) 3 else 1, maxLines = if (many) 6 else 1,
            modifier = Modifier.fillMaxWidth(), colors = goldyFieldColors(), shape = RoundedCornerShape(16.dp),
            label = { Text(label) }, textStyle = TextStyle(fontSize = 17.sp, fontFeatureSettings = "tnum"),
            placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        )
    }

    if (form == ShortcutForm.Mail) field("Subject · optional", "Tomorrow’s meeting", extra, 90) { extra = it }
    if (form == ShortcutForm.Directions) field("Start · optional", "Current location", extra, 90) { extra = it }
    if (needsText) field(when (form) {
        ShortcutForm.Note -> "Note"
        ShortcutForm.Event -> "Event name"
        ShortcutForm.Message, ShortcutForm.Mail -> "Message"
        ShortcutForm.Directions -> "Destination"
        else -> if (action == AppShortcut.Forecast) "City" else "Search for"
    }, action.hint, input, action.textLimit, multiline) { input = it }

    if (form == ShortcutForm.Directions) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (mode in ShortcutTravel.entries) SelectPill(mode.label, mode == travel, { travel = mode; problem = "" })
        }
    }
    if (form == ShortcutForm.Agenda || form == ShortcutForm.Event) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0..6) {
                val d = now.date.plus(i, DateTimeUnit.DAY)
                val label = when (i) {
                    0 -> "Today"
                    1 -> "Tomorrow"
                    else -> d.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() } + " " + d.dayOfMonth
                }
                SelectPill(label, i == offset, { offset = i; problem = "" })
            }
        }
        if (form == ShortcutForm.Event) {
            field("Start time · 24-hour", "18:30", time, 5) { time = it }
            Text("Duration", color = p.text, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (minutes in AppShortcuts.durations) {
                    SelectPill(minutes.toString() + " min", minutes == duration, { duration = minutes; problem = "" })
                }
            }
        }
    }

    if (needsText) Text("Leave out private details, codes and payment information.",
        color = p.muted, fontSize = 14.sp, lineHeight = 20.sp)
    if (problem.isNotBlank()) Text(problem, color = p.text, fontSize = 15.sp, lineHeight = 21.sp)
    Button(
        enabled = !busy && (!needsText || input.isNotBlank()),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk),
        onClick = {
            val plan = AppShortcuts.plan(action, input, extra, travel, day, time, duration, zone = zone)
            if (plan == null) {
                problem = when {
                    needsText && (!AppShortcuts.safe(input, action.textLimit) ||
                        (extra.isNotBlank() && !AppShortcuts.safe(extra, 90))) -> "Remove private information, links or codes and try again."
                    form == ShortcutForm.Event -> "Use a future date and a time like 18:30."
                    form == ShortcutForm.Directions -> "Choose a different starting point and destination."
                    else -> "Check your entry and try again."
                }
            } else {
                busy = true
                launch(plan) {
                    busy = false
                    problem = "This app or section couldn’t open. Check that it’s available on this phone."
                }
            }
        }
    ) {
        Text(when (form) {
            ShortcutForm.Settings -> "Open settings"
            ShortcutForm.Event -> "Review in Calendar"
            ShortcutForm.Directions -> "Preview route"
            ShortcutForm.Search -> "Search"
            else -> "Open " + action.app
        }, fontSize = 16.sp)
    }
}
