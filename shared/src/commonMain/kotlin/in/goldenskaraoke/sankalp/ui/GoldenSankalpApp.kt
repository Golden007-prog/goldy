package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.brain.CursorAppearance
import `in`.goldenskaraoke.sankalp.brain.GoalStarter
import `in`.goldenskaraoke.sankalp.brain.ActivityWeek
import `in`.goldenskaraoke.sankalp.platform.AuthSessions
import `in`.goldenskaraoke.sankalp.platform.AccountLanguage
import androidx.compose.runtime.collectAsState
import `in`.goldenskaraoke.sankalp.platform.GoogleBrowser
import `in`.goldenskaraoke.sankalp.platform.Renewal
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
import `in`.goldenskaraoke.sankalp.network.Conversation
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
    val rejected by Renewal.rejected.collectAsState()
    androidx.compose.runtime.key(session, rejected) {
        GoldySession(bridge, onRequestNativeGoogleSignIn, onSignedOut = { session++ })
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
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
    val restoredUserId = remember { bridge.getLocalPref("auth_user_id", "") }
    val stored = remember { bridge.getLocalPref("auth_access_token") }
    val restoredStatus = remember {
        Renewal.status(stored, restoredUserId, kotlinx.datetime.Clock.System.now().epochSeconds)
    }
    val restoredToken = if (restoredStatus == Renewal.Status.CURRENT ||
        restoredStatus == Renewal.Status.EXPIRING) stored else ""
    // No account UI or platform privileges are restored while an expired session is being renewed.
    var restoring by remember { mutableStateOf(restoredStatus == Renewal.Status.EXPIRED) }
    var reconnect by remember { mutableStateOf(false) }
    LaunchedEffect(restoring) {
        if (!restoring) return@LaunchedEffect
        val token = AuthSessions.accessToken(bridge, restoredUserId)
        if (restoredUserId == bridge.getLocalPref("auth_user_id") &&
            token == bridge.getLocalPref("auth_access_token") && token != null &&
            Renewal.usable(token, restoredUserId, kotlinx.datetime.Clock.System.now().epochSeconds)) {
            onSignedOut() // Recreate every account-scoped state holder with the rotated credentials.
        } else {
            reconnect = bridge.getLocalPref("auth_access_token").isNotBlank()
            restoring = false
        }
    }
    val restoredEmail = remember { bridge.getLocalPref("auth_email", "") }
    val restoredProfile = remember {
        val raw = bridge.getLocalPref("user_profile_json", "")
        if (raw.isNotBlank()) runCatching { json.decodeFromString(UserOnboardingProfile.serializer(), raw) }
            .getOrNull()?.takeIf { it.userId == restoredUserId && restoredToken.isNotBlank() }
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
    val currentAge = remember(userProfile.birthDate) {
        ConsumerHelpers.calculateAge(userProfile.birthDate).takeIf { it >= 0 }?.toString() ?: "Unknown"
    }
    var showOnboarding by remember { mutableStateOf(restoredToken.isNotBlank() && restoredProfile?.onboardingCompleted != true) }

    val familyList = rememberFamilyList(bridge, isSignedIn)
    var selectedLangOption by remember {
        mutableStateOf(AccountLanguage.resolve(restoredUserId, userProfile.preferredLocale) { key ->
            // Migrate the old device preference only while restoring this same verified profile.
            val fallback = if (restoredProfile != null) bridge.getLocalPref("selected_lang_option_id") else ""
            bridge.getLocalPref(key, fallback)
        })
    }
    var selectedLang by remember { mutableStateOf(IndicLanguage.byCode(selectedLangOption.sttCode)) }
    var strictLanguageLock by remember {
        val fallback = if (restoredProfile != null) bridge.getLocalPref("voice_strict_lang") else ""
        mutableStateOf(bridge.getLocalPref(AccountLanguage.lockKey(restoredUserId), fallback) == "true")
    }
    fun restoreLanguage(owner: String, locale: String) {
        val opt = AccountLanguage.resolve(owner, locale) { bridge.getLocalPref(it) }
        selectedLangOption = opt
        selectedLang = IndicLanguage.byCode(opt.sttCode)
        strictLanguageLock = bridge.getLocalPref(AccountLanguage.lockKey(owner)) == "true"
        // A switch can immediately recreate this composition, before a LaunchedEffect gets a turn.
        AccountLanguage.apply(bridge, owner, opt, strictLanguageLock)
    }
    var isLightMode by remember { mutableStateOf(bridge.getLocalPref("ui_monochrome_light", "false") == "true") }

    LaunchedEffect(isLightMode) {
        bridge.setLocalPref("ui_monochrome_light", isLightMode.toString())
    }

    LaunchedEffect(isSignedIn, userProfile.userId, selectedLangOption.id, strictLanguageLock) {
        if (isSignedIn) AccountLanguage.apply(bridge, userProfile.userId, selectedLangOption, strictLanguageLock)
    }

    var activeTab by remember { mutableStateOf("goldy") }
    var lifeSection by remember { mutableStateOf("gym") }
    var manualCommand by remember { mutableStateOf<ManualCommand?>(null) }
    val window = androidx.compose.ui.platform.LocalWindowInfo.current
    var isRecordingMic by remember { mutableStateOf(false) }
    var isThinking by remember { mutableStateOf(false) }
    var lastAssistantReply by remember { mutableStateOf<AssistantChatResult?>(null) }
    var playingAudio by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    var showLangSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var switchingAccount by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Resume an explicitly initiated account switch after a process restart.
        if (restoredToken.isNotBlank() && GoogleBrowser.resume(restoredUserId) != null &&
            bridge.getLocalPref("auth_user_id") == restoredUserId) switchingAccount = true
    }

    // Keep foreground repositories aligned when a background worker rotates the
    // token. Stop promptly on account switch, sign-out or loss of window focus.
    LaunchedEffect(window.isWindowFocused, isSignedIn, switchingAccount, userProfile.userId) {
        val owner = userProfile.userId
        if (!isSignedIn || switchingAccount || !window.isWindowFocused || owner.isBlank()) return@LaunchedEffect
        var notified = false
        while (owner == bridge.getLocalPref("auth_user_id")) {
            val renewed = AuthSessions.accessToken(bridge, owner)
            if (owner != bridge.getLocalPref("auth_user_id")) return@LaunchedEffect
            if (renewed != null && renewed == bridge.getLocalPref("auth_access_token")) {
                consumerRepo.accessToken = renewed
                legacyRepo.userAccessToken = renewed
                notified = false
            } else if (!notified) {
                statusNote = "Couldn’t reconnect. Check your connection or sign in again from Profile."
                notified = true
            }
            kotlinx.coroutines.delay(60_000L)
        }
    }

    LaunchedEffect(statusNote) {
        if (statusNote != null && !isRecordingMic) {
            kotlinx.coroutines.delay(4500L)
            statusNote = null
        }
    }

    var voiceSection by remember { mutableStateOf("listen") }
    var routineGoal by remember { mutableStateOf("") }
    var openSheet by remember { mutableStateOf("") }
    var exerciseId by remember(userProfile.userId) { mutableStateOf(0) }
    var goalSeed by remember { mutableStateOf("") }
    var draftOwner by remember { mutableStateOf<String?>(null) }
    var draftRevision by remember { mutableStateOf(0) }

    fun persistProfile(profile: UserOnboardingProfile) {
        userProfile = profile
        selectedLang = IndicLanguage.byCode(profile.preferredLocale)
        bridge.setLocalPref("user_profile_json", json.encodeToString(profile))
        scope.launch { consumerRepo.upsertOnboardingProfile(profile) }
    }

    fun routeFromTarget(target: String) {
        when {
            target == "sheet:cursor_practice" -> openSheet = target
            target == "goldy" -> activeTab = "goldy"
            target == "family" -> activeTab = "family"
            target == "post" -> activeTab = "post"
            target == "goals" -> activeTab = "goals"
            target == "camera" -> bridge.launchTouchlessCameraVision("", selectedLang.code)
            target == "voice" || target == "overlay" || target.startsWith("voice:") -> {
                voiceSection = target.substringAfter(':', "listen")
                activeTab = "voice"
            }
            target == "sheet:goal_setup" || target == "sheet:week" || target == "sheet:study_week" || target.startsWith("plan:") -> {
                goalSeed = GoalStarter.take(bridge.getLocalPref("auth_user_id")).takeIf { target == "sheet:goal_setup" }.orEmpty()
                draftRevision++
                activeTab = "goals"
                openSheet = target
            }
            target.startsWith("discover:") || target == "sheet:discover" -> openSheet = target
            target in setOf("sheet:apps", "sheet:brief", "sheet:brief_say", "sheet:streaks") ||
                target.startsWith("companion:") -> openSheet = target
            target == "sheet:coach" || target.startsWith("coach:") ||
                target.startsWith("practice:") -> openSheet = target
            target == "sheet:routines" -> {
                routineGoal = ""
                openSheet = target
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

    // Independent of refresh latency. Do not let a slow request or a suspended window
    // keep an expired identity authorized. The sealed renewal and local data can survive an outage.
    LaunchedEffect(isSignedIn, userProfile.userId) {
        if (!isSignedIn) return@LaunchedEffect
        val owner = userProfile.userId
        while (owner == bridge.getLocalPref("auth_user_id")) {
            val delayMs = Renewal.remainingMillis(bridge.getLocalPref("auth_access_token"), owner,
                kotlinx.datetime.Clock.System.now().toEpochMilliseconds())
            if (delayMs == 0L) break
            kotlinx.coroutines.delay(delayMs)
        }
        clearPendingReply()
        bridge.stopAllVoiceNow()
        Conversation.clear()
        GoalStarter.discard()
        LocalCommands.pendingNavigation.value = null
        onSignedOut()
    }

    androidx.compose.runtime.DisposableEffect(bridge) {
        onDispose {
            pendingReply?.cancel()
            consumerRepo.close()
            legacyRepo.close()
            if (isRecordingMic) bridge.stopMicRecordingWav()?.fill(0)
            bridge.stopAudio()
        }
    }
    LaunchedEffect(Unit) {
        `in`.goldenskaraoke.sankalp.brain.VoiceLevel.stops.collect {
            clearPendingReply()
            Conversation.clear()
            playingAudio = false
            isRecordingMic = false
            manualCommand = null
            GoalStarter.discard()
            goalSeed = ""
            if (openSheet in setOf("sheet:cursor_practice", "sheet:exercises", "sheet:brief", "sheet:brief_say", "sheet:apps", "sheet:streaks", "sheet:discover",
                    "sheet:coach", "sheet:goal_setup", "sheet:week", "sheet:study_week") ||
                openSheet.startsWith("coach:") || openSheet.startsWith("practice:") || openSheet.startsWith("plan:") ||
                openSheet.startsWith("companion:") || openSheet.startsWith("discover:")) openSheet = ""
            statusNote = "Listening paused."
        }
    }
    LaunchedEffect(window.isWindowFocused, switchingAccount, isSignedIn) {
        if ((!window.isWindowFocused || switchingAccount || !isSignedIn) && manualCommand != null) {
            if (isRecordingMic) bridge.stopMicRecordingWav()?.fill(0)
            isRecordingMic = false
            manualCommand = null
            clearPendingReply()
        }
    }
    LaunchedEffect(isRecordingMic) {
        if (isRecordingMic) {
            kotlinx.coroutines.delay(60_000)
            bridge.stopMicRecordingWav()?.fill(0)
            isRecordingMic = false
            statusNote = "Recording stopped after one minute. Tap the mic to try again."
        }
    }

    fun playAnswer(reply: AssistantChatResult) {
        val wav = reply.audioBase64
        if (!wav.isNullOrBlank()) bridge.playBase64Wav(wav)
        else bridge.speakLocalAnswer(reply.nativeSpokenText.ifBlank { reply.replyText })
        playingAudio = true
    }

    LaunchedEffect(playingAudio, lastAssistantReply) {
        if (playingAudio) {
            do { kotlinx.coroutines.delay(300) } while (bridge.isAnswerPlaying())
            playingAudio = false
        }
    }

    fun sendQueryToGoldy(queryText: String, spoken: Boolean = false) {
        val clean = queryText.trim()
        if (clean.isEmpty()) return
        clearPendingReply()
        if (playingAudio || bridge.isAnswerPlaying()) bridge.stopAudio()
        playingAudio = false
        statusNote = null
        if (isSignedIn && openSheet.isEmpty() && !isRecordingMic) {
            val task = `in`.goldenskaraoke.sankalp.brain.PracticeRuntime.destination(clean)
            if (task != null) {
                CursorControls.invalidate()
                Conversation.clear()
                exerciseId = task
                openSheet = "sheet:exercises"
                return
            }
        }
        val local = bridge.executeLocalVoiceCommand(clean, selectedLang.code)
        if (local?.startsWith(CursorControls.FEEDBACK) == true) {
            val feedback = local.removePrefix(CursorControls.FEEDBACK)
            Conversation.clear()
            if (!spoken || activeTab == "goldy") statusNote = feedback
            if (spoken && feedback.isNotBlank() &&
                CursorAppearance.allowSpeech(bridge.getLocalPref("auth_user_id")) { bridge.getLocalPref(it) }) {
                bridge.speakLocalAnswer(feedback)
            }
            return
        }
        if (local != null && local != "__KINDLE__") {
            Conversation.clear()
            lastAssistantReply = null
            when {
                local == "__STOP__" -> {
                    bridge.stopAllVoiceNow()
                    statusNote = "Stopped."
                }
                local.startsWith(LocalCommands.NAV) -> {
                    val payload = local.removePrefix(LocalCommands.NAV)
                    val message = payload.substringAfter("|", "")
                    applyVoiceNav(payload.substringBefore("|"), message)
                    if (spoken && message.isNotBlank() && !payload.startsWith("coach:")) bridge.speakLocalAnswer(message)
                }
                local.isNotBlank() -> {
                    val answer = Conversation.local(local)
                    lastAssistantReply = answer
                    if (spoken && !bridge.isAnswerPlaying()) playAnswer(answer)
                }
            }
            return
        }

        // Only an explicit call command should open a dialler. Questions about calling are ordinary chat.
        val contact = Regex("""^(?:call|dial) (maa|mom|papa)$""", RegexOption.IGNORE_CASE)
            .matchEntire(`in`.goldenskaraoke.sankalp.brain.WakeWordMatcher.commandPayload(clean))?.groupValues?.get(1)
        if (contact != null) {
            familyList.firstOrNull { contact.equals(it.name, true) }?.let { family ->
                bridge.placePhoneCall(family.phone)
                statusNote = "Opening the dialler for ${family.name}."
                return
            }
        }

        isThinking = true
        val owner = bridge.getLocalPref("auth_user_id")
        pendingReply = scope.launch {
            val result = Conversation.answer(consumerRepo, bridge, clean, selectedLangOption.ttsCode, local == "__KINDLE__")
            ensureActive()
            isThinking = false
            if (owner != bridge.getLocalPref("auth_user_id")) return@launch
            lastAssistantReply = result
            if (spoken || result.audioBase64 != null) playAnswer(result)
        }
    }

    LaunchedEffect(isSignedIn, switchingAccount) {
        if (isSignedIn && !switchingAccount) Conversation.foregroundRequests.collect { request ->
            if (window.isWindowFocused && !isRecordingMic && request.consume(bridge)) {
                activeTab = "goldy"
                sendQueryToGoldy(request.question, spoken = true)
            }
        }
    }

    LaunchedEffect(isSignedIn, switchingAccount) {
        if (isSignedIn && !switchingAccount) Conversation.responses.collect { event ->
            if (event.owner == bridge.getLocalPref("auth_user_id") && !isRecordingMic && activeTab == "goldy") {
                clearPendingReply()
                statusNote = null
                lastAssistantReply = event.answer
                playingAudio = bridge.isAnswerPlaying()
            }
        }
    }

    fun toggleMicVoice() {
        if (!isRecordingMic) {
            if (bridge.isAndroid && !(bridge.isOwnerVoiceEnrolled() && bridge.isOwnerVoiceLockEnabled())) {
                routeFromTarget("voice:setup")
                statusNote = "Set up your voice first, so Goldy knows it’s you."
                return
            }
            clearPendingReply()
            bridge.stopAudio()
            val started = bridge.startMicRecording()
            if (started) {
                manualCommand = ManualCommand(bridge)
                isRecordingMic = true
                playingAudio = false
                statusNote = "Listening... Speak now, then tap mic again."
            } else {
                bridge.requestMicAndCameraPermissions()
                statusNote = "Check microphone permission and finish any active recording first."
            }
        } else {
            isRecordingMic = false
            val ticket = manualCommand
            val wav = bridge.stopMicRecordingWav()
            ticket?.finish()
            if (wav == null || wav.size < 2000 || ticket == null || !ticket.current()) {
                wav?.fill(0)
                manualCommand = null
                statusNote = "Recording interrupted or too short. Tap the mic to try again."
                return
            }
            isThinking = true
            statusNote = "Understanding your voice…"
            pendingReply = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                fun ready() = window.isWindowFocused && manualCommand === ticket && ticket.current()
                if (!ready() || (bridge.isAndroid && !kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        bridge.verifyCommandVoice(wav)
                    }) || !ready()) {
                    isThinking = false
                    statusNote = "I couldn’t check that recording. Try again in a quieter place."
                    return@launch
                }
                val transcript = consumerRepo.transcribeVoiceWav(wav, selectedLangOption.sttCode, strictLanguageLock, ::ready)
                ensureActive()
                isThinking = false
                if (!window.isWindowFocused || manualCommand !== ticket ||
                    !ticket.current(dispatch = true, transcript = transcript) || transcript.isBlank()) {
                    statusNote = "I couldn’t use that recording. Tap the mic to try again."
                    return@launch
                }
                manualCommand = null
                pendingReply = null
                activeTab = "goldy"
                sendQueryToGoldy(transcript, spoken = true)
            }.also { it.invokeOnCompletion { wav.fill(0) } }
            pendingReply?.start()
        }
    }

    fun signInForCompanion(route: String) {
        val owner = bridge.getLocalPref("auth_user_id")
        if (owner.isBlank() || owner != userProfile.userId) return
        clearPendingReply()
        bridge.stopAudio()
        // Carry only a catalog selection. Never resume audio, a conversation or an AI request.
        openSheet = route
        draftOwner = owner
        switchingAccount = true
    }

    fun cancelMicVoice() {
        if (isRecordingMic) {
            isRecordingMic = false
            bridge.stopMicRecordingWav()?.fill(0)
            manualCommand = null
            statusNote = "Voice input cancelled."
        }
    }

    GoldyGlassTheme(isLightMode = isLightMode) {
        val p = LocalGoldyPalette.current
        when {
            restoring -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Restoring sign-in…", color = p.text)
            }
            !isSignedIn || switchingAccount -> {
                // Do not replace the current session until the new identity is verified.
                val loginRepo = if (switchingAccount) remember { ConsumerRepository() } else consumerRepo
                if (loginRepo !== consumerRepo) androidx.compose.runtime.DisposableEffect(loginRepo) {
                    onDispose { loginRepo.close() }
                }
                GoogleSignInScreen(
                    bridge = bridge,
                    repo = loginRepo,
                    reconnect = if (reconnect) ({ restoring = true }) else null,
                    onCancelSwitch = if (switchingAccount) ({ draftOwner = null; switchingAccount = false }) else null,
                    onRequestNativeGoogleSignIn = onRequestNativeGoogleSignIn,
                    onToggleTheme = { isLightMode = !isLightMode },
                    onSignedIn = signed@{ auth, cloudProfile ->
                        val resume = switchingAccount && !draftOwner.isNullOrBlank() && auth.userId == draftOwner &&
                            auth.userId == bridge.getLocalPref("auth_user_id")
                        draftOwner = null
                        if (resume) {
                            AuthSessions.install(bridge, auth)
                            consumerRepo.accessToken = auth.access_token
                            consumerRepo.currentUserId = auth.userId
                            legacyRepo.userAccessToken = auth.access_token
                            legacyRepo.signedInEmail = auth.email
                            switchingAccount = false
                            return@signed
                        }
                        if (switchingAccount) {
                            clearPendingReply()
                            bridge.stopAllVoiceNow()
                            LocalCommands.pendingNavigation.value = null
                            `in`.goldenskaraoke.sankalp.brain.VoiceLevel.capsule.value = null
                            if (bridge.getLocalPref("auth_user_id", "") != auth.userId)
                                bridge.setLocalPref("user_profile_json", "")
                        }
                        Conversation.clear()
                        lastAssistantReply = null
                        GoalStarter.discard()
                        goalSeed = ""
                        openSheet = ""
                        AuthSessions.install(bridge, auth)
                        consumerRepo.accessToken = auth.access_token
                        consumerRepo.currentUserId = auth.userId
                        legacyRepo.userAccessToken = auth.access_token
                        legacyRepo.signedInEmail = auth.email
                        if (cloudProfile != null && cloudProfile.onboardingCompleted) {
                            // A successful sign-in is a read. Do not overwrite the remote profile on every login.
                            userProfile = cloudProfile
                            restoreLanguage(auth.userId, cloudProfile.preferredLocale)
                            bridge.setLocalPref("user_profile_json", json.encodeToString(userProfile))
                            showOnboarding = false
                        } else {
                            userProfile = UserOnboardingProfile(
                                userId = auth.userId,
                                email = auth.email,
                                fullName = auth.fullName,
                                preferredLocale = cloudProfile?.preferredLocale ?: "en-IN",
                                onboardingCompleted = false
                            )
                            restoreLanguage(auth.userId, userProfile.preferredLocale)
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
                    onPlanWithAi = { routeFromTarget("sheet:goal_setup") },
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

                if (bridge.isAndroid) CursorAnchors.Screen(
                    userProfile.userId.takeIf { !showLangSheet && !showProfileSheet && openSheet.isEmpty() },
                    "$activeTab:$voiceSection:$lifeSection"
                )
                CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(p.backdropBrush)
                    ) {
                        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                            SkydiveHeader(
                                userProfile.fullName, selectedLang.nativeName,
                                onProfile = { showProfileSheet = true }, onLanguage = { showLangSheet = true },
                                onTheme = { isLightMode = !isLightMode }
                            )

                            CircularIrisTransitionBox(
                                transitionKey = activeTab,
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            ) {
                                when (activeTab) {
                                    "goals" -> GoalsScreen(userProfile, bridge, ::routeFromTarget) { goal ->
                                        routineGoal = goal
                                        openSheet = "sheet:routines"
                                    }
                                    "goldy" -> SkydiveHome(
                                        profile = userProfile,
                                        bridge = bridge,
                                        isRecording = isRecordingMic,
                                        isThinking = isThinking,
                                        onDismissReply = {
                                            bridge.stopAudio()
                                            playingAudio = false
                                            lastAssistantReply = null
                                            Conversation.clear()
                                            statusNote = null
                                        },
                                        lastReply = lastAssistantReply,
                                        playingAudio = playingAudio,
                                        statusNote = statusNote,
                                        onOrbTap = { toggleMicVoice() },
                                        onCancelMic = { cancelMicVoice() },
                                        onSubmitQuery = { sendQueryToGoldy(it) },
                                        onRoute = { routeFromTarget(it) },
                                        onToggleAudio = {
                                            if (playingAudio) { bridge.stopAudio(); playingAudio = false }
                                            else lastAssistantReply?.let(::playAnswer)
                                        }
                                    )

                                    "voice" -> TouchlessVoiceHubScreen(
                                        section = voiceSection,
                                        onPractice = { openSheet = "sheet:cursor_practice" },
                                        onSection = { voiceSection = it },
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
                                SkydiveDock(activeTab) { target ->
                                    if (isRecordingMic) cancelMicVoice()
                                    statusNote = null
                                    routeFromTarget(target)
                                }
                                AmbientEdgeGlowBarPreview(active = isRecordingMic)
                            }
                        }

                        if (openSheet == "sheet:goal_setup" || openSheet == "sheet:week" || openSheet == "sheet:study_week" || openSheet.startsWith("plan:")) {
                            androidx.compose.runtime.key(draftRevision, userProfile.userId) {
                                WeeklyGoalSheet(bridge, consumerRepo, selectedLangOption.sttCode, userProfile,
                                    openSheet == "sheet:goal_setup" || openSheet.startsWith("plan:"), goalSeed,
                                    study = openSheet == "sheet:study_week",
                                    initial = openSheet.removePrefix("plan:").toIntOrNull()?.let(ActivityWeek::fromId),
                                    signIn = { draft ->
                                        openSheet = "sheet:goal_setup"
                                        clearPendingReply()
                                        bridge.stopAudio()
                                        draftOwner = bridge.getLocalPref("auth_user_id")
                                        goalSeed = draft
                                        switchingAccount = true
                                    }, onTargets = { updated ->
                                        if (updated.userId == bridge.getLocalPref("auth_user_id")) {
                                            userProfile = updated
                                            bridge.setLocalPref("user_profile_json", json.encodeToString(updated))
                                        }
                                    }, close = { openSheet = ""; goalSeed = "" }, navigate = ::routeFromTarget)
                            }
                        }
                        if (openSheet.startsWith("companion:")) {
                            val id = openSheet.substringAfter(':').substringBefore(':').toIntOrNull()
                            val selected = id?.let { `in`.goldenskaraoke.sankalp.brain.EverydayScenarios.routines.getOrNull(it) }
                            if (selected != null) androidx.compose.runtime.key(userProfile.userId, openSheet) {
                                GoalCompanionSheet(selected, openSheet.endsWith(":talk"), selectedLangOption.sttCode,
                                    bridge, consumerRepo,
                                    initialDocument = openSheet.substringAfter(":draft:", "").ifBlank { null },
                                    signIn = ::signInForCompanion) { openSheet = "" }
                            }
                        }
                        if (openSheet == "sheet:apps" || openSheet == "sheet:discover" || openSheet.startsWith("discover:")) {
                            androidx.compose.runtime.key(openSheet, userProfile.userId) {
                                AppShortcutsSheet(bridge, { openSheet = "" }, initialRoute = openSheet)
                            }
                        }
                        if (openSheet == "sheet:streaks") StreakSheet(bridge) { openSheet = "" }
                        if (openSheet == "sheet:brief" || openSheet == "sheet:brief_say") {
                            androidx.compose.runtime.key(userProfile.userId, openSheet) {
                                ImportantSheet(bridge, openSheet == "sheet:brief_say") { openSheet = "" }
                            }
                        }
                        if (openSheet.startsWith("practice:")) {
                            `in`.goldenskaraoke.sankalp.brain.PracticeRequests.fromRoute(openSheet)?.let { selection ->
                                androidx.compose.runtime.key(openSheet, userProfile.userId) {
                                    PracticeSheet(selection.routine, selectedLangOption.sttCode, bridge, consumerRepo,
                                        selection.tool) { openSheet = "" }
                                }
                            }
                        }
                        if (openSheet == "sheet:coach" || openSheet.startsWith("coach:")) {
                            androidx.compose.runtime.key(openSheet, userProfile.userId) {
                                CoachSheet(openSheet.substringAfter(':').toIntOrNull(), bridge, consumerRepo,
                                    selectedLangOption.ttsCode, selectedLangOption.englishName, { openSheet = "" }, ::signInForCompanion) {
                                    openSheet = ""
                                    routeFromTarget(it)
                                }
                            }
                        }
                        when (openSheet) {
                            "sheet:exercises" -> ExerciseSheet(bridge, userProfile.userId,
                                back = { openSheet = "" }, close = { openSheet = "" }, initialId = exerciseId)
                            "sheet:cursor_practice" -> CursorPracticeSheet(bridge, userProfile.userId) { openSheet = "" }
                            "sheet:travel", "sheet:phrases" -> OfflineAccessSheet(bridge, openSheet == "sheet:phrases") { openSheet = "" }
                            "sheet:routines" -> GoalRoutinesSheet(routineGoal, bridge, { openSheet = "" }) { target, feedback ->
                                openSheet = ""
                                routeFromTarget(target)
                                statusNote = feedback
                            }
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
                                                Conversation.clear()
                                                lastAssistantReply = null
                                                GoalStarter.discard()
                                                goalSeed = ""
                                                openSheet = ""
                                                AuthSessions.clear(bridge)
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
