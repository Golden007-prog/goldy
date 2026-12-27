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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import `in`.goldenskaraoke.sankalp.brain.VoiceTrial
import `in`.goldenskaraoke.sankalp.brain.VoiceTrial.Result
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.platform.startPrivateVoiceTrial
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun TryVoiceMatch(bridge: PlatformBridge) {
    val owner = bridge.getLocalPref("auth_user_id")
    if (!bridge.isAndroid || owner.isBlank()) return
    key(bridge, owner) {
        val p = LocalGoldyPalette.current
        var mode by remember { mutableStateOf<Boolean?>(null) }
        fun open(wake: Boolean) {
            if (bridge.getLocalPref("auth_user_id") != owner) return
            // Pause before displaying the practice phrase, even between retries.
            // Only the user can opt back in after closing the check.
            bridge.setTouchlessAlwaysListening(false, bridge.getLocalPref("active_voice_locale", "en-IN"))
            mode = wake
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Private voice check", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Find out what to try next. Opening a check pauses Hands-free until you restart it.",
                color = p.muted, fontSize = 14.sp, lineHeight = 20.sp)
            SelectPill("Test my voice", false, { open(false) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .cursorTarget(`in`.goldenskaraoke.sankalp.brain.CursorLabel.TestVoice) { false })
            SelectPill("Test “Hey Goldy”", false, { open(true) }, Modifier.fillMaxWidth().heightIn(min = 48.dp))
        }
        mode?.let { wake ->
            Dialog(onDismissRequest = { mode = null }) {
                VoiceCoach(bridge, owner, wake) { mode = null }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun VoiceCoach(bridge: PlatformBridge, owner: String, wake: Boolean, close: () -> Unit) {
    val p = LocalGoldyPalette.current
    val window = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    val pairKey = "wake_template_v1_$owner"
    val pair = remember { if (wake) bridge.getLocalPref(pairKey) else "" }
    val overlap = remember { bridge.getLocalPref("voice_overlap_$owner") }

    fun prerequisite(): Result? {
        val signedIn = bridge.getLocalPref("auth_user_id") == owner && bridge.getLocalPref("auth_access_token").isNotBlank()
        if (!signedIn || bridge.isTouchlessAlwaysListening() ||
            (wake && bridge.getLocalPref(pairKey) != pair) ||
            (!wake && bridge.getLocalPref("voice_overlap_$owner") != overlap)) return Result.UNAVAILABLE
        return VoiceTrial.prerequisites(signedIn, bridge.isOwnerVoiceEnrolled(), bridge.isOwnerVoiceLockEnabled(), wake, pair)
    }

    var result by remember { mutableStateOf(prerequisite()) }
    var seconds by remember { mutableIntStateOf(5) }
    var left by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var sample by remember { mutableStateOf<VoiceTrial.Recording?>(null) }
    var finish by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }

    fun cancel() {
        job?.cancel()
        sample?.let { it.cancel() }
        job = null
        sample = null
        finish = null
    }
    DisposableEffect(bridge, owner) { onDispose { cancel() } }
    LaunchedEffect(window.isWindowFocused) {
        if (!window.isWindowFocused && job != null) {
            cancel()
            result = Result.INTERRUPTED
        }
    }

    fun start() {
        if (job != null || !window.isWindowFocused) return
        prerequisite()?.let { result = it; return }
        if (bridge.getPermissionChecklist().none { it.first == "Microphone" && it.second }) {
            result = Result.PERMISSION
            bridge.requestFeaturePermission("microphone")
            return
        }
        val recording = startPrivateVoiceTrial()
        if (recording == null) {
            result = Result.MIC_BUSY
            return
        }
        val done = CompletableDeferred<Unit>()
        sample = recording
        finish = done
        left = seconds
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                while (left > 0 && withTimeoutOrNull(1000L) { done.await() } == null) {
                    if (!recording.current() || !window.isWindowFocused || prerequisite() != null) {
                        result = Result.INTERRUPTED
                        return@launch
                    }
                    left--
                }
                ensureActive()
                finish = null
                val verdict = recording.evaluate(wake, pair) { prerequisite() == null }
                ensureActive()
                result = when {
                    !window.isWindowFocused || !recording.current() -> Result.INTERRUPTED
                    prerequisite() != null -> Result.UNAVAILABLE
                    else -> verdict
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                result = Result.INTERRUPTED
            } finally {
                recording.cancel()
                if (sample === recording) {
                    sample = null
                    finish = null
                    job = null
                }
            }
        }
        job?.start()
    }

    val label = VoiceTrial.buttonLabel(result)
    val control = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Surface(shape = RoundedCornerShape(24.dp), color = p.surface, contentColor = p.text) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (wake) "Wake phrase check" else "Command voice check", fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                Text("This check stays on your phone. Nothing is sent, saved or carried out.",
                    color = p.muted, fontSize = 16.sp, lineHeight = 22.sp)
                if (result?.canRepeat != false) {
                    Text(if (wake) "“Hey Goldy”" else "“What time is it?”", fontSize = 20.sp, fontWeight = FontWeight.Medium)
                }
                Text(when {
                    finish != null -> "Listening… Say the words once, then tap Finish."
                    job != null -> "Checking on this phone…"
                    else -> result?.guidance ?: "Tap $label and wait for Listening before you speak."
                }, fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (finish != null) Text("Stops in $left s", color = p.muted, fontSize = 16.sp)
                else if (job == null && result?.canRepeat != false) SampleTime(seconds) { seconds = it }
            }
            if (finish != null || (job == null && result?.canRepeat != false)) {
                Button(onClick = { if (finish != null) finish?.complete(Unit) else start() }, modifier = control,
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) {
                    Text(if (finish != null) "Finish" else label, fontSize = 16.sp)
                }
            }
            TextButton(onClick = { cancel(); close() }, modifier = control) {
                Text(if (job != null) "Stop and cancel" else "Close", color = p.text, fontSize = 16.sp)
            }
        }
    }
}
