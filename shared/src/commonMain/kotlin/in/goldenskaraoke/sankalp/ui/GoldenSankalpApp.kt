package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import `in`.goldenskaraoke.sankalp.engine.FrameDeltaGate
import `in`.goldenskaraoke.sankalp.model.CrossAppStepResult
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.SkydiveResponse
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.launch

/**
 * Goldy Skydive v2.0 — Minimal-Optimal Glassmorphism & Motion Native Mobile Application
 * Shared 85%+ across Android (Kotlin JVM 17) & iOS (Kotlin ARM64 Static Framework).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoldenSankalpApp(
    bridge: PlatformBridge,
    onRequestNativeGoogleSignIn: (((String?) -> Unit) -> Unit)? = null
) {
    val repo = remember { SarvamSupabaseRepository() }
    val scope = rememberCoroutineScope()

    val destinations = remember {
        listOf(
            DockDestination("cockpit", "Cockpit", Icons.Rounded.AutoAwesome),
            DockDestination("atlas", "1,040", Icons.Rounded.GridView),
            DockDestination("relay", "Relay", Icons.Rounded.Call),
            DockDestination("arena", "Arena", Icons.Rounded.Science)
        )
    }

    var activeDest by remember { mutableStateOf("cockpit") }
    var relaySection by remember { mutableIntStateOf(0) } // 0=Call Relay, 1=PDF Reader, 2=Karaoke, 3=AR Lens
    var selectedLang by remember { mutableStateOf(IndicLanguage.byCode("hi-IN")) }
    var showLangSheet by remember { mutableStateOf(false) }
    var showCoPilotSheet by remember { mutableStateOf(false) }
    var isLightMode by remember { mutableStateOf(false) }
    var pacing by remember { mutableStateOf("Balanced") }
    var realtimeConnected by remember { mutableStateOf(false) }
    var supabaseRegistryCount by remember { mutableIntStateOf(0) }

    var ringXp by remember {
        mutableStateOf(
            mapOf(
                "r01" to 45, "r02" to 35, "r03" to 65, "r04" to 80,
                "r05" to 55, "r06" to 40, "r07" to 55, "r08" to 70
            )
        )
    }
    var streakDays by remember { mutableIntStateOf(5) }
    var overlayActive by remember { mutableStateOf(bridge.isOverlayRunning()) }
    var isRecordingMic by remember { mutableStateOf(false) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var lastSkydive by remember { mutableStateOf<SkydiveResponse?>(null) }
    var playingAudio by remember { mutableStateOf(false) }
    var statusToast by remember { mutableStateOf<String?>(null) }

    val layoutDir = if (selectedLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    fun refreshRings() {
        scope.launch {
            repo.fetchDailyRings()?.let { snap ->
                if (snap.ring_xp_json.isNotEmpty()) ringXp = snap.ring_xp_json
                streakDays = snap.streak_days
                realtimeConnected = true
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshRings()
        supabaseRegistryCount = repo.fetchWorkflowRegistryCount()
        repo.realtimeRingEvents().collect {
            realtimeConnected = true
            refreshRings()
        }
    }

    fun toggleAmbientOverlay() {
        val next = !overlayActive
        if (next && bridge.isAndroid && !bridge.canDrawSystemOverlay()) {
            bridge.requestOverlayPermission()
            statusToast = "Grant Display Over Other Apps, then tap Ambient again."
        } else {
            overlayActive = bridge.toggleSystemSkydiveOverlay(next, selectedLang.code)
            if (overlayActive) {
                bridge.showAmbientOverlayCapsule(
                    title = "GOLDY AMBIENT · 2.5dp EDGE BAR",
                    subtitle = "1,040 workflows armed in ${selectedLang.nativeName}. Double-tap handle for 0ms stop.",
                    mode = "idle"
                )
            }
            statusToast = if (overlayActive) "2.5dp Ambient Edge Bar armed system-wide." else "Ambient HUD stopped in 0 ms."
        }
    }

    fun triggerVoiceOrScan() {
        if (!isRecordingMic) {
            bridge.requestMicAndCameraPermissions()
            isRecordingMic = bridge.startMicRecording()
            if (!isRecordingMic) {
                // Graceful fallback: run live ambient scan even if mic permission declined
                isAnalyzing = true
                scope.launch {
                    runCatching {
                        val ctx = bridge.latestBackgroundScreenContext().ifBlank {
                            "Ambient Cockpit check-in | 1,040 workflows armed | ${selectedLang.englishName}"
                        }
                        repo.evaluateSkydiveFrame(
                            screenText = ctx,
                            transcript = "Give me one warm motivating 1-sentence check-in in ${selectedLang.englishName}.",
                            locale = selectedLang.code,
                            phash = FrameDeltaGate.toHex(FrameDeltaGate.hashFromText("$ctx|${selectedLang.code}")),
                            arenaBoost = false,
                            trackHint = 5,
                            actionSpeed = pacing.lowercase(),
                            wantTts = true
                        )
                    }.onSuccess { res ->
                        lastSkydive = res
                        res.ringXp?.let { ringXp = it }
                        res.audioBase64?.let { bridge.playBase64Wav(it); playingAudio = true }
                        statusToast = "Prism ${res.prismNoulProb} · Ring 0${res.trackNum} updated"
                    }
                    isAnalyzing = false
                }
            }
        } else {
            isRecordingMic = false
            val wav = bridge.stopMicRecordingWav()
            isAnalyzing = true
            scope.launch {
                runCatching {
                    val ctx = bridge.latestBackgroundScreenContext().ifBlank {
                        "Voice note captured (${(wav?.size ?: 0) / 1024} KB PCM) | ${selectedLang.englishName}"
                    }
                    repo.evaluateSkydiveFrame(
                        screenText = ctx,
                        transcript = "Respond warmly to my spoken check-in and suggest my best next micro-step.",
                        locale = selectedLang.code,
                        phash = FrameDeltaGate.toHex(FrameDeltaGate.hashFromText("$ctx|mic")),
                        arenaBoost = false,
                        trackHint = 4,
                        actionSpeed = pacing.lowercase(),
                        wantTts = true
                    )
                }.onSuccess { res ->
                    lastSkydive = res
                    res.ringXp?.let { ringXp = it }
                    res.audioBase64?.let { bridge.playBase64Wav(it); playingAudio = true }
                }
                isAnalyzing = false
            }
        }
    }

    val lightBg = isLightMode && activeDest == "cockpit"

    GoldyGlassTheme {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (lightBg) GoldyTokens.AlabasterBackdrop else GoldyTokens.ObsidianBackdrop)
            ) {
                Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                    // Minimal Frosted Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (realtimeConnected) GoldyTokens.PrismEmerald else GoldyTokens.AuraGold)
                            )
                            Text(
                                "Goldy Skydive",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (lightBg) GoldyTokens.PearlInk else GoldyTokens.TextPrimary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                onClick = { showLangSheet = true },
                                shape = RoundedCornerShape(999.dp),
                                color = if (lightBg) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass,
                                border = BorderStroke(1.dp, if (lightBg) GoldyTokens.PearlBorder else GoldyTokens.HairlineBright)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Rounded.Language, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(14.dp))
                                    Text(
                                        selectedLang.nativeName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (lightBg) GoldyTokens.PearlInk else GoldyTokens.TextPrimary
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
                                    contentDescription = "Toggle Obsidian or Alabaster atmosphere",
                                    tint = if (lightBg) GoldyTokens.PearlInk else GoldyTokens.AuraCyan,
                                    modifier = Modifier.padding(7.dp).size(16.dp)
                                )
                            }
                        }
                    }

                    // Expanding Circular Iris View Switcher (Reference Video 1)
                    CircularIrisTransitionBox(
                        transitionKey = "$activeDest-$isLightMode",
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        when (activeDest) {
                            "cockpit" -> CockpitHomeScreen(
                                bridge = bridge,
                                selectedLang = selectedLang,
                                ringXp = ringXp,
                                streakDays = streakDays,
                                overlayActive = overlayActive,
                                isRecordingMic = isRecordingMic,
                                isAnalyzing = isAnalyzing,
                                isLightMode = lightBg,
                                pacing = pacing,
                                lastSkydive = lastSkydive,
                                playingAudio = playingAudio,
                                statusToast = statusToast,
                                onOrbTap = { triggerVoiceOrScan() },
                                onToggleAmbient = { toggleAmbientOverlay() },
                                onOpenPdfReader = { relaySection = 1; activeDest = "relay" },
                                onOpenCoPilot = { showCoPilotSheet = true },
                                onOpenCallRelay = { relaySection = 0; activeDest = "relay" },
                                onPacingChange = { pacing = it },
                                onTogglePlayAudio = {
                                    val wav = lastSkydive?.audioBase64
                                    if (playingAudio) {
                                        bridge.stopAudio(); playingAudio = false
                                    } else if (wav != null) {
                                        bridge.playBase64Wav(wav); playingAudio = true
                                    }
                                }
                            )

                            "atlas" -> WorkflowAtlasScreen(
                                repo = repo,
                                bridge = bridge,
                                selectedLang = selectedLang,
                                supabaseRegistryCount = supabaseRegistryCount,
                                onLaunchOverlayCapsule = { title, sub, mode ->
                                    bridge.showAmbientOverlayCapsule(title, sub, mode)
                                },
                                onXpRefresh = { refreshRings() }
                            )

                            "relay" -> RelayAndStageScreen(
                                initialSection = relaySection,
                                repo = repo,
                                bridge = bridge,
                                selectedLang = selectedLang,
                                onLaunchOverlayCapsule = { title, sub, mode ->
                                    bridge.showAmbientOverlayCapsule(title, sub, mode)
                                },
                                onXpRefresh = { refreshRings() }
                            )

                            "arena" -> VoxaArenaScreen(
                                repo = repo,
                                bridge = bridge,
                                selectedLang = selectedLang,
                                ringXp = ringXp,
                                streakDays = streakDays,
                                supabaseRegistryCount = supabaseRegistryCount,
                                onRequestNativeGoogleSignIn = onRequestNativeGoogleSignIn,
                                onRingXpUpdated = { ringXp = it }
                            )
                        }
                    }
                }

                // Floating Pill Dock + Detached Circular Mic FAB (Reference Image 1 + Video 3)
                Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    GoldyFloatingPillDock(
                        destinations = destinations,
                        activeId = activeDest,
                        isRecordingMic = isRecordingMic,
                        onSelect = { activeDest = it },
                        onMicTap = { triggerVoiceOrScan() }
                    )
                    AmbientEdgeGlowBarPreview(active = overlayActive || isRecordingMic)
                }

                // 22 Scheduled Indian Languages Bottom Sheet
                if (showLangSheet) {
                    ModalBottomSheet(
                        onDismissRequest = { showLangSheet = false },
                        containerColor = Color(0xFF0A0F1E),
                        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                            Text("22 Indian Languages + EN", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                            Text("Updates Bulbul voice, Mayura/Translate, Dictate & RTL.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
                            Spacer(Modifier.height(12.dp))
                            LazyColumn(modifier = Modifier.height(360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(IndicLanguage.ALL) { lang ->
                                    val sel = lang.code == selectedLang.code
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            selectedLang = lang
                                            showLangSheet = false
                                        },
                                        shape = RoundedCornerShape(18.dp),
                                        color = if (sel) GoldyTokens.AuraCyan.copy(alpha = 0.18f) else GoldyTokens.SmokedGlass,
                                        border = BorderStroke(1.dp, if (sel) GoldyTokens.AuraCyan else GoldyTokens.HairlineBorder)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(lang.nativeName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
                                                Text("${lang.englishName} · ${lang.script}", fontSize = 11.sp, color = GoldyTokens.TextMuted)
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (lang.isRtl) GoldyGlassBadge("RTL", GoldyTokens.AuraGold)
                                                if (lang.supportsMayura) GoldyGlassBadge("Mayura", GoldyTokens.PrismEmerald)
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }

                // Flagship Engine B: Cross-App Co-Pilot Sheet (W-0521 BookMyShow, W-0261 Swiggy Surge Guard, IRCTC, DigiLocker)
                if (showCoPilotSheet) {
                    CrossAppCoPilotSheet(
                        repo = repo,
                        bridge = bridge,
                        selectedLang = selectedLang,
                        onDismiss = { showCoPilotSheet = false },
                        onXpRefresh = { refreshRings() }
                    )
                }
            }
        }
    }
}

@Composable
private fun CockpitHomeScreen(
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    ringXp: Map<String, Int>,
    streakDays: Int,
    overlayActive: Boolean,
    isRecordingMic: Boolean,
    isAnalyzing: Boolean,
    isLightMode: Boolean,
    pacing: String,
    lastSkydive: SkydiveResponse?,
    playingAudio: Boolean,
    statusToast: String?,
    onOrbTap: () -> Unit,
    onToggleAmbient: () -> Unit,
    onOpenPdfReader: () -> Unit,
    onOpenCoPilot: () -> Unit,
    onOpenCallRelay: () -> Unit,
    onPacingChange: (String) -> Unit,
    onTogglePlayAudio: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Minimal Living Acoustic Wave + Breathing 8-Ring Orb Centerpiece
        GoldyLivingOrbHero(
            ringXp = ringXp,
            streakDays = streakDays,
            isListening = isRecordingMic || isAnalyzing,
            isLightMode = isLightMode,
            onOrbTap = onOrbTap
        )

        // 2. Four Elongated Vertical Quick-Action Pill Capsules (Reference Image 1)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VerticalPillAction(
                title = "Ambient",
                subtitle = if (overlayActive) "Armed" else "2.5dp",
                icon = Icons.Rounded.Layers,
                accentColor = if (overlayActive) GoldyTokens.PrismEmerald else GoldyTokens.AuraCyan,
                isLightMode = isLightMode,
                onClick = onToggleAmbient,
                modifier = Modifier.weight(1f)
            )
            VerticalPillAction(
                title = "PDF Read",
                subtitle = "W-0001",
                icon = Icons.Rounded.MenuBook,
                accentColor = GoldyTokens.AuraIndigo,
                isLightMode = isLightMode,
                onClick = onOpenPdfReader,
                modifier = Modifier.weight(1f)
            )
            VerticalPillAction(
                title = "Co-Pilot",
                subtitle = "W-0521",
                icon = Icons.Rounded.Bolt,
                accentColor = GoldyTokens.AuraGold,
                isLightMode = isLightMode,
                onClick = onOpenCoPilot,
                modifier = Modifier.weight(1f)
            )
            VerticalPillAction(
                title = "Call Relay",
                subtitle = "W-0750",
                icon = Icons.Rounded.Call,
                accentColor = GoldyTokens.PrismEmerald,
                isLightMode = isLightMode,
                onClick = onOpenCallRelay,
                modifier = Modifier.weight(1f)
            )
        }

        // 3. Calm Pacing Segmented Pill
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (isLightMode) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass,
            border = BorderStroke(1.dp, if (isLightMode) GoldyTokens.PearlBorder else GoldyTokens.HairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(4.dp)) {
                listOf("Calm", "Balanced", "Instant").forEach { mode ->
                    val sel = pacing == mode
                    val bg by animateColorAsState(
                        if (sel) (if (isLightMode) GoldyTokens.PearlInk else Color.White) else Color.Transparent,
                        tween(200),
                        label = "paceBg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bg)
                            .clickable { onPacingChange(mode) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            mode,
                            fontSize = 12.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) (if (isLightMode) Color.White else GoldyTokens.ObsidianBg)
                            else (if (isLightMode) GoldyTokens.PearlMuted else GoldyTokens.TextMuted)
                        )
                    }
                }
            }
        }

        // 4. Signature Notched Curved Bottom Action Dock (Reference Video 1)
        GoldyNotchedActionDock(
            title = if (overlayActive) "1,040 Ambient Workflows Armed" else "Arm 1,040 Ambient Workflows",
            subtitle = if (overlayActive) "2.5dp edge glow live · Double-tap handle to stop"
            else "Zero-touch PDF · Co-Pilot · Bilingual Call Relay",
            armed = overlayActive,
            onAction = onToggleAmbient
        )

        // Live thinking bloom / compact toast / Bulbul waveform readout
        if (isAnalyzing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FourPetalThinkingSpinner(size = 24.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Sarvam Prism + 105B thinking...",
                    fontSize = 12.sp,
                    color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.AuraCyan
                )
            }
        } else if (statusToast != null) {
            Text(
                statusToast,
                fontSize = 12.sp,
                color = if (isLightMode) GoldyTokens.PearlMuted else GoldyTokens.TextMuted,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        lastSkydive?.let { res ->
            SmokedGlassCard(cornerRadius = 24.dp, borderBrush = GoldyTokens.AuraBrush) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    GoldyGlassBadge("Ring 0${res.trackNum} · Prism ${res.prismNoulProb}", GoldyTokens.AuraCyan)
                    GoldyGlassBadge("${res.prismScore10}/10", GoldyTokens.PrismEmerald)
                }
                Spacer(Modifier.height(8.dp))
                Text(res.spokenText, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(res.englishSummary, fontSize = 12.sp, color = GoldyTokens.TextMuted)
                res.audioBase64?.let {
                    Spacer(Modifier.height(10.dp))
                    BulbulWaveformPill(
                        label = "Bulbul ${selectedLang.code}",
                        isPlaying = playingAudio,
                        onTogglePlay = onTogglePlayAudio
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalPillAction(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    isLightMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        modifier = modifier
            .height(112.dp)
            .clip(shape)
            .background(if (isLightMode) GoldyTokens.PearlSurface else GoldyTokens.SmokedGlass)
            .border(
                BorderStroke(1.dp, if (isLightMode) GoldyTokens.PearlBorder else accentColor.copy(alpha = 0.45f)),
                shape
            )
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = accentColor, modifier = Modifier.size(20.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                fontSize = 10.sp,
                color = if (isLightMode) GoldyTokens.PearlMuted else GoldyTokens.TextSubtle,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrossAppCoPilotSheet(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    onDismiss: () -> Unit,
    onXpRefresh: () -> Unit
) {
    data class PartnerDemo(val key: String, val label: String, val wfId: String, val mockScreen: String, val goal: String)
    val demos = remember {
        listOf(
            PartnerDemo(
                "bookmyshow", "BookMyShow", "W-0521",
                "BookMyShow Checkout: 2 Tickets IMAX 7:00 PM INR 680 | Pre-ticked Charity INR 10 | Convenience Fee INR 74 | Total INR 764 | [BTN] Proceed to Pay via UPI",
                "Uncheck charity/snacks and STOP before payment with gold ring"
            ),
            PartnerDemo(
                "swiggy", "Swiggy Surge", "W-0261",
                "Swiggy Cart: Masala Dosa Combo INR 280 | Rain Surge INR 95 | Packaging INR 40 | Total INR 430 | [BTN] Pay Now UPI",
                "Flag rain surge fees and hold payment for personal confirmation"
            ),
            PartnerDemo(
                "digilocker", "DigiLocker", "W-0525",
                "DigiLocker Dashboard: Step 1 Link Aadhaar | Step 2 [BTN] Fetch Driving License | Non-financial read-only step",
                "Guide me safely to fetch my Driving License"
            )
        )
    }

    var selected by remember { mutableStateOf(demos.first()) }
    var stepResult by remember { mutableStateOf<CrossAppStepResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0A0F1E),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Cross-App Co-Pilot", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                GoldyGlassBadge("PAYMENT_GUARD", GoldyTokens.AuraGold)
            }
            Text("Supervised Observe-Decide-Act loop. Never auto-taps Pay, UPI, OTP, or Place Order.", fontSize = 12.sp, color = GoldyTokens.TextMuted)

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                demos.forEach { d ->
                    FilterChip(
                        selected = selected.key == d.key,
                        onClick = { selected = d; stepResult = null },
                        label = { Text("${d.label} (${d.wfId})", fontSize = 11.sp) },
                        shape = RoundedCornerShape(999.dp)
                    )
                }
            }

            SmokedGlassCard {
                Text(selected.mockScreen, fontSize = 12.sp, lineHeight = 18.sp, color = GoldyTokens.TextMuted)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        busy = true; playing = false
                        scope.launch {
                            runCatching {
                                repo.runCrossAppStep(
                                    appKey = selected.key,
                                    userGoal = selected.goal,
                                    screenText = selected.mockScreen,
                                    locale = selectedLang.code,
                                    workflowId = selected.wfId
                                )
                            }.onSuccess { res ->
                                stepResult = res
                                res.audioBase64?.let { bridge.playBase64Wav(it); playing = true }
                                bridge.showAmbientOverlayCapsule(
                                    title = if (res.isPaymentGuard) "PAYMENT_GUARD_STOP" else "TAP · ${res.targetLabel}",
                                    subtitle = res.englishSummary,
                                    mode = if (res.isPaymentGuard) "payment_guard" else "ripple",
                                    targetX = res.targetX,
                                    targetY = res.targetY
                                )
                                onXpRefresh()
                            }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraGold)
                ) {
                    if (busy) FourPetalThinkingSpinner(size = 18.dp, color = GoldyTokens.ObsidianBg)
                    else Text("Simulate Step", color = GoldyTokens.ObsidianBg, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { bridge.launchPartnerAppOrWeb(selected.key) },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                ) {
                    Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Open App", color = GoldyTokens.TextPrimary, fontSize = 12.sp)
                }
            }

            stepResult?.let { res ->
                SmokedGlassCard(
                    borderBrush = if (res.isPaymentGuard)
                        androidx.compose.ui.graphics.Brush.linearGradient(listOf(GoldyTokens.AuraGold, GoldyTokens.AuraCoral))
                    else GoldyTokens.AuraBrush
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, null, tint = if (res.isPaymentGuard) GoldyTokens.AuraGold else GoldyTokens.PrismEmerald, modifier = Modifier.size(18.dp))
                        GoldyGlassBadge(res.actionType, if (res.isPaymentGuard) GoldyTokens.AuraGold else GoldyTokens.PrismEmerald)
                        GoldyGlassBadge("noul=${res.prismNoulProb}", GoldyTokens.AuraCyan)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(res.spokenText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
                    Text(res.englishSummary, fontSize = 12.sp, color = GoldyTokens.TextMuted)
                    if (res.feeAlert.isNotBlank()) {
                        Text(res.feeAlert, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraGold)
                    }
                    res.audioBase64?.let { wav ->
                        Spacer(Modifier.height(8.dp))
                        BulbulWaveformPill(
                            label = "Co-Pilot Audio",
                            isPlaying = playing,
                            accentColor = if (res.isPaymentGuard) GoldyTokens.AuraGold else GoldyTokens.AuraCyan,
                            onTogglePlay = {
                                if (playing) { bridge.stopAudio(); playing = false }
                                else { bridge.playBase64Wav(wav); playing = true }
                            }
                        )
                    }
                }
            }
        }
    }
}
