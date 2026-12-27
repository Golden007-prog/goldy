package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import `in`.goldenskaraoke.sankalp.brain.VoiceTrial
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate.Setup
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun WakeSetup(bridge: PlatformBridge, onMode: (Boolean) -> Unit) {
    val owner = bridge.getLocalPref("auth_user_id")
    if (!bridge.isAndroid || owner.isBlank()) return
    key(bridge, owner) {
        val p = LocalGoldyPalette.current
        val preference = "wake_template_v1_" + owner
        val stopPreference = "stop_template_v1_" + owner
        val privateKey = "wake_first_" + owner
        var saved by remember { mutableStateOf(WakeTemplate.isPaired(bridge.getLocalPref(preference))) }
        var stopSaved by remember { mutableStateOf(WakeTemplate.isPaired(bridge.getLocalPref(stopPreference))) }
        var privateMode by remember { mutableStateOf(bridge.getLocalPref(privateKey) == "yes") }
        var open by remember { mutableStateOf(false) }
        var stopSetup by remember { mutableStateOf(false) }
        var note by remember { mutableStateOf("") }
        fun sameOwner() = owner.isNotBlank() && bridge.getLocalPref("auth_user_id") == owner
        fun pause() {
            if (bridge.isTouchlessAlwaysListening()) bridge.setTouchlessAlwaysListening(false, bridge.getLocalPref("active_voice_locale", "en-IN"))
        }
        SmokedGlassCard(cornerRadius = 20.dp) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Offline wake phrase", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (saved && bridge.getLocalPref(preference).startsWith("wake2."))
                        "Your saved phrase still works. If it misses you, record it again at your usual pace."
                    else if (saved) "Say “Hey Goldy”, wait for the chime, then ask one question."
                    else "Teach Goldy your normal pace. Say “Hey Goldy” in two short recordings.",
                    color = p.muted, fontSize = 16.sp, lineHeight = 22.sp
                )
                if (note.isNotBlank()) Text(note, color = p.text, fontSize = 15.sp, lineHeight = 21.sp,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Button(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk),
                    onClick = { if (sameOwner()) { note = ""; stopSetup = false; open = true } }
                ) {
                    Text(if (saved) "Record again" else "Set up wake phrase", fontSize = 16.sp)
                }
                if (saved || privateMode) {
                    Text("Wait for a wake phrase", color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text("For shared rooms. While waiting, Goldy keeps speech here. After the chime it checks your voice before sending your next request online. Dictation and camera follow-ups still work.",
                        color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                    if (saved && !stopSaved) SelectPill("Teach “Goldy stop”", false, {
                        if (sameOwner()) { stopSetup = true; note = ""; open = true }
                    }, Modifier.fillMaxWidth())
                    if (saved && stopSaved || privateMode) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
                            value = privateMode, role = Role.Switch
                        ) { enabled ->
                            if (sameOwner() && (!enabled || saved && stopSaved)) {
                                pause()
                                privateMode = enabled
                                onMode(enabled)
                                bridge.setLocalPref(privateKey, if (enabled) "yes" else "no")
                                note = if (enabled) "Ready. Start listening and wait for the chime before each request."
                                    else "When listening starts, matching speech may go online before the wake phrase."
                            }
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (privateMode) "Wake first is on" else "Wake first is off",
                                Modifier.weight(1f), color = p.text, fontSize = 16.sp)
                            Switch(privateMode, null, colors = SwitchDefaults.colors(checkedTrackColor = p.ink, checkedThumbColor = p.onInk))
                        }
                        WakeHint(if (saved && stopSaved)
                            "Say “Goldy stop” to pause. You can always use the Stop button. Speak in two turns in this mode."
                            else "Record both phrases again or turn this option off before resuming.")
                    }
                }
                if (saved || stopSaved) TextButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        if (sameOwner()) {
                            pause()
                            bridge.setLocalPref(preference, "")
                            bridge.setLocalPref(stopPreference, "")
                            saved = false
                            stopSaved = false
                            note = "Local patterns removed. Listening is paused."
                        }
                    }
                ) { Text("Remove local phrases", color = p.text, fontSize = 16.sp) }
            }
        }
        if (open) Dialog(onDismissRequest = { open = false }) {
            WakeSamples(bridge, owner, phrase = if (stopSetup) "Goldy stop" else "Hey Goldy",
                onClose = { open = false }) { template ->
                if (open && sameOwner() && bridge.isOwnerVoiceLockEnabled()) {
                    val other = WakeTemplate.parse(bridge.getLocalPref(if (stopSetup) preference else stopPreference))
                    if (other != null && template.conflicts(other)) {
                        note = "Those phrases sound too similar. Record again, saying each word clearly."
                    } else {
                        bridge.setLocalPref(if (stopSetup) stopPreference else preference, template.serialize())
                        if (stopSetup) stopSaved = true else saved = true
                        note = if (stopSetup) "Stop phrase ready. You can turn on Wake first now." else "Wake phrase ready."
                    }
                }
                open = false
            }
        }
    }
}

