package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.BixbySkydiveBrain
import `in`.goldenskaraoke.sankalp.model.AssistantChatResult
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.ExclusiveCameraMode
import `in`.goldenskaraoke.sankalp.model.FamilyContact
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.model.ParticularLanguageOption
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import `in`.goldenskaraoke.sankalp.network.ConsumerRepository
import `in`.goldenskaraoke.sankalp.network.GoogleAssertion
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Goldy v3.0 — Consumer Gemini / Bixby + Skydive Personal AI Companion.
 * Gate 1: Google Sign-In backed by Supabase Auth.
 * Gate 2: Understandable Personal Onboarding Form (Name, Gender, Birthday, Language, Ambition, Routine).
 * Main App: Goldy Home · Life (Books / Gym / Save / Skills / Focus) · Family · Post (Buffer Queue).
 * Zero developer jargon anywhere in the consumer UI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoldenSankalpApp(
    bridge: PlatformBridge,
    onRequestNativeGoogleSignIn: (((GoogleAssertion?) -> Unit) -> Unit)? = null
) {
    var session by remember { mutableStateOf(0) }
    androidx.compose.runtime.key(session) {
        GoldySession(bridge, onRequestNativeGoogleSignIn, onSignedOut = { session++ })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoldySession(
    bridge: PlatformBridge,
    onRequestNativeGoogleSignIn: (((GoogleAssertion?) -> Unit) -> Unit)?,
    onSignedOut: () -> Unit
) {
    val consumerRepo = remember { ConsumerRepository() }
    val legacyRepo = remember { SarvamSupabaseRepository() }
    val scope = rememberCoroutineScope()
    val json = remember { Json { ignoreUnknownKeys = true } }

    // Restore persisted session & profile
    val restoredToken = remember { bridge.getLocalPref("auth_access_token", "") }
    val restoredUserId = remember { bridge.getLocalPref("auth_user_id", "") }
    val restoredEmail = remember { bridge.getLocalPref("auth_email", "") }
    val restoredProfile = remember {
        val raw = bridge.getLocalPref("user_profile_json", "")
        if (raw.isNotBlank()) runCatching { json.decodeFromString(UserOnboardingProfile.serializer(), raw) }.getOrNull()
        else null
    }

    LaunchedEffect(Unit) {
        if (restoredToken.isNotBlank() && consumerRepo.accessToken == null) {
            consumerRepo.accessToken = restoredToken
            consumerRepo.currentUserId = restoredUserId.ifBlank { null }
            legacyRepo.userAccessToken = restoredToken
            legacyRepo.signedInEmail = restoredEmail.ifBlank { null }
        }
    }

    var isSignedIn by remember { mutableStateOf(restoredToken.isNotBlank()) }
    var userProfile by remember {
        mutableStateOf(
            restoredProfile ?: UserOnboardingProfile(
                userId = restoredUserId,
                email = restoredEmail,
                onboardingCompleted = false
            )
        )
    }
    val currentAge = ConsumerHelpers.calculateAge(userProfile.birthDate).takeIf { it >= 0 }?.toString() ?: "Unknown"
    var showOnboarding by remember { mutableStateOf(restoredToken.isNotBlank() && restoredProfile?.onboardingCompleted != true) }

    val familyList = rememberFamilyList(bridge, isSignedIn)
    var selectedLangOption by remember {
        val savedOptId = bridge.getLocalPref("selected_lang_option_id", userProfile.preferredLocale.ifBlank { "en-IN" })
        mutableStateOf(LanguageAndVoiceCatalog.findLanguage(savedOptId))
    }
    var selectedLang by remember { mutableStateOf(IndicLanguage.byCode(selectedLangOption.sttCode)) }
    var strictLanguageLock by remember { mutableStateOf(bridge.getLocalPref("voice_strict_lang", "true") != "false") }
    var isLightMode by remember { mutableStateOf(bridge.getLocalPref("ui_monochrome_light", "false") == "true") }

    LaunchedEffect(isLightMode) {
        bridge.setLocalPref("ui_monochrome_light", isLightMode.toString())
    }

    LaunchedEffect(selectedLangOption.id, strictLanguageLock) {
        bridge.setLocalPref("selected_lang_option_id", selectedLangOption.id)
        bridge.setLocalPref("selected_dialect_label", selectedLangOption.englishName)
        bridge.setActiveVoiceLocale(selectedLangOption.sttCode, strictLanguageLock)
    }

    var activeTab by remember { mutableStateOf("goldy") }
    var lifeSection by remember { mutableStateOf("gym") }
    var overlayActive by remember { mutableStateOf(bridge.isOverlayRunning()) }
    var isRecordingMic by remember { mutableStateOf(false) }
    var isThinking by remember { mutableStateOf(false) }
    var lastAssistantReply by remember { mutableStateOf<AssistantChatResult?>(null) }
    var playingAudio by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    var showLangSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var switchingAccount by remember { mutableStateOf(false) }

    LaunchedEffect(statusNote) {
        if (statusNote != null && !isRecordingMic) {
            kotlinx.coroutines.delay(4500L)
            statusNote = null
        }
    }

    LaunchedEffect(activeTab) {
        while (activeTab == "goldy") {
            overlayActive = bridge.isOverlayRunning()
            kotlinx.coroutines.delay(1500L)
        }
        overlayActive = bridge.isOverlayRunning()
    }

    val destinations = remember {
        listOf(
            DockDestination("goldy", "Goldy", Icons.Rounded.AutoAwesome),
            DockDestination("voice", "Voice", Icons.Rounded.RecordVoiceOver),
            DockDestination("life", "Life", Icons.Rounded.GridView),
            DockDestination("family", "Family", Icons.Rounded.Call),
            DockDestination("post", "Post", Icons.Rounded.Create)
        )
    }

    fun persistProfile(profile: UserOnboardingProfile) {
        userProfile = profile
        selectedLang = IndicLanguage.byCode(profile.preferredLocale)
        bridge.setLocalPref("user_profile_json", json.encodeToString(profile))
        scope.launch { consumerRepo.upsertOnboardingProfile(profile) }
    }

    fun routeFromTarget(target: String) {
        when {
            target == "goldy" -> activeTab = "goldy"
            target == "family" -> activeTab = "family"
            target == "post" -> activeTab = "post"
            target == "camera" -> {
                bridge.requestMicAndCameraPermissions()
                bridge.launchTouchlessCameraVision("", selectedLang.code)
            }
            target == "voice" -> activeTab = "voice"
            target == "overlay" -> {
                val next = !overlayActive
                if (next && bridge.isAndroid && !bridge.canDrawSystemOverlay()) {
                    bridge.requestOverlayPermission()
                    statusNote = "Allow Display Over Other Apps to use hands-free screen mode."
                } else {
                    overlayActive = bridge.toggleSystemSkydiveOverlay(next, selectedLang.code)
                    if (overlayActive) {
                        bridge.showAmbientOverlayCapsule(
                            title = "Goldy Hands-Free Active",
                            subtitle = "Ready to explain screens & pause before payments. Double-tap to stop.",
                            mode = "idle"
                        )
                    }
                    statusNote = if (overlayActive) "Hands-free edge bar is on across your phone." else "Hands-free mode turned off."
                }
            }
            target.startsWith("life:") -> {
                lifeSection = target.substringAfter("life:")
                activeTab = "life"
            }
            target in listOf("books", "gym", "money", "skills", "focus") -> {
                lifeSection = target
                activeTab = "life"
            }
        }
    }

    fun activeVoiceParams(): Triple<String, String, String> {
        val spkId = bridge.getLocalPref("selected_voice_id", "")
        val mdl = bridge.getLocalPref("selected_voice_model", "")
        val vid = bridge.getLocalPref("cloned_voice_id", "")
        return Triple(spkId, mdl, vid)
    }

    var openSheet by remember { mutableStateOf("") }
    fun applyVoiceNav(op: String, msg: String) {
        for (step in op.split(',')) when (step) {
            "sheet:travel", "sheet:phrases", "sheet:password" -> openSheet = step
            "theme:light" -> isLightMode = true
            "theme:dark" -> isLightMode = false
            "theme:toggle" -> isLightMode = !isLightMode
            "sheet:lang" -> showLangSheet = true
            else -> routeFromTarget(step)
        }
        statusNote = msg.takeIf { it.isNotBlank() }
    }

    LaunchedEffect(isSignedIn) {
        if (isSignedIn) LocalCommands.pendingNavigation.collect { payload ->
            if (payload != null && LocalCommands.pendingNavigation.compareAndSet(payload, null)) {
                applyVoiceNav(payload.removePrefix(LocalCommands.NAV).substringBefore('|'), payload.substringAfter('|', "Done."))
            }
        }
    }

    var pendingReply by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun clearPendingReply() {
        pendingReply?.cancel()
        pendingReply = null
        isThinking = false
    }

    androidx.compose.runtime.DisposableEffect(bridge) {
        onDispose {
            pendingReply?.cancel()
            if (isRecordingMic) bridge.stopMicRecordingWav()
            bridge.stopAudio()
        }
    }
    LaunchedEffect(isRecordingMic) {
        if (isRecordingMic) {
            kotlinx.coroutines.delay(60_000)
            bridge.stopMicRecordingWav()
            isRecordingMic = false
            statusNote = "Recording stopped after one minute. Tap the mic to try again."
        }
    }

    fun sendQueryToGoldy(queryText: String) {
        val clean = queryText.trim()
        if (clean.isEmpty()) return
        clearPendingReply()

        // Local plans, device controls and safety checks run before cloud routing.
        when (val local = bridge.executeLocalVoiceCommand(clean, selectedLang.code)) {
            "__STOP__" -> {
                bridge.stopAllVoiceNow()
                playingAudio = false
                isThinking = false
                statusNote = "Stopped immediately."
                return
            }
            "__KINDLE__" -> {
                isThinking = true
                pendingReply = scope.launch {
                    val pageText = bridge.latestBackgroundScreenContext()
                    val (spkId, mdl, vid) = activeVoiceParams()
                    val pace = bridge.getLocalPref("voice_pace", "1.0").toFloatOrNull() ?: 1.0f
                    val refB64 = if (spkId == "cloned_owner" && !vid.startsWith("svc-")) bridge.getOwnerReferenceWavBase64() else ""
                    val (meaning, words, audio) = consumerRepo.explainKindleSentence(clean, pageText, selectedLangOption.ttsCode, spkId, mdl, vid, refB64, pace)
                    ensureActive()
                    val body = if (words.isNotBlank()) "$meaning\nKey words: $words" else meaning
                    lastAssistantReply = AssistantChatResult(
                        ok = true,
                        replyText = body,
                        nativeSpokenText = meaning,
                        suggestedQuickAction = "Open Books",
                        targetRoute = "life:books",
                        audioBase64 = audio
                    )
                    audio?.let { bridge.playBase64Wav(it); playingAudio = true }
                    isThinking = false
                }
                return
            }
            null -> { /* Fall through to cloud assistant */ }
            else -> {
                if (local.startsWith("__NAV__:")) {
                    val payload = local.removePrefix("__NAV__:")
                    val op = payload.substringBefore("|")
                    val msg = payload.substringAfter("|", "Done.")
                    applyVoiceNav(op, msg)
                    return
                }
                statusNote = local
                lastAssistantReply = AssistantChatResult(
                    ok = true,
                    replyText = local,
                    nativeSpokenText = local,
                    suggestedQuickAction = "More tools",
                    targetRoute = "voice",
                    audioBase64 = null
                )
                return
            }
        }

        val localMatch = BixbySkydiveBrain.matchIntent(clean)
        if (localMatch != null && (clean.lowercase().contains("call maa") || clean.lowercase().contains("call mom") || clean.lowercase().contains("call papa"))) {
            val targetContact = familyList.firstOrNull { clean.contains(it.name, ignoreCase = true) }
            if (targetContact != null) {
                bridge.placePhoneCall(targetContact.phone)
                statusNote = "Opening phone dialer for ${targetContact.name}..."
                return
            }
        }

        isThinking = true
        statusNote = null
        pendingReply = scope.launch {
            val profSummary = "Name: ${userProfile.fullName}, Age: $currentAge, Gender: ${userProfile.gender}, Role/Dream: ${userProfile.roleAmbition}, Schedule: ${userProfile.scheduleStyle}, Hands-Free: ${userProfile.handsFreeMode}, Savings goal: INR ${userProfile.monthlySavingsGoalInr}/mo"
            val screen = bridge.latestBackgroundScreenContext()
            val (spkId, mdl, vid) = activeVoiceParams()
            val pace = bridge.getLocalPref("voice_pace", "1.0").toFloatOrNull() ?: 1.0f
            val refB64 = if (spkId == "cloned_owner" && !vid.startsWith("svc-")) bridge.getOwnerReferenceWavBase64() else ""
            val res = consumerRepo.askGoldyAssistant(
                userQuery = clean,
                profileContext = profSummary,
                screenText = screen,
                locale = selectedLangOption.ttsCode,
                wantTts = true,
                dialectLabel = selectedLangOption.englishName,
                speakerId = spkId,
                ttsModel = mdl,
                voiceId = vid,
                refAudioBase64 = refB64,
                pace = pace
            )
            ensureActive()
            lastAssistantReply = res
            res.audioBase64?.let { bridge.playBase64Wav(it); playingAudio = true }
            if (res.audioBase64 == null && localMatch != null) {
                statusNote = "Quick shortcut ready: ${localMatch.title}"
            }
            isThinking = false
        }
    }

    fun toggleMicVoice() {
        if (!isRecordingMic) {
            clearPendingReply()
            bridge.stopAudio()
            val started = bridge.startMicRecording()
            if (started) {
                isRecordingMic = true
                playingAudio = false
                statusNote = "Listening... Speak now, then tap mic again."
            } else {
                bridge.requestMicAndCameraPermissions()
                statusNote = "Check microphone permission and finish any active recording first."
            }
        } else {
            isRecordingMic = false
            val wav = bridge.stopMicRecordingWav()
            if (wav == null || wav.size < 2000) {
                statusNote = "Too short — tap mic, speak clearly, then tap again."
                return
            }
            isThinking = true
            statusNote = "Understanding your voice..."
            pendingReply = scope.launch {
                val transcript = consumerRepo.transcribeVoiceWav(wav, selectedLangOption.sttCode, strictLanguageLock)
                ensureActive()
                if (transcript.isBlank()) {
                    isThinking = false
                    statusNote = "Couldn't catch that clearly — tap mic and speak a little closer."
                    return@launch
                }
                when (val local = bridge.executeLocalVoiceCommand(transcript, selectedLang.code)) {
                    "__STOP__" -> {
                        bridge.stopAllVoiceNow()
                        playingAudio = false
                        isThinking = false
                        statusNote = "Stopped immediately."
                    }
                    "__KINDLE__" -> {
                        val pageText = bridge.latestBackgroundScreenContext()
                        val (spkId, mdl, vid) = activeVoiceParams()
                        val pace = bridge.getLocalPref("voice_pace", "1.0").toFloatOrNull() ?: 1.0f
                        val refB64 = if (spkId == "cloned_owner" && !vid.startsWith("svc-")) bridge.getOwnerReferenceWavBase64() else ""
                        val (meaning, words, audio) = consumerRepo.explainKindleSentence(transcript, pageText, selectedLangOption.ttsCode, spkId, mdl, vid, refB64, pace)
                        ensureActive()
                        val body = if (words.isNotBlank()) "$meaning\nKey words: $words" else meaning
                        lastAssistantReply = AssistantChatResult(
                            ok = true,
                            replyText = body,
                            nativeSpokenText = meaning,
                            suggestedQuickAction = "Open Books",
                            targetRoute = "life:books",
                            audioBase64 = audio
                        )
                        audio?.let { bridge.playBase64Wav(it); playingAudio = true }
                        isThinking = false
                        activeTab = "goldy"
                    }
                    null -> {
                        statusNote = "You said: \"$transcript\""
                        activeTab = "goldy"
                        sendQueryToGoldy(transcript)
                    }
                    else -> {
                        isThinking = false
                        if (local.startsWith("__NAV__:")) {
                            val payload = local.removePrefix("__NAV__:")
                            applyVoiceNav(payload.substringBefore("|"), payload.substringAfter("|", "Done."))
                        } else {
                            statusNote = local
                            lastAssistantReply = AssistantChatResult(
                                ok = true, replyText = local, nativeSpokenText = local,
                                suggestedQuickAction = "More tools", targetRoute = "voice", audioBase64 = null
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancelMicVoice() {
        if (isRecordingMic) {
            isRecordingMic = false
            bridge.stopMicRecordingWav()
            statusNote = "Voice input cancelled."
        }
    }

    GoldyGlassTheme(isLightMode = isLightMode) {
        val p = LocalGoldyPalette.current
        when {
            !isSignedIn || switchingAccount -> {
                // Do not replace the current session until the new identity is verified.
                val loginRepo = if (switchingAccount) remember { ConsumerRepository() } else consumerRepo
                GoogleSignInScreen(
                    repo = loginRepo,
                    onCancelSwitch = if (switchingAccount) ({ switchingAccount = false }) else null,
                    onRequestNativeGoogleSignIn = onRequestNativeGoogleSignIn,
                    onToggleTheme = { isLightMode = !isLightMode },
                    onSignedIn = { auth, cloudProfile ->
                        if (switchingAccount) {
                            clearPendingReply()
                            bridge.stopAllVoiceNow()
                            LocalCommands.pendingNavigation.value = null
                            `in`.goldenskaraoke.sankalp.brain.VoiceLevel.capsule.value = null
                            if (bridge.getLocalPref("auth_user_id", "") != auth.userId)
                                bridge.setLocalPref("user_profile_json", "")
                        }
                        bridge.setLocalPref("auth_access_token", auth.access_token)
                        bridge.setLocalPref("auth_user_id", auth.userId)
                        bridge.setLocalPref("auth_email", auth.email)
                        legacyRepo.userAccessToken = auth.access_token
                        legacyRepo.signedInEmail = auth.email
                        if (cloudProfile != null && cloudProfile.onboardingCompleted) {
                            if (switchingAccount) userProfile = cloudProfile else persistProfile(cloudProfile)
                            showOnboarding = false
                        } else {
                            userProfile = UserOnboardingProfile(
                                userId = auth.userId,
                                email = auth.email,
                                fullName = auth.fullName,
                                preferredLocale = selectedLang.code,
                                onboardingCompleted = false
                            )
                            showOnboarding = true
                        }
                        isSignedIn = true
                        if (switchingAccount) {
                            bridge.setLocalPref("user_profile_json", json.encodeToString(userProfile))
                            onSignedOut()
                        }
                    }
                )
            }

            showOnboarding -> {
                PersonalOnboardingScreen(
                    initialProfile = userProfile,
                    onToggleTheme = { isLightMode = !isLightMode },
                    onCancelEdit = if (userProfile.onboardingCompleted) ({ showOnboarding = false }) else null,
                    onComplete = { completedProfile, firstFamily ->
                        val matchedOpt = LanguageAndVoiceCatalog.findLanguage(completedProfile.preferredLocale)
                        selectedLangOption = matchedOpt
                        bridge.setLocalPref("selected_lang_option_id", matchedOpt.id)
                        bridge.setLocalPref("selected_dialect_label", matchedOpt.englishName)
                        bridge.setActiveVoiceLocale(matchedOpt.sttCode, strictLanguageLock)
                        persistProfile(completedProfile)
                        if (firstFamily != null) {
                            familyList.removeAll { it.name.equals(firstFamily.name, ignoreCase = true) }
                            familyList.add(0, firstFamily)
                            scope.launch {
                                consumerRepo.syncFamilyContactToCloud(
                                    firstFamily.name,
                                    firstFamily.relation,
                                    firstFamily.phone,
                                    firstFamily.preferredLocale,
                                    ""
                                )
                            }
                        }
                        showOnboarding = false
                        activeTab = "goldy"
                    }
                )
            }

            else -> {
                val layoutDir = if (selectedLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                val lightBg = isLightMode

                CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(p.backdropBrush)
                    ) {
                        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                            // Clean Monochrome Top Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp).semantics { contentDescription = "Profile" }
                                            .clip(CircleShape)
                                            .background(p.ink)
                                            .goldyClick { showProfileSheet = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            userProfile.fullName.ifBlank { "G" }.take(1).uppercase(),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = p.onInk
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Goldy",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.3).sp,
                                            color = p.text,
                                            maxLines = 1
                                        )
                                        if (userProfile.fullName.isNotBlank()) {
                                            Text(
                                                "Hi, ${userProfile.fullName.substringBefore(' ')}",
                                                fontSize = 11.sp,
                                                color = p.muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        onClick = { showLangSheet = true },
                                        modifier = Modifier.heightIn(min = 44.dp).semantics { contentDescription = "Language" },
                                        shape = RoundedCornerShape(999.dp),
                                        color = p.surface,
                                        border = BorderStroke(1.dp, p.border)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(Icons.Rounded.Language, null, tint = p.ink, modifier = Modifier.size(14.dp))
                                            Text(
                                                selectedLang.nativeName,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = p.text,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = { isLightMode = !isLightMode },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(999.dp),
                                        color = p.ink,
                                        border = BorderStroke(1.dp, p.ink)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                if (isLightMode) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                                contentDescription = "Switch White / Black Mode",
                                                tint = p.onInk,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                if (isLightMode) "Black" else "White",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = p.onInk,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            CircularIrisTransitionBox(
                                transitionKey = activeTab,
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            ) {
                                when (activeTab) {
                                    "goldy" -> GoldyHomeTab(
                                        profile = userProfile,
                                        selectedLang = selectedLang,
                                        overlayActive = overlayActive,
                                        isRecording = isRecordingMic,
                                        isThinking = isThinking,
                                        isLightMode = lightBg,
                                        lastReply = lastAssistantReply,
                                        playingAudio = playingAudio,
                                        statusNote = statusNote,
                                        onOrbTap = { toggleMicVoice() },
                                        onCancelMic = { cancelMicVoice() },
                                        onSubmitQuery = { sendQueryToGoldy(it) },
                                        onRoute = { routeFromTarget(it) },
                                        onToggleAudio = {
                                            val wav = lastAssistantReply?.audioBase64
                                            if (playingAudio) { bridge.stopAudio(); playingAudio = false }
                                            else if (wav != null) { bridge.playBase64Wav(wav); playingAudio = true }
                                        }
                                    )

                                    "voice" -> TouchlessVoiceHubScreen(
                                        profile = userProfile,
                                        selectedLang = selectedLang,
                                        selectedLangOption = selectedLangOption,
                                        strictLanguageLock = strictLanguageLock,
                                        onOpenLanguagePicker = { showLangSheet = true },
                                        onStopPending = { clearPendingReply(); isRecordingMic = false; playingAudio = false },
                                        onToggleStrictLanguage = { locked ->
                                            strictLanguageLock = locked
                                            bridge.setActiveVoiceLocale(selectedLangOption.sttCode, locked)
                                            statusNote = if (locked) "Locked listening to ${selectedLangOption.englishName}." else "Multi-language auto-detect enabled."
                                        },
                                        onApplyNav = { op, msg -> applyVoiceNav(op, msg) },
                                        repo = consumerRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it.takeIf { message -> message.isNotBlank() } }
                                    )

                                    "life" -> LifeHubScreen(
                                        initialSection = lifeSection,
                                        onSectionChange = { lifeSection = it },
                                        profile = userProfile,
                                        selectedLang = selectedLang,
                                        repo = consumerRepo,
                                        legacyRepo = legacyRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it.takeIf { message -> message.isNotBlank() } }
                                    )

                                    "family" -> FamilyConnectScreen(
                                        familyList = familyList,
                                        onAddFamilyContact = { familyList.add(0, it) },
                                        selectedLang = selectedLang,
                                        repo = consumerRepo,
                                        legacyRepo = legacyRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it.takeIf { message -> message.isNotBlank() } }
                                    )

                                    "post" -> SocialBufferScreen(
                                        profile = userProfile,
                                        selectedLang = selectedLang,
                                        repo = consumerRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it.takeIf { message -> message.isNotBlank() } }
                                    )
                                }
                            }

                            // Reserve space so neither the action dock nor its feedback obscures a result.
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                p.scrimBottom.copy(alpha = 0.90f),
                                                p.scrimBottom
                                            )
                                        )
                                    )
                            ) {
                                VoiceStatusPill(visible = !isRecordingMic && statusNote == null)
                                if (statusNote != null && activeTab != "goldy") {
                                    Surface(
                                        color = p.ink,
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier
                                            .padding(horizontal = 20.dp, vertical = 6.dp)
                                            .fillMaxWidth()
                                            .goldyClick { statusNote = null }
                                    ) {
                                        Text(
                                            text = statusNote.orEmpty(),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = p.onInk,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                        )
                                    }
                                }
                                GoldyFloatingPillDock(
                                    destinations = destinations,
                                    activeId = activeTab,
                                    isRecordingMic = isRecordingMic,
                                    onSelect = { statusNote = null; activeTab = it },
                                    onMicTap = { toggleMicVoice() }
                                )
                                AmbientEdgeGlowBarPreview(active = isRecordingMic)
                            }
                        }

                        when (openSheet) {
                            "sheet:travel", "sheet:phrases" -> OfflineAccessSheet(bridge, openSheet == "sheet:phrases") { openSheet = "" }
                            "sheet:password" -> PrivatePasswordSheet { openSheet = "" }
                        }

                        // 232 Particular Languages, Regional Dialects & Global Accents Picker Sheet
                        if (showLangSheet) {
                            var langSearch by remember { mutableStateOf("") }
                            var langCat by remember { mutableStateOf("All") }
                            val filteredLangs = remember(langSearch, langCat) {
                                LanguageAndVoiceCatalog.searchLanguages(langSearch, langCat)
                            }
                            ModalBottomSheet(
                                onDismissRequest = { showLangSheet = false },
                                sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
                                containerColor = p.surface,
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                                    Text("Languages and dialects · ${LanguageAndVoiceCatalog.ALL_LANGUAGES.size}", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text)
                                    Text("Pick your exact language or dialect for \"Hey Goldy\", typing & voice replies.", fontSize = 11.sp, color = p.muted)
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text("Use only this language", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                            Text(if (strictLanguageLock) "Keep replies in the selected script" else "Auto-detect mode across Indian languages", fontSize = 10.sp, color = p.muted)
                                        }
                                        Switch(
                                            checked = strictLanguageLock,
                                            onCheckedChange = { locked ->
                                                strictLanguageLock = locked
                                                bridge.setActiveVoiceLocale(selectedLangOption.sttCode, locked)
                                            },
                                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = p.live)
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = langSearch,
                                        onValueChange = { langSearch = it },
                                        placeholder = { Text("Search languages or dialects", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(999.dp),
                                        colors = goldyFieldColors()
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        LanguageAndVoiceCatalog.LANGUAGE_CATEGORIES.forEach { cat ->
                                            val label = when (cat) {
                                                "All" -> "All (${LanguageAndVoiceCatalog.ALL_LANGUAGES.size})"
                                                "Indian Languages" -> "Indian (23)"
                                                "Regional & Dialects" -> "Dialects (134)"
                                                else -> "Global (75)"
                                            }
                                            SelectPill(label, langCat == cat, onClick = { langCat = cat })
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        items(filteredLangs, key = { it.id }) { opt ->
                                            val sel = opt.id == selectedLangOption.id
                                            Surface(
                                                modifier = Modifier.fillMaxWidth().goldyClick {
                                                    selectedLangOption = opt
                                                    selectedLang = IndicLanguage.byCode(opt.sttCode)
                                                    persistProfile(userProfile.copy(preferredLocale = opt.sttCode))
                                                    bridge.setLocalPref("selected_lang_option_id", opt.id)
                                                    bridge.setLocalPref("selected_dialect_label", opt.englishName)
                                                    bridge.setActiveVoiceLocale(opt.sttCode, strictLanguageLock)
                                                    showLangSheet = false
                                                    statusNote = "Language set: ${opt.englishName}${if (strictLanguageLock) " (Locked)" else ""}"
                                                },
                                                shape = RoundedCornerShape(16.dp),
                                                color = if (sel) p.surfaceSubtle else p.surface,
                                                border = BorderStroke(1.dp, if (sel) p.ink else p.border)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(opt.nativeName, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                                        Text("${opt.englishName} · ${opt.category}", fontSize = 11.sp, color = p.muted)
                                                    }
                                                    if (sel) GoldyGlassBadge("Active", p.live)
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(16.dp))
                                }
                            }
                        }

                        // Personal Profile & Settings Sheet
                        if (showProfileSheet) {
                            ModalBottomSheet(
                                onDismissRequest = { showProfileSheet = false },
                                containerColor = p.surface,
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(userProfile.fullName.ifBlank { "Your Profile" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.text)
                                    Text(userProfile.email.ifBlank { "Signed in with Google" }, fontSize = 12.sp, color = p.muted)
                                    SmokedGlassCard(cornerRadius = 18.dp) {
                                        Text("Gender: ${userProfile.gender}", fontSize = 13.sp, color = p.text)
                                        Text("Birthday: ${userProfile.birthDate} ($currentAge yrs)", fontSize = 13.sp, color = p.text)
                                        Text("Goal Path: ${userProfile.roleAmbition}", fontSize = 13.sp, color = p.text)
                                        Text("Schedule: ${userProfile.scheduleStyle.replaceFirstChar { it.uppercase() }} (${userProfile.wakeTime}–${userProfile.sleepTime})", fontSize = 13.sp, color = p.muted)
                                        Text("Hands-Free: ${userProfile.handsFreeMode.replace('_', ' ')}", fontSize = 13.sp, color = p.muted)
                                    }
                                    SelectPill("Switch account", false, onClick = {
                                        clearPendingReply()
                                        cancelMicVoice()
                                        bridge.stopAudio()
                                        showProfileSheet = false
                                        switchingAccount = true
                                    }, modifier = Modifier.fillMaxWidth())
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = { showProfileSheet = false; showOnboarding = true },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
                                        ) {
                                            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Edit Setup", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                clearPendingReply()
                                                bridge.stopAllVoiceNow()
                                                bridge.setTouchlessAlwaysListening(false, selectedLangOption.sttCode)
                                                LocalCommands.pendingNavigation.value = null
                                                `in`.goldenskaraoke.sankalp.brain.VoiceLevel.capsule.value = null
                                                bridge.setLocalPref("auth_access_token", "")
                                                bridge.setLocalPref("auth_user_id", "")
                                                bridge.setLocalPref("auth_email", "")
                                                bridge.setLocalPref("user_profile_json", "")
                                                consumerRepo.accessToken = null
                                                consumerRepo.currentUserId = null
                                                legacyRepo.userAccessToken = null
                                                legacyRepo.signedInEmail = null
                                                onSignedOut()
                                                showProfileSheet = false
                                                isSignedIn = false
                                                showOnboarding = false
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, p.danger)
                                        ) {
                                            Icon(Icons.Rounded.Logout, null, tint = p.danger, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Sign Out", color = p.danger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoldyHomeTab(
    profile: UserOnboardingProfile,
    selectedLang: IndicLanguage,
    overlayActive: Boolean,
    isRecording: Boolean,
    isThinking: Boolean,
    isLightMode: Boolean,
    lastReply: AssistantChatResult?,
    playingAudio: Boolean,
    statusNote: String?,
    onOrbTap: () -> Unit,
    onCancelMic: () -> Unit,
    onSubmitQuery: (String) -> Unit,
    onRoute: (String) -> Unit,
    onToggleAudio: () -> Unit
) {
    val p = LocalGoldyPalette.current
    var askInput by remember { mutableStateOf("") }
    var routineFilter by remember { mutableStateOf("All") }
    val life = rememberLifeProgress(profile)
    val routines = remember(routineFilter) { BixbySkydiveBrain.routinesByFilter(routineFilter) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Living Breathing Monochrome Orb Hero
        GoldyLivingOrbHero(
            ringXp = life.ringXp,
            streakDays = life.streakDays,
            isListening = isRecording || isThinking,
            isLightMode = isLightMode,
            onOrbTap = onOrbTap,
            centerHeadline = when {
                isRecording -> "Listening"
                isThinking -> "Thinking"
                else -> "Ask Goldy"
            },
            centerSubtitle = when {
                isRecording -> "Tap to finish"
                isThinking -> "Please wait"
                else -> "${life.ringXp.values.count { it == 100 }}/8 goals" +
                    if (life.streakDays > 0) " · ${life.streakDays}d" else ""
            }
        )

        // Minimalist Ask Anything Input Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = askInput,
                onValueChange = { askInput = it },
                placeholder = { Text("Ask, calculate, or 'Open YouTube'...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                colors = goldyFieldColors()
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(p.ink)
                    .goldyClick {
                        if (askInput.isNotBlank()) {
                            onSubmitQuery(askInput)
                            askInput = ""
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Send, contentDescription = "Send", tint = p.onInk, modifier = Modifier.size(20.dp))
            }
        }

        // Instant Tools & 524,288 Omni-Features Quick Strip
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SelectPill("18% GST on 2500", false, onClick = { onSubmitQuery("add 18% gst to 2500") })
            SelectPill("Loan EMI", false, onClick = { onSubmitQuery("emi for 500000 at 9% for 5 years") })
            SelectPill("10 mi → km", false, onClick = { onSubmitQuery("convert 10 miles to km") })
            SelectPill("Split ₹2400 / 4", false, onClick = { onSubmitQuery("split 2400 among 4") })
            SelectPill(if (isLightMode) "Black Mode" else "White Mode", false, onClick = { onSubmitQuery("toggle theme") })
            SelectPill("All tools", true, onClick = { onRoute("voice") })
        }

        // Assistant Spoken Reply Card
        if (isRecording) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FourPetalThinkingSpinner(size = 20.dp, color = p.danger)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Listening · Tap the mic to finish",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.danger
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Cancel",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    modifier = Modifier.goldyClick { onCancelMic() }.padding(horizontal = 8.dp, vertical = 16.dp)
                )
            }
        } else if (isThinking) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                FourPetalThinkingSpinner(size = 22.dp, color = p.ink)
                Spacer(Modifier.width(10.dp))
                Text("Thinking...", fontSize = 13.sp, color = p.text)
            }
        } else if (statusNote != null && statusNote != lastReply?.replyText) {
            Text(statusNote, fontSize = 12.sp, color = p.muted, modifier = Modifier.padding(horizontal = 4.dp))
        }
        if (lastReply != null && !isRecording && !isThinking) {
            SmokedGlassCard(cornerRadius = 22.dp, emphasized = true) {
                Text(lastReply.replyText, fontSize = 14.sp, lineHeight = 20.sp, color = p.text)
                if (lastReply.audioBase64 != null) {
                    Spacer(Modifier.height(8.dp))
                    BulbulWaveformPill("Hear reply", playingAudio, null, onToggleAudio)
                }
                Spacer(Modifier.height(8.dp))
                SelectPill(lastReply.suggestedQuickAction, true, onClick = { onRoute(lastReply.targetRoute) })
            }
        }

        // 4 Minimalist Monochrome Quick-Action Pill Capsules
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickCapsule("Hands-Free", if (overlayActive) "On" else "Edge", Icons.Rounded.Layers, if (overlayActive) p.live else null, { onRoute("overlay") }, Modifier.weight(1f))
            QuickCapsule("Camera", "Scan", Icons.Rounded.CameraAlt, null, { onRoute("camera") }, Modifier.weight(1f))
            QuickCapsule("Safe Shop", "Check", Icons.Rounded.ShoppingBag, null, { onRoute("life:money") }, Modifier.weight(1f))
            QuickCapsule("Family", "Call", Icons.Rounded.Call, null, { onRoute("family") }, Modifier.weight(1f))
        }

        // Signature Monochrome Notched Action Dock
        GoldyNotchedActionDock(
            title = if (overlayActive) "Hands-Free Screen Mode is On" else "Turn On Hands-Free Screen Mode",
            subtitle = if (overlayActive) "Explains screens & pauses safely before payments" else "Slim edge helper · Double-tap to stop",
            armed = overlayActive,
            onAction = { onRoute("overlay") }
        )

        // Curated Everyday + Accessibility Hands-Free Routines
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Hands-Free Helpers", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
            Icon(Icons.Rounded.AccessibilityNew, null, tint = p.ink, modifier = Modifier.size(18.dp))
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("All", "Hands-Free", "Family", "Fitness", "Money", "Focus", "Learning").forEach { f ->
                SelectPill(f, routineFilter == f, onClick = { routineFilter = f })
            }
        }
        routines.take(8).forEach { r ->
            Surface(
                modifier = Modifier.fillMaxWidth().goldyClick { onRoute(r.targetRoute) },
                shape = RoundedCornerShape(18.dp),
                color = p.surface,
                border = BorderStroke(1.dp, p.border)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(r.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Text(r.sampleVoiceTrigger, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.text.copy(alpha = 0.85f))
                        Text(r.description, fontSize = 11.sp, color = p.muted, lineHeight = 16.sp)
                    }
                    GoldyGlassBadge(r.category)
                }
            }
        }
    }
}

@Composable
private fun QuickCapsule(
    title: String,
    subtitle: String,
    icon: ImageVector,
    semanticAccent: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGoldyPalette.current
    val shape = RoundedCornerShape(22.dp)
    val iconBg = semanticAccent?.copy(alpha = 0.16f) ?: p.surfaceSubtle
    val iconTint = semanticAccent ?: p.ink
    Column(
        modifier = modifier
            .height(100.dp)
            .clip(shape)
            .background(p.surface)
            .border(BorderStroke(1.dp, semanticAccent?.copy(alpha = 0.55f) ?: p.border), shape)
            .goldyClick(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 10.sp, color = p.muted, maxLines = 1)
        }
    }
}
