package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.Touchless40kRegistry
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.launch

/**
 * Goldy v4.0 Touchless Voice Hub:
 * 1. One-tap All Phone Permissions Checklist (Mic, Camera, SIM Auto-Answer, Call Screening, WhatsApp Listener, Overlay, Accessibility)
 * 2. 12-Second Voice Clone Studio + On-Device Owner-Only Voice Lock ("Recognize Only My Voice")
 * 3. SIM & WhatsApp Cloned-Voice Call Autopilot ("Give Me 1 Min" / "Talk For Me" + 1-Tap Live Test Takeover)
 * 4. Kindle / Browser Sentence Explainer + Touchless Auto-Snap CameraX Vision
 * 5. Searchable 41,600+ Touchless Scenarios Explorer
 */
@Composable
fun TouchlessVoiceHubScreen(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    repo: ConsumerRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var permRefresh by remember { mutableStateOf(0) }
    val permissions = remember(permRefresh) { bridge.getPermissionChecklist() }

    var alwaysListen by remember { mutableStateOf(bridge.isTouchlessAlwaysListening()) }
    var ownerLock by remember { mutableStateOf(bridge.isOwnerVoiceLockEnabled()) }
    var ownerEnrolled by remember { mutableStateOf(bridge.isOwnerVoiceEnrolled()) }
    var clonedVoiceId by remember { mutableStateOf(bridge.getLocalPref("cloned_voice_id", "")) }
    var isRecordingClone by remember { mutableStateOf(false) }
    var cloneSeconds by remember { mutableIntStateOf(0) }
    var cloneBusy by remember { mutableStateOf(false) }
    var testingCloneAudio by remember { mutableStateOf(false) }
    var cloneStatus by remember { mutableStateOf(if (ownerEnrolled) "Voice ready · Locked to your voice" else "Record 10–12 seconds clearly to clone your voice & lock Goldy to you.") }

    var callAutopilot by remember { mutableStateOf(bridge.getLocalPref("call_autopilot", "true") == "true") }
    var callMode by remember { mutableStateOf(bridge.getLocalPref("call_mode", "give_minute")) }

    fun finishVoiceCloneSample() {
        isRecordingClone = false
        val wav = bridge.stopMicRecordingWav()
        if (wav != null && wav.size > 4000) {
            val bioMsg = bridge.enrollOwnerVoice(wav)
            ownerEnrolled = bridge.isOwnerVoiceEnrolled()
            ownerLock = bridge.isOwnerVoiceLockEnabled()
            cloneStatus = bioMsg
            cloneBusy = true
            scope.launch {
                val (ok, vid, previewAudio) = repo.createSarvamVoiceClone(wav, "${profile.fullName.ifBlank { "Owner" }} Voice", selectedLang.code)
                if (ok && vid.isNotBlank()) {
                    clonedVoiceId = vid
                    bridge.setLocalPref("cloned_voice_id", vid)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, vid)
                    cloneStatus = "Voice cloned & locked to your voice! Say 'Goldy stop' anytime."
                    onFeedback("Your voice clone is ready.")
                }
                previewAudio?.let { bridge.playBase64Wav(it) }
                cloneBusy = false
            }
        } else {
            cloneStatus = "Too short — please record at least 3–5 seconds clearly."
        }
    }

    LaunchedEffect(isRecordingClone) {
        if (isRecordingClone) {
            cloneSeconds = 0
            while (isRecordingClone && cloneSeconds < 12) {
                delay(1000L)
                if (isRecordingClone) cloneSeconds += 1
            }
            if (isRecordingClone && cloneSeconds >= 12) {
                finishVoiceCloneSample()
            }
        }
    }

    var kindleSentence by remember { mutableStateOf("Despite the unforeseen macroeconomic volatility, their conviction remained unwavering.") }
    var kindleMeaning by remember { mutableStateOf("") }
    var kindleBusy by remember { mutableStateOf(false) }

    var scenarioQuery by remember { mutableStateOf("") }
    val matchedBasicFamilies = remember(scenarioQuery) { BasicActions90kEngine.searchBasicFamilies(scenarioQuery) }
    val matchedDomains = remember(scenarioQuery) { Touchless40kRegistry.searchScenarios(scenarioQuery) }

    var liveStatusRaw by remember { mutableStateOf(bridge.getVoiceLiveStatus()) }
    LaunchedEffect(Unit) {
        while (true) {
            liveStatusRaw = bridge.getVoiceLiveStatus()
            alwaysListen = bridge.isTouchlessAlwaysListening()
            delay(700L)
        }
    }
    val statusParts = liveStatusRaw.split("\n")
    val vadLive = statusParts.getOrNull(0) == "true"
    val lastHeard = statusParts.getOrNull(1).orEmpty()
    val lastAction = statusParts.getOrNull(2).orEmpty()

    fun runQuickCommand(cmd: String) {
        when (val res = bridge.executeLocalVoiceCommand(cmd, selectedLang.code)) {
            "__STOP__" -> {
                alwaysListen = false
                bridge.setTouchlessAlwaysListening(false, selectedLang.code)
                bridge.stopAllVoiceNow()
                onFeedback("Goldy stopped — listening and audio paused.")
            }
            "__KINDLE__" -> {
                onFeedback("Try the Sentence Explainer box below or say it while reading.")
            }
            null -> onFeedback("Tried: $cmd")
            else -> onFeedback(res)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 116.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Touchless Voice Control", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                Text("Say \"Hey Goldy\" to control everything. Say \"Goldy stop\" to halt immediately.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            }
            Surface(
                onClick = {
                    if (isRecordingClone) {
                        isRecordingClone = false
                        bridge.stopMicRecordingWav()
                    }
                    alwaysListen = false
                    bridge.setTouchlessAlwaysListening(false, selectedLang.code)
                    bridge.stopAllVoiceNow()
                    onFeedback("Goldy stopped — listening and audio paused.")
                },
                shape = RoundedCornerShape(999.dp),
                color = GoldyTokens.AuraCoral.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, GoldyTokens.AuraCoral)
            ) {
                Row(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Stop, null, tint = GoldyTokens.AuraCoral, modifier = Modifier.size(14.dp))
                    Text("Stop", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraCoral)
                }
            }
        }

        // 0. Live "Hey Goldy" Status & Instant Basic Action Chips
        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("\"Hey Goldy\" Live Status", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                GoldyGlassBadge(
                    if (vadLive) "Listening" else if (alwaysListen) "Armed" else "Paused",
                    if (vadLive) GoldyTokens.PrismEmerald else if (alwaysListen) GoldyTokens.AuraCyan else GoldyTokens.AuraGold
                )
            }
            Text(
                when {
                    lastHeard.isNotBlank() -> "Last heard: \"$lastHeard\""
                    vadLive -> "Steady single mic is ready — say \"Hey Goldy, open YouTube for me\"."
                    else -> "Turn on Always Listen below, or tap any quick test chip."
                },
                fontSize = 12.sp,
                color = if (lastHeard.isNotBlank()) GoldyTokens.AuraCyan else GoldyTokens.TextMuted,
                lineHeight = 17.sp
            )
            if (lastAction.isNotBlank()) {
                Text("Last action: $lastAction", fontSize = 12.sp, color = GoldyTokens.PrismEmerald, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    bridge.armDictationWindow()
                    onFeedback("Typing mode ready for 15 seconds — tap a text box and speak!")
                },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
            ) {
                Icon(Icons.Rounded.Mic, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Type For Me Now (15s)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SelectPill("Open YouTube for me", false, onClick = { runQuickCommand("open YouTube for me") })
                SelectPill("Type: Hello!", false, onClick = { runQuickCommand("type for me Hello from Goldy!") })
                SelectPill("Battery %", false, onClick = { runQuickCommand("what is my battery percentage") })
                SelectPill("Current Time", false, onClick = { runQuickCommand("what time is it") })
                SelectPill("Wi-Fi Panel", false, onClick = { runQuickCommand("open wifi settings") })
                SelectPill("Scroll Down", false, onClick = { runQuickCommand("scroll down") })
            }
        }

        // 1. Voice Clone & Owner-Only Voice Lock Studio
        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.RecordVoiceOver, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(20.dp))
                Text("Clone My Voice & Owner Lock", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            }
            Text(cloneStatus, fontSize = 12.sp, color = if (ownerEnrolled) GoldyTokens.PrismEmerald else GoldyTokens.TextMuted, lineHeight = 17.sp)
            if (clonedVoiceId.isNotBlank()) {
                GoldyGlassBadge(if (clonedVoiceId.startsWith("svc-")) "Saved Voice Ready" else "Reference Voice Active", GoldyTokens.PrismEmerald)
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (!isRecordingClone) {
                        bridge.requestMicAndCameraPermissions()
                        val started = bridge.startMicRecording()
                        if (started) {
                            cloneSeconds = 0
                            isRecordingClone = true
                            cloneStatus = "Recording... Read: \"Hey, just give me a minute, I will talk to you shortly.\""
                        } else {
                            cloneStatus = "Grant Microphone permission first below."
                        }
                    } else {
                        finishVoiceCloneSample()
                    }
                },
                enabled = !cloneBusy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRecordingClone) GoldyTokens.AuraCoral else GoldyTokens.AuraCyan,
                    contentColor = GoldyTokens.ObsidianBg
                )
            ) {
                if (cloneBusy) FourPetalThinkingSpinner(size = 18.dp, color = GoldyTokens.ObsidianBg)
                else {
                    Icon(if (isRecordingClone) Icons.Rounded.Stop else Icons.Rounded.Mic, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isRecordingClone) "Finish & Clone (${cloneSeconds}s / 12s)" else "Record 10s Voice Sample",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (ownerEnrolled || clonedVoiceId.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        testingCloneAudio = true
                        scope.launch {
                            val line = if (selectedLang.code == "en-IN") {
                                "Hey, just give me a minute — I am coming to the phone right now."
                            } else {
                                "नमस्ते, बस एक मिनट रुकिए, मैं अभी बात कर रहा हूँ।"
                            }
                            val wav = repo.speakWithClonedVoice(line, selectedLang.code, clonedVoiceId)
                            wav?.let { bridge.playBase64Wav(it) }
                            testingCloneAudio = false
                            onFeedback(if (wav != null) "Playing your voice preview." else "Voice preview unavailable right now.")
                        }
                    },
                    enabled = !testingCloneAudio,
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.PrismEmerald)
                ) {
                    if (testingCloneAudio) FourPetalThinkingSpinner(size = 16.dp, color = GoldyTokens.PrismEmerald)
                    else Text("Hear My Cloned Voice", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.PrismEmerald)
                }
            }
            Spacer(Modifier.height(8.dp))
            ToggleRow("Always Listen (\"Hey Goldy\")", "Steady single-mic listener · Zero cycling · Hands-free", alwaysListen) {
                alwaysListen = it
                bridge.setTouchlessAlwaysListening(it, selectedLang.code)
                onFeedback(if (it) "Steady hands-free listener enabled." else "Always Listen turned off — mic is idle.")
            }
            ToggleRow("Recognize Only My Voice", "Ignores other speakers & TV background audio", ownerLock) {
                ownerLock = it
                bridge.setOwnerVoiceOnlyLock(it)
            }
        }

        // 2. WhatsApp & SIM Cloned-Voice Call Autopilot
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.PhoneInTalk, null, tint = GoldyTokens.PrismEmerald, modifier = Modifier.size(20.dp))
                Text("WhatsApp & SIM Call Autopilot", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            }
            Text("Picks up, blocks your mic, talks in your cloned voice in their native language, and lets you tap Start Talking when ready.", fontSize = 12.sp, color = GoldyTokens.TextMuted, lineHeight = 17.sp)
            ToggleRow("Auto-Pick & Block My Mic", "Keeps room audio muted until you tap Start Talking", callAutopilot) {
                callAutopilot = it
                bridge.setLocalPref("call_autopilot", it.toString())
                bridge.setCallAutopilotConfig(it, callMode, clonedVoiceId)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SelectPill("Give Me 1 Min", callMode == "give_minute", onClick = {
                    callMode = "give_minute"
                    bridge.setLocalPref("call_mode", callMode)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, clonedVoiceId)
                }, modifier = Modifier.weight(1f))
                SelectPill("Busy Assistant", callMode == "busy_converse", onClick = {
                    callMode = "busy_converse"
                    bridge.setLocalPref("call_mode", callMode)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, clonedVoiceId)
                }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        bridge.triggerSimulatedIncomingCall("WhatsApp Voice", "Rahul", "Hey bhai, free ho kya? Ek minute baat karni thi.", selectedLang.code)
                        onFeedback("Simulated WhatsApp call — tap Start Talking on the floating card!")
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
                ) { Text("Test WhatsApp Call", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        bridge.triggerSimulatedIncomingCall("SIM Call", "Maa", "Kothay acho? Ektu phone koro.", selectedLang.code)
                        onFeedback("Simulated SIM call — mic blocked, speaking in your voice!")
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.AuraCyan)
                ) { Text("Test SIM Call", fontSize = 11.sp, color = GoldyTokens.TextPrimary) }
            }
        }

        // 3. Touchless Camera Auto-Snap & Kindle Sentence Helper
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CameraAlt, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
                Text("Touchless Camera Product & How-To", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            }
            Text("Just say \"Hey Goldy, open camera — what is this product and how to use it?\" Auto-captures with zero tap.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { bridge.launchTouchlessCameraVision("What is this product and how do I use it step by step?", selectedLang.code) },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraGold, contentColor = GoldyTokens.ObsidianBg)
            ) { Text("Open Auto-Snap Camera Now", fontWeight = FontWeight.Bold) }
        }

        SmokedGlassCard(cornerRadius = 22.dp) {
            Text("Kindle / Browser Sentence Explainer", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            Text("Say \"Hey Goldy, I can't understand this sentence...\" while reading any book or browser tab.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = kindleSentence,
                onValueChange = { kindleSentence = it },
                label = { Text("Sentence you heard or read") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GoldyTokens.AuraCyan,
                    unfocusedBorderColor = GoldyTokens.HairlineBorder,
                    focusedTextColor = GoldyTokens.TextPrimary,
                    unfocusedTextColor = GoldyTokens.TextPrimary
                )
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    kindleBusy = true
                    scope.launch {
                        val (meaning, words, audio) = repo.explainKindleSentence(kindleSentence, kindleSentence, selectedLang.code)
                        kindleMeaning = if (words.isNotBlank()) "$meaning\nKey words: $words" else meaning
                        audio?.let { bridge.playBase64Wav(it) }
                        kindleBusy = false
                    }
                },
                enabled = !kindleBusy,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraIndigo, contentColor = Color.White)
            ) {
                if (kindleBusy) FourPetalThinkingSpinner(size = 18.dp, color = Color.White)
                else Text("Explain in ${selectedLang.nativeName}", fontWeight = FontWeight.Bold)
            }
            if (kindleMeaning.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(kindleMeaning, fontSize = 13.sp, lineHeight = 19.sp, color = GoldyTokens.TextPrimary)
            }
        }

        // 4. All Phone Permissions Setup Checklist
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
                    Text("Phone Permissions", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                }
                Text("Refresh", fontSize = 12.sp, color = GoldyTokens.AuraCyan, modifier = Modifier.clickable { permRefresh++ })
            }
            permissions.forEach { (label, ok) ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            null,
                            tint = if (ok) GoldyTokens.PrismEmerald else GoldyTokens.AuraGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(label, fontSize = 12.sp, color = GoldyTokens.TextPrimary, modifier = Modifier.weight(1f))
                    }
                    if (!ok && label.contains("Touchless Screen Control")) {
                        Text(
                            "Tip: Tap App Info → ⋮ → Allow restricted settings, then enable Goldy in Accessibility.",
                            fontSize = 10.sp,
                            color = GoldyTokens.AuraGold,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(start = 26.dp, top = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { bridge.requestAllTouchlessPermissions(); permRefresh++ },
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
                ) { Text("Grant Permissions", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = { bridge.openAppInfoSettings(); permRefresh++ },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.AuraGold)
                ) { Text("App Info", fontSize = 11.sp, color = GoldyTokens.AuraGold) }
                OutlinedButton(
                    onClick = { bridge.openNotificationListenerSettings(); permRefresh++ },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                ) { Text("WhatsApp", fontSize = 11.sp, color = GoldyTokens.TextPrimary) }
            }
        }

        // 5. Searchable 133,700+ Voice Actions Explorer (92,160 Basic Actions + 41,577 Scenarios)
        SmokedGlassCard(cornerRadius = 22.dp) {
            Text("133,700+ Voice Actions", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            Text("92,160 instant phone actions + 41,577 everyday hands-free scenarios.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = scenarioQuery,
                onValueChange = { scenarioQuery = it },
                placeholder = { Text("Search: YouTube, type, alarm, Wi-Fi, WhatsApp, Kindle...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(999.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GoldyTokens.AuraCyan,
                    unfocusedBorderColor = GoldyTokens.HairlineBorder,
                    focusedTextColor = GoldyTokens.TextPrimary,
                    unfocusedTextColor = GoldyTokens.TextPrimary
                )
            )
            if (matchedBasicFamilies.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Instant Basic Actions (92,160+)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.PrismEmerald)
                matchedBasicFamilies.take(8).forEach { fam ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x55141B2D),
                        border = BorderStroke(1.dp, GoldyTokens.HairlineBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(fam.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary, modifier = Modifier.weight(1f))
                                    GoldyGlassBadge("${fam.actionCount}+", GoldyTokens.PrismEmerald)
                                }
                                Text("\"${fam.sampleTrigger}\"", fontSize = 11.sp, color = GoldyTokens.AuraGold)
                                Text(fam.resultHint, fontSize = 11.sp, color = GoldyTokens.TextMuted)
                            }
                            SelectPill("Try It", true, onClick = {
                                val firstExample = fam.sampleTrigger.substringBefore(" /").trim()
                                runQuickCommand(firstExample)
                            })
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Hands-Free Life Scenarios (41,577+)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraCyan)
            matchedDomains.take(6).forEach { dom ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x55141B2D),
                    border = BorderStroke(1.dp, GoldyTokens.HairlineBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(dom.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary, modifier = Modifier.weight(1f))
                            GoldyGlassBadge("${dom.scenarioCount}+", GoldyTokens.AuraCyan)
                        }
                        Text(dom.sampleWake, fontSize = 11.sp, color = GoldyTokens.AuraGold)
                        Text(dom.sampleResult, fontSize = 11.sp, color = GoldyTokens.TextMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
            Text(subtitle, fontSize = 11.sp, color = GoldyTokens.TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = GoldyTokens.PrismEmerald)
        )
    }
}
