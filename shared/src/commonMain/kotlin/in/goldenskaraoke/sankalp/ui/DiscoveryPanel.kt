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
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.*

@Composable
internal fun DiscoveryEntry(open: () -> Unit) {
    val p = LocalGoldyPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).goldyClick(open),
        color = p.surfaceSubtle, shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = p.text)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Study library", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Find a lesson, try a topic or prepare a study note.", color = p.muted,
                    fontSize = 15.sp, lineHeight = 21.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = p.text)
        }
    }
}

@Composable
private fun ResourceRow(title: String, detail: String, onClick: () -> Unit) {
    val p = LocalGoldyPalette.current
    HorizontalDivider(color = p.border)
    Row(Modifier.fillMaxWidth().goldyClick(onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = p.text, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
            if (detail.isNotEmpty()) Text(detail, color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = p.muted)
    }
}

@Composable
internal fun ColumnScope.DiscoveryPanel(
    initialRoute: String, initialQuery: String, android: Boolean, back: () -> Unit,
    handoff: (ShortcutLaunch, () -> Unit) -> Unit
) {
    val p = LocalGoldyPalette.current
    val initial = remember(initialRoute) { DiscoveryRoutes.fromRoute(initialRoute) }
    var topic by remember { mutableStateOf(initial?.topic) }
    var purpose by remember { mutableStateOf(initial?.purpose?.takeIf { android || it.form == null }) }
    var group by remember { mutableStateOf<DiscoveryGroup?>(null) }
    var subject by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf(initialQuery.takeIf { AppShortcuts.safe(it, 90) }.orEmpty()) }
    val chosen = topic
    val request = purpose
    val results = remember(query, group, subject) {
        DiscoveryRoutes.search(query, group).filter { subject == null || it.subject == subject }
    }
    val topics = rememberLazyListState()
    val subjects = rememberLazyListState()
    val sections = DiscoverySection.entries.filter { android || it != DiscoverySection.Prepare }
    var section by remember { mutableStateOf(purpose?.section ?: DiscoverySection.Learn) }
    val actions = rememberLazyListState()
    LaunchedEffect(group, subject, query) {
        topics.scrollToItem(0)
        if (subject == null && query.isBlank()) subjects.scrollToItem(0)
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            val subtitle = if (request != null) request.app else chosen?.subject
            if (subtitle != null) Text(subtitle, color = p.muted, fontSize = 15.sp)
            Text(chosen?.name ?: subject ?: "Study library", color = p.text, fontSize = 23.sp,
                lineHeight = 28.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = {
            when {
                request != null -> purpose = null
                chosen != null -> topic = null
                subject != null -> { subject = null; query = "" }
                else -> back()
            }
        }) { Text("Back", color = p.text, fontSize = 16.sp) }
    }
    val panel = Modifier.fillMaxWidth().weight(1f, false)
    val chips = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp)
    if (chosen == null) {
        OutlinedTextField(
            value = query, onValueChange = { if (it.length <= 90) query = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), colors = goldyFieldColors(), shape = RoundedCornerShape(16.dp),
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = p.muted) },
            placeholder = { Text("Search topics", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = if (query.isEmpty()) null else ({
                IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search", tint = p.text) }
            })
        )
        if (subject == null) {
            Row(chips, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectPill("All", group == null, { group = null })
                for (item in DiscoveryGroup.entries) {
                    SelectPill(item.label, group == item, { group = item })
                }
            }
        }
        if (query.isBlank() && subject == null) {
            val groups = remember(group) { results.groupBy { it.subject }.toList() }
            LazyColumn(panel, state = subjects, contentPadding = PaddingValues(bottom = 24.dp)) {
                items(groups, key = { it.first }) { (label, samples) ->
                    ResourceRow(label, samples.take(2).joinToString(" · ") { it.name }) { subject = label }
                }
            }
        } else {
            LazyColumn(panel, state = topics, contentPadding = PaddingValues(bottom = 24.dp)) {
                if (results.isEmpty()) item {
                    Text("No topics match. Try a shorter word or browse another subject.",
                        color = p.muted, fontSize = 16.sp, lineHeight = 23.sp)
                    TextButton(onClick = { group = null; subject = null; query = "" }) {
                        Text("Browse all subjects", color = p.text)
                    }
                }
                items(results, key = { it.id }) { result ->
                    ResourceRow(result.name, if (subject == null) result.subject else "") {
                        topic = result
                        section = DiscoverySection.Learn
                    }
                }
            }
        }
    } else if (request == null) {
        Row(chips, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (item in sections) {
                SelectPill(item.label, item == section, { section = item })
            }
        }
        LaunchedEffect(section, chosen) { actions.scrollToItem(0) }
        val choices = remember(chosen, section) {
            DiscoveryPurpose.entries.filter { it.section == section && it.supports(chosen) }
        }
        LazyColumn(panel, state = actions, contentPadding = PaddingValues(bottom = 24.dp)) {
            items(choices, key = { it.id }) { option ->
                ResourceRow(option.label, option.app) { purpose = option }
            }
        }
    } else key(chosen.id, request.id) {
        val selection = DiscoveryRoutes.Selection(chosen, request)
        val app = request.form
        Column(panel.verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(request.label, color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp)
            if (app != null) {
                ShortcutEditor(app, request.query(chosen), request.subject(chosen), handoff)
            } else {
                val destination = remember { request.link(chosen) }
                var problem by remember { mutableStateOf(false) }
                var busy by remember { mutableStateOf(false) }
                Surface(shape = RoundedCornerShape(16.dp), color = p.surfaceSubtle, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Search for", color = p.muted, fontSize = 14.sp)
                        Text(request.query(chosen), color = p.text, fontSize = 18.sp, lineHeight = 25.sp)
                    }
                }
                Text("Open " + request.app + " or your browser to see matching results.",
                    color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                if (problem || destination == null) {
                    Text("This search couldn’t open. Choose another resource or check your browser.",
                        color = p.text, fontSize = 15.sp, lineHeight = 21.sp)
                }
                Button(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = destination != null && !busy,
                    onClick = {
                        if (destination != null) {
                            busy = true
                            handoff(destination) { busy = false; problem = true }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                ) { Text("Open " + request.app, fontSize = 16.sp) }
            }
            Text("Say “Hey Goldy, " + selection.command + "” to return here.",
                color = p.muted, fontSize = 14.sp, lineHeight = 21.sp)
        }
    }
}
