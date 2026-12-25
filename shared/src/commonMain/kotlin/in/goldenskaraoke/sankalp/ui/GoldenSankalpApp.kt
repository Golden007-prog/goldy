package `in`.goldenskaraoke.sankalp.ui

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
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.launch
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
    onRequestNativeGoogleSignIn: (((String?) -> Unit) -> Unit)? = null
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

    if (restoredToken.isNotBlank() && consumerRepo.accessToken == null) {
        consumerRepo.accessToken = restoredToken
        consumerRepo.currentUserId = restoredUserId.ifBlank { null }
        legacyRepo.userAccessToken = restoredToken
        legacyRepo.signedInEmail = restoredEmail.ifBlank { null }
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
    var showOnboarding by remember { mutableStateOf(restoredToken.isNotBlank() && restoredProfile?.onboardingCompleted != true) }

    val familyList = remember { mutableStateListOf(*ConsumerHelpers.DEFAULT_FAMILY.toTypedArray()) }
    var selectedLangOption by remember {
        val savedOptId = bridge.getLocalPref("selected_lang_option_id", userProfile.preferredLocale.ifBlank { "en-IN" })
        mutableStateOf(LanguageAndVoiceCatalog.findLanguage(savedOptId))
    }
    var selectedLang by remember { mutableStateOf(IndicLanguage.byCode(selectedLangOption.sttCode)) }
    var strictLanguageLock by remember { mutableStateOf(bridge.getLocalPref("voice_strict_lang", "true") != "false") }
    var isLightMode by remember { mutableStateOf(false) }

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
                bridge.launchTouchlessCameraVision("What is this product and how do I use it?", selectedLang.code)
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

    fun sendQueryToGoldy(queryText: String) {
        val clean = queryText.trim()
        if (clean.isEmpty()) return

        // Execute all 92,160+ basic phone voice/text actions locally first (<2ms!)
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
                scope.launch {
                    val pageText = bridge.latestBackgroundScreenContext()
                    val (spkId, mdl, vid) = activeVoiceParams()
                    val pace = bridge.getLocalPref("voice_pace", "1.0").toFloatOrNull() ?: 1.0f
                    val refB64 = if (spkId == "cloned_owner" && !vid.startsWith("svc-")) bridge.getOwnerReferenceWavBase64() else ""
                    val (meaning, words, audio) = consumerRepo.explainKindleSentence(clean, pageText, selectedLangOption.ttsCode, spkId, mdl, vid, refB64, pace)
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
                statusNote = local
                lastAssistantReply = AssistantChatResult(
                    ok = true,
                    replyText = local,
                    nativeSpokenText = local,
                    suggestedQuickAction = "Open Voice Hub",
                    targetRoute = "voice",
                    audioBase64 = null
                )
                return
            }
        }

        val localMatch = BixbySkydiveBrain.matchIntent(clean)
        if (localMatch != null && (clean.lowercase().contains("call maa") || clean.lowercase().contains("call mom") || clean.lowercase().contains("call papa"))) {
            val targetContact = familyList.firstOrNull { clean.contains(it.name, ignoreCase = true) } ?: familyList.firstOrNull()
            if (targetContact != null) {
                bridge.placePhoneCall(targetContact.phone)
                statusNote = "Opening phone dialer for ${targetContact.name}..."
                return
            }
        }

        isThinking = true
        statusNote = null
        scope.launch {
            val profSummary = "Name: ${userProfile.fullName}, Age: ${userProfile.ageYears}, Gender: ${userProfile.gender}, Role/Dream: ${userProfile.roleAmbition}, Schedule: ${userProfile.scheduleStyle}, Hands-Free: ${userProfile.handsFreeMode}, Savings goal: INR ${userProfile.monthlySavingsGoalInr}/mo"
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
            bridge.stopAudio()
            val started = bridge.startMicRecording()
            if (started) {
                isRecordingMic = true
                playingAudio = false
                statusNote = "Listening... Speak now, then tap mic again."
            } else {
                bridge.requestMicAndCameraPermissions()
                statusNote = "Allow Microphone permission, then tap mic to speak."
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
            scope.launch {
                val transcript = consumerRepo.transcribeVoiceWav(wav, selectedLangOption.sttCode, strictLanguageLock)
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
                        val (meaning, words, audio) = consumerRepo.explainKindleSentence(transcript, pageText, selectedLang.code)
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
                        statusNote = "Heard \"$transcript\" · $local"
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

    GoldyGlassTheme {
        when {
            !isSignedIn -> {
                GoogleSignInScreen(
                    repo = consumerRepo,
                    onRequestNativeGoogleSignIn = onRequestNativeGoogleSignIn,
                    onSignedIn = { auth, cloudProfile ->
                        bridge.setLocalPref("auth_access_token", auth.access_token)
                        bridge.setLocalPref("auth_user_id", auth.userId)
                        bridge.setLocalPref("auth_email", auth.email)
                        legacyRepo.userAccessToken = auth.access_token
                        legacyRepo.signedInEmail = auth.email
                        if (cloudProfile != null && cloudProfile.onboardingCompleted) {
                            persistProfile(cloudProfile)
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
                    }
                )
            }

            showOnboarding -> {
                PersonalOnboardingScreen(
                    initialProfile = userProfile,
                    onComplete = { completedProfile, firstFamily ->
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
                val lightBg = isLightMode && activeTab == "goldy"

                CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (lightBg) GoldyTokens.AlabasterBackdrop else GoldyTokens.ObsidianBackdrop)
                    ) {
                        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                            // Clean Human Top Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(GoldyTokens.AuraCyan.copy(alpha = 0.22f))
                                            .border(1.dp, GoldyTokens.AuraCyan.copy(alpha = 0.55f), CircleShape)
                                            .clickable { showProfileSheet = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            userProfile.fullName.ifBlank { "G" }.take(1).uppercase(),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (lightBg) GoldyTokens.PearlInk else GoldyTokens.TextPrimary
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Goldy",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (lightBg) GoldyTokens.PearlInk else GoldyTokens.TextPrimary,
                                            maxLines = 1
                                        )
                                        if (userProfile.fullName.isNotBlank()) {
                                            Text(
                                                "Hi, ${userProfile.fullName.substringBefore(' ')}",
                                                fontSize = 11.sp,
                                                color = if (lightBg) GoldyTokens.PearlMuted else GoldyTokens.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        onClick = { showLangSheet = true },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (lightBg) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass,
                                        border = BorderStroke(1.dp, if (lightBg) GoldyTokens.PearlBorder else GoldyTokens.HairlineBright)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Rounded.Language, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(14.dp))
                                            Text(
                                                selectedLang.nativeName,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (lightBg) GoldyTokens.PearlInk else GoldyTokens.TextPrimary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = { isLightMode = !isLightMode },
                                        shape = CircleShape,
                                        color = if (lightBg) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass,
                                        border = BorderStroke(1.dp, if (lightBg) GoldyTokens.PearlBorder else GoldyTokens.HairlineBorder)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Contrast,
                                            contentDescription = "Switch theme",
                                            tint = if (lightBg) GoldyTokens.PearlInk else GoldyTokens.AuraCyan,
                                            modifier = Modifier.padding(7.dp).size(15.dp)
                                        )
                                    }
                                }
                            }

                            CircularIrisTransitionBox(
                                transitionKey = "$activeTab-$isLightMode",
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
                                        onToggleStrictLanguage = { locked ->
                                            strictLanguageLock = locked
                                            bridge.setActiveVoiceLocale(selectedLangOption.sttCode, locked)
                                            statusNote = if (locked) "Locked listening to ${selectedLangOption.englishName}." else "Multi-language auto-detect enabled."
                                        },
                                        repo = consumerRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it }
                                    )

                                    "life" -> LifeHubScreen(
                                        initialSection = lifeSection,
                                        profile = userProfile,
                                        selectedLang = selectedLang,
                                        repo = consumerRepo,
                                        legacyRepo = legacyRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it }
                                    )

                                    "family" -> FamilyConnectScreen(
                                        familyList = familyList,
                                        onAddFamilyContact = { familyList.add(0, it) },
                                        selectedLang = selectedLang,
                                        repo = consumerRepo,
                                        legacyRepo = legacyRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it }
                                    )

                                    "post" -> SocialBufferScreen(
                                        profile = userProfile,
                                        selectedLang = selectedLang,
                                        repo = consumerRepo,
                                        bridge = bridge,
                                        onFeedback = { statusNote = it }
                                    )
                                }
                            }
                        }

                        // Floating Feedback Banner + Pill Dock + Detached Mic Wake FAB with smooth bottom fade scrim
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            if (lightBg) GoldyTokens.PearlCanvas.copy(alpha = 0.90f) else GoldyTokens.ObsidianBg.copy(alpha = 0.90f),
                                            if (lightBg) GoldyTokens.PearlCanvas else GoldyTokens.ObsidianBg
                                        )
                                    )
                                )
                        ) {
                            if (statusNote != null && activeTab != "goldy") {
                                Surface(
                                    color = Color(0xF50C1426),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, GoldyTokens.AuraCyan.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .padding(horizontal = 20.dp, vertical = 6.dp)
                                        .fillMaxWidth()
                                        .clickable { statusNote = null }
                                ) {
                                    Text(
                                        text = statusNote.orEmpty(),
                                        fontSize = 12.sp,
                                        color = GoldyTokens.TextPrimary,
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
                                onSelect = { activeTab = it },
                                onMicTap = { toggleMicVoice() }
                            )
                            AmbientEdgeGlowBarPreview(active = overlayActive || isRecordingMic)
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
                                containerColor = Color(0xFF0A0F1E),
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                                    Text("Choose Language & Dialect (${LanguageAndVoiceCatalog.ALL_LANGUAGES.size} Options)", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                                    Text("Pick your exact language or dialect for \"Hey Goldy\", typing & voice replies.", fontSize = 11.sp, color = GoldyTokens.TextMuted)
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text("Lock \"Hey Goldy\" & Mic to Selected", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
                                            Text(if (strictLanguageLock) "Strict mode — stops random script mixing" else "Auto-detect mode across Indian languages", fontSize = 10.sp, color = GoldyTokens.TextMuted)
                                        }
                                        Switch(
                                            checked = strictLanguageLock,
                                            onCheckedChange = { locked ->
                                                strictLanguageLock = locked
                                                bridge.setActiveVoiceLocale(selectedLangOption.sttCode, locked)
                                            },
                                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = GoldyTokens.PrismEmerald)
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = langSearch,
                                        onValueChange = { langSearch = it },
                                        placeholder = { Text("Search: Bengali, English, Bhojpuri, Tamil, UK...") },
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
                                                modifier = Modifier.fillMaxWidth().clickable {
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
                                                color = if (sel) GoldyTokens.AuraCyan.copy(alpha = 0.18f) else GoldyTokens.SmokedGlass,
                                                border = BorderStroke(1.dp, if (sel) GoldyTokens.AuraCyan else GoldyTokens.HairlineBorder)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(opt.nativeName, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
                                                        Text("${opt.englishName} · ${opt.category}", fontSize = 11.sp, color = GoldyTokens.TextMuted)
                                                    }
                                                    if (sel) GoldyGlassBadge("Active", GoldyTokens.PrismEmerald)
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
                                containerColor = Color(0xFF0A0F1E),
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(userProfile.fullName.ifBlank { "Your Profile" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                                    Text(userProfile.email.ifBlank { "Signed in with Google" }, fontSize = 12.sp, color = GoldyTokens.AuraCyan)
                                    SmokedGlassCard(cornerRadius = 18.dp) {
                                        Text("Gender: ${userProfile.gender}", fontSize = 13.sp, color = GoldyTokens.TextPrimary)
                                        Text("Birthday: ${userProfile.birthDate} (${userProfile.ageYears} yrs)", fontSize = 13.sp, color = GoldyTokens.TextPrimary)
                                        Text("Goal Path: ${userProfile.roleAmbition}", fontSize = 13.sp, color = GoldyTokens.TextPrimary)
                                        Text("Schedule: ${userProfile.scheduleStyle.replaceFirstChar { it.uppercase() }} (${userProfile.wakeTime}–${userProfile.sleepTime})", fontSize = 13.sp, color = GoldyTokens.TextMuted)
                                        Text("Hands-Free: ${userProfile.handsFreeMode.replace('_', ' ')}", fontSize = 13.sp, color = GoldyTokens.TextMuted)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = { showProfileSheet = false; showOnboarding = true },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan, contentColor = GoldyTokens.ObsidianBg)
                                        ) {
                                            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Edit Setup", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                bridge.setLocalPref("auth_access_token", "")
                                                bridge.setLocalPref("auth_user_id", "")
                                                bridge.setLocalPref("auth_email", "")
                                                bridge.setLocalPref("user_profile_json", "")
                                                consumerRepo.accessToken = null
                                                showProfileSheet = false
                                                isSignedIn = false
                                                showOnboarding = false
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, GoldyTokens.AuraCoral)
                                        ) {
                                            Icon(Icons.Rounded.Logout, null, tint = GoldyTokens.AuraCoral, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Sign Out", color = GoldyTokens.AuraCoral)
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
    var askInput by remember { mutableStateOf("") }
    var routineFilter by remember { mutableStateOf("All") }
    val routines = remember(routineFilter) { BixbySkydiveBrain.routinesByFilter(routineFilter) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Living Breathing Orb Hero (clean human message!)
        GoldyLivingOrbHero(
            ringXp = mapOf("r01" to 72, "r02" to 64, "r03" to 80, "r04" to 68, "r05" to 74, "r06" to 86, "r07" to 58, "r08" to 62),
            streakDays = 1,
            isListening = isRecording || isThinking,
            isLightMode = isLightMode,
            onOrbTap = onOrbTap,
            centerHeadline = when {
                isRecording -> "Listening"
                isThinking -> "Thinking"
                else -> "Ask Goldy"
            },
            centerSubtitle = "${profile.roleAmbition.substringBefore(" /")} · ${selectedLang.nativeName}"
        )

        // Gemini / Bixby Ask Anything Input Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = askInput,
                onValueChange = { askInput = it },
                placeholder = { Text("Say 'Open YouTube for me' or 'Type for me'...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GoldyTokens.AuraCyan,
                    unfocusedBorderColor = if (isLightMode) GoldyTokens.PearlBorder else GoldyTokens.HairlineBright,
                    focusedTextColor = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.TextPrimary,
                    unfocusedTextColor = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.TextPrimary,
                    focusedContainerColor = if (isLightMode) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass,
                    unfocusedContainerColor = if (isLightMode) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass
                )
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(GoldyTokens.AuraCyan)
                    .clickable {
                        if (askInput.isNotBlank()) {
                            onSubmitQuery(askInput)
                            askInput = ""
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Send, contentDescription = "Send", tint = GoldyTokens.ObsidianBg, modifier = Modifier.size(20.dp))
            }
        }

        // Assistant Spoken Reply Card
        if (isRecording) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FourPetalThinkingSpinner(size = 20.dp, color = GoldyTokens.AuraCoral)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Listening... Tap mic or orb when done",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.AuraCoral
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Cancel",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldyTokens.AuraCyan,
                    modifier = Modifier.clickable { onCancelMic() }
                )
            }
        } else if (isThinking) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                FourPetalThinkingSpinner(size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text("Thinking...", fontSize = 13.sp, color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.AuraCyan)
            }
        } else if (statusNote != null) {
            Text(statusNote, fontSize = 12.sp, color = if (isLightMode) GoldyTokens.PearlMuted else GoldyTokens.AuraGold, modifier = Modifier.padding(horizontal = 4.dp))
        }
        if (lastReply != null && !isRecording && !isThinking) {
            SmokedGlassCard(cornerRadius = 22.dp, borderBrush = GoldyTokens.AuraBrush) {
                Text(lastReply.replyText, fontSize = 14.sp, lineHeight = 20.sp, color = GoldyTokens.TextPrimary)
                if (lastReply.audioBase64 != null) {
                    Spacer(Modifier.height(8.dp))
                    BulbulWaveformPill("Hear reply", playingAudio, GoldyTokens.AuraCyan, onToggleAudio)
                }
                Spacer(Modifier.height(8.dp))
                SelectPill(lastReply.suggestedQuickAction, true, onClick = { onRoute(lastReply.targetRoute) })
            }
        }

        // 4 Vertical Consumer Quick-Action Pill Capsules
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickCapsule("Hands-Free", if (overlayActive) "On" else "Edge", Icons.Rounded.Layers, if (overlayActive) GoldyTokens.PrismEmerald else GoldyTokens.AuraCyan, isLightMode, { onRoute("overlay") }, Modifier.weight(1f))
            QuickCapsule("Camera", "Scan", Icons.Rounded.CameraAlt, GoldyTokens.AuraIndigo, isLightMode, { onRoute("camera") }, Modifier.weight(1f))
            QuickCapsule("Safe Shop", "Check", Icons.Rounded.ShoppingBag, GoldyTokens.AuraGold, isLightMode, { onRoute("life:money") }, Modifier.weight(1f))
            QuickCapsule("Family", "Call", Icons.Rounded.Call, GoldyTokens.PrismEmerald, isLightMode, { onRoute("family") }, Modifier.weight(1f))
        }

        // Signature Notched Action Dock
        GoldyNotchedActionDock(
            title = if (overlayActive) "Hands-Free Screen Mode is On" else "Turn On Hands-Free Screen Mode",
            subtitle = if (overlayActive) "Explains screens & pauses safely before payments" else "Slim edge helper · Double-tap to stop",
            armed = overlayActive,
            onAction = { onRoute("overlay") }
        )

        // Curated Everyday + Accessibility Hands-Free Routines
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Hands-Free Helpers", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.TextPrimary)
            Icon(Icons.Rounded.AccessibilityNew, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("All", "Hands-Free", "Family", "Fitness", "Money", "Focus", "Learning").forEach { f ->
                SelectPill(f, routineFilter == f, onClick = { routineFilter = f })
            }
        }
        routines.take(8).forEach { r ->
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onRoute(r.targetRoute) },
                shape = RoundedCornerShape(18.dp),
                color = if (isLightMode) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass,
                border = BorderStroke(1.dp, if (isLightMode) GoldyTokens.PearlBorder else GoldyTokens.HairlineBorder)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(r.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.TextPrimary)
                        Text(r.sampleVoiceTrigger, fontSize = 12.sp, color = GoldyTokens.AuraCyan)
                        Text(r.description, fontSize = 11.sp, color = if (isLightMode) GoldyTokens.PearlMuted else GoldyTokens.TextMuted, lineHeight = 16.sp)
                    }
                    GoldyGlassBadge(r.category, if (r.isAccessibilityFriendly) GoldyTokens.PrismEmerald else GoldyTokens.AuraGold)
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
    accent: Color,
    isLightMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = modifier
            .height(104.dp)
            .clip(shape)
            .background(if (isLightMode) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass)
            .border(BorderStroke(1.dp, if (isLightMode) GoldyTokens.PearlBorder else accent.copy(alpha = 0.42f)), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(19.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 10.sp, color = if (isLightMode) GoldyTokens.PearlMuted else GoldyTokens.TextSubtle, maxLines = 1)
        }
    }
}
