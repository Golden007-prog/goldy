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
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.Touchless40kRegistry
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.model.ParticularLanguageOption
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Goldy v4.2.0 Touchless Voice Hub:
 * 0. Live "Hey Goldy" Status + Particular Language Lock Bar (232+ Languages & Dialects) + Resume Button
 * 1. Fixed Voice Clone Studio (12-lang Clone Picker, Native 12s Guided Script, Custom Text, Pace, refAudioBase64!)
 * 2. 260 Voice & Speaking Options Explorer (My Cloned Voice + 222 v4-flash + 37 Studio Multi-Lang Voices)
 * 3. SIM & WhatsApp Cloned-Voice Call Autopilot
 * 4. Auto-Snap CameraX Vision + Kindle Sentence Explainer
 * 5. Phone Permissions Checklist + Searchable 133,700+ Voice Actions
 */
@Composable
fun TouchlessVoiceHubScreen(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    selectedLangOption: ParticularLanguageOption,
    strictLanguageLock: Boolean,
    onOpenLanguagePicker: () -> Unit,
    onToggleStrictLanguage: (Boolean) -> Unit,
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
    var cloneLangCode by remember { mutableStateOf(bridge.getLocalPref("clone_lang_code", selectedLangOption.cloneCode).ifBlank { selectedLangOption.cloneCode }) }
    var customCloneText by remember { mutableStateOf(LanguageAndVoiceCatalog.clonePreviewSentence(cloneLangCode)) }
    var cloneTextEdited by remember { mutableStateOf(false) }
    var voicePace by remember { mutableStateOf(bridge.getLocalPref("voice_pace", "1.0").toFloatOrNull() ?: 1.0f) }

    var selectedVoiceId by remember { mutableStateOf(bridge.getLocalPref("selected_voice_id", if (clonedVoiceId.isNotBlank()) "cloned_owner" else "simran_en_edtech")) }
    var selectedVoiceModel by remember { mutableStateOf(bridge.getLocalPref("selected_voice_model", if (selectedVoiceId == "cloned_owner") "cloned" else "bulbul:v4-flash")) }
    var useCloneForReplies by remember { mutableStateOf(selectedVoiceId == "cloned_owner") }

    var isRecordingClone by remember { mutableStateOf(false) }
    var cloneSeconds by remember { mutableIntStateOf(0) }
    var cloneBusy by remember { mutableStateOf(false) }
    var testingCloneAudio by remember { mutableStateOf(false) }
    var previewingVoiceId by remember { mutableStateOf<String?>(null) }
    var cloneStatus by remember {
        mutableStateOf(
            when {
                clonedVoiceId.startsWith("svc-") -> "Permanent voice clone ready! Test any sentence below."
                clonedVoiceId == "adhoc_ref_audio" || bridge.getOwnerReferenceWavBase64().length > 200 ->
                    "Reference voice ready — tap Hear My Cloned Voice to play your real voice."
                else -> "Pick your language below and read the 12-second script clearly."
            }
        )
    }

    var callAutopilot by remember { mutableStateOf(bridge.getLocalPref("call_autopilot", "true") == "true") }
    var callMode by remember { mutableStateOf(bridge.getLocalPref("call_mode", "give_minute")) }

    var voiceQuery by remember { mutableStateOf("") }
    var voiceCat by remember { mutableStateOf("For Language") }
    val matchedVoices = remember(voiceQuery, voiceCat, selectedLangOption.ttsCode) {
        LanguageAndVoiceCatalog.searchVoices(voiceQuery, voiceCat, selectedLangOption.ttsCode)
    }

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

    fun selectActiveVoice(id: String, model: String, displayName: String) {
        selectedVoiceId = id
        selectedVoiceModel = model
        useCloneForReplies = (id == "cloned_owner")
        bridge.setLocalPref("selected_voice_id", id)
        bridge.setLocalPref("selected_voice_model", model)
        onFeedback("Active voice set to $displayName")
    }

    fun finishVoiceCloneSample() {
        isRecordingClone = false
        val wav = bridge.stopMicRecordingWav()
        if (wav != null && wav.size > 4000) {
            val bioMsg = bridge.enrollOwnerVoice(wav)
            ownerEnrolled = bridge.isOwnerVoiceEnrolled()
            ownerLock = bridge.isOwnerVoiceLockEnabled()
            cloneStatus = "Creating your voice clone in ${cloneLangCode.substringBefore('-').uppercase()}..."
            cloneBusy = true
            val previewLine = customCloneText.ifBlank { LanguageAndVoiceCatalog.clonePreviewSentence(cloneLangCode) }
            scope.launch {
                val res = repo.createSarvamVoiceClone(
                    wavBytes = wav,
                    voiceName = "Goldy ${profile.fullName.ifBlank { "Owner" }}",
                    language = cloneLangCode,
                    previewText = previewLine
                )
                if (res.ok && res.voiceId.isNotBlank()) {
                    clonedVoiceId = res.voiceId
                    bridge.setLocalPref("cloned_voice_id", res.voiceId)
                    bridge.setLocalPref("clone_lang_code", cloneLangCode)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, res.voiceId)
                    selectActiveVoice("cloned_owner", "cloned", "My Cloned Voice")
                    cloneStatus = when {
                        res.voiceId.startsWith("svc-") -> "Voice cloned & verified! Playing preview in your own voice."
                        res.usedClonedVoice -> "Live reference voice clone ready! Playing preview in your voice."
                        else -> res.note.ifBlank { bioMsg }
                    }
                    onFeedback(if (res.usedClonedVoice) "Your real cloned voice is ready!" else cloneStatus)
                } else {
                    cloneStatus = res.note.ifBlank { "Could not clone this clip — read the script loudly for 10–12 seconds." }
                    onFeedback(cloneStatus)
                }
                res.previewAudioBase64?.let { bridge.playBase64Wav(it) }
                cloneBusy = false
            }
        } else {
            cloneStatus = "Too short — please record at least 6–12 seconds clearly."
        }
    }

    LaunchedEffect(isRecordingClone) {
        if (isRecordingClone) {
            cloneSeconds = 0
            while (isRecordingClone && cloneSeconds < 14) {
                delay(1000L)
                if (isRecordingClone) cloneSeconds += 1
            }
            if (isRecordingClone && cloneSeconds >= 14) {
                finishVoiceCloneSample()
            }
        }
    }

    fun runQuickCommand(cmd: String) {
        when (val res = bridge.executeLocalVoiceCommand(cmd, selectedLang.code)) {
            "__STOP__" -> {
                alwaysListen = false
                bridge.setTouchlessAlwaysListening(false, selectedLangOption.sttCode)
                bridge.stopAllVoiceNow()
                onFeedback("Goldy stopped — listening and audio paused.")
            }
            "__KINDLE__" -> onFeedback("Try the Sentence Explainer box below or say it while reading.")
            null -> onFeedback("Tried: $cmd")
            else -> onFeedback(res)
        }
    }

    var kindleSentence by remember { mutableStateOf("Despite the unforeseen macroeconomic volatility, their conviction remained unwavering.") }
    var kindleMeaning by remember { mutableStateOf("") }
    var kindleBusy by remember { mutableStateOf(false) }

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
                Text("232 languages & dialects · 260 voices · Say \"Hey Goldy\" anytime.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            }
            Surface(
                onClick = {
                    if (isRecordingClone) {
                        isRecordingClone = false
                        bridge.stopMicRecordingWav()
                    }
                    alwaysListen = false
                    bridge.setTouchlessAlwaysListening(false, selectedLangOption.sttCode)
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

        // 0. Live "Hey Goldy" Status + Particular Language Lock Bar + Resume Button
        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("\"Hey Goldy\" Live Status", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary, modifier = Modifier.weight(1f).padding(end = 6.dp))
                GoldyGlassBadge(
                    if (vadLive) "Listening" else if (alwaysListen) "Starting..." else "Paused",
                    if (vadLive) GoldyTokens.PrismEmerald else if (alwaysListen) GoldyTokens.AuraCyan else GoldyTokens.AuraGold
                )
            }
            Text(
                when {
                    lastHeard.isNotBlank() -> "Last heard: \"$lastHeard\""
                    vadLive -> "Listening steadily in ${selectedLangOption.englishName} — say \"Hey Goldy, open YouTube for me\"."
                    else -> "Tap Resume below to turn hands-free \"Hey Goldy\" listening back on."
                },
                fontSize = 12.sp,
                color = if (lastHeard.isNotBlank()) GoldyTokens.AuraCyan else GoldyTokens.TextMuted,
                lineHeight = 17.sp
            )
            if (lastAction.isNotBlank()) {
                Text("Last action: $lastAction", fontSize = 12.sp, color = GoldyTokens.PrismEmerald, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(8.dp))
            // Inline Particular Language Selector Bar
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onOpenLanguagePicker() },
                shape = RoundedCornerShape(14.dp),
                color = Color(0x66101B30),
                border = BorderStroke(1.dp, GoldyTokens.AuraCyan.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Language, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(selectedLangOption.englishName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                        Text("${selectedLangOption.nativeName} · Change (232+ options)", fontSize = 10.sp, color = GoldyTokens.TextMuted)
                    }
                    SelectPill(
                        if (strictLanguageLock) "Locked" else "Auto-Detect",
                        strictLanguageLock,
                        onClick = { onToggleStrictLanguage(!strictLanguageLock) }
                    )
                }
            }
            if (!alwaysListen || !vadLive) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        alwaysListen = true
                        bridge.setTouchlessAlwaysListening(true, selectedLangOption.sttCode)
                        onFeedback("\"Hey Goldy\" resumed in ${selectedLangOption.englishName}!")
                    },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Resume \"Hey Goldy\"", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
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

        // 1. Fixed Voice Clone Studio (12 Languages, Guided Native Script, Custom Text & Pace)
        SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.RecordVoiceOver, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(20.dp))
                Text("Clone My Voice Studio", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            }
            Text(cloneStatus, fontSize = 12.sp, color = if (clonedVoiceId.isNotBlank()) GoldyTokens.PrismEmerald else GoldyTokens.TextMuted, lineHeight = 17.sp)
            if (clonedVoiceId.startsWith("svc-")) {
                GoldyGlassBadge("Cloned Voice Verified", GoldyTokens.PrismEmerald)
            } else if (bridge.getOwnerReferenceWavBase64().length > 200) {
                GoldyGlassBadge("Live Reference Voice Active", GoldyTokens.AuraCyan)
            }
            Spacer(Modifier.height(8.dp))
            Text("Voice Clone Language (pick what you will speak):", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextMuted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LanguageAndVoiceCatalog.CLONE_LANGUAGES.forEach { cl ->
                    SelectPill("${cl.nativeName}", cloneLangCode == cl.code, onClick = {
                        cloneLangCode = cl.code
                        bridge.setLocalPref("clone_lang_code", cl.code)
                        if (!cloneTextEdited) {
                            customCloneText = LanguageAndVoiceCatalog.clonePreviewSentence(cl.code)
                        }
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0x55122038),
                border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Read this aloud for 10–12 seconds:", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraGold)
                    Text(LanguageAndVoiceCatalog.cloneSampleScript(cloneLangCode), fontSize = 12.sp, lineHeight = 18.sp, color = GoldyTokens.TextPrimary)
                }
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
                            cloneStatus = "Recording clearly... Read the sentence above (10–12s)."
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
                        if (isRecordingClone) "Finish & Clone (${cloneSeconds}s / 14s)" else "Record 12s Voice Sample",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = customCloneText,
                onValueChange = { customCloneText = it; cloneTextEdited = true },
                label = { Text("Text to speak in your cloned voice") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GoldyTokens.AuraCyan,
                    unfocusedBorderColor = GoldyTokens.HairlineBorder,
                    focusedTextColor = GoldyTokens.TextPrimary,
                    unfocusedTextColor = GoldyTokens.TextPrimary
                )
            )
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Speed:", fontSize = 11.sp, color = GoldyTokens.TextMuted)
                listOf(0.85f to "0.85x", 1.0f to "1.0x", 1.15f to "1.15x").forEach { (p, lbl) ->
                    SelectPill(lbl, voicePace == p, onClick = {
                        voicePace = p
                        bridge.setLocalPref("voice_pace", p.toString())
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    val refB64 = bridge.getOwnerReferenceWavBase64()
                    if (clonedVoiceId.isBlank() && refB64.length < 200) {
                        cloneStatus = "Record your 12s sample first so Goldy can speak in your voice."
                        onFeedback(cloneStatus)
                        return@OutlinedButton
                    }
                    testingCloneAudio = true
                    scope.launch {
                        val line = customCloneText.ifBlank { LanguageAndVoiceCatalog.clonePreviewSentence(cloneLangCode) }
                        val (wav, usedClone) = repo.speakWithClonedVoice(
                            text = line,
                            locale = cloneLangCode,
                            voiceId = clonedVoiceId,
                            refAudioBase64 = if (clonedVoiceId.startsWith("svc-")) "" else refB64,
                            speakerId = "cloned_owner",
                            pace = voicePace
                        )
                        wav?.let { bridge.playBase64Wav(it) }
                        testingCloneAudio = false
                        val msg = when {
                            wav != null && usedClone -> "Playing in your real cloned voice!"
                            wav != null -> "Played backup voice — re-record 12s clearly in ${cloneLangCode.substringBefore('-').uppercase()}."
                            else -> "Voice preview unavailable right now."
                        }
                        cloneStatus = msg
                        onFeedback(msg)
                    }
                },
                enabled = !testingCloneAudio,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, GoldyTokens.PrismEmerald)
            ) {
                if (testingCloneAudio) FourPetalThinkingSpinner(size = 16.dp, color = GoldyTokens.PrismEmerald)
                else Text("Hear My Cloned Voice", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.PrismEmerald)
            }
            Spacer(Modifier.height(8.dp))
            ToggleRow("Use My Cloned Voice for Replies", "Speaks assistant replies & calls in your voice", useCloneForReplies) { checked ->
                if (checked) selectActiveVoice("cloned_owner", "cloned", "My Cloned Voice")
                else selectActiveVoice("simran_en_edtech", "bulbul:v4-flash", "Simran · English Study Tutor")
            }
            ToggleRow("Always Listen (\"Hey Goldy\")", "Steady single-mic listener · Zero cycling · Hands-free", alwaysListen) {
                alwaysListen = it
                bridge.setTouchlessAlwaysListening(it, selectedLangOption.sttCode)
                onFeedback(if (it) "Steady hands-free listener enabled." else "Always Listen turned off — mic is idle.")
            }
            ToggleRow("Recognize Only My Voice", "Optional — keep off for best far-field 'Hey Goldy' pickup", ownerLock) {
                ownerLock = it
                bridge.setOwnerVoiceOnlyLock(it)
            }
        }

        // 2. 260 Voice & Speaking Options Explorer
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Voice & Speaking Options (${LanguageAndVoiceCatalog.ALL_VOICES.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                GoldyGlassBadge(if (selectedVoiceId == "cloned_owner") "My Clone" else "Studio", GoldyTokens.AuraCyan)
            }
            Text("Preview and pick from your cloned voice plus 259 natural studio voices.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = voiceQuery,
                onValueChange = { voiceQuery = it },
                placeholder = { Text("Search 260 voices: Bengali, English, Arnab, Calm, Books...") },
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
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LanguageAndVoiceCatalog.VOICE_CATEGORIES.forEach { cat ->
                    val label = if (cat == "For Language") "For ${selectedLangOption.englishName.substringBefore(" ")}" else if (cat == "All") "All (${LanguageAndVoiceCatalog.ALL_VOICES.size})" else cat
                    SelectPill(label, voiceCat == cat, onClick = { voiceCat = cat })
                }
            }
            Spacer(Modifier.height(8.dp))
            matchedVoices.take(10).forEach { v ->
                val isSel = v.id == selectedVoiceId
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSel) GoldyTokens.AuraCyan.copy(alpha = 0.16f) else Color(0x55141B2D),
                    border = BorderStroke(1.dp, if (isSel) GoldyTokens.AuraCyan else GoldyTokens.HairlineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(v.displayName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            Text("${v.languageLabel} · ${v.styleCategory}", fontSize = 10.sp, color = GoldyTokens.TextMuted)
                        }
                        SelectPill(
                            if (previewingVoiceId == v.id) "..." else "Play",
                            false,
                            onClick = {
                                previewingVoiceId = v.id
                                scope.launch {
                                    val sampleText = LanguageAndVoiceCatalog.clonePreviewSentence(selectedLangOption.cloneCode)
                                    val refB64 = if (v.id == "cloned_owner" && !clonedVoiceId.startsWith("svc-")) bridge.getOwnerReferenceWavBase64() else ""
                                    val (wav, _) = repo.speakWithClonedVoice(
                                        text = sampleText,
                                        locale = selectedLangOption.ttsCode,
                                        voiceId = if (v.id == "cloned_owner") clonedVoiceId else "",
                                        refAudioBase64 = refB64,
                                        speakerId = v.id,
                                        ttsModel = v.model,
                                        pace = voicePace
                                    )
                                    wav?.let { bridge.playBase64Wav(it) }
                                    previewingVoiceId = null
                                }
                            }
                        )
                        SelectPill(if (isSel) "Active" else "Use", isSel, onClick = { selectActiveVoice(v.id, v.model, v.displayName) })
                    }
                }
            }
            if (matchedVoices.size > 10) {
                Text("Showing 10 of ${matchedVoices.size} matching voices — type above to narrow down.", fontSize = 10.sp, color = GoldyTokens.TextMuted, modifier = Modifier.padding(top = 4.dp))
            }
        }

        // 3. WhatsApp & SIM Cloned-Voice Call Autopilot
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
                        bridge.triggerSimulatedIncomingCall("WhatsApp Voice", "Rahul", "Hey bhai, free ho kya? Ek minute baat karni thi.", selectedLangOption.ttsCode)
                        onFeedback("Simulated WhatsApp call — tap Start Talking on the floating card!")
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.PrismEmerald, contentColor = GoldyTokens.ObsidianBg)
                ) { Text("Test WhatsApp Call", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        bridge.triggerSimulatedIncomingCall("SIM Call", "Maa", "Kothay acho? Ektu phone koro.", selectedLangOption.ttsCode)
                        onFeedback("Simulated SIM call — speaking in your voice!")
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.AuraCyan)
                ) { Text("Test SIM Call", fontSize = 11.sp, color = GoldyTokens.TextPrimary) }
            }
        }

        // 4. Touchless Camera Auto-Snap & Kindle Sentence Helper
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CameraAlt, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(18.dp))
                Text("Touchless Camera Product & How-To", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
            }
            Text("Just say \"Hey Goldy, open camera — what is this product and how to use it?\" Auto-captures with zero tap.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { bridge.launchTouchlessCameraVision("What is this product and how do I use it step by step?", selectedLangOption.ttsCode) },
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
                        val refB64 = if (selectedVoiceId == "cloned_owner" && !clonedVoiceId.startsWith("svc-")) bridge.getOwnerReferenceWavBase64() else ""
                        val (meaning, words, audio) = repo.explainKindleSentence(
                            kindleSentence, kindleSentence, selectedLangOption.ttsCode,
                            selectedVoiceId, selectedVoiceModel, clonedVoiceId, refB64, voicePace
                        )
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
                else Text("Explain in ${selectedLangOption.nativeName}", fontWeight = FontWeight.Bold)
            }
            if (kindleMeaning.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(kindleMeaning, fontSize = 13.sp, lineHeight = 19.sp, color = GoldyTokens.TextPrimary)
            }
        }

        // 5. All Phone Permissions Setup Checklist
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

        // 6. Searchable 133,700+ Voice Actions Explorer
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
