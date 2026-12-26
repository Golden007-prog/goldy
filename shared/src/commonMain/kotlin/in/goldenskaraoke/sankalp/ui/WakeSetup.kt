package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun WakeSetup(bridge: PlatformBridge) {
    val owner = bridge.getLocalPref("auth_user_id")
    if (!bridge.isAndroid || owner.isBlank()) return
    key(bridge, owner) {
        val p = LocalGoldyPalette.current
        val preference = "wake_template_v1_" + owner
        var saved by remember { mutableStateOf(WakeTemplate.parse(bridge.getLocalPref(preference)) != null) }
        var open by remember { mutableStateOf(false) }
        SmokedGlassCard(cornerRadius = 20.dp) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Offline wake phrase", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (saved) "When listening, Goldy can recognise “Hey Goldy” on this phone. Your next request may need a connection."
                    else "Get a quicker chime when you say “Hey Goldy” on its own. Setup stays on this phone.",
                    color = p.muted, fontSize = 16.sp, lineHeight = 22.sp
                )
                TextButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        if (bridge.getLocalPref("auth_user_id") == owner) {
                            if (saved) {
                                bridge.setLocalPref(preference, "")
                                saved = false
                            } else open = true
                        }
                    }
                ) {
                    Text(if (saved) "Remove offline phrase" else "Set up wake phrase", color = p.text,
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (open) {
            // A modal keeps the other voice controls inaccessible during each short capture.
            Dialog(onDismissRequest = { open = false }) {
                WakeSamples(bridge, owner, onClose = { open = false }) { template ->
                    bridge.setLocalPref(preference, template.serialize())
                    saved = true
                    open = false
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun WakeSamples(bridge: PlatformBridge, owner: String, onClose: () -> Unit, save: (WakeTemplate) -> Unit) {
    val p = LocalGoldyPalette.current
    val window = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<WakeTemplate?>(null) }
    var recording by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf<Job?>(null) }
    var note by remember { mutableStateOf("") }

    fun current() = window.isWindowFocused && bridge.getLocalPref("auth_user_id") == owner &&
        bridge.getLocalPref("auth_access_token").isNotBlank() && bridge.isOwnerVoiceLockEnabled() &&
        bridge.isOwnerVoiceEnrolled()

    fun cancelSample() {
        task?.cancel()
        task = null
        if (recording) {
            recording = false
            bridge.stopMicRecordingWav()?.fill(0)
        }
    }

    DisposableEffect(bridge, owner) { onDispose { cancelSample() } }
    LaunchedEffect(window.isWindowFocused) {
        if (!window.isWindowFocused && task != null) {
            cancelSample()
            first = null
            note = "Recording cancelled. Start again when you’re ready."
        }
    }

    fun startSample() {
        if (task != null || recording) return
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
        recording = true
        note = ""
        val previous = first
        task = scope.launch {
            try {
                delay(2_800)
                recording = false
                val wav = bridge.stopMicRecordingWav()
                if (wav == null) {
                    note = "I didn’t hear a clear phrase. Try again."
                    return@launch
                }
                val verified = try {
                    if (!current()) return@launch
                    withContext(Dispatchers.Default) {
                        if (!bridge.verifyCommandVoice(wav)) null
                        else if (previous == null) WakeTemplate.enroll(wav)
                        else previous.takeIf { it.matches(wav) }
                    }
                } finally {
                    wav.fill(0)
                }
                ensureActive()
                when {
                    !current() -> onClose()
                    verified == null -> {
                        first = null
                        note = "I couldn’t match that. Try both recordings again in a quiet spot."
                    }
                    previous == null -> first = verified
                    else -> save(verified)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                first = null
                note = "I couldn’t save the phrase. Please try again."
            } finally {
                task = null
            }
        }
    }

    Surface(shape = RoundedCornerShape(24.dp), color = p.surface, contentColor = p.text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Say “Hey Goldy”", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text("Tap Record and say just those two words. Each recording stops automatically. Only the sound pattern is saved.",
                color = p.muted, fontSize = 16.sp, lineHeight = 22.sp)
            Text(when {
                recording -> "Listening… Say “Hey Goldy” now."
                task != null -> "Checking your voice…"
                note.isNotEmpty() -> note
                first != null -> "First match. Say it the same way once more."
                else -> "First recording"
            }, color = p.text, fontSize = 16.sp, lineHeight = 22.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (task == null) {
                Button(onClick = ::startSample, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) {
                    Text(if (first == null) "Record 1 of 2" else "Record 2 of 2", fontSize = 16.sp)
                }
            }
            TextButton(onClick = { cancelSample(); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (recording) "Stop and cancel" else "Cancel", color = p.text, fontSize = 16.sp)
            }
        }
    }
}
