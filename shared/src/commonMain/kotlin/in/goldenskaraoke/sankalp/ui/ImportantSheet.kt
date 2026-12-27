package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.KnownAppEntry
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest
import `in`.goldenskaraoke.sankalp.brain.NoticeReadout
import `in`.goldenskaraoke.sankalp.platform.NoticeAccess
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock

private fun alertTime() = Clock.System.now().toEpochMilliseconds()

@Composable
internal fun PhoneToolsRow(open: (String) -> Unit) {
    val p = LocalGoldyPalette.current
    SmokedGlassCard(cornerRadius = 20.dp) {
        listOf(
            Triple("sheet:brief", "Important alerts", Icons.Rounded.Notifications),
            Triple("sheet:apps", "App shortcuts", Icons.Rounded.Apps),
            Triple("sheet:streaks", "Snapchat streaks", Icons.Rounded.PhotoCamera)
        ).forEachIndexed { index, (route, label, symbol) ->
            if (index > 0) HorizontalDivider(color = p.border)
            val target = `in`.goldenskaraoke.sankalp.brain.CursorLabel.named(label)
            val modifier = if (target == null) Modifier else Modifier.cursorTarget(target) { open(route); true }
            Row(modifier.fillMaxWidth().heightIn(min = 56.dp).goldyClick { open(route) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(symbol, null, tint = p.text, modifier = Modifier.size(21.dp))
                Text(label, Modifier.weight(1f), fontSize = 16.sp, color = p.text, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Rounded.ChevronRight, null, tint = p.muted)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ImportantIndicator(bridge: PlatformBridge, open: () -> Unit) {
    val owner = bridge.getLocalPref("auth_user_id")
    val revision by NoticeDigest.changes.collectAsState()
    val window = LocalWindowInfo.current
    val focused = window.isWindowFocused
    var count by remember(owner) { mutableIntStateOf(0) }
    LaunchedEffect(owner, revision, focused) {
        count = 0
        if (!focused || owner.isBlank() || NoticeAccess.rules(bridge).isEmpty()) return@LaunchedEffect
        delay(450)
        fun active() = window.isWindowFocused && owner == bridge.getLocalPref("auth_user_id") &&
            revision == NoticeDigest.changes.value && NoticeAccess.connected() && NoticeAccess.unlocked()
        while (active()) {
            val summary = NoticeAccess.read(bridge)
            if (!active()) break
            val expires = summary.nextExpiryAt ?: break
            count = summary.highPriorityCount
            if (count == 0) break
            // Only check access here. A new digest is needed at expiry or on an invalidation.
            while (active()) {
                val remaining = expires - alertTime()
                if (remaining <= 0) break
                delay(minOf(remaining, 1_000L))
            }
            count = 0
        }
        count = 0
    }
    if (count > 0 && focused) {
        val p = LocalGoldyPalette.current
        Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(24.dp)).goldyClick(open)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(8.dp).background(p.ink, RoundedCornerShape(4.dp)))
            Text(if (count == 1) "1 important alert" else "$count important alerts",
                color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun <T> RuleChoices(title: String, choices: List<T>, selected: T, label: (T) -> String, choose: (T) -> Unit) {
    if (choices.size < 2) return
    val p = LocalGoldyPalette.current
    Text(title, fontSize = 15.sp, color = p.muted, fontWeight = FontWeight.SemiBold)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { option -> SelectPill(label(option), option == selected, { choose(option) }) }
    }
}

/** Never read a notification until the signed-in user has saved an allowlist. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun ImportantSheet(bridge: PlatformBridge, speak: Boolean, close: () -> Unit) {
    val p = LocalGoldyPalette.current
    ModalBottomSheet(onDismissRequest = close, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val focus = LocalFocusManager.current
        val window = LocalWindowInfo.current
        val owner = remember { bridge.getLocalPref("auth_user_id") }
        var rules by remember { mutableStateOf(NoticeAccess.rules(bridge)) }
        var apps by remember { mutableStateOf<List<KnownAppEntry>?>(null) }
        var result by remember { mutableStateOf<NoticeDigest.Result?>(null) }
        var allowed by remember { mutableStateOf(false) }
        var request by remember { mutableIntStateOf(0) }
        var spoken by remember { mutableStateOf(false) }
        var note by remember { mutableStateOf("") }
        var picking by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf<NoticeDigest.Rule?>(null) }
        var query by remember { mutableStateOf("") }
        val revision by NoticeDigest.changes.collectAsState()

        fun current() = owner.isNotBlank() && bridge.getLocalPref("auth_user_id") == owner &&
            window.isWindowFocused && NoticeAccess.unlocked()

        fun save(next: List<NoticeDigest.Rule>) {
            if (current() && NoticeAccess.save(bridge, next)) {
                result = null
                rules = NoticeAccess.rules(bridge)
                editing = null
                picking = false
                query = ""
                note = if (rules.isEmpty()) "Alert checks are off." else "Saved on this phone."
                request++
            } else note = "Couldn’t save. Unlock your phone and try again."
        }

        DisposableEffect(Unit) { onDispose { if (spoken) bridge.stopAudio() } }
        LaunchedEffect(window.isWindowFocused, owner, request, revision) {
            if (!current()) {
                result = null
                apps = null
                if (spoken) bridge.stopAudio()
                return@LaunchedEffect
            }
            rules = NoticeAccess.rules(bridge)
            allowed = NoticeAccess.connected()
            if (apps == null) apps = NoticeAccess.installedApps().sortedBy { it.canonicalName }
            if (!current()) return@LaunchedEffect
            if (!allowed || rules.isEmpty()) {
                if (result != null && spoken) bridge.stopAudio()
                result = null
                if (speak && !spoken) {
                    spoken = true
                    bridge.speakLocalAnswer(NoticeReadout.setup(bridge.getLocalPref("active_voice_locale", "en-IN"), rules.isEmpty()))
                }
                return@LaunchedEffect
            }
            delay(180)
            val fresh = NoticeAccess.read(bridge)
            if (current() && NoticeAccess.connected() && rules == NoticeAccess.rules(bridge) &&
                revision == NoticeDigest.changes.value) {
                result = fresh
                if (speak && !spoken && !picking && editing == null) {
                    val language = bridge.getLocalPref("active_voice_locale", "en-IN")
                    NoticeReadout.describe(fresh, rules, language, alertTime())?.let { line ->
                        if (current() && NoticeAccess.connected()) {
                            spoken = true
                            bridge.speakLocalAnswer(line)
                        }
                    }
                }
            } else {
                result = null
            }
        }
        LaunchedEffect(window.isWindowFocused) {
            while (window.isWindowFocused) {
                val expires = result?.nextExpiryAt
                delay(expires?.let { (it - alertTime()).coerceIn(1L, 1_000L) } ?: 1_000L)
                if (!current() || !NoticeAccess.connected()) {
                    if (result != null && spoken) bridge.stopAudio()
                    result = null
                    allowed = false
                } else if (!allowed || result?.nextExpiryAt?.let { it <= alertTime() } == true) {
                    // A rule can expire without any notification listener callback.
                    if (result != null && spoken) bridge.stopAudio()
                    allowed = true
                    result = null
                    request++
                }
            }
        }

        val rule = editing
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when { rule != null -> "Choose alerts"; picking -> "Choose an app"; else -> "Important alerts" },
                    color = p.text, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                    modifier = Modifier.weight(1f))
                SelectPill(if (picking || rule != null) "Back" else "Close", false, {
                    when {
                        rule != null -> editing = null
                        picking -> { picking = false; query = "" }
                        else -> close()
                    }
                })
            }
            if (note.isNotBlank()) Text(note, color = p.text, fontSize = 14.sp)
            if (!window.isWindowFocused) {
                Spacer(Modifier.height(72.dp))
            } else if (rule != null) {
                Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(NoticeDigest.catalog[rule.packageName]?.canonicalName.orEmpty(), fontSize = 19.sp, color = p.text)
                    RuleChoices("What matters", NoticeDigest.typesFor(rule.packageName), rule.type, { it.label }) { editing = rule.copy(type = it) }
                    RuleChoices("Received within", NoticeDigest.Freshness.entries, rule.freshness, { it.label }) { editing = rule.copy(freshness = it) }
                    RuleChoices("Priority", NoticeDigest.Priority.entries, rule.priority, { it.label }) { editing = rule.copy(priority = it) }
                    RuleChoices("From", NoticeDigest.sendersFor(rule.packageName), rule.sender, { it.label }) { editing = rule.copy(sender = it) }
                    RuleChoices("Actions shown", NoticeDigest.Status.entries, rule.status, { it.label }) { editing = rule.copy(status = it) }
                    Text("Only matching public alerts are checked on this phone. A dot on Home means something is high priority. Nothing is sent, dismissed or uploaded.", fontSize = 15.sp, color = p.muted, lineHeight = 21.sp)
                    SelectPill("Save rule", true, { save((rules + rule).distinct()) }, Modifier.fillMaxWidth())
                }
            } else if (picking) {
                OutlinedTextField(query, { query = it.take(75) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search installed apps", maxLines = 1) }, colors = goldyFieldColors(),
                    shape = RoundedCornerShape(16.dp))
                val matches = apps.orEmpty().filter { it.canonicalName.contains(query.trim(), true) }
                LazyColumn(Modifier.weight(1f, false).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (matches.isEmpty()) item { Text(if (apps == null) "Checking apps…" else "No supported apps found.", color = p.muted) }
                    items(matches, key = { it.packageName }) { item ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).goldyClick {
                            focus.clearFocus()
                            editing = NoticeDigest.Rule(item.packageName)
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text(item.canonicalName, Modifier.weight(1f), fontSize = 17.sp, color = p.text)
                            Icon(Icons.Rounded.ChevronRight, null, tint = p.muted)
                        }
                        HorizontalDivider(color = p.border)
                    }
                }
            } else {
                Column(Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (rules.isEmpty()) {
                        Text("Choose apps for missed calls, deadlines, travel changes and other updates. Goldy checks on this phone and keeps no notification history.", color = p.text, fontSize = 16.sp, lineHeight = 23.sp)
                        Text(NoticeDigest.EXCLUSIONS, color = p.muted, fontSize = 15.sp)
                    } else if (!allowed) {
                        Text("Allow Goldy to read notifications in Android settings. Your filters control which public alerts appear here.", color = p.text, lineHeight = 22.sp)
                        SelectPill("Open notification settings", true, { bridge.openNotificationListenerSettings() }, Modifier.fillMaxWidth())
                    } else {
                        Text(result?.message ?: "Checking your apps…", fontSize = 16.sp, lineHeight = 22.sp, color = p.text)
                        result?.items?.forEach { item ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).goldyClick {
                                if (!current() || !NoticeAccess.open(bridge, item.packageName)) note = "Couldn’t open this app."
                                else close()
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.appName, fontWeight = FontWeight.SemiBold, color = p.text)
                                    Text(item.reason + " · " + if (item.ageMinutes == 0) "Just now" else "${item.ageMinutes} min ago", color = p.muted)
                                }
                                Icon(Icons.Rounded.OpenInNew, "Open ${item.appName}", tint = p.muted)
                            }
                            HorizontalDivider(color = p.border)
                        }
                        SelectPill("Check again", false, { request++ })
                    }
                    SelectPill(if (rules.isEmpty()) "Choose an app" else "Add a rule", rules.isEmpty(), {
                        note = ""; picking = true
                    }, Modifier.fillMaxWidth())
                    rules.forEach { entry ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(NoticeDigest.catalog[entry.packageName]?.canonicalName.orEmpty(), fontWeight = FontWeight.SemiBold, color = p.text)
                                Text(listOf(entry.type.label, entry.freshness.label, entry.priority.label, entry.sender.label, entry.status.label)
                                    .joinToString(" · "), color = p.muted, fontSize = 13.sp, lineHeight = 19.sp)
                            }
                            IconButton(onClick = { save(rules - entry) }) { Icon(Icons.Rounded.Close, "Remove rule", tint = p.text) }
                        }
                    }
                    if (rules.isNotEmpty()) SelectPill("Turn off alert checks", false, { save(emptyList()) })
                }
            }
        }
    }
}
