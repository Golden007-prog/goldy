package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.network.ToolDraft
import `in`.goldenskaraoke.sankalp.network.VoiceTool
import `in`.goldenskaraoke.sankalp.network.VoiceToolContract
import `in`.goldenskaraoke.sankalp.network.VoiceToolWorker
import `in`.goldenskaraoke.sankalp.platform.AuthSessions
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun EverydayVoiceTools(bridge: PlatformBridge, locale: String, onFeedback: (String) -> Unit) {
    val owner = bridge.getLocalPref("auth_user_id")
    key(bridge, owner, locale) {
        val p = LocalGoldyPalette.current
        var tool by remember { mutableStateOf(VoiceTool.Translate) }
        SmokedGlassCard(cornerRadius = 20.dp) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Everyday tools", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = p.text)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceTool.entries.forEach { option ->
                        SelectPill(option.label, tool == option, { tool = option })
                    }
                }
                key(tool) { VoiceToolEditor(bridge, owner, VoiceToolContract.language(locale), tool, onFeedback) }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun VoiceToolEditor(
    bridge: PlatformBridge, owner: String, locale: String, tool: VoiceTool, onFeedback: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
    val scope = rememberCoroutineScope()
    val worker = remember { lazy { VoiceToolWorker() } }
    val dictation = tool == VoiceTool.Dictate
    val window = LocalWindowInfo.current
    val languages = remember {
        val first = if (tool == VoiceTool.Translate && locale == "en-IN") "hi-IN" else locale
        (listOf(first) + VoiceToolContract.locales).distinct()
            .filterNot { tool == VoiceTool.Translate && it == "en-IN" }
            .map { LanguageAndVoiceCatalog.findLanguage(it) }
    }
    var language by remember { mutableStateOf(languages.first()) }
    var input by remember { mutableStateOf("") }
    var overLimit by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var elapsed by remember { mutableIntStateOf(0) }
    var command by remember { mutableStateOf<ManualCommand?>(null) }
    var clip by remember { mutableStateOf<ByteArray?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<ToolDraft?>(null) }
    var request by remember { mutableStateOf<Job?>(null) }
    val busy = request != null

    fun discard() {
        request?.cancel()
        request = null
        if (recording) {
            recording = false
            bridge.stopMicRecordingWav()?.fill(0)
        }
        command = null
        clip?.fill(0)
        clip = null
        overLimit = false
        error = null
        draft = null
    }

    DisposableEffect(Unit) {
        onDispose {
            discard()
            if (worker.isInitialized()) worker.value.close()
        }
    }

    LaunchedEffect(window.isWindowFocused) {
        if (dictation && !window.isWindowFocused && (recording || clip != null || busy)) {
            discard()
            error = "Recording interrupted. Try again with this window open."
        }
    }

    fun finishRecording() {
        if (!recording) return
        recording = false
        val audio = bridge.stopMicRecordingWav()
        command?.finish()
        if (audio != null && audio.size in 16_044..640_044) clip = audio
        else {
            audio?.fill(0)
            error = "Record a short, clear sentence and try again."
        }
    }

    LaunchedEffect(recording) {
        if (recording) {
            elapsed = 0
            while (recording && elapsed < 15) {
                delay(1000)
                elapsed++
            }
            if (recording) finishRecording()
        }
    }

    fun submit() {
        if (request != null || recording) return
        val source = input.trim()
        val target = language.id
        if (owner.isBlank() || bridge.getLocalPref("auth_access_token").isBlank() || owner != bridge.getLocalPref("auth_user_id")) {
            discard()
            error = "Sign in to use these tools."
            return
        }
        val audio = clip
        val ticket = command
        fun allowed(dispatch: Boolean = false) = audio == null ||
            (window.isWindowFocused && command === ticket && ticket?.current(dispatch) == true)
        clip = null
        error = null
        draft = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (!allowed()) {
                    error = "That clip expired. Record a new sentence."
                    return@launch
                }
                val body = withContext(Dispatchers.Default) {
                    if (audio != null && dictation) VoiceToolContract.audioBody(target, audio, bridge::verifyCommandVoice)
                    else VoiceToolContract.textBody(tool, target, source)
                }
                ensureActive()
                if (body == null) {
                    error = if (dictation) "I couldn’t match your voice. Try recording again."
                        else "Leave out private codes, long numbers and payment details."
                    return@launch
                }
                if (owner != bridge.getLocalPref("auth_user_id")) return@launch
                val token = AuthSessions.accessToken(bridge, owner)
                ensureActive()
                if (token == null) {
                    error = "Check your connection or sign in again to use this tool."
                    return@launch
                }
                if (owner != bridge.getLocalPref("auth_user_id") || token != bridge.getLocalPref("auth_access_token")) return@launch
                if (!allowed()) {
                    error = "That clip expired. Record a new sentence."
                    return@launch
                }
                val raw = worker.value.submit(token, body) {
                    allowed() && owner == bridge.getLocalPref("auth_user_id") && token == bridge.getLocalPref("auth_access_token")
                }
                ensureActive()
                if (owner != bridge.getLocalPref("auth_user_id")) return@launch
                if (!allowed(dispatch = true)) return@launch
                draft = raw?.let { VoiceToolContract.parse(tool, target, source, it) }
                if (draft == null) error = when (tool) {
                    VoiceTool.Translate -> "No translation available. Try another language or a shorter phrase."
                    VoiceTool.Plan -> "No plan came back. Try a more specific goal."
                    VoiceTool.Dictate -> "No usable text came back. Try a short recording without private details."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn’t finish. Check your connection and try again."
            } finally {
                if (isActive) request = null
            }
        }
        request = job
        job.invokeOnCompletion { audio?.fill(0) }
        job.start()
    }

    val unavailable = when {
        !dictation -> null
        !bridge.isAndroid -> "Voice verification for dictation is unavailable on this device."
        !bridge.isOwnerVoiceEnrolled() -> "Set up your voice first so Goldy can check who’s speaking."
        !bridge.isOwnerVoiceLockEnabled() -> "Turn on voice matching in Setup to use dictation."
        else -> null
    }
    if (unavailable != null) {
        Text(unavailable, fontSize = 14.sp, color = p.muted)
        return
    }
    Text(when (tool) {
        VoiceTool.Translate -> "Translate from English into ${language.englishName}"
        VoiceTool.Plan -> "Draft a step-by-step plan in ${language.englishName}"
        VoiceTool.Dictate -> "Speak in ${language.englishName} for up to 15 seconds"
    }, color = p.text, fontSize = 15.sp, lineHeight = 21.sp)
    if (!busy && !recording && clip == null) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            languages.forEach { option ->
                SelectPill(option.nativeName, language.id == option.id, {
                    language = option
                    draft = null
                    error = null
                })
            }
        }
    }
    if (!dictation) {
        OutlinedTextField(
            value = input, enabled = !busy, onValueChange = {
                overLimit = it.length > VoiceToolContract.INPUT_LIMIT
                if (!overLimit) input = it
                draft = null
                error = if (overLimit) "Edit the text to use up to 950 characters." else null
            },
            modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5,
            label = { Text(if (tool == VoiceTool.Plan) "Your goal" else "English text") },
            placeholder = {
                Text(if (tool == VoiceTool.Plan) "Learn video editing in a week" else "Where is the next bus stop?",
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            colors = goldyFieldColors(), shape = RoundedCornerShape(16.dp)
        )
    }
    Text(when {
        recording -> "Recording · $elapsed / 15 s"
        clip != null -> "Recording ready. Goldy checks your voice before sending the clip for cleanup."
        dictation -> "Leave out private codes. Recording stays here until you choose Clean up."
        else -> "Only this text goes online. Leave out private codes and payment details."
    }, style = TextStyle(fontFeatureSettings = "tnum"), color = if (recording) p.live else p.muted,
        fontSize = 13.sp, lineHeight = 19.sp)
    error?.let { Text(it, fontSize = 14.sp, color = p.text) }

    Button(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = !busy && !overLimit && (dictation || input.isNotBlank()),
        onClick = {
            when {
                recording -> finishRecording()
                !dictation || clip != null -> submit()
                else -> {
                    error = null
                    draft = null
                    if (window.isWindowFocused && bridge.startMicRecording()) {
                        command = ManualCommand(bridge)
                        recording = true
                    }
                    else {
                        if (bridge.getPermissionChecklist().any { it.first.equals("Microphone", true) && !it.second })
                            bridge.requestFeaturePermission("microphone")
                        error = "Check microphone access or finish the current recording first."
                    }
                }
            }
        },
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
    ) {
        Text(when {
            busy -> "Working…"
            recording -> "Finish recording"
            clip != null -> "Clean up"
            dictation -> "Record a note"
            tool == VoiceTool.Plan -> "Draft my plan"
            else -> "Translate"
        })
    }

    draft?.let { result ->
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(result.text, fontSize = 16.sp, lineHeight = 24.sp, color = p.text)
                result.pronunciation?.let {
                    Text("How to say it", fontWeight = FontWeight.SemiBold, color = p.muted, fontSize = 13.sp)
                    Text(it, color = p.text, fontSize = 15.sp, lineHeight = 22.sp)
                }
            }
        }
    }
    if (busy || recording || clip != null || draft != null || input.isNotEmpty()) {
        TextButton(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = {
            discard()
            if (!busy) input = ""
            onFeedback(if (busy) "Cancelled." else "Cleared.")
        }) {
            Text(when { busy -> "Cancel"; recording || clip != null -> "Discard recording"; else -> "Clear" }, color = p.text)
        }
    }
}