@Composable
private fun WakeHint(text: String) {
    Text(text, color = LocalGoldyPalette.current.muted, fontSize = 14.sp, lineHeight = 20.sp)
}

private fun Setup.Retry.guidance() = when (this) {
    Setup.Retry.INVALID -> "The recording was interrupted. Try again."
    Setup.Retry.SILENT -> "I didn’t hear speech. Check that your microphone is clear."
    Setup.Retry.QUIET -> "Your voice was quiet. Move a little closer and try again."
    Setup.Retry.CLIPPED -> "That was too loud. Hold the phone a little farther away."
    Setup.Retry.NOISY -> "There’s too much background sound. Try a quieter spot."
    Setup.Retry.SHORT -> "I missed part of the phrase. Say both words after tapping Record."
    Setup.Retry.LONG -> "I heard extra sound. Say just the two words once."
    Setup.Retry.SPLIT -> "Say both words together with a shorter pause."
    Setup.Retry.UNCLEAR -> "I couldn’t hear the words clearly. Try your usual speaking voice."
    Setup.Retry.OWNER -> "I couldn’t match your saved voice. Speak naturally or update your voice match in Setup."
    Setup.Retry.PHRASE -> "Try once more at your normal pace. I’ll compare both earlier attempts."
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun WakeSamples(
    bridge: PlatformBridge, owner: String, phrase: String, onClose: () -> Unit,
    testWake: Boolean? = null, save: (WakeTemplate) -> Unit
) {
    val p = LocalGoldyPalette.current
    val window = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    var calibration by remember { mutableStateOf(WakeTemplate.Calibration()) }
    var first by remember { mutableStateOf<Setup.First?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var finish by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    var note by remember { mutableStateOf("") }
    var seconds by remember { mutableIntStateOf(5) }
    var left by remember { mutableIntStateOf(0) }

    fun current() = window.isWindowFocused && bridge.getLocalPref("auth_user_id") == owner &&
        bridge.getLocalPref("auth_access_token").isNotBlank() && bridge.isOwnerVoiceLockEnabled() &&
        bridge.isOwnerVoiceEnrolled()

    fun cancelSamples() {
        val pending = job
        val previous = calibration
        calibration = WakeTemplate.Calibration()
        job = null
        // A cancelled owner check can still be finishing on a worker thread.
        // Wipe only its own session, and only once it has released the sample.
        if (pending == null) previous.clear()
        else {
            pending.cancel()
            pending.invokeOnCompletion { previous.clear() }
        }
        first = null
        if (finish != null) {
            finish = null
            bridge.stopMicRecordingWav()?.fill(0)
        }
    }

    DisposableEffect(bridge, owner) { onDispose { cancelSamples() } }
    LaunchedEffect(window.isWindowFocused) {
        if (!window.isWindowFocused && (job != null || first != null)) {
            cancelSamples()
            note = "Setup paused. Start again when you’re ready."
        }
    }

    fun startSample() {
        if (job != null || finish != null) return
        if (!current()) {
            note = "Check your voice match and try again."
            return
        }
        if (bridge.getPermissionChecklist().any { it.first == "Microphone" && !it.second }) {
            bridge.requestFeaturePermission("microphone")
            note = "Allow microphone access, then tap Record."
            return
        }
        if (!bridge.startMicRecording()) {
            note = "The microphone is busy. Try again in a moment."
            return
        }
        val session = calibration
        val done = CompletableDeferred<Unit>()
        finish = done
        left = seconds
        note = ""
        job = scope.launch {
            try {
                while (left > 0 && withTimeoutOrNull(1000L) { done.await() } == null) left--
                ensureActive()
                finish = null
                val wav = bridge.stopMicRecordingWav()
                if (wav == null) {
                    note = Setup.Retry.SILENT.guidance()
                    return@launch
                }
                val result = try {
                    if (!current()) return@launch
                    if (testWake != null) {
                        val paired = bridge.getLocalPref("wake_template_v1_$owner")
                        val verdict = withContext(Dispatchers.Default) {
                            VoiceTrial.check(wav, testWake, paired, {
                                bridge.getLocalPref("auth_user_id") == owner &&
                                    (!testWake || bridge.getLocalPref("wake_template_v1_$owner") == paired)
                            }, bridge::verifyWakeSample, bridge::verifyCommandVoice)
                        }
                        ensureActive()
                        if (!current()) { onClose(); return@launch }
                        note = when (verdict) {
                            VoiceTrial.Result.WAKE_MATCH -> "Wake phrase matched. Wait for the chime when using hands-free."
                            VoiceTrial.Result.COMMAND_MATCH -> "Voice matched. No command was run."
                            VoiceTrial.Result.SET_UP_WAKE -> "Teach “Hey Goldy” in Hands-free first."
                            VoiceTrial.Result.RETRY -> "No match this time. Try speaking on your own, a little closer."
                            VoiceTrial.Result.UNAVAILABLE -> "The saved voice changed. Close and try again."
                        }
                        return@launch
                    }
                    withContext(Dispatchers.Default) {
                        session.add(wav, bridge::verifyWakeSample)
                    }
                } finally {
                    wav.fill(0)
                }
                ensureActive()
                if (!current()) {
                    onClose()
                    return@launch
                }
                when (result) {
                    is Setup.Retry -> note = result.guidance()
                    is Setup.First -> first = result
                    is Setup.Ready -> save(result.template)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                note = "I couldn’t check that sample. Try recording it again."
            } finally {
                if (finish === done) {
                    finish = null
                    bridge.stopMicRecordingWav()?.fill(0)
                }
                if (job === coroutineContext[Job]) job = null
            }
        }
    }

    Surface(shape = RoundedCornerShape(24.dp), color = p.surface, contentColor = p.text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Say “$phrase”", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(if (testWake == null) "Say it once per recording. We’ll trim the silence and save only two sound patterns on this phone."
                else "This check stays on your phone. Nothing is sent, saved or carried out.",
                color = p.muted, fontSize = 16.sp, lineHeight = 22.sp)
            Text(when {
                finish != null -> "Listening… Tap Finish when you’re done."
                job != null -> "Checking your voice…"
                note.isNotEmpty() -> note
                first != null -> "First recording matched. Say it once more at your usual pace."
                else -> "Tap Record when you’re ready."
            }, color = p.text, fontSize = 16.sp, lineHeight = 22.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (finish != null) {
                Text("Stops in $left s", color = p.muted, fontSize = 16.sp)
                Button(onClick = { finish?.complete(Unit) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) {
                    Text("Finish", fontSize = 16.sp)
                }
            } else if (job == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = seconds == 8, role = Role.Switch) { seconds = if (it) 8 else 5 },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Extra time\nUp to $seconds seconds", modifier = Modifier.weight(1f),
                        color = p.text, fontSize = 16.sp, lineHeight = 22.sp)
                    Switch(checked = seconds == 8, onCheckedChange = null, colors = SwitchDefaults.colors(
                        checkedTrackColor = p.ink, checkedThumbColor = p.onInk,
                        uncheckedTrackColor = p.surfaceSubtle, uncheckedThumbColor = p.muted,
                        uncheckedBorderColor = p.muted
                    ))
                }
                Button(onClick = ::startSample, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) {
                    Text(when {
                        testWake != null -> if (note.isBlank()) "Start check" else "Check again"
                        first == null -> "First reading"
                        note.isBlank() -> "Confirm phrase"
                        else -> "Try again"
                    }, fontSize = 16.sp)
                }
                if (first != null && note.isNotBlank()) {
                    TextButton(onClick = { calibration.clear(); first = null; note = "" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Start over", color = p.text, fontSize = 16.sp)
                    }
                }
            }
            TextButton(onClick = { cancelSamples(); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (finish != null) "Stop and cancel" else if (testWake != null) "Close" else "Cancel", color = p.text, fontSize = 16.sp)
            }
        }
    }
}

/** Explicit, single-sample test using the same recorder and cancellation path as setup. */
@Composable
internal fun TryVoiceMatch(bridge: PlatformBridge) {
    val owner = bridge.getLocalPref("auth_user_id")
    if (!bridge.isAndroid || owner.isBlank()) return
    key(owner) {
        var mode by remember { mutableStateOf<Boolean?>(null) }
        val hasWake = WakeTemplate.isPaired(bridge.getLocalPref("wake_template_v1_$owner"))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectPill("Test my voice", false, { mode = false }, Modifier.fillMaxWidth())
            if (hasWake) SelectPill("Test “Hey Goldy”", false, { mode = true }, Modifier.fillMaxWidth())
        }
        mode?.let { wake ->
            Dialog(onDismissRequest = { mode = null }) {
                WakeSamples(bridge, owner, if (wake) "Hey Goldy" else "What time is it?",
                    onClose = { mode = null }, testWake = wake) { mode = null }
            }
        }
    }
}
