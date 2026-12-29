package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.brain.CursorPractice
import `in`.goldenskaraoke.sankalp.brain.CursorPractice.Target
import `in`.goldenskaraoke.sankalp.brain.PracticeHost
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun CursorPracticeSheet(bridge: PlatformBridge, owner: String, close: () -> Unit) {
    var exploring by remember(owner) { mutableStateOf(false) }
    if (exploring) {
        ExerciseSheet(bridge, owner, back = { exploring = false }, close = close)
        return
    }
    val palette = LocalGoldyPalette.current
    val lesson = remember(owner) { CursorPractice(owner) }
    var state by remember(lesson) { mutableStateOf(lesson.state) }
    val clock = remember(lesson) { TimeSource.Monotonic.markNow() }
    var nextId by remember(lesson) { mutableLongStateOf(0) }
    var input by remember(lesson) { mutableStateOf("") }

    fun submit(raw: String) {
        if (bridge.getLocalPref("auth_user_id") != owner) {
            lesson.close()
            close()
            return
        }
        if (BasicActions90kEngine.isEmergencyStop(raw)) {
            lesson.close()
            bridge.stopAllVoiceNow()
            close()
            return
        }
        CursorControls.invalidate()
        val previousPage = state.page
        state = lesson.step(owner, ++nextId, raw, clock.elapsedNow().inWholeMilliseconds)
        PracticeHost.offerFollowUp(owner, !state.paused && (state.target != null || state.choosing ||
            state.page != previousPage))
    }

    ModalBottomSheet(onDismissRequest = close, containerColor = palette.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // The containing activity loses focus when the bottom sheet opens. Use the sheet window.
        val sheetFocused = LocalWindowInfo.current.isWindowFocused
        DisposableEffect(lesson, sheetFocused) {
            val detach = if (sheetFocused) PracticeHost.attach(owner, ::submit) else null
            if (!sheetFocused && nextId > 0) submit("Wait")
            onDispose { detach?.invoke() }
        }
        DisposableEffect(lesson) { onDispose { lesson.close() } }
        LaunchedEffect(nextId) {
            if (state.target != null || state.choosing) {
                delay(15_010)
                if (lesson.expire(clock.elapsedNow().inWholeMilliseconds)) {
                    CursorControls.invalidate()
                    PracticeHost.offerFollowUp(owner, false)
                    state = lesson.state
                }
            }
        }
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Cursor practice", Modifier.weight(1f).semantics { heading() },
                    color = palette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close", color = palette.text) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Try the next step or type your own. Only these sample items can change. No microphone needed.",
                    color = palette.muted, fontSize = 16.sp, lineHeight = 22.sp)
                OutlinedButton(
                    onClick = { CursorControls.invalidate(); exploring = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Explore tasks", color = palette.text) }
                LessonBoard(state, ::submit)
                Text(state.feedback, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    fontSize = 16.sp, color = palette.text, lineHeight = 22.sp)
                Button(onClick = { submit(state.next) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.ink, contentColor = palette.onInk)) {
                    Text("Try “${state.next}”", fontSize = 16.sp)
                }
                PracticeWorkshopPanel(owner, paused = state.paused || !sheetFocused)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it.take(240) }, Modifier.weight(1f),
                    singleLine = true, label = { Text("Practice command") })
                TextButton(onClick = { submit(input); input = "" }, enabled = input.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Try", color = palette.text) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ submit(if (state.paused) "Resume" else "Wait") }) {
                    Text(if (state.paused) "Resume" else "Pause", color = palette.text)
                }
                TextButton({ submit("Start over") }) { Text("Start over", color = palette.text) }
                TextButton({ submit("Goldy stop") }) { Text("Stop", color = palette.danger) }
            }
        }
    }
}

@Composable
private fun LessonBoard(state: CursorPractice.Lesson, submit: (String) -> Unit) {
    val p = LocalGoldyPalette.current
    val ink = if (state.white) Color.Black else p.text
    val background = if (state.white) Color.White else p.surface
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().background(background, shape).border(1.dp, p.border, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun item(target: Target, name: String, number: Int, command: String) {
            val pointed = state.target == target
            val badge = state.choosing && number > 0
            val editing = state.field == target
            val outline = if (pointed && state.mark == CursorPractice.Mark.Circle) CircleShape else shape
            val border = if (pointed) Modifier.border(2.dp, ink, outline) else Modifier
            TextButton(onClick = { submit(command) },
                modifier = Modifier.fillMaxWidth().absolutePadding(
                    left = if (number == 2) 32.dp else 0.dp,
                    right = if (number == 1) 32.dp else 0.dp
                ).heightIn(min = 48.dp).then(border)
                    .semantics { selected = pointed }) {
                if (badge) Text(number.toString(), color = background,
                    modifier = Modifier.background(ink, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
                if (pointed) PracticeTip(ink, state.mark == CursorPractice.Mark.Trail)
                Spacer(Modifier.width(8.dp))
                Text(name, color = ink, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (number > 0) Text(if (editing) "Editing" else "Search", color = ink, fontWeight = FontWeight.Bold)
            }
        }
        item(Target.Library, "Library", 1, if (state.choosing) "first" else "Point to Search")
        item(Target.Notes, "Notes", 2, if (state.choosing) "second" else "Point to Search")
        if (state.target == Target.Center) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PracticeTip(ink, false)
        }
        if (state.field != null || state.draft.isNotBlank()) {
            Text("Unsent draft", color = ink, fontSize = 14.sp)
            Text(state.draft.ifBlank { "Start with “Type…”" }, color = ink, fontSize = 17.sp)
        }
        HorizontalDivider(color = p.border)
        Text("Sample results   ·   ${state.page + 1} / 2", color = ink, fontSize = 14.sp)
        item(Target.FirstResult, state.visible[0], 0, "Show me the first result")
        item(Target.SecondResult, state.visible[1], 0, "Show me the second result")
        state.opened?.let {
            Text(it, fontWeight = FontWeight.Bold, color = ink)
            Text(if (state.results.first().startsWith("How")) "Plants use oxygen to release energy from sugar."
                else "Leaves use light to turn water and carbon dioxide into sugar.", color = ink, lineHeight = 22.sp)
        }
    }
}

@Composable
private fun PracticeTip(ink: Color, trail: Boolean) {
    Canvas(Modifier.size(18.dp).semantics { contentDescription = "Cursor" }) {
        drawCircle(ink, style = Stroke(width = 2.dp.toPx()))
        if (!trail) drawCircle(ink, radius = 3.dp.toPx())
        else drawLine(ink, Offset(center.x, size.height), Offset(center.x, 0f), strokeWidth = 2.dp.toPx())
    }
}
