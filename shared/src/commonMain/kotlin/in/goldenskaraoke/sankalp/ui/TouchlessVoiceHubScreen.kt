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
import `in`.goldenskaraoke.sankalp.brain.Omni500kFeatureEngine
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.model.ParticularLanguageOption
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.cancelChildren

/**
 * Goldy v5.0.0 — Minimalist Monochrome Touchless Voice Hub & 524,288 Omni-Features Studio.
 */
@Composable
fun TouchlessVoiceHubScreen(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    selectedLangOption: ParticularLanguageOption,
    strictLanguageLock: Boolean,
    onOpenLanguagePicker: () -> Unit,
    onStopPending: () -> Unit,
    onToggleStrictLanguage: (Boolean) -> Unit,
    onApplyNav: (String, String) -> Unit = { _, _ -> },
    repo: ConsumerRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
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
                clonedVoiceId.startsWith("svc-") -> "Permanent voice clone ready. Test any sentence below."
                clonedVoiceId == "adhoc_ref_audio" || bridge.getOwnerReferenceWavBase64().length > 200 ->
                    "Reference voice ready — tap Hear My Cloned Voice."
                else -> "Pick your language and read the 12-second script clearly."
            }
        )
    }

    var callAutopilot by remember { mutableStateOf(bridge.getLocalPref("call_autopilot", "false") == "true") }
    var callMode by remember { mutableStateOf(bridge.getLocalPref("call_mode", "give_minute")) }

    var voiceQuery by remember { mutableStateOf("") }
    var voiceCat by remember { mutableStateOf("For Language") }
    val matchedVoices = remember(voiceQuery, voiceCat, selectedLangOption.ttsCode) {
        LanguageAndVoiceCatalog.searchVoices(voiceQuery, voiceCat, selectedLangOption.ttsCode)
    }

    var showPlanner by remember { mutableStateOf(false) }
    if (showPlanner) OfflinePlannerSheet { showPlanner = false }
    var omniQuery by remember { mutableStateOf("") }
    var studioReply by remember { mutableStateOf("") }
    var omniCat by remember { mutableStateOf("All") }
    val matchedOmni = remember(omniQuery, omniCat) {
        Omni500kFeatureEngine.searchFeatures(omniQuery, omniCat, limit = 16)
    }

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
                ensureActive()
                if (res.ok && res.voiceId.isNotBlank()) {
                    clonedVoiceId = res.voiceId
                    bridge.setLocalPref("cloned_voice_id", res.voiceId)
                    bridge.setLocalPref("clone_lang_code", cloneLangCode)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, res.voiceId)
                    selectActiveVoice("cloned_owner", "cloned", "My Cloned Voice")
                    cloneStatus = when {
                        res.voiceId.startsWith("svc-") -> "Voice cloned & verified. Playing preview."
                        res.usedClonedVoice -> "Live reference voice clone ready."
                        else -> bioMsg
                    }
                    onFeedback(if (res.usedClonedVoice) "Your cloned voice is ready." else cloneStatus)
                } else {
                    cloneStatus = "Read clearly for 10–12 seconds and try again."
                    onFeedback(cloneStatus)
                }
                res.previewAudioBase64?.let { bridge.playBase64Wav(it) }
                cloneBusy = false
            }
        } else {
            cloneStatus = "Too short — record 6–12 seconds clearly."
        }
    }

    androidx.compose.runtime.DisposableEffect(bridge) {
        onDispose { if (isRecordingClone) bridge.stopMicRecordingWav() }
    }
    var kindleBusy by remember { mutableStateOf(false) }
    fun stopStudio() {
        scope.coroutineContext.cancelChildren()
        isRecordingClone = false
        cloneBusy = false
        testingCloneAudio = false
        previewingVoiceId = null
        kindleBusy = false
        onStopPending()
        bridge.stopAllVoiceNow()
    }
    LaunchedEffect(isRecordingClone) {
        if (isRecordingClone) {
            cloneSeconds = 0
            while (isRecordingClone && cloneSeconds < 14) {
                delay(1000L)
                if (isRecordingClone) cloneSeconds += 1
            }
            if (isRecordingClone && cloneSeconds >= 14) finishVoiceCloneSample()
        }
    }

    fun runQuickCommand(cmd: String, fromStudio: Boolean = false) {
        when (val res = bridge.executeLocalVoiceCommand(cmd, selectedLang.code)) {
            "__STOP__" -> {
                alwaysListen = false
                bridge.setTouchlessAlwaysListening(false, selectedLangOption.sttCode)
                stopStudio()
                onFeedback("Goldy stopped — listening and audio paused.")
            }
            "__KINDLE__" -> onFeedback("Use Sentence Explainer below or say it while reading.")
            null -> {
                onFeedback("This command isn't available on this device.")
            }
            else -> {
                if (res.startsWith("__NAV__:")) {
                    val payload = res.removePrefix("__NAV__:")
                    onApplyNav(payload.substringBefore("|"), payload.substringAfter("|", "Done."))
                } else {
                    if (fromStudio) studioReply = res else onFeedback(res)
                }
            }
        }
    }

    var kindleSentence by remember { mutableStateOf("Despite the unforeseen macroeconomic volatility, their conviction remained unwavering.") }
    var kindleMeaning by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Voice studio", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.text, letterSpacing = (-0.3).sp)
                Text("Choose a voice, language or shortcut.", fontSize = 12.sp, color = p.muted)
            }
            Surface(
                onClick = {
                    if (isRecordingClone) {
                        isRecordingClone = false
                        bridge.stopMicRecordingWav()
                    }
                    alwaysListen = false
                    bridge.setTouchlessAlwaysListening(false, selectedLangOption.sttCode)
                    stopStudio()
                    onFeedback("Goldy stopped.")
                },
                shape = RoundedCornerShape(999.dp),
                color = p.danger.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, p.danger)
            ) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Stop, null, tint = p.danger, modifier = Modifier.size(14.dp))
                    Text("Stop", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.danger)
                }
            }
        }

        // 0. Live "Hey Goldy" Status + Language Lock Bar
        SmokedGlassCard(cornerRadius = 22.dp, emphasized = true) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("\"Hey Goldy\" Live Status", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text, modifier = Modifier.weight(1f).padding(end = 6.dp))
                GoldyGlassBadge(
                    if (vadLive) "Listening" else if (alwaysListen) "Starting" else "Paused",
                    if (vadLive) p.live else null
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    lastHeard.isNotBlank() -> "Last heard: \"$lastHeard\""
                    vadLive -> "Listening steadily in ${selectedLangOption.englishName}."
                    else -> "Tap Resume below to turn hands-free listening back on."
                },
                fontSize = 12.sp,
                color = if (lastHeard.isNotBlank()) p.text else p.muted,
                lineHeight = 17.sp
            )
            if (lastAction.isNotBlank() && lastAction != studioReply) {
                Text(lastAction, fontSize = 12.sp, color = p.text, lineHeight = 17.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().goldyClick { onOpenLanguagePicker() },
                shape = RoundedCornerShape(14.dp),
                color = p.surfaceSubtle,
                border = BorderStroke(1.dp, p.border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Language, null, tint = p.ink, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(selectedLangOption.englishName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Text("${selectedLangOption.nativeName} · Change (232+ options)", fontSize = 10.sp, color = p.muted)
                    }
                    SelectPill(if (strictLanguageLock) "Locked" else "Auto", strictLanguageLock, onClick = { onToggleStrictLanguage(!strictLanguageLock) })
                }
            }
            if (!alwaysListen || !vadLive) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        alwaysListen = true
                        bridge.setTouchlessAlwaysListening(true, selectedLangOption.sttCode)
                        onFeedback("\"Hey Goldy\" resumed in ${selectedLangOption.englishName}.")
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Resume \"Hey Goldy\"", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    bridge.armDictationWindow()
                    onFeedback("Typing mode ready for 15 seconds — tap a text box and speak.")
                },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, p.ink)
            ) {
                Icon(Icons.Rounded.Mic, null, tint = p.ink, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Type For Me Now (15s)", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = p.text)
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SelectPill("Open YouTube", false, onClick = { runQuickCommand("open YouTube for me") })
                SelectPill("18% GST 2500", false, onClick = { runQuickCommand("add 18% gst to 2500") })
                SelectPill("Water today", false, onClick = { runQuickCommand("how much water today") })
                SelectPill("Storage Free", false, onClick = { runQuickCommand("how much storage is left") })
                SelectPill("Battery %", false, onClick = { runQuickCommand("battery percentage") })
                SelectPill("White / Black", false, onClick = { runQuickCommand("toggle theme") })
            }
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectPill("Emergency card", false, onClick = { onApplyNav("sheet:travel", "") })
            SelectPill("Phrasebook", false, onClick = { onApplyNav("sheet:phrases", "") })
            SelectPill("Password", false, onClick = { onApplyNav("sheet:password", "") })
        }

        // 1. 524,288+ Omni-Features Studio (32 Domains x 512 Clusters x 1,024 Permutations)
        SmokedGlassCard(cornerRadius = 22.dp, emphasized = true) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Voice shortcuts", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
                SelectPill("Calculators", false, onClick = { showPlanner = true })
            }
            Spacer(Modifier.height(2.dp))
            Text("Search by voice command, or try one of 32 calculators.", fontSize = 12.sp, color = p.muted)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = omniQuery,
                onValueChange = { studioReply = ""; omniQuery = it.take(160) },
                placeholder = { Text("Search GST, YouTube, miles…", maxLines = 1) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(999.dp),
                colors = goldyFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Omni500kFeatureEngine.DOMAIN_CATEGORIES.forEach { cat ->
                    SelectPill(cat, omniCat == cat, onClick = { studioReply = ""; omniCat = cat })
                }
            }
            Spacer(Modifier.height(8.dp))
            if (studioReply.isNotBlank()) {
                Text(studioReply, color = p.text, fontSize = 14.sp, lineHeight = 20.sp,
                    modifier = Modifier.padding(vertical = 8.dp))
            }
            matchedOmni.forEach { feat ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = p.surfaceSubtle,
                    border = BorderStroke(1.dp, p.border)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(feat.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
                            Text(feat.sampleTrigger, fontSize = 11.sp, color = p.muted)
                        }
                        SelectPill("Run", true, onClick = { runQuickCommand(feat.instantCommand, fromStudio = true) })
                    }
                }
            }
            if (matchedOmni.isEmpty()) {
                Text("No shortcuts matched \"$omniQuery\". Try: GST, miles, alarm, YouTube, or clipboard.", fontSize = 12.sp, color = p.muted, modifier = Modifier.padding(vertical = 8.dp))
            }
        }

        // 2. Voice Clone Studio
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.RecordVoiceOver, null, tint = p.ink, modifier = Modifier.size(20.dp))
                Text("Clone My Voice Studio", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
            Spacer(Modifier.height(4.dp))
            Text(cloneStatus, fontSize = 12.sp, color = if (clonedVoiceId.isNotBlank()) p.live else p.muted, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            if (clonedVoiceId.startsWith("svc-")) {
                GoldyGlassBadge("Cloned Voice Verified", p.live)
            } else if (bridge.getOwnerReferenceWavBase64().length > 200) {
                GoldyGlassBadge("Live Reference Voice Active")
            }
            Spacer(Modifier.height(8.dp))
            Text("Voice Clone Language:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LanguageAndVoiceCatalog.CLONE_LANGUAGES.forEach { cl ->
                    SelectPill(cl.nativeName, cloneLangCode == cl.code, onClick = {
                        cloneLangCode = cl.code
                        bridge.setLocalPref("clone_lang_code", cl.code)
                        if (!cloneTextEdited) customCloneText = LanguageAndVoiceCatalog.clonePreviewSentence(cl.code)
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = p.surfaceSubtle,
                border = BorderStroke(1.dp, p.border)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Read aloud for 10–12 seconds:", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = p.muted)
                    Text(LanguageAndVoiceCatalog.cloneSampleScript(cloneLangCode), fontSize = 12.sp, lineHeight = 18.sp, color = p.text)
                }
            }
            Spacer(Modifier.height(10.dp))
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
                    } else finishVoiceCloneSample()
                },
                enabled = !cloneBusy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRecordingClone) p.danger else p.ink,
                    contentColor = if (isRecordingClone) Color.White else p.onInk
                )
            ) {
                if (cloneBusy) FourPetalThinkingSpinner(size = 18.dp, color = p.onInk)
                else {
                    Icon(if (isRecordingClone) Icons.Rounded.Stop else Icons.Rounded.Mic, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isRecordingClone) "Finish & Clone (${cloneSeconds}s / 14s)" else "Record 12s Voice Sample", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = customCloneText,
                onValueChange = { customCloneText = it; cloneTextEdited = true },
                label = { Text("Text to speak in your cloned voice") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = goldyFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Speed:", fontSize = 11.sp, color = p.muted)
                listOf(0.85f to "0.85x", 1.0f to "1.0x", 1.15f to "1.15x").forEach { (pv, lbl) ->
                    SelectPill(lbl, voicePace == pv, onClick = {
                        voicePace = pv
                        bridge.setLocalPref("voice_pace", pv.toString())
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    val refB64 = bridge.getOwnerReferenceWavBase64()
                    if (clonedVoiceId.isBlank() && refB64.length < 200) {
                        cloneStatus = "Record your 12s sample first."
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
                        ensureActive()
                        wav?.let { bridge.playBase64Wav(it) }
                        testingCloneAudio = false
                        cloneStatus = when {
                            wav != null && usedClone -> "Playing in your cloned voice."
                            wav != null -> "Played backup voice — re-record 12s clearly."
                            else -> "Voice preview unavailable right now."
                        }
                        onFeedback(cloneStatus)
                    }
                },
                enabled = !testingCloneAudio,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, p.live)
            ) {
                if (testingCloneAudio) FourPetalThinkingSpinner(size = 16.dp, color = p.live)
                else Text("Hear My Cloned Voice", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.live)
            }
            Spacer(Modifier.height(8.dp))
            ToggleRow("Use My Cloned Voice for Replies", "Speaks assistant replies & calls in your voice", useCloneForReplies) { checked ->
                if (checked) selectActiveVoice("cloned_owner", "cloned", "My Cloned Voice")
                else selectActiveVoice("simran_en_edtech", "bulbul:v4-flash", "Simran · English Study Tutor")
            }
            ToggleRow("Always Listen (\"Hey Goldy\")", "Steady single-mic listener · Zero cycling", alwaysListen) {
                alwaysListen = it
                bridge.setTouchlessAlwaysListening(it, selectedLangOption.sttCode)
                onFeedback(if (it) "Always Listen enabled." else "Always Listen paused.")
            }
            ToggleRow("Recognize Only My Voice", "Optional — keep off for best far-field pickup", ownerLock) {
                ownerLock = it
                bridge.setOwnerVoiceOnlyLock(it)
            }
        }

        // 3. 260 Voice & Speaking Options Explorer
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Voices (${LanguageAndVoiceCatalog.ALL_VOICES.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                GoldyGlassBadge(if (selectedVoiceId == "cloned_owner") "My Clone" else "Studio")
            }
            Spacer(Modifier.height(4.dp))
            Text("Preview and pick your cloned voice or 259 natural voices.", fontSize = 12.sp, color = p.muted)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = voiceQuery,
                onValueChange = { voiceQuery = it },
                placeholder = { Text("Search voices or languages", maxLines = 1) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(999.dp),
                colors = goldyFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LanguageAndVoiceCatalog.VOICE_CATEGORIES.forEach { cat ->
                    val label = if (cat == "For Language") "For ${selectedLangOption.englishName.substringBefore(" ")}" else if (cat == "All") "All (${LanguageAndVoiceCatalog.ALL_VOICES.size})" else cat
                    SelectPill(label, voiceCat == cat, onClick = { voiceCat = cat })
                }
            }
            Spacer(Modifier.height(8.dp))
            matchedVoices.take(8).forEach { v ->
                val isSel = v.id == selectedVoiceId
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = p.surfaceSubtle,
                    border = BorderStroke(1.dp, if (isSel) p.ink else p.border)
                ) {
                    Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(v.displayName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.text)
                            Text("${v.languageLabel} · ${v.styleCategory}", fontSize = 10.sp, color = p.muted)
                        }
                        SelectPill(if (previewingVoiceId == v.id) "..." else "Play", false, onClick = {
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
                                ensureActive()
                                wav?.let { bridge.playBase64Wav(it) }
                                previewingVoiceId = null
                            }
                        })
                        SelectPill(if (isSel) "Active" else "Use", isSel, onClick = { selectActiveVoice(v.id, v.model, v.displayName) })
                    }
                }
            }
        }

        // 4. WhatsApp & SIM Cloned-Voice Call Autopilot
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.PhoneInTalk, null, tint = p.live, modifier = Modifier.size(20.dp))
                Text("WhatsApp & SIM Call Autopilot", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
            Spacer(Modifier.height(4.dp))
            Text("Goldy releases the mute after 60 seconds, or sooner if you stop, the call ends or an error occurs.", fontSize = 12.sp, color = p.muted, lineHeight = 17.sp)
            ToggleRow("Auto-Pick & Block My Mic", "Tap Start Talking to take over sooner.", callAutopilot) {
                callAutopilot = it
                bridge.setLocalPref("call_autopilot", it.toString())
                bridge.setCallAutopilotConfig(it, callMode, clonedVoiceId)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SelectPill("Give Me 1 Min", callMode == "give_minute", {
                    callMode = "give_minute"
                    bridge.setLocalPref("call_mode", callMode)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, clonedVoiceId)
                }, Modifier.weight(1f))
                SelectPill("Busy Assistant", callMode == "busy_converse", {
                    callMode = "busy_converse"
                    bridge.setLocalPref("call_mode", callMode)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, clonedVoiceId)
                }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        bridge.triggerSimulatedIncomingCall("WhatsApp Voice", "Rahul", "Hey bhai, free ho kya? Ek minute baat karni thi.", selectedLangOption.ttsCode)
                        onFeedback("Simulated WhatsApp call ready.")
                    },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                ) { Text("Test WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        bridge.triggerSimulatedIncomingCall("SIM Call", "Maa", "Kothay acho? Ektu phone koro.", selectedLangOption.ttsCode)
                        onFeedback("Simulated SIM call ready.")
                    },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, p.border)
                ) { Text("Test SIM Call", fontSize = 12.sp, color = p.text) }
            }
        }

        // 5. Auto-Snap Camera & Kindle Explainer
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CameraAlt, null, tint = p.ink, modifier = Modifier.size(18.dp))
                Text("Touchless Camera Auto-Scan", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
            Spacer(Modifier.height(4.dp))
            Text("Auto-snaps in 1 second with zero shutter tap and explains how to use any item.", fontSize = 12.sp, color = p.muted)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { bridge.launchTouchlessCameraVision("What is this product and how do I use it step by step?", selectedLangOption.ttsCode) },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
            ) { Text("Open Auto-Snap Camera", fontWeight = FontWeight.Bold) }
        }

        SmokedGlassCard(cornerRadius = 22.dp) {
            Text("Kindle / Browser Sentence Explainer", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            Spacer(Modifier.height(4.dp))
            Text("Understand any tough book or web sentence aloud in your language.", fontSize = 12.sp, color = p.muted)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = kindleSentence,
                onValueChange = { kindleSentence = it },
                label = { Text("Sentence you heard or read") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = goldyFieldColors()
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
                        ensureActive()
                        kindleMeaning = if (words.isNotBlank()) "$meaning\nKey words: $words" else meaning
                        audio?.let { bridge.playBase64Wav(it) }
                        kindleBusy = false
                    }
                },
                enabled = !kindleBusy,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
            ) {
                if (kindleBusy) FourPetalThinkingSpinner(size = 18.dp, color = p.onInk)
                else Text("Explain in ${selectedLangOption.nativeName}", fontWeight = FontWeight.Bold)
            }
            if (kindleMeaning.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(kindleMeaning, fontSize = 13.sp, lineHeight = 19.sp, color = p.text)
            }
        }

        // 6. Phone Permissions Checklist
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, null, tint = p.ink, modifier = Modifier.size(18.dp))
                    Text("Phone Permissions", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                }
                Text("Refresh", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.text, modifier = Modifier.goldyClick { permRefresh++ })
            }
            Spacer(Modifier.height(6.dp))
            permissions.forEach { (label, ok) ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            null,
                            tint = if (ok) p.live else p.caution,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(label, fontSize = 12.sp, color = p.text, modifier = Modifier.weight(1f))
                    }
                    if (!ok && label.contains("Touchless Screen Control")) {
                        Text(
                            "Tip: Tap App Info → ⋮ → Allow restricted settings, then enable Goldy in Accessibility.",
                            fontSize = 10.sp,
                            color = p.caution,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(start = 26.dp, top = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { bridge.requestAllTouchlessPermissions(); permRefresh++ },
                    modifier = Modifier.weight(1.2f).height(44.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                ) { Text("Grant", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = { bridge.openAppInfoSettings(); permRefresh++ },
                    modifier = Modifier.height(44.dp),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, p.border)
                ) { Text("App Info", fontSize = 11.sp, color = p.text) }
                OutlinedButton(
                    onClick = { bridge.openNotificationListenerSettings(); permRefresh++ },
                    modifier = Modifier.height(44.dp),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, p.border)
                ) { Text("WhatsApp", fontSize = 11.sp, color = p.text) }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val p = LocalGoldyPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            Text(subtitle, fontSize = 11.sp, color = p.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = p.live)
        )
    }
}
