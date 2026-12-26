package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.network.*
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** Activity selection stays in Coach. Exercises and the user's answers live only in this sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PracticeSheet(
    routine: EverydayScenarios.Routine, locale: String, bridge: PlatformBridge,
    repo: ConsumerRepository, initial: PracticeTool? = null, onClose: () -> Unit
) {
    val p = LocalGoldyPalette.current
    val owner = remember(bridge, routine.ordinal) { bridge.getLocalPref("auth_user_id") }
    var selectedTool by remember(routine.ordinal, locale, initial) { mutableStateOf(initial) }
    var revision by remember { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    val tool = selectedTool
    val leaveExercise = { selectedTool = null }

    ModalBottomSheet(
        onDismissRequest = onClose, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(routine.title, fontSize = 15.sp, lineHeight = 21.sp, color = p.muted)
                    Text(tool?.label ?: "Practise", fontWeight = FontWeight.Bold, color = p.text,
                        fontSize = 23.sp, lineHeight = 28.sp)
                }
                TextButton(onClick = if (tool == null) onClose else leaveExercise) {
                    Text("Back", color = p.text, fontSize = 16.sp)
                }
            }
            if (tool == null) {
                LazyColumn(Modifier.weight(1f, false), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Text("Choose an exercise to get an online example. Goldy checks your answers here on your phone.",
                            fontSize = 15.sp, lineHeight = 21.sp, color = p.muted, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    items(PracticeTool.entries, key = { it.id }) { option ->
                        HorizontalDivider(color = p.border)
                        Row(
                            Modifier.fillMaxWidth().goldyClick { selectedTool = option }.padding(vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(option.label, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                Text(option.help, fontSize = 15.sp, lineHeight = 21.sp, color = p.muted)
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = p.muted)
                        }
                    }
                }
            } else key(owner, routine.ordinal, locale, tool, revision) {
                Text("Say “Hey Goldy, ${PracticeRequests.Selection(routine, tool).command}”",
                    color = p.muted, fontSize = 13.sp, lineHeight = 18.sp)
                var exercise by remember { mutableStateOf<PracticeExercise?>(null) }
                var problem by remember { mutableStateOf<String?>(null) }
                val retry = { revision += 1 }
                LaunchedEffect(Unit) { VoiceLevel.stops.collect { leaveExercise() } }
                LaunchedEffect(Unit) {
                    fun current() = owner.isNotBlank() && bridge.getLocalPref("auth_user_id") == owner
                    val signIn = "Sign in again to practise."
                    val unavailable = "Couldn’t prepare this example. Check your connection or choose another exercise."
                    if (!current()) {
                        problem = signIn
                        return@LaunchedEffect
                    }
                    val result = try {
                        withTimeoutOrNull(45_000L) { repo.practice(bridge, owner, routine, tool, locale) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) { null }
                    ensureActive()
                    if (!current()) problem = signIn
                    else when (result) {
                        is ExerciseReply.Success -> {
                            val example = result.exercise
                            if (example.routineId != routine.ordinal || example.tool != tool || example.rows.isEmpty()) {
                                problem = unavailable
                            } else exercise = example
                        }
                        is ExerciseReply.Error -> problem = result.message.ifBlank { unavailable }
                        null -> problem = unavailable
                    }
                }
                val example = exercise
                if (example != null) {
                    PracticeSession(example, bridge, repo, leaveExercise, retry)
                } else {
                    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (problem == null) CircularProgressIndicator(Modifier.size(20.dp), color = p.ink, strokeWidth = 2.dp)
                            Text(problem ?: "Preparing your example…", color = p.text, fontSize = 16.sp, lineHeight = 23.sp,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        if (problem == null) PracticeButton("Cancel", action = leaveExercise)
                        else PracticeButton("Try again", action = retry)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PracticeSession(
    exercise: PracticeExercise, bridge: PlatformBridge, repo: ConsumerRepository,
    done: () -> Unit, another: () -> Unit
) {
    val p = LocalGoldyPalette.current
    val tool = exercise.tool
    var answers by remember { mutableStateOf(emptyList<Int>()) }
    var attempt by remember { mutableStateOf("") }
    var position by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf<PracticeFeedback?>(null) }
    val result = feedback
    val rows = remember(answers) { exercise.visibleRows(answers) }
    val checked = remember(answers, attempt) { exercise.check(answers, attempt) }

    key(position, result) {
        Column(
            Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (result != null) {
                Text(result.message, fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold,
                    color = p.text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                result.notes.forEachIndexed { index, note ->
                    if (index == 0 && tool == PracticeTool.Privacy) {
                        Text("After hiding private details", color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                    Text(note, color = p.text, fontSize = 16.sp, lineHeight = 24.sp)
                }
                PracticeListen(bridge, (listOf(result.message) + result.notes).joinToString("\n"), "Listen to feedback")
                HorizontalDivider(color = p.border)
                if (result.matched) PracticeButton("Done", action = done)
                else PracticeButton("Try again") {
                    answers = emptyList()
                    position = 0
                    attempt = ""
                    feedback = null
                }
                TextButton(onClick = another, modifier = Modifier.fillMaxWidth()) {
                    Text("Get another example", color = p.text, fontSize = 16.sp)
                }
                return@Column
            }

            Text(exercise.prompt, color = p.text, fontSize = 18.sp, lineHeight = 26.sp)
            if (tool != PracticeTool.Repeat) {
                val words = remember(position, answers) { exercise.spokenPart(rows, answers, position) }
                PracticeListen(bridge, words, "Listen")
            }
            var continueInstead = false
            when (tool) {
                PracticeTool.Sequence -> {
                    PracticeHint("Choose the steps in order. The numbers show your choices.")
                    rows.forEachIndexed { index, row ->
                        val rank = answers.indexOf(index)
                        PracticeChoice(row.text, rank >= 0, enabled = rank < 0,
                            rank = (rank + 1).takeIf { it > 0 }) {
                            if (index !in answers) answers = answers + index
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { answers = answers.dropLast(1) }, enabled = answers.isNotEmpty()) {
                            Text("Undo last", fontSize = 16.sp)
                        }
                        TextButton(onClick = { answers = emptyList() }, enabled = answers.isNotEmpty()) {
                            Text("Start over", fontSize = 16.sp)
                        }
                    }
                }
                PracticeTool.Privacy, PracticeTool.Compare -> {
                    val compare = tool == PracticeTool.Compare
                    PracticeHint(if (compare) "Choose every pair where the words changed."
                        else "Choose every part you would hide before sharing.")
                    rows.forEachIndexed { index, row ->
                        PracticeChoice(row.text, index in answers, revision = row.detail.takeIf { compare }) {
                            answers = if (index in answers) answers - index else answers + index
                        }
                    }
                }
                PracticeTool.Investigate -> {
                    PracticeHint("Choose two questions to uncover clues. Then decide what happened.")
                    rows.take(3).forEachIndexed { index, row ->
                        val revealed = index in answers.take(2)
                        PracticeChoice(row.text, revealed, enabled = !revealed && answers.size < 2,
                            detail = row.detail.takeIf { revealed }) {
                            if (answers.size < 2 && index !in answers) answers = answers + index
                        }
                    }
                    if (answers.size >= 2) {
                        val cause = rows[3]
                        PracticeQuestion(cause.text)
                        cause.options.forEachIndexed { i, option ->
                            PracticeChoice(option, answers.getOrNull(2) == i) { answers = answers.take(2) + i }
                        }
                    }
                }
                PracticeTool.Repeat -> {
                    var invalidRecording by remember { mutableStateOf(false) }
                    RehearsalControls(bridge, repo, exercise.locale, rows.first().text) { transcript ->
                        invalidRecording = !PracticeExercise.safeAttempt(transcript)
                        attempt = if (invalidRecording) "" else transcript.trim()
                    }
                    OutlinedTextField(
                        value = attempt, onValueChange = {
                            invalidRecording = false
                            if (it.length <= 180) attempt = it
                        },
                        label = { Text("Your words") }, placeholder = { Text("Type the phrase here", maxLines = 1) },
                        modifier = Modifier.fillMaxWidth(), colors = goldyFieldColors(), shape = RoundedCornerShape(16.dp)
                    )
                    if (invalidRecording || (attempt.isNotBlank() && checked == null))
                        PracticeHint("Use just the phrase, without private details or links.")
                }
                PracticeTool.Dialogue, PracticeTool.Repair, PracticeTool.Sort,
                PracticeTool.Complete, PracticeTool.Match -> {
                    val branch = tool == PracticeTool.Dialogue || tool == PracticeTool.Repair
                    val distinct = tool == PracticeTool.Match || tool == PracticeTool.Complete
                    val total = if (branch) 2 else rows.size
                    val row = rows[position]
                    continueInstead = position + 1 < total
                    PracticeHint(tool.help)
                    PracticeHint("Part " + (position + 1) + " of " + total)
                    PracticeQuestion(row.text)
                    row.options.forEachIndexed { index, option ->
                        val used = distinct && index in answers.take(position)
                        PracticeChoice(option, answers.getOrNull(position) == index, enabled = !used,
                            detail = if (used) "Already used" else null) {
                            // A changed choice invalidates the rest of a conversation or matching exercise.
                            if (answers.getOrNull(position) != index) answers = answers.take(position) + index
                        }
                    }
                    if (position > 0) {
                        TextButton(onClick = { position = (position - 1).coerceAtLeast(0) }) {
                            Text("Previous part", color = p.text, fontSize = 16.sp)
                        }
                    }
                }
            }
            if (continueInstead) {
                PracticeButton("Continue", enabled = answers.size > position && rows.size > position + 1) {
                    if (position + 1 < rows.size && answers.size > position) position++
                }
            } else {
                PracticeButton("Check answer", enabled = checked != null) { feedback = checked }
            }
        }
    }
}

@Composable
private fun PracticeHint(text: String) {
    Text(text, color = LocalGoldyPalette.current.muted, fontSize = 15.sp, lineHeight = 21.sp)
}

@Composable
private fun PracticeQuestion(text: String) {
    Text(text, color = LocalGoldyPalette.current.text, fontSize = 18.sp, lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun PracticeChoice(
    label: String, chosen: Boolean, enabled: Boolean = true, rank: Int? = null,
    detail: String? = null, revision: String? = null, choose: () -> Unit
) {
    val p = LocalGoldyPalette.current
    val shape = RoundedCornerShape(16.dp)
    val ink = if (chosen) p.onInk else if (enabled) p.text else p.muted
    val click = if (enabled) Modifier.goldyClick(choose) else Modifier.semantics { disabled() }
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape).semantics(mergeDescendants = true) { selected = chosen }.then(click),
        shape = shape, color = if (chosen) p.ink else p.surfaceSubtle,
        border = BorderStroke(1.dp, if (chosen) p.ink else p.border)
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (rank != null) Text(rank.toString(), color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            else if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (revision != null) Text("Original", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ink)
                Text(label, color = ink, fontSize = 16.sp, lineHeight = 23.sp)
                if (revision != null) {
                    Text("Revision", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ink)
                    Text(revision, color = ink, fontSize = 16.sp, lineHeight = 23.sp)
                }
                if (detail != null) Text(detail, color = ink, fontSize = 15.sp, lineHeight = 22.sp)
            }
        }
    }
}

@Composable
private fun PracticeButton(label: String, enabled: Boolean = true, action: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(
        onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk,
            disabledContainerColor = p.surfaceSubtle, disabledContentColor = p.muted)
    ) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Read only what the exercise has revealed. Hidden clues and alternate replies stay private. */
private fun PracticeExercise.spokenPart(rows: List<PracticeRow>, answers: List<Int>, position: Int): String {
    val content = when (tool) {
        PracticeTool.Sequence, PracticeTool.Privacy -> rows.map { it.text }
        PracticeTool.Compare -> rows.flatMap { listOf(it.text, it.detail) }
        PracticeTool.Investigate -> buildList {
            rows.take(3).forEachIndexed { index, row ->
                add(row.text)
                if (index in answers.take(2)) add(row.detail)
            }
            if (answers.size >= 2) {
                add(rows.last().text)
                addAll(rows.last().options)
            }
        }
        else -> listOf(rows[position].text.replace("___", "blank")) + rows[position].options
    }
    return (listOf(prompt) + content).joinToString("\n")
}

@Composable
private fun PracticeListen(bridge: PlatformBridge, text: String, label: String) {
    var reading by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (reading) bridge.stopAudio() } }
    LaunchedEffect(reading) {
        if (reading) {
            do { delay(300) } while (bridge.isAnswerPlaying())
            reading = false
        }
    }
    OutlinedButton(onClick = {
        if (reading) bridge.stopAudio() else bridge.speakLocalAnswer(text)
        reading = !reading
    }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(if (reading) "Stop reading" else label, fontSize = 16.sp, color = LocalGoldyPalette.current.text)
    }
}
