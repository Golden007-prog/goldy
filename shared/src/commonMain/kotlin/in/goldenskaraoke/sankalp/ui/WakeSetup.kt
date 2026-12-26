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
internal fun WakeSetup(bridge: PlatformBridge) {
    val owner = bridge.getLocalPref("auth_user_id")
    if (!bridge.isAndroid || owner.isBlank()) return
    key(bridge, owner) {
        val p = LocalGoldyPalette.current
        val preference = "wake_template_v1_" + owner
        var saved by remember { mutableStateOf(bridge.getLocalPref(preference).isNotBlank()) }
        var open by remember { mutableStateOf(false) }
        SmokedGlassCard(cornerRadius = 20.dp) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Offline wake phrase", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (saved) "Say “Hey Goldy” and wait for the chime. If it misses your voice, try recording again."
                    else "Get a quicker chime when you say “Hey Goldy” on its own. Both samples stay on this phone.",
                    color = p.muted, fontSize = 16.sp, lineHeight = 22.sp
                )
                Button(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk),
                    onClick = { if (bridge.getLocalPref("auth_user_id") == owner) open = true }
                ) {
                    Text(if (saved) "Record again" else "Set up wake phrase", fontSize = 16.sp)
                }
                if (saved) TextButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        if (bridge.getLocalPref("auth_user_id") == owner) {
                            bridge.setLocalPref(preference, "")
                            saved = false
                        }
                    }
                ) {
                    Text("Remove offline phrase", color = p.text, fontSize = 16.sp)
                }
            }
        }
        if (open) {
            // Keep the existing phrase until two fresh recordings pass all checks.
            Dialog(onDismissRequest = { open = false }) {
                WakeSamples(bridge, owner, onClose = { open = false }) { template ->
                    if (open && bridge.getLocalPref("auth_user_id") == owner && bridge.isOwnerVoiceLockEnabled()) {
                        bridge.setLocalPref(preference, template.serialize())
                        saved = true
                    }
                    open = false
                }
            }
        }
    }
}

private fun Setup.Retry.guidance() = when (this) {
    Setup.Retry.INVALID -> "The recording was interrupted. Try again."
    Setup.Retry.SILENT -> "I didn’t hear speech. Check that your microphone is clear."
    Setup.Retry.QUIET -> "Your voice was quiet. Move a little closer and try again."
    Setup.Retry.CLIPPED -> "That was too loud. Hold the phone a little farther away."
    Setup.Retry.NOISY -> "There’s too much background sound. Try a quieter spot."
    Setup.Retry.SHORT -> "I missed part of the phrase. Say both words after tapping Record."
    Setup.Retry.LONG -> "I heard extra sound. Say just “Hey Goldy” once."
    Setup.Retry.SPLIT -> "Try a shorter pause between “Hey” and “Goldy”."
    Setup.Retry.UNCLEAR -> "I couldn’t hear the words clearly. Try your usual speaking voice."
    Setup.Retry.OWNER -> "I couldn’t match your saved voice. Speak naturally or update your voice match in Setup."
    Setup.Retry.PHRASE -> "That sounded different. Say “Hey Goldy” again at a similar pace."
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun WakeSamples(bridge: PlatformBridge, owner: String, onClose: () -> Unit, save: (WakeTemplate) -> Unit) {
    val p = LocalGoldyPalette.current
    val window = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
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
        job?.cancel()
        job = null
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
        val previous = first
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
                    withContext(Dispatchers.Default) {
                        WakeTemplate.calibrate(wav, previous, bridge::verifyWakeSample)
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
            Text("Say “Hey Goldy”", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text("Say it once per recording. We’ll trim the silence and save only two sound patterns on this phone.",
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
                    Text(if (first == null) "Record 1 of 2" else "Record 2 of 2", fontSize = 16.sp)
                }
                if (first != null && note.isNotBlank()) {
                    TextButton(onClick = { first = null; note = "" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Start over", color = p.text, fontSize = 16.sp)
                    }
                }
            }
            TextButton(onClick = { cancelSamples(); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (finish != null) "Stop and cancel" else "Cancel", color = p.text, fontSize = 16.sp)
            }
        }
    }
}
