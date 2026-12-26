package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.network.CompanionReply
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.GoalCompanionApi
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.*

/** Only explicitly saved drafts belong here. A conversation never enters this store. */
internal class LocalGoalDraft(
    private val owner: String, private val id: Int,
    private val get: (String, String) -> String, private val put: (String, String) -> Unit,
    private val document: String? = null
) {
    private val key = "goal_draft_v1_" + owner + "_" + id + (document?.let { "_$it" } ?: "")
    private fun current() = owner.isNotBlank() && GoalCompanionApi.supports(id, document) && owner == get("auth_user_id", "")

    fun load(): String? {
        if (!current()) return null
        return get(key, "").takeIf { GoalCompanionApi.safe(it, GoalCompanionApi.DRAFT_LIMIT) && current() }
    }

    fun save(text: String): Boolean {
        if (!current() || !GoalCompanionApi.safe(text, GoalCompanionApi.DRAFT_LIMIT)) return false
        put(key, text)
        return load() == text
    }

    fun remove(): Boolean {
        if (!current()) return false
        put(key, "")
        return current() && get(key, "").isEmpty()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalCompanionSheet(
    routine: EverydayScenarios.Routine, talk: Boolean, locale: String, bridge: PlatformBridge,
    repo: ConsumerRepository, initialDocument: String? = null, signIn: (String) -> Unit, onClose: () -> Unit
) {
    val owner = remember(bridge) { bridge.getLocalPref("auth_user_id") }
    ModalBottomSheet(
        onDismissRequest = onClose, containerColor = LocalGoldyPalette.current.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        key(owner, routine.ordinal, talk, locale, initialDocument) {
            val choices = remember { if (talk) emptyList() else GoalCompanionApi.documents(routine.ordinal) }
            var selected by remember { mutableStateOf(choices.firstOrNull { it.id == initialDocument }) }
            key(selected?.id) {
                CompanionContent(owner, routine, talk, locale, bridge, repo, onClose, selected, choices, signIn) { selected = it }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CompanionContent(
    owner: String, routine: EverydayScenarios.Routine, talk: Boolean, locale: String,
    bridge: PlatformBridge, repo: ConsumerRepository, onClose: () -> Unit,
    document: GoalCompanionApi.Document?, choices: List<GoalCompanionApi.Document>,
    signIn: (String) -> Unit, choose: (GoalCompanionApi.Document?) -> Unit
) {
    val p = LocalGoldyPalette.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val window = LocalWindowInfo.current
    val focus = LocalFocusManager.current
    val language = remember { GoalCompanionApi.language(locale) }
    val lang = language ?: "en-IN"
    val store = remember {
        if (talk) null else LocalGoalDraft(owner, routine.ordinal, bridge::getLocalPref, bridge::setLocalPref, document?.id)
    }
    var choosing by remember { mutableStateOf(false) }
    var confirmSwitch by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(store?.load()) }
    var draft by remember { mutableStateOf(saved.orEmpty()) }
    var baseline by remember { mutableStateOf(saved.orEmpty()) }
    var draftOpen by remember { mutableStateOf(saved != null) }
    var confirmRemove by remember { mutableStateOf(false) }
    var turn by remember { mutableStateOf<CompanionReply.Ready?>(null) }
    var reply by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf<Job?>(null) }
    var locked by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var dictating by remember { mutableStateOf(false) }
    var aloud by remember { mutableStateOf(true) }

    fun sameAccount() = owner.isNotBlank() && bridge.getLocalPref("auth_user_id") == owner
    fun current() = window.isWindowFocused && sameAccount()

    fun silence() {
        if (speaking) bridge.stopAudio()
        speaking = false
    }

    fun cancel() {
        sending?.cancel()
        sending = null
        silence()
    }

    fun play(text: String, audio: String? = null) {
        if (!current() || dictating || !GoalCompanionApi.safe(text, GoalCompanionApi.DRAFT_LIMIT)) return
        silence()
        if (audio != null) bridge.playBase64Wav(audio) else bridge.speakLocalAnswer(text)
        speaking = true
    }

    fun request() {
        if (sending != null || dictating || locked || !current()) return
        val partner = turn
        val answer = if (talk && partner != null) reply.trim() else null
        if (partner?.finished == true && talk) return
        if (answer != null && !GoalCompanionApi.safe(answer, GoalCompanionApi.REPLY_LIMIT)) {
            feedback = GoalCompanionApi.PRIVATE
            return
        }
        focus.clearFocus()
        silence()
        confirmRemove = false
        feedback = ""
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = GoalCompanionApi.request(
                    bridge, repo, owner, routine.ordinal, talk, lang, answer, partner?.text.takeIf { talk }, document?.id
                )
                ensureActive()
                if (!current()) return@launch
                when (result) {
                    is CompanionReply.Error -> {
                        feedback = result.message
                        locked = !result.retryable && feedback != GoalCompanionApi.PRIVATE
                    }
                    is CompanionReply.Ready -> {
                        turn = result
                        if (talk) {
                            submitted = answer.orEmpty()
                            reply = ""
                            if (aloud) play(result.text, result.audio)
                        } else {
                            draft = result.text
                            baseline = draft
                            draftOpen = true
                        }
                        scroll.scrollTo(0)
                    }
                }
            } finally {
                if (sending === coroutineContext[Job]) sending = null
            }
        }
        sending = job
        job.start()
    }

    DisposableEffect(Unit) { onDispose { cancel() } }
    LaunchedEffect(window.isWindowFocused) {
        if (!window.isWindowFocused) cancel()
        if (!sameAccount()) {
            cancel()
            onClose()
        }
    }
    LaunchedEffect(Unit) {
        VoiceLevel.stops.collect {
            cancel()
            onClose()
        }
    }
    LaunchedEffect(speaking, turn) {
        if (speaking) {
            do { delay(300) } while (bridge.isAnswerPlaying() && current())
            speaking = false
        }
    }

    val busy = sending != null
    val partner = turn
    Column(
        Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                CompanionHint(routine.title)
                Text(if (talk) "Talk it through" else if (choosing) "Choose a format" else "Your draft", color = p.text,
                    fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 29.sp)
            }
            TextButton(onClick = {
                if (choosing || confirmSwitch) { choosing = false; confirmSwitch = false }
                else { cancel(); onClose() }
            }) { Text("Back", fontSize = 16.sp, color = p.text) }
        }
        Column(
            Modifier.weight(1f, false).fillMaxWidth().verticalScroll(scroll).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) content@{
            if (!sameAccount()) {
                CompanionHint(GoalCompanionApi.SIGN_IN)
                return@content
            }
            if (!talk && !busy) {
                if (confirmSwitch) {
                    CompanionHint("Changing the format discards this unsaved draft. Any copy you saved stays on this phone.")
                    CompanionButton("Keep editing") { confirmSwitch = false }
                    TextButton(onClick = {
                        // An explicit discard returns to the last locally saved text.
                        draft = saved.orEmpty()
                        baseline = draft
                        draftOpen = saved != null
                        confirmSwitch = false
                        choosing = true
                    }) { Text("Discard and choose another format", color = p.text, fontSize = 16.sp) }
                    return@content
                }
                if (choosing) {
                    CompanionHint("Each format has its own saved copy. Choose one to open it.")
                    FormatChoice("Activity example", "A short example for this activity", document == null) {
                        if (current()) { choosing = false; choose(null) }
                    }
                    choices.forEach { option ->
                        FormatChoice(option.title, option.hint, option == document) {
                            if (current()) { choosing = false; choose(option) }
                        }
                    }
                    return@content
                }
                OutlinedButton(
                    onClick = {
                        focus.clearFocus()
                        silence()
                        confirmRemove = false
                        if (draftOpen && draft != saved) confirmSwitch = true else choosing = true
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(document?.title ?: "Activity example", color = p.text,
                            fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Change", color = p.muted, fontSize = 15.sp)
                }
                document?.let { CompanionHint(it.hint) }
            }
            if (language == null) CompanionHint("This example is available in English.")
            if (talk && partner != null) {
                if (submitted.isNotBlank()) {
                    CompanionHint("You")
                    Text(submitted, fontSize = 16.sp, lineHeight = 23.sp, color = p.text)
                }
                CompanionHint("Goldy")
                Text(partner.text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    fontSize = 19.sp, lineHeight = 27.sp, color = p.text)
                if (!busy && !dictating) {
                    CompanionListen(speaking) { if (speaking) silence() else play(partner.text, partner.audio) }
                }
                if (partner.finished) {
                    CompanionHint("That’s the end of this practice conversation.")
                    CompanionButton("Done") { cancel(); onClose() }
                } else {
                    val safe = GoalCompanionApi.safe(reply.trim(), GoalCompanionApi.REPLY_LIMIT)
                    OutlinedTextField(
                        value = reply, onValueChange = {
                            if (it.length <= GoalCompanionApi.REPLY_LIMIT) {
                                reply = it.replace('\n', ' ')
                                feedback = ""
                            }
                        }, enabled = !busy && !dictating, minLines = 2, maxLines = 6,
                        label = { Text("Your reply") },
                        placeholder = { Text("Try a response", maxLines = 1) },
                        supportingText = { Text(reply.length.toString() + " / " + GoalCompanionApi.REPLY_LIMIT) },
                        shape = RoundedCornerShape(16.dp), colors = goldyFieldColors(), modifier = Modifier.fillMaxWidth()
                    )
                    if (reply.isNotBlank() && !safe) CompanionHint(GoalCompanionApi.PRIVATE)
                    if (!busy && !speaking && window.isWindowFocused && bridge.isAndroid && reply.isBlank()) {
                        CompanionHint("Your voice is checked on this phone before the clip goes online for transcription.")
                        OwnedSpeechInput(bridge, repo, lang, "Speak my reply", { dictating = it }) { words ->
                            if (current() && GoalCompanionApi.safe(words, GoalCompanionApi.REPLY_LIMIT)) {
                                reply = words
                                feedback = "Check the words before sending."
                            } else feedback = GoalCompanionApi.PRIVATE
                        }
                    }
                    if (!busy && !dictating) {
                        CompanionHint("Send only the words you’ve reviewed. Goldy receives your reply and its last line.")
                        CompanionButton("Send reply", safe && !locked, ::request)
                    }
                }
            } else if (!talk && draftOpen) {
                val safe = GoalCompanionApi.safe(draft, GoalCompanionApi.DRAFT_LIMIT)
                OutlinedTextField(
                    value = draft, onValueChange = {
                        if (it.length <= GoalCompanionApi.DRAFT_LIMIT) {
                            silence()
                            draft = it
                            confirmRemove = false
                            feedback = ""
                        }
                    },
                    enabled = !busy, minLines = 5, maxLines = 12, shape = RoundedCornerShape(16.dp),
                    colors = goldyFieldColors(), modifier = Modifier.fillMaxWidth(),
                    textStyle = LocalTextStyle.current.copy(fontSize = 17.sp, lineHeight = 24.sp),
                    label = { Text("Edit on this phone") },
                    supportingText = { Text(draft.length.toString() + " / " + GoalCompanionApi.DRAFT_LIMIT) }
                )
                if (draft.isNotBlank() && !safe) CompanionHint(GoalCompanionApi.PRIVATE)
                if (!busy) {
                    if (safe) CompanionListen(speaking) { if (speaking) silence() else play(draft) }
                    if (draft == saved) {
                        CompanionHint("Saved on this phone. Only you decide what to share.")
                    } else {
                        CompanionHint("Edits stay here until you save. Nothing is posted or sent.")
                        CompanionButton("Save on this phone", safe) {
                            val ok = store?.save(draft) == true
                            if (ok) { saved = draft; baseline = draft }
                            feedback = if (ok) "" else "Couldn’t save this draft."
                        }
                    }
                    if (baseline != draft) {
                        TextButton(onClick = { silence(); draft = baseline; feedback = "" }) {
                            Text("Undo edits", color = p.text, fontSize = 16.sp)
                        }
                    } else if (!locked) {
                        TextButton(onClick = ::request) { Text("Create another example", fontSize = 16.sp, color = p.text) }
                    }
                    if (saved != null) {
                        TextButton(onClick = {
                            if (!confirmRemove) confirmRemove = true
                            else {
                                val ok = store?.remove() == true
                                if (ok) saved = null
                                feedback = if (ok) "Saved copy removed. Close to discard the open text." else "Couldn’t remove this copy."
                                confirmRemove = false
                            }
                        }) {
                            Text(if (confirmRemove) "Confirm removal" else "Remove saved copy", fontSize = 16.sp,
                                color = if (confirmRemove) p.danger else p.text)
                        }
                    }
                }
            } else {
                Text(routine.instruction, color = p.text, fontSize = 17.sp, lineHeight = 24.sp)
                CompanionHint(if (talk)
                    "Rehearse with Goldy using made-up details. No one is called or messaged."
                else "Goldy prepares an example for this activity. Review it, change the wording and keep a copy if it helps.")
                CompanionHint(if (document == null) "Only the activity and language go online to start."
                    else "Only the activity, format and language go online. Your edits stay on this phone.")
                if (!busy) {
                    if (talk) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Read replies aloud", modifier = Modifier.weight(1f), color = p.text, fontSize = 16.sp)
                            Switch(checked = aloud, onCheckedChange = { aloud = it })
                        }
                    }
                    if (feedback != GoalCompanionApi.SIGN_IN) {
                        CompanionButton(if (talk) "Start conversation" else "Create draft", !locked, ::request)
                    }
                    if (!talk) SelectPill("Write it myself offline", false, {
                        if (current()) {
                            feedback = ""
                            draft = ""
                            baseline = ""
                            draftOpen = true
                            scope.launch { scroll.scrollTo(0) }
                        }
                    }, Modifier.fillMaxWidth())
                    // This optional card owns its own recorder. It is disposed before reply input appears.
                    if (talk && !dictating && window.isWindowFocused) VoicePracticeCard(bridge, routine.ordinal)
                }
            }
            if (busy) {
                CompanionHint(if (talk) "Goldy is preparing a reply…" else "Preparing your draft…")
                CompanionButton("Cancel") { cancel() }
            }
            if (feedback == GoalCompanionApi.SIGN_IN && !busy) {
                CompanionButton("Sign in again") {
                    if (current()) {
                        silence()
                        signIn(GoalCompanionApi.resumeRoute(routine.ordinal, talk, document?.id))
                    }
                }
                CompanionHint("Use the same account to reopen this activity. Unsaved conversation turns will be cleared.")
            } else if (feedback.isNotBlank()) {
                Text(feedback, color = p.text, fontSize = 16.sp, lineHeight = 22.sp,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}

@Composable
private fun FormatChoice(title: String, detail: String, current: Boolean, onSelect: () -> Unit) {
    val p = LocalGoldyPalette.current
    TextButton(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (current) p.surfaceSubtle else androidx.compose.ui.graphics.Color.Transparent
        )
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (current) "$title · Selected" else title, color = p.text,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}

@Composable
private fun CompanionHint(text: String) {
    Text(text, color = LocalGoldyPalette.current.muted, fontSize = 15.sp, lineHeight = 21.sp)
}

@Composable
private fun CompanionListen(reading: Boolean, action: () -> Unit) {
    OutlinedButton(onClick = action, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(if (reading) "Stop reading" else "Listen", color = LocalGoldyPalette.current.text, fontSize = 16.sp)
    }
}

@Composable
private fun CompanionButton(label: String, enabled: Boolean = true, action: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk,
            disabledContainerColor = p.surfaceSubtle, disabledContentColor = p.muted)) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}
