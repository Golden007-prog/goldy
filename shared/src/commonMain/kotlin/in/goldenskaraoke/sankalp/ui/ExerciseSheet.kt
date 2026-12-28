package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.brain.PracticeHost
import `in`.goldenskaraoke.sankalp.brain.TaskFrame
import `in`.goldenskaraoke.sankalp.brain.TaskSession
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun ExerciseSheet(bridge: PlatformBridge, owner: String, back: () -> Unit, close: () -> Unit, initialId: Int = 0) {
    val palette = LocalGoldyPalette.current
    val session = remember(owner) { TaskSession(owner) }
    val clock = remember(session) { TimeSource.Monotonic.markNow() }
    var current by remember(session) { mutableStateOf<TaskFrame?>(null) }
    var revision by remember(session) { mutableLongStateOf(0L) }
    var input by remember(session) { mutableStateOf("") }
    var filter by remember(session) { mutableStateOf("") }
    var offset by remember(session) { mutableIntStateOf(0) }
    var group by remember(session) { mutableStateOf<Int?>(null) }
    fun now() = clock.elapsedNow().inWholeMilliseconds
    fun resetTurn() {
        CursorControls.invalidate()
        PracticeHost.offerFollowUp(owner, false)
        revision++
    }
    fun exit() {
        resetTurn()
        session.close()
        close()
    }
    fun sameOwner() = owner.isNotBlank() && bridge.getLocalPref("auth_user_id") == owner
    fun start(id: Int) {
        if (!sameOwner()) return exit()
        resetTurn()
        input = ""
        current = session.start(owner, id, now()) ?: return exit()
    }
    fun submit(raw: String) {
        if (BasicActions90kEngine.isEmergencyStop(raw)) {
            bridge.stopAllVoiceNow()
            return exit()
        }
        if (!sameOwner()) return exit()
        if (current == null) return
        resetTurn()
        val state = session.step(owner, raw, now()) ?: return exit()
        current = state
        PracticeHost.offerFollowUp(owner, !state.paused && (state.choosing || state.target != null))
    }
    LaunchedEffect(session, initialId) {
        if (initialId > 0) start(initialId)
    }
    ModalBottomSheet(onDismissRequest = ::exit, containerColor = palette.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val focused = LocalWindowInfo.current.isWindowFocused
        val frame = current
        val dispatch by rememberUpdatedState<(String) -> Unit>(::submit)
        DisposableEffect(session, focused, frame?.card?.id) {
            val detach = if (focused) PracticeHost.attach(owner) { dispatch(it) } else null
            if (!focused && frame != null && !frame.paused) {
                input = ""
                submit("I’ll take over")
            }
            onDispose { detach?.invoke() }
        }
        DisposableEffect(session) { onDispose { session.close() } }
        LaunchedEffect(revision) {
            if (frame?.target != null || frame?.choosing == true) {
                delay(15_010)
                submit("Expire")
            }
        }
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    resetTurn()
                    if (frame == null) back() else { current = null; input = "" }
                }) { Text(if (frame == null) "Back" else "All tasks", color = palette.text) }
                Text(frame?.card?.kind ?: "Explore tasks", color = palette.text, fontWeight = FontWeight.Bold,
                    fontSize = 18.sp, modifier = Modifier.weight(1f).semantics { heading() })
                TextButton(onClick = { submit("Goldy stop") }) { Text("Stop", color = palette.danger) }
            }
            if (frame == null) {
                val page = remember(filter, group, offset) { session.browse(filter, group, offset) }
                if (page == null) {
                    Text("Tasks are unavailable on this build. You can still try the first lesson.", color = palette.text)
                    return@Column
                }
                OutlinedTextField(filter, { filter = it.take(80); offset = 0 },
                    label = { Text("Search or enter #ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = group == null, onClick = { group = null; offset = 0 }, label = { Text("All") })
                    page.groups.forEachIndexed { i, name ->
                        FilterChip(selected = group == i, onClick = { group = i; offset = 0 }, label = { Text(name) })
                    }
                }
                Text("${page.total} practice tasks · Choose a pair, then make an unsent draft.",
                    color = palette.muted, fontSize = 15.sp)
                key(filter, group, offset) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        if (page.items.isEmpty()) Text("Try a different word or choose All.", color = palette.text)
                        page.items.forEach { item ->
                            TextButton(onClick = { start(item.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text("#${item.id} · ${item.kind}", color = palette.muted, fontSize = 13.sp)
                                    Text(item.title, color = palette.text, fontSize = 16.sp)
                                }
                            }
                            HorizontalDivider(color = palette.border)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { offset -= 8 }, enabled = offset > 0) { Text("Previous") }
                    TextButton(onClick = { start((1..page.available).random()) }, enabled = page.available > 0) { Text("Surprise me") }
                    TextButton(onClick = { offset += 8 }, enabled = offset + 8 < page.total) { Text("Next") }
                }
            } else {
                key(frame.card.id) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExerciseCards(frame, ::submit)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(input, { input = it.take(240) }, Modifier.weight(1f),
                        singleLine = true, label = { Text("Practice command") })
                    TextButton(onClick = { submit(input); input = "" }, enabled = input.isNotBlank()) { Text("Try") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ submit(if (frame.paused) "Resume" else "I’ll take over") }) {
                        Text(if (frame.paused) "Resume" else "Pause", color = palette.text)
                    }
                    TextButton({ start(frame.card.id) }) { Text("Start over", color = palette.text) }
                    TextButton({ exit() }) { Text("Close", color = palette.text) }
                }
            }
        }
    }
}

@Composable
private fun ExerciseCards(state: TaskFrame, submit: (String) -> Unit) {
    val p = LocalGoldyPalette.current
    Text("Task #${state.card.id} · Only these example cards can change.", color = p.muted)
    listOf(state.card.left, state.card.right).forEachIndexed { index, label ->
        val pointed = state.target == index
        val shape = RoundedCornerShape(14.dp)
        TextButton(
            onClick = { submit(if (index == 0) "The first one" else "The second one") },
            enabled = !state.paused,
            modifier = Modifier.fillMaxWidth()
                .absolutePadding(left = if (index == 1) 30.dp else 0.dp, right = if (index == 0) 30.dp else 0.dp)
                .heightIn(min = 56.dp).border(if (pointed) 2.dp else 1.dp, if (pointed) p.ink else p.border, shape)
                .semantics { selected = pointed }
        ) {
            if (pointed) Box(Modifier.size(14.dp).background(p.ink, RoundedCornerShape(7.dp)))
            Text("  ${index + 1} · $label", Modifier.weight(1f), fontSize = 16.sp, color = p.text)
        }
    }
    if (state.opened != null) {
        Text(if (state.opened == 0) state.left_detail else state.right_detail, color = p.text, fontSize = 16.sp)
    }
    Text(state.feedback, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = p.text)
    if (state.next.isNotEmpty()) {
        Button(onClick = { submit(state.next) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) {
            Text("Try “${state.next}”", fontSize = 16.sp)
        }
    }
    if (state.output.isNotEmpty()) {
        HorizontalDivider(color = p.border)
        Text("Unsent draft", color = p.muted)
        SelectionContainer { Text(state.output, color = p.text, lineHeight = 23.sp, fontSize = 16.sp) }
    }
}
