package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.Omni500kFeatureEngine
import `in`.goldenskaraoke.sankalp.brain.CursorApp
import `in`.goldenskaraoke.sankalp.brain.CursorMode
import `in`.goldenskaraoke.sankalp.brain.CursorLabel
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import `in`.goldenskaraoke.sankalp.brain.CursorOptions
import `in`.goldenskaraoke.sankalp.brain.CursorAppearance
import `in`.goldenskaraoke.sankalp.brain.CursorStyle
import `in`.goldenskaraoke.sankalp.brain.CursorSpeed
import `in`.goldenskaraoke.sankalp.brain.CursorFeedbackMode
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.model.ParticularLanguageOption
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.platform.AuthSessions
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.cancelChildren

/**
 * Goldy v5.0.0 — Minimalist Monochrome Touchless Voice Hub & 524,288 Omni-Features Studio.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TouchlessVoiceHubScreen(
    section: String,
    onSection: (String) -> Unit,
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    selectedLangOption: ParticularLanguageOption,
    strictLanguageLock: Boolean,
    onOpenLanguagePicker: () -> Unit,
    onStopPending: () -> Unit,
    onToggleStrictLanguage: (Boolean) -> Unit,
    onApplyNav: (String, String) -> Unit = { _, _ -> },
    onPractice: () -> Unit = {},
    repo: ConsumerRepository,
    bridge: PlatformBridge,
    onFeedback: (String) -> Unit
) {
    val p = LocalGoldyPalette.current
    val scope = rememberCoroutineScope()
    var permRefresh by remember { mutableStateOf(0) }
    val permissions = remember(section, permRefresh) { bridge.getPermissionChecklist() }
    var stopGeneration by remember { mutableIntStateOf(0) }
    var cloneConsent by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(section) { scroll.scrollTo(0) }
    LaunchedEffect(section, permRefresh) {
        if (section in setOf("access", "listen", "setup", "read")) {
            delay(2000)
            permRefresh++
        }
    }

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

    val window = LocalWindowInfo.current
    val activeSection by rememberUpdatedState(section)
    var take by remember { mutableStateOf<EnrollmentTake?>(null) }
    var enrollmentJob by remember { mutableStateOf<Job?>(null) }
    var isRecordingClone by remember { mutableStateOf(false) }
    var cloneSeconds by remember { mutableIntStateOf(0) }
    var cloneBusy by remember { mutableStateOf(false) }
    var testingCloneAudio by remember { mutableStateOf(false) }
    var previewingVoiceId by remember { mutableStateOf<String?>(null) }
    var cloneStatus by remember {
        mutableStateOf(
            when {
                !ownerEnrolled && bridge.canRefreshOwnerVoice() -> "You can reuse your original reading without recording again."
                clonedVoiceId.startsWith("svc-") -> "Voice saved. Try the preview below."
                clonedVoiceId == "adhoc_ref_audio" ->
                    "Reference voice ready — tap Hear My Cloned Voice."
                else -> "Choose a language and read the passage in your usual voice."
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
        val reading = take
        if (wav == null || wav.size < 256044 || reading == null) {
            wav?.fill(0)
            take = null
            cloneStatus = "Record at least eight seconds of clear speech."
            return
        }
        fun current(saved: Boolean) = take === reading && activeSection == "setup" &&
            bridge.getLocalPref("auth_access_token").isNotBlank() && bridge.canUseManualCommand() &&
            reading.current(bridge.getLocalPref("auth_user_id"), cloneLangCode, cloneConsent,
                window.isWindowFocused, bridge.voiceInterruptionEpoch(), saved)
        cloneStatus = "Checking your voice on this phone…"
        cloneBusy = true
        enrollmentJob = scope.launch {
            try {
                val enrolled = runVoiceCheck {
                    current(false) && bridge.enrollOwnerVoice(wav, reading.share)
                }
                ensureActive()
                if (!current(enrolled)) {
                    cloneStatus = "Recording interrupted. Please read again."
                    return@launch
                }
                ownerEnrolled = bridge.isOwnerVoiceEnrolled()
                ownerLock = bridge.isOwnerVoiceLockEnabled()
                if (!enrolled || !ownerEnrolled || !ownerLock) {
                    cloneStatus = "I need one clear voice. Try reading steadily for 12 seconds away from other voices."
                    return@launch
                }
                bridge.setTouchlessAlwaysListening(false, selectedLangOption.sttCode)
                alwaysListen = false
                if (!reading.share) {
                    cloneStatus = "Voice match saved on this phone. Choose Hands-free to start listening."
                    onFeedback("Voice match ready")
                    return@launch
                }
                cloneStatus = "Creating your speaking voice…"
                val previewLine = customCloneText.ifBlank { LanguageAndVoiceCatalog.clonePreviewSentence(reading.language) }
                val token = AuthSessions.accessToken(bridge, reading.owner)
                fun allowed() = reading.share && token != null && token == bridge.getLocalPref("auth_access_token") &&
                    current(true) && bridge.isOwnerVoiceEnrolled() && bridge.isOwnerVoiceLockEnabled()
                ensureActive()
                if (token == null || !allowed()) {
                    cloneStatus = "Voice match saved locally. Check your account before trying again."
                    return@launch
                }
                val res = repo.createSarvamVoiceClone(
                    token = token,
                    current = ::allowed,
                    wavBytes = wav,
                    voiceName = "Goldy ${profile.fullName.ifBlank { "Owner" }}",
                    language = reading.language,
                    previewText = previewLine
                )
                ensureActive()
                if (!allowed()) {
                    cloneStatus = "Voice settings changed. Check My voice before trying again."
                    return@launch
                }
                if (res.ok && res.voiceId.isNotBlank()) {
                    clonedVoiceId = res.voiceId
                    bridge.setLocalPref("cloned_voice_id", res.voiceId)
                    bridge.setLocalPref("clone_lang_code", cloneLangCode)
                    bridge.setCallAutopilotConfig(callAutopilot, callMode, res.voiceId)
                    selectActiveVoice("cloned_owner", "cloned", "My Cloned Voice")
                    cloneStatus = when {
                        res.voiceId.startsWith("svc-") && res.usedClonedVoice -> "Voice saved. Playing your preview."
                        res.usedClonedVoice -> "Live reference voice clone ready."
                        else -> "Voice saved. Try the preview later."
                    }
                    onFeedback(if (res.usedClonedVoice) "Your cloned voice is ready." else cloneStatus)
                } else {
                    cloneStatus = res.note.takeIf { it in setOf(
                        "Sign in again to save your voice.", "Record 8–15 seconds of clear speech and try again.",
                        "Could not confirm a saved voice. Use a built-in voice for now and try again later."
                    ) } ?: "Voice match saved on your phone. The speaking voice couldn’t be created."
                    onFeedback(cloneStatus)
                }
                res.previewAudioBase64?.let { bridge.playBase64Wav(it) }
            } finally {
                wav.fill(0)
                if (take === reading) {
                    take = null
                    cloneBusy = false
                }
            }
        }.also { it.invokeOnCompletion { wav.fill(0) } }
    }

    fun cancelReading() {
        take = null
        enrollmentJob?.cancel()
        enrollmentJob = null
        if (isRecordingClone) bridge.stopMicRecordingWav()?.fill(0)
        isRecordingClone = false
        cloneBusy = false
    }
    androidx.compose.runtime.DisposableEffect(bridge) { onDispose { cancelReading() } }
    LaunchedEffect(window.isWindowFocused, section, profile.userId) {
        if ((isRecordingClone || cloneBusy) && (!window.isWindowFocused || section != "setup" ||
                (take != null && take?.owner != profile.userId))) {
            cancelReading()
            cloneStatus = "Voice setup interrupted. Try again with this window open."
        }
    }
    var kindleBusy by remember { mutableStateOf(false) }
    fun stopStudio(stopDevice: Boolean = true) {
        stopGeneration++
        scope.coroutineContext.cancelChildren()
        cancelReading()
        testingCloneAudio = false
        previewingVoiceId = null
        kindleBusy = false
        onStopPending()
        if (stopDevice) bridge.stopAllVoiceNow()
    }
    LaunchedEffect(Unit) {
        `in`.goldenskaraoke.sankalp.brain.VoiceLevel.stops.collect { stopStudio(stopDevice = false) }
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
                    val message = res.removePrefix(CursorControls.FEEDBACK)
                    if (fromStudio) studioReply = message else onFeedback(message)
                }
            }
        }
    }

    var kindleSentence by remember { mutableStateOf("") }
    var kindleMeaning by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Voice", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.text, letterSpacing = (-0.3).sp)
                Text(if (!bridge.isAndroid) "Voice tools and local practice" else if (ownerEnrolled && ownerLock) "Voice matching on" else "Set up voice matching to begin", fontSize = 12.sp, color = p.muted)
            }
            Surface(
                onClick = {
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

        val sections = listOf("listen" to "Hands-free", "setup" to "My voice") +
            listOf("cursor" to "Cursor") +
            listOf("read" to "Camera",
            "tools" to "Tools", "routines" to "Shortcuts", "calls" to "Calls", "voices" to "Voices", "access" to "Access")
        val sectionScroll = rememberScrollState()
        LaunchedEffect(section, sectionScroll.maxValue) {
            val index = sections.indexOfFirst { it.first == section }
            if (index < 3) sectionScroll.scrollTo(0)
            else if (index >= 6) sectionScroll.scrollTo(sectionScroll.maxValue)
            else if (sectionScroll.maxValue < Int.MAX_VALUE) sectionScroll.scrollTo(sectionScroll.maxValue * (index - 1) / 5)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(sectionScroll).padding(end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sections.forEach { (key, label) ->
                val anchor = CursorLabel.named(label)
                val target = if (anchor == null) Modifier else Modifier.cursorTarget(anchor, !isRecordingClone && !cloneBusy) {
                    if (isRecordingClone || cloneBusy) false else { onSection(key); true }
                }
                SelectPill(label, section == key, onClick = {
                    if (!isRecordingClone && !cloneBusy) onSection(key) else onFeedback("Finish recording first.")
                }, modifier = target)
            }
        }
        if (section == "cursor") {
            if (bridge.isAndroid) CursorSettings(bridge, onPractice)
            else SmokedGlassCard(cornerRadius = 22.dp) {
                Text("Practice with the cursor", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Try pointing, correcting a choice and making a draft inside Goldy. Other apps stay untouched.", color = p.muted)
                Button(onClick = onPractice, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Start practice")
                }
            }
        }
        if (section == "tools") {
            androidx.compose.runtime.key(stopGeneration) {
                if (bridge.isAndroid) {
                    PhoneToolsRow { onApplyNav(it, "") }
                }
                EverydayVoiceTools(bridge, selectedLangOption.sttCode, onFeedback)
                VoicePracticeCard(bridge)
            }
        }
        if (section == "listen") {
        var wakeFirst by remember(bridge, stopGeneration) {
            mutableStateOf(bridge.getLocalPref("wake_first_" + bridge.getLocalPref("auth_user_id")) == "yes")
        }
        var relaxed by remember { mutableStateOf(bridge.getLocalPref("voice_long_pauses") == "true") }
        SmokedGlassCard(cornerRadius = 22.dp, emphasized = true) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Hey Goldy", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.text, modifier = Modifier.weight(1f).padding(end = 6.dp))
                GoldyGlassBadge(
                    if (vadLive) "Listening" else if (alwaysListen) "Starting" else "Paused",
                    if (vadLive) p.live else null
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    vadLive && lastHeard.isNotBlank() -> "I heard “$lastHeard”"
                    wakeFirst -> "Say “Hey Goldy”, wait for the chime, then ask. Say “Goldy stop” to pause."
                    vadLive -> "Say “Hey Goldy” and wait for the chime, or say your request in one go."
                    else -> "Start listening, then say “Hey Goldy”. Say “Goldy stop” to pause."
                },
                fontSize = 12.sp,
                color = if (vadLive && lastHeard.isNotBlank()) p.text else p.muted,
                lineHeight = 17.sp
            )
            if (vadLive && lastHeard.isNotBlank() && lastAction.isNotBlank() && lastAction != studioReply) {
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
                        Text(if (strictLanguageLock) "One language" else "Mixed languages", fontSize = 13.sp, color = p.muted)
                    }
                    SelectPill(if (strictLanguageLock) "Locked" else "Auto", strictLanguageLock, onClick = { onToggleStrictLanguage(!strictLanguageLock) })
                }
            }
            if (bridge.isAndroid) {
                val account = bridge.getLocalPref("auth_user_id")
                val overlapKey = "voice_overlap_$account"
                var filter by remember(overlapKey) { mutableStateOf(bridge.getLocalPref(overlapKey) != "off") }
                ToggleRow("Overlapping voices", "Skip a request if Goldy hears two people at once. Echoes can cause a retry.", filter) {
                    if (account.isNotBlank() && account == bridge.getLocalPref("auth_user_id")) {
                        bridge.setLocalPref(overlapKey, if (it) "on" else "off")
                        filter = it
                    }
                }
            }
            if (bridge.isAndroid) ToggleRow("Longer pauses", "Take your time. I’ll wait up to 15 seconds after the chime.", relaxed) {
                relaxed = it
                bridge.setLocalPref("voice_long_pauses", it.toString())
            }
            if (!alwaysListen || !vadLive) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        when {
                            !ownerEnrolled || !ownerLock -> onSection("setup")
                            permissions.any { it.first == "Microphone" && !it.second } -> bridge.requestFeaturePermission("microphone")
                            !bridge.canDrawSystemOverlay() && bridge.isAndroid -> onSection("access")
                            else -> {
                                bridge.setTouchlessAlwaysListening(true, selectedLangOption.sttCode)
                                alwaysListen = bridge.isTouchlessAlwaysListening()
                                if (!alwaysListen) onFeedback("Check microphone access and your voice match.")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (!ownerEnrolled || !ownerLock) "Set up my voice" else if (bridge.isAndroid && !bridge.canDrawSystemOverlay()) "Set up hands-free access" else "Start listening", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    if (alwaysListen && vadLive) {
                        bridge.armDictationWindow()
                        onFeedback("Choose a text box and speak within 15 seconds.")
                    } else onFeedback("Start hands-free listening first.")
                },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, p.ink)
            ) {
                Icon(Icons.Rounded.Mic, null, tint = p.ink, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Dictate for 15 seconds", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = p.text)
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SelectPill("Open YouTube", false, onClick = { runQuickCommand("open YouTube for me") })
                SelectPill("My tasks", false, onClick = { runQuickCommand("list my tasks") })
                SelectPill("Water today", false, onClick = { runQuickCommand("how much water today") })
                SelectPill("Read a page", false, onClick = { onSection("read") })
                SelectPill("Battery %", false, onClick = { runQuickCommand("battery percentage") })
                SelectPill("White / Black", false, onClick = { runQuickCommand("toggle theme") })
            }
        }

        if (ownerEnrolled && ownerLock && bridge.isAndroid) {
            androidx.compose.runtime.key(stopGeneration) { WakeSetup(bridge) { wakeFirst = it } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("setup" to "Voice match and cloning", "access" to "Phone permissions", "calls" to "Call alerts",
                "read" to "Camera and reading", "tools" to "Writing and translation").forEach { (key, title) ->
                Row(Modifier.fillMaxWidth().goldyClick { onSection(key) }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = p.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Icon(androidx.compose.material.icons.Icons.Rounded.ChevronRight, null, tint = p.muted)
                }
                HorizontalDivider(color = p.border)
            }
        }
        }
        if (section == "routines") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectPill("Routines", false, onClick = { onApplyNav("sheet:routines", "") })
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
            val search = remember { FocusRequester() }
            OutlinedTextField(
                value = omniQuery,
                onValueChange = { studioReply = ""; omniQuery = it.take(160) },
                placeholder = { Text("Search GST, YouTube, miles…", maxLines = 1) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().cursorTarget(CursorLabel.Search) {
                    if (omniQuery.isNotEmpty()) false else { search.requestFocus(); true }
                }.focusRequester(search),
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

        }
        if (section == "setup" && !bridge.isAndroid) {
            Text("Check your microphone privately. This checks sound quality only. Owner matching is available on Android.", color = p.text)
            Button(onClick = {
                bridge.stopAllVoiceNow()
                if (!`in`.goldenskaraoke.sankalp.platform.PrivateLevelCheck.open()) {
                    onFeedback("Microphone check unavailable. Please restart Goldy.")
                }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Private microphone check") }
        }
        if (section == "setup" && bridge.isAndroid) {
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.RecordVoiceOver, null, tint = p.ink, modifier = Modifier.size(20.dp))
                Text("Your voice match", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
            Spacer(Modifier.height(4.dp))
            Text(cloneStatus, fontSize = 12.sp, color = if (clonedVoiceId.isNotBlank()) p.live else p.muted, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            if (clonedVoiceId.startsWith("svc-")) {
                GoldyGlassBadge("Speaking voice saved")
            } else if (ownerEnrolled) {
                GoldyGlassBadge("Sample on this phone")
            }
            Spacer(Modifier.height(8.dp))
            if (!isRecordingClone && !cloneBusy) {
                androidx.compose.runtime.key(stopGeneration) { TryVoiceMatch(bridge) }
                Spacer(Modifier.height(12.dp))
            }
            Text("Recording language", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LanguageAndVoiceCatalog.CLONE_LANGUAGES.forEach { cl ->
                    SelectPill(cl.nativeName, cloneLangCode == cl.code, onClick = {
                        if (isRecordingClone || cloneBusy) return@SelectPill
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
                    Text("Read aloud for 12 seconds in a quiet spot", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.muted)
                    Text(LanguageAndVoiceCatalog.cloneSampleScript(cloneLangCode), fontSize = 17.sp, lineHeight = 25.sp, color = p.text)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (!ownerEnrolled && !isRecordingClone && !cloneBusy && bridge.canRefreshOwnerVoice()) {
                Button(onClick = {
                    val owner = bridge.getLocalPref("auth_user_id")
                    cloneBusy = true
                    cloneStatus = "Checking the saved reading on this phone…"
                    enrollmentJob = scope.launch {
                        try {
                            val ready = runVoiceCheck {
                                bridge.getLocalPref("auth_user_id") == owner && bridge.refreshOwnerVoice()
                            }
                            ensureActive()
                            if (owner != bridge.getLocalPref("auth_user_id")) return@launch
                            ownerEnrolled = bridge.isOwnerVoiceEnrolled()
                            ownerLock = bridge.isOwnerVoiceLockEnabled()
                            cloneStatus = if (ready && ownerEnrolled) "Voice match updated. Choose Hands-free to start listening."
                                else "I couldn’t confirm your saved reading. Record a fresh sample below."
                        } finally { cloneBusy = false }
                    }
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)) {
                    Text("Use my saved reading", fontSize = 16.sp)
                }
                Text("Checked here only. Nothing is uploaded or cloned.", color = p.muted, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
            }
            Text("Goldy checks for a change of speaker. Matching can make mistakes. With Wake first off, matching speech can go online for transcription before you say Hey Goldy.", fontSize = 13.sp, lineHeight = 18.sp, color = p.muted)
            if (!isRecordingClone && !cloneBusy) ToggleRow("Also clone my voice", "Send this recording to create a speaking voice for replies.", cloneConsent) { cloneConsent = it }
            if (ownerEnrolled && !ownerLock) {
                SelectPill("Use my saved voice match", true, {
                    bridge.setOwnerVoiceOnlyLock(true)
                    ownerLock = bridge.isOwnerVoiceLockEnabled()
                })
            }
            if (ownerEnrolled && ownerLock && !isRecordingClone) {
                SelectPill("Set up hands-free listening", false, { onSection("listen") })
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (!isRecordingClone) {
                        if (permissions.any { it.first == "Microphone" && !it.second }) {
                            bridge.requestFeaturePermission("microphone")
                            return@Button
                        }
                        val owner = bridge.getLocalPref("auth_user_id")
                        if (owner.isBlank() || owner != profile.userId || !window.isWindowFocused ||
                            bridge.getLocalPref("auth_access_token").isBlank()) return@Button
                        val started = bridge.startMicRecording()
                        if (started) {
                            take = EnrollmentTake(owner, cloneLangCode, cloneConsent, bridge.voiceInterruptionEpoch())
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
                    Text(if (isRecordingClone) "Finish recording · ${cloneSeconds}s" else if (cloneConsent) "Record and clone my voice" else "Record 12 seconds", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (clonedVoiceId.isNotBlank()) {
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
            ToggleRow("Use My Cloned Voice for Replies", "Use your saved voice for spoken replies", useCloneForReplies) { checked ->
                if (checked) selectActiveVoice("cloned_owner", "cloned", "My Cloned Voice")
                else selectActiveVoice("simran_en_edtech", "bulbul:v4-flash", "Simran · English Study Tutor")
            }
            }
        }
        }
        if (section == "voices") {
        // 3. 260 Voice & Speaking Options Explorer
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Voices (${LanguageAndVoiceCatalog.ALL_VOICES.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                GoldyGlassBadge(if (selectedVoiceId == "cloned_owner") "My Clone" else "Studio")
            }
            Spacer(Modifier.height(4.dp))
            Text("Preview and pick your cloned voice or 259 natural voices.", fontSize = 12.sp, color = p.muted)
            Spacer(Modifier.height(8.dp))
            val search = remember { FocusRequester() }
            OutlinedTextField(
                value = voiceQuery,
                onValueChange = { voiceQuery = it },
                placeholder = { Text("Search voices or languages", maxLines = 1) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().cursorTarget(CursorLabel.Search) {
                    if (voiceQuery.isNotEmpty()) false else { search.requestFocus(); true }
                }.focusRequester(search),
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

        }
        if (section == "calls") {
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.PhoneInTalk, null, tint = p.live, modifier = Modifier.size(20.dp))
                Text("WhatsApp and phone calls", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
            Spacer(Modifier.height(4.dp))
            Text("Say “Start talking” or tap to answer a supported call on your unlocked phone. Goldy can preview a reply here. Android doesn’t send the preview into a WhatsApp or SIM call.", fontSize = 12.sp, color = p.muted, lineHeight = 17.sp)
            ToggleRow("Call alerts", "Suggest a reply while the phone is ringing.", callAutopilot) {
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

        }
        if (section == "read") {
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CameraAlt, null, tint = p.ink, modifier = Modifier.size(18.dp))
                Text("Camera", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = p.text)
            }
            Spacer(Modifier.height(4.dp))
            Text("Point your phone and ask “Hey Goldy, what do you see?” You don’t need to take a photo.",
                fontSize = 16.sp, lineHeight = 22.sp, color = p.text)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { bridge.launchTouchlessCameraVision("", selectedLangOption.ttsCode) },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
            ) { Text("Open camera", fontWeight = FontWeight.Bold) }
            if (bridge.isAndroid) {
                Spacer(Modifier.height(8.dp))
                val account = bridge.getLocalPref("auth_user_id")
                val cameraKey = "camera_questions_v1_" + account
                var sharePreview by remember(cameraKey) { mutableStateOf(bridge.getLocalPref(cameraKey) == "yes") }
                ToggleRow("Samsung Camera questions", "On Android 14 or later, each camera question shares the centre of the live preview and your question with Sarvam. Keep people and private details out of view. No photo is saved.", sharePreview) { enabled ->
                    if (account.isNotBlank() && account == bridge.getLocalPref("auth_user_id")) {
                        bridge.setLocalPref(cameraKey, if (enabled) "yes" else "")
                        sharePreview = enabled
                    }
                }
                if (sharePreview && !bridge.isAccessibilityActive()) {
                    Text("Allow Goldy in Accessibility to read the camera window when you ask.", color = p.text, lineHeight = 21.sp)
                    SelectPill("Open Accessibility", true, { bridge.requestAccessibilityPermission() })
                }
                Spacer(Modifier.height(8.dp))
                Text("If your camera blocks the preview, use Goldy’s live view.", color = p.muted, fontSize = 14.sp, lineHeight = 20.sp)
                SelectPill("Live view", false, {
                    bridge.launchTouchlessCameraVision("__LIVE_VIEW__", selectedLangOption.ttsCode)
                }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                SelectPill("Read a book page", false, {
                    bridge.launchTouchlessCameraVision("__BOOK_PAGE__", selectedLangOption.ttsCode)
                }, Modifier.fillMaxWidth())
            }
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
                enabled = !kindleBusy && kindleSentence.isNotBlank(),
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

        }
        if (section == "access") {
        SmokedGlassCard(cornerRadius = 22.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, null, tint = p.ink, modifier = Modifier.size(18.dp))
                    Text("Phone Permissions", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                }
                Text("Refresh", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.text, modifier = Modifier.goldyClick { permRefresh++ })
            }
            Spacer(Modifier.height(6.dp))
            Text("Only grant access for features you want. You can change these settings anytime.", color = p.muted, fontSize = 13.sp, lineHeight = 19.sp)
            permissions.forEach { (label, ok) ->
                val reason = when (label) {
                    "Hands-free overlay" -> "Keep listening over other apps"
                    "Screen control" -> "Read accessible text and use phone controls"
                    "Call assistant" -> "Show call options"
                    "WhatsApp alerts" -> "Detect voice calls from notifications"
                    "Camera" -> "Explain a product or a label"
                    "Contacts" -> "Find contacts by name"
                    "Reminders" -> "Show your scheduled alerts"
                    "Precise reminders" -> "Optional. Ask Android to deliver reminders at the selected minute."
                    "Phone calls" -> "Answer a supported incoming call"
                    else -> "Listen for your voice"
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(reason, color = p.muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    if (ok) Icon(Icons.Rounded.CheckCircle, "Allowed", tint = p.live)
                    else SelectPill("Allow", false, {
                        when (label) {
                            "Hands-free overlay" -> bridge.requestOverlayPermission()
                            "Screen control" -> bridge.requestAccessibilityPermission()
                            "WhatsApp alerts" -> bridge.openNotificationListenerSettings()
                            "Call assistant" -> bridge.requestCallScreeningRole()
                            "Phone calls" -> bridge.requestFeaturePermission("calls")
                            else -> bridge.requestFeaturePermission(label.lowercase())
                        }
                        permRefresh++
                    })
                }
                HorizontalDivider(color = p.border)
            }
            Spacer(Modifier.height(16.dp))
            SelectPill("Open phone settings", false, { bridge.openAppInfoSettings() })
        }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val p = LocalGoldyPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp).padding(end = 32.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            Text(subtitle, fontSize = 14.sp, lineHeight = 20.sp, color = p.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedThumbColor = p.onInk, checkedTrackColor = p.ink,
                uncheckedThumbColor = p.muted, uncheckedTrackColor = p.surfaceSubtle, uncheckedBorderColor = p.muted)
        )
    }
}

@Composable
private fun CursorSettings(bridge: PlatformBridge, onPractice: () -> Unit) {
    val owner = bridge.getLocalPref("auth_user_id")
    if (owner.isBlank()) return
    val key = CursorOptions.key(owner)
    var options by remember(key) { mutableStateOf(CursorOptions.decode(bridge.getLocalPref(key))) }
    fun update(next: CursorOptions) {
        if (owner != bridge.getLocalPref("auth_user_id") || bridge.getLocalPref("auth_access_token").isBlank()) return
        CursorControls.invalidate()
        bridge.setLocalPref(key, next.encode())
        options = next
    }
    val p = LocalGoldyPalette.current
    SmokedGlassCard(cornerRadius = 22.dp) {
        Text("Try pointing first", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("Practice on a sample screen. No permissions or recording needed.", color = p.muted, fontSize = 14.sp, lineHeight = 20.sp)
        SelectPill("Start practice", true, onPractice, Modifier.fillMaxWidth().heightIn(min = 48.dp))
        ToggleRow("Goldy Cursor", "Point to controls in Goldy. Starts with guidance only for this account.", options.enabled) {
            update(if (it) CursorOptions(CursorMode.Guide) else CursorOptions())
        }
        if (options.enabled) {
            Text("On Home, try “Hey Goldy, point to Search” to find Ask Goldy. Say “A little left” to move or “I’ll take over” to hide it. “Goldy stop” pauses listening.",
                color = p.text, fontSize = 14.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(8.dp))
            Text("The pointer lasts 15 seconds. Hands-free follow-ups still check your voice and may go online for transcription. In Wake first, say “Hey Goldy” and wait for the chime.",
                color = p.muted, fontSize = 13.sp, lineHeight = 19.sp)
            SelectPill("Forget cursor settings", false, {
                if (owner == bridge.getLocalPref("auth_user_id")) {
                    update(CursorOptions())
                    bridge.setLocalPref(CursorAppearance.key(owner), "")
                }
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp))
            CursorDisplaySettings(bridge, owner)
            CursorApp.entries.filter { it != CursorApp.Fixture || cursorDebugBuild() }.forEach { app ->
                if (app == CursorApp.YouTube) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = p.surfaceSubtle)
                    Text("Other apps", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("For preinstalled apps on a personal phone. Requires hands-free listening and Android Accessibility. Cursor checks controls on this phone without screenshots. Some layouts aren’t supported.",
                        color = p.muted, fontSize = 13.sp, lineHeight = 19.sp)
                    Text("You choose which apps Goldy can read and draw over. Direct commands can operate named controls. Turn off Goldy in Android Accessibility to revoke access.",
                        color = p.muted, fontSize = 14.sp, lineHeight = 20.sp)
                    SelectPill(if (bridge.isAccessibilityActive()) "Manage Accessibility" else "Open Accessibility", false,
                        { bridge.requestAccessibilityPermission() }, Modifier.fillMaxWidth().heightIn(min = 48.dp))
                    SelectPill("Manage display over apps", false, { bridge.requestOverlayPermission() },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp))
                }
                if (app != CursorApp.Goldy) {
                    ToggleRow(app.title, "Guide me to supported controls.", options.mode(app) != CursorMode.Off) {
                        update(options.with(app, if (it) CursorMode.Guide else CursorMode.Off))
                    }
                }
                if (options.mode(app) != CursorMode.Off) {
                    ToggleRow("Direct commands in ${app.title}",
                        "Allow “Tap that” and “Tap Search” for safe navigation.", options.mode(app) == CursorMode.Direct) {
                        update(options.with(app, if (it) CursorMode.Direct else CursorMode.Guide))
                    }
                }
            }
        }
    }
}

@Composable
private fun CursorDisplaySettings(bridge: PlatformBridge, owner: String) {
    val key = CursorAppearance.key(owner)
    var settings by remember(key) { mutableStateOf(CursorAppearance.decode(bridge.getLocalPref(key))) }
    fun set(next: CursorAppearance) {
        if (owner != bridge.getLocalPref("auth_user_id") || bridge.getLocalPref("auth_access_token").isBlank()) return
        settings = next
        CursorControls.invalidate()
        bridge.setLocalPref(key, next.encode())
    }
    val p = LocalGoldyPalette.current
    var expanded by remember(key) { mutableStateOf(false) }
    SelectPill("Pointer and feedback", expanded, { expanded = !expanded }, Modifier.fillMaxWidth().heightIn(min = 48.dp))
    if (!expanded) return
    @Composable
    fun <T : Enum<T>> choices(title: String, values: List<T>, current: T, changed: (T) -> Unit) {
        Text(title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { option ->
                SelectPill(option.name, current == option, { changed(option) }, Modifier.heightIn(min = 48.dp))
            }
        }
    }
    choices("Pointer", CursorStyle.entries, settings.style) { set(settings.copy(style = it)) }
    choices("Motion", CursorSpeed.entries, settings.speed) { set(settings.copy(speed = it)) }
    choices("Feedback", CursorFeedbackMode.entries, settings.feedback) { set(settings.copy(feedback = it)) }
    ToggleRow("Strong outline", "Keep a thicker edge over busy images.", settings.contrast) { set(settings.copy(contrast = it)) }
    ToggleRow("White captions", "Use dark text on white.", settings.whiteCaption) { set(settings.copy(whiteCaption = it)) }
    ToggleRow("Reduce motion", "Skip travel and pulses.", settings.reducedMotion) { set(settings.copy(reducedMotion = it)) }
    ToggleRow("Vibrate", "Give a short signal on arrival if permitted.", settings.vibrate) { set(settings.copy(vibrate = it)) }
    ToggleRow("Point first", "Ask me to say “Tap that” after pointing.", settings.pointFirst) { set(settings.copy(pointFirst = it)) }
    ToggleRow("Explain in Bengali", "Use Bengali for short explanations.", settings.bengali) { set(settings.copy(bengali = it)) }
    SelectPill("Reset pointer preferences", false, { set(CursorAppearance()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp))
}
