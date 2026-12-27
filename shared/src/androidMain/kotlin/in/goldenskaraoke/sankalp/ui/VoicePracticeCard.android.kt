package `in`.goldenskaraoke.sankalp.ui

import android.media.AudioManager
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.network.PracticeConnection
import `in`.goldenskaraoke.sankalp.network.PracticeTurn
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.AuthSessions
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal actual fun VoicePracticeCard(bridge: PlatformBridge, routineId: Int?) {
    val owner = bridge.getLocalPref("auth_user_id")
    if (owner.isBlank() || !PracticeConnection.canCheck() ||
        !bridge.isOwnerVoiceEnrolled() || !bridge.isOwnerVoiceLockEnabled()) return
    key(bridge, owner, routineId) {
        val connection = remember { PracticeConnection(routineId) }
        DisposableEffect(Unit) { onDispose { connection.close() } }
        var enabled by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            enabled = try { AuthSessions.accessToken(bridge, owner)?.let { connection.available(it) } == true }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { false }
        }
        if (enabled) PracticeControls(bridge, owner, connection)
    }
}

@Composable
private fun PracticeControls(bridge: PlatformBridge, owner: String, connection: PracticeConnection) {
    val p = LocalGoldyPalette.current
    val view = LocalView.current
    val audio = remember(view) { view.context.getSystemService(AudioManager::class.java) }
    val scope = rememberCoroutineScope()
    var recording by remember { mutableStateOf(false) }
    var clip by remember { mutableStateOf<ByteArray?>(null) }
    var pending by remember { mutableStateOf(false) }
    var caption by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var session by remember { mutableStateOf<Job?>(null) }
    var turns by remember { mutableStateOf<Channel<PracticeTurn.Submission>?>(null) }
    var command by remember { mutableStateOf<ManualCommand?>(null) }

    fun current() = view.hasWindowFocus() && audio?.mode == AudioManager.MODE_NORMAL &&
        bridge.getLocalPref("auth_user_id") == owner && bridge.getLocalPref("auth_access_token").isNotBlank() &&
        bridge.isOwnerVoiceEnrolled() && bridge.isOwnerVoiceLockEnabled()

    fun end(message: String = "") {
        session?.cancel()
        session = null
        turns?.cancel()
        turns = null
        if (recording) bridge.stopMicRecordingWav()?.fill(0)
        recording = false
        command = null
        clip?.fill(0)
        clip = null
        if (caption.isNotEmpty()) bridge.stopAudio()
        caption = ""
        pending = false
        note = message
    }

    fun finishClip() {
        if (!recording) return
        recording = false
        clip = bridge.stopMicRecordingWav()
        command?.finish()
        if (clip == null) note = "No voice recorded. Try again."
    }

    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { if (!it) end() }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            end()
        }
    }
    LaunchedEffect(Unit) { VoiceLevel.stops.collect { end() } }
    LaunchedEffect(recording) { if (recording) { delay(8_000); finishClip() } }
    val active = recording || pending || clip != null || session != null
    LaunchedEffect(active) {
        while (active) {
            delay(500)
            if (!current()) { end(); break }
        }
    }

    // Verification runs only after Send. Cancelling a turn also closes its entire practice session.
    LaunchedEffect(pending) {
        if (!pending) return@LaunchedEffect
        val wav = clip ?: return@LaunchedEffect
        val ticket = command
        fun ready(dispatch: Boolean = false) = pending && command === ticket && current() &&
            ticket?.current(dispatch) == true
        clip = null
        var verified: ByteArray? = null
        try {
            if (!ready()) {
                end("That clip expired. Record a new sentence.")
                return@LaunchedEffect
            }
            withContext(Dispatchers.Default) {
                verified = PracticeTurn.verifiedPcm(wav, bridge::verifyCommandVoice)
            }
            ensureActive()
            val pcm = verified
            if (pcm == null) {
                pending = false
                note = "I couldn’t match your voice. Record a clear sentence and try again."
                return@LaunchedEffect
            }
            if (!ready()) { end("Recording interrupted. Try again."); return@LaunchedEffect }
            val queue = turns ?: Channel<PracticeTurn.Submission>(1, onUndeliveredElement = { it.wipe() }).also { turns = it }
            if (!queue.trySend(PracticeTurn.Submission(pcm, ::ready)).isSuccess) { end(); return@LaunchedEffect }
            verified = null // The channel now owns the PCM.
            wav.fill(0)
            if (session == null) session = scope.launch {
                var message = "Practice ended."
                try {
                    val token = AuthSessions.accessToken(bridge, owner) ?: error("Sign in")
                    ensureActive()
                    check(ready() && token == bridge.getLocalPref("auth_access_token"))
                    connection.converse(token, queue, ::current) { text, audioWav ->
                        check(pending && !AndroidAudioCoordinator.isManualRecording)
                        caption = text
                        bridge.playBase64Wav(audioWav)
                        pending = false
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    message = "Practice paused. Try again without private details."
                } finally {
                    if (turns === queue) end(message)
                }
            }
            delay(25_000)
            if (pending) end("No reply came back. Try a shorter sentence.")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            if (isActive) end("Practice paused. Please try again.")
        } finally {
            verified?.fill(0)
            wav.fill(0)
        }
    }

    SmokedGlassCard(cornerRadius = 20.dp) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Conversation practice", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Rehearse a conversation for one minute. Only clips you send go online. They may be stored by the voice service. Leave out codes and private details.",
                color = p.muted, fontSize = 14.sp, lineHeight = 20.sp)
            if (caption.isNotBlank()) Text(caption, color = p.text, fontSize = 16.sp, lineHeight = 24.sp)
            if (note.isNotBlank()) Text(note, color = p.muted, fontSize = 14.sp)
            Button(
                enabled = !pending,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk),
                onClick = {
                    note = ""
                    when {
                        !current() -> end("Finish any call and check voice matching first.")
                        recording -> finishClip()
                        clip != null -> pending = true
                        bridge.startMicRecording() -> {
                            command = ManualCommand(bridge)
                            caption = ""
                            recording = true
                        }
                        else -> {
                            if (bridge.getPermissionChecklist().any { it.first.equals("Microphone", true) && !it.second })
                                bridge.requestFeaturePermission("microphone")
                            note = "Check microphone access or finish the current recording."
                        }
                    }
                }
            ) {
                Text(when {
                    pending -> "Waiting for a reply…"
                    recording -> "Finish recording"
                    clip != null -> "Send my clip"
                    else -> "Record up to 8 seconds"
                })
            }
            if (active) TextButton(onClick = { end("Practice ended.") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Stop and clear", color = p.text)
            }
        }
    }
}
