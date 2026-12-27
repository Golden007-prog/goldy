package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.*

/** A single manual recording. Dropping the sheet abandons the request and releases the recorder. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun OwnedSpeechInput(
    bridge: PlatformBridge, repo: ConsumerRepository, locale: String, label: String,
    onBusy: (Boolean) -> Unit, onResult: (String) -> Unit
) {
    if (!bridge.isAndroid) return
    val p = LocalGoldyPalette.current
    val window = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    val owner = remember { bridge.getLocalPref("auth_user_id") }
    var command by remember { mutableStateOf<ManualCommand?>(null) }
    var recording by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var note by remember { mutableStateOf("") }
    val update by rememberUpdatedState(onResult)
    val busy by rememberUpdatedState(onBusy)

    fun current() = window.isWindowFocused && owner.isNotBlank() && owner == bridge.getLocalPref("auth_user_id") &&
        bridge.isOwnerVoiceEnrolled() && bridge.isOwnerVoiceLockEnabled()

    fun cancel() {
        job?.cancel()
        job = null
        if (recording) bridge.stopMicRecordingWav()?.fill(0)
        recording = false
        busy(false)
    }

    fun finish() {
        if (!recording) return
        recording = false
        val ticket = command
        val wav = bridge.stopMicRecordingWav()
        ticket?.finish()
        if (wav == null || wav.size !in 8_044..700_044 || ticket == null || !ticket.current() || !current()) {
            wav?.fill(0)
            note = "I didn’t catch that. Try again when you’re ready."
            busy(false)
            return
        }
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val verified = withContext(Dispatchers.Default) { bridge.verifyCommandVoice(wav) }
                if (!verified || !ticket.current() || !current()) {
                    note = "I couldn’t match your voice. Try again a little closer."
                    return@launch
                }
                val text = repo.transcribeVoiceWav(wav, locale, bridge.getLocalPref("voice_strict_lang") == "true") { current() && ticket.current() }.trim()
                ensureActive()
                if (!current() || !ticket.current(dispatch = true)) return@launch
                when {
                    text.isBlank() -> note = "No words came through. Try speaking again."
                    CommandSafety.isSensitiveField(text) || CommandSafety.redactOtp(text).second ||
                        CommandSafety.blocksCommand(text) -> note = "Keep private details out of your request."
                    else -> update(text)
                }
            } finally {
                wav.fill(0)
                if (isActive) { job = null; busy(false) }
            }
        }.also { it.invokeOnCompletion { wav.fill(0) } }
        job?.start()
    }

    LaunchedEffect(window.isWindowFocused) { if (!window.isWindowFocused) cancel() }
    LaunchedEffect(Unit) { VoiceLevel.stops.collect { cancel() } }
    LaunchedEffect(recording) { if (recording) { delay(20_000); finish() } }
    DisposableEffect(Unit) { onDispose { cancel() } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                modifier = Modifier.heightIn(min = 48.dp),
                enabled = job == null,
                onClick = {
                    note = ""
                    when {
                        recording -> finish()
                        bridge.getPermissionChecklist().any { it.first == "Microphone" && !it.second } ->
                            bridge.requestFeaturePermission("microphone")
                        !current() -> note = "Set up My voice in Voice before recording."
                        bridge.startMicRecording() -> {
                            command = ManualCommand(bridge)
                            recording = true
                            busy(true)
                        }
                        else -> note = "Microphone unavailable. Try again when it’s free."
                    }
                }
            ) {
                Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null,
                    Modifier.size(18.dp), tint = if (recording) p.danger else p.text)
                Spacer(Modifier.width(6.dp))
                Text(if (recording) "Finish" else if (job != null) "Listening…" else label, color = p.text, fontSize = 15.sp)
            }
            if (recording || job != null) TextButton(onClick = { cancel() }) { Text("Cancel", color = p.text) }
        }
        if (note.isNotBlank()) Text(note, color = p.muted, lineHeight = 19.sp, fontSize = 14.sp)
    }
}

@Composable
internal fun RehearsalControls(
    bridge: PlatformBridge, repo: ConsumerRepository, locale: String, phrase: String, onAttempt: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
    var active by remember(phrase) { mutableStateOf(false) }
    DisposableEffect(phrase) { onDispose { bridge.stopAudio() } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(phrase, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp, color = p.text)
        if (!active) SelectPill("Listen", false, { bridge.speakLocalAnswer(phrase) })
        if (bridge.isAndroid) {
            Text("Your voice is checked here before the clip is sent for transcription.", fontSize = 14.sp, color = p.muted)
            OwnedSpeechInput(bridge, repo, locale, "My turn", { active = it }, onAttempt)
        }
    }
}
