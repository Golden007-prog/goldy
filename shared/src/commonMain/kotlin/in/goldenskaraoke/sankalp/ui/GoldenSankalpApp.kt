package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.catalog.Catalog440
import `in`.goldenskaraoke.sankalp.engine.FrameDeltaGate
import `in`.goldenskaraoke.sankalp.engine.PhoneticWordResolver
import `in`.goldenskaraoke.sankalp.engine.ViewportWord
import `in`.goldenskaraoke.sankalp.model.ArenaLeaderboardRow
import `in`.goldenskaraoke.sankalp.model.BlindAbPair
import `in`.goldenskaraoke.sankalp.model.CameraVisionResult
import `in`.goldenskaraoke.sankalp.model.CoworkRunResult
import `in`.goldenskaraoke.sankalp.model.ExclusiveCameraMode
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.InkOverlayOp
import `in`.goldenskaraoke.sankalp.model.KaraokePrepResult
import `in`.goldenskaraoke.sankalp.model.MispronunciationResult
import `in`.goldenskaraoke.sankalp.model.PrismInvarianceResult
import `in`.goldenskaraoke.sankalp.model.PronunciationDeckRow
import `in`.goldenskaraoke.sankalp.model.SkydiveResponse
import `in`.goldenskaraoke.sankalp.model.SmokeMatrixResult
import `in`.goldenskaraoke.sankalp.model.SocialDraftResult
import `in`.goldenskaraoke.sankalp.model.TrackRing
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private enum class SankalpTab(val label: String, val icon: ImageVector) {
    SKYDIVE("Skydive", Icons.Rounded.Radar),
    STAGE("Stage", Icons.Rounded.GraphicEq),
    CAMERA("AR Lens", Icons.Rounded.CameraAlt),
    CATALOG("440 OS", Icons.Rounded.GridView),
    ARENA("Arena", Icons.Rounded.Science)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoldenSankalpApp(
    bridge: PlatformBridge,
    onRequestNativeGoogleSignIn: (((String?) -> Unit) -> Unit)? = null
) {
    val repo = remember { SarvamSupabaseRepository() }
    val scope = rememberCoroutineScope()
    val jsonSerializer = remember { Json { ignoreUnknownKeys = true } }

    var activeTab by remember { mutableStateOf(SankalpTab.SKYDIVE) }
    var selectedLang by remember { mutableStateOf(IndicLanguage.byCode("hi-IN")) }
    var showLangSheet by remember { mutableStateOf(false) }
    var arenaBoost by remember { mutableStateOf(false) }
    var realtimeConnected by remember { mutableStateOf(false) }

    var ringXp by remember {
        mutableStateOf(
            mapOf(
                "r01" to 45, "r02" to 30, "r03" to 65, "r04" to 80,
                "r05" to 50, "r06" to 40, "r07" to 55, "r08" to 70
            )
        )
    }
    var streakDays by remember { mutableIntStateOf(5) }
    var selectedTrack by remember { mutableStateOf(TrackRing.ALL[2]) } // Default Track 03 demo
    var overlayActive by remember { mutableStateOf(bridge.isOverlayRunning()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var screenText by remember { mutableStateOf(selectedTrack.sandboxScreenText) }
    var voicePrompt by remember { mutableStateOf(selectedTrack.sandboxVoicePrompt) }
    var lastHash by remember { mutableStateOf(0uL) }
    var lastBitDelta by remember { mutableIntStateOf(64) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var lastSkydive by remember { mutableStateOf<SkydiveResponse?>(null) }
    var isRecordingMic by remember { mutableStateOf(false) }

    val layoutDir = if (selectedLang.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    // Fetch live Supabase state & subscribe to Realtime 8-Ring updates
    LaunchedEffect(Unit) {
        repo.fetchDailyRings()?.let { snap ->
            if (snap.ring_xp_json.isNotEmpty()) ringXp = snap.ring_xp_json
            streakDays = snap.streak_days
            realtimeConnected = true
        }
        repo.realtimeRingEvents().collect {
            realtimeConnected = true
            repo.fetchDailyRings()?.let { snap ->
                if (snap.ring_xp_json.isNotEmpty()) ringXp = snap.ring_xp_json
                streakDays = snap.streak_days
            }
        }
    }

    val closedCount = ringXp.values.count { it >= 100 }

    fun runSkydive(promptOverride: String? = null, featureId: String? = null, screenOverride: String? = null) {
        val activeScreen = screenOverride ?: screenText
        val activePrompt = promptOverride ?: voicePrompt
        val nextHash = FrameDeltaGate.hashFromText("$activeScreen|$activePrompt|${selectedLang.code}|$featureId")
        val bits = if (lastHash == 0uL) 64 else FrameDeltaGate.hammingBits(lastHash, nextHash)
        lastBitDelta = bits
        lastHash = nextHash
        isAnalyzing = true
        statusBanner = null
        scope.launch {
            runCatching {
                repo.evaluateSkydiveFrame(
                    screenText = activeScreen,
                    transcript = activePrompt,
                    locale = selectedLang.code,
                    phash = FrameDeltaGate.toHex(nextHash),
                    arenaBoost = arenaBoost,
                    trackHint = selectedTrack.num,
                    featureId = featureId,
                    wantTts = true
                )
            }.onSuccess { res ->
                lastSkydive = res
                res.ringXp?.let { ringXp = it }
                if (overlayActive && res.inkOps.isNotEmpty()) {
                    bridge.pushOverlayInk(jsonSerializer.encodeToString(res.inkOps))
                    bridge.updateOverlayStatus(res.englishSummary, ringXp.values.count { it >= 100 })
                }
                res.audioBase64?.let { bridge.playBase64Wav(it) }
                statusBanner = if (res.cacheHit) {
                    "Cache hit (${res.cacheLatencyMs} ms) — zero credits used"
                } else {
                    "Ring 0${res.trackNum} · Prism ${res.prismNoulProb} (${res.execState}) · ${res.latencyMs} ms"
                }
            }.onFailure { err ->
                statusBanner = "Network error: ${err.message?.take(60)}"
            }
            isAnalyzing = false
        }
    }

    GoldenSankalpTheme {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
            Scaffold(
                containerColor = SankalpColors.Bg,
                topBar = {
                    TopStudioBar(
                        selectedLang = selectedLang,
                        realtimeConnected = realtimeConnected,
                        arenaBoost = arenaBoost,
                        closedCount = closedCount,
                        onOpenLang = { showLangSheet = true },
                        onToggleArena = { arenaBoost = it }
                    )
                },
                bottomBar = {
                    NavigationBar(
                        containerColor = SankalpColors.Surface,
                        tonalElevation = 0.dp
                    ) {
                        SankalpTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(20.dp)) },
                                label = { Text(tab.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = SankalpColors.Accent,
                                    selectedTextColor = SankalpColors.Accent,
                                    indicatorColor = SankalpColors.Accent.copy(alpha = 0.16f),
                                    unselectedIconColor = SankalpColors.Muted,
                                    unselectedTextColor = SankalpColors.Muted
                                )
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(SankalpColors.Bg)
                ) {
                    when (activeTab) {
                        SankalpTab.SKYDIVE -> SkydiveScreen(
                            bridge = bridge,
                            repo = repo,
                            selectedLang = selectedLang,
                            ringXp = ringXp,
                            streakDays = streakDays,
                            selectedTrack = selectedTrack,
                            overlayActive = overlayActive,
                            screenText = screenText,
                            voicePrompt = voicePrompt,
                            lastBitDelta = lastBitDelta,
                            lastSkydive = lastSkydive,
                            isAnalyzing = isAnalyzing,
                            isRecordingMic = isRecordingMic,
                            statusBanner = statusBanner,
                            onSelectTrack = { track ->
                                selectedTrack = track
                                screenText = track.sandboxScreenText
                                voicePrompt = track.sandboxVoicePrompt
                            },
                            onScreenTextChange = { screenText = it },
                            onVoicePromptChange = { voicePrompt = it },
                            onRunSkydive = { runSkydive() },
                            onScanActiveApp = {
                                val ctx = bridge.latestBackgroundScreenContext()
                                if (ctx.isNotBlank()) {
                                    screenText = ctx
                                    runSkydive(screenOverride = ctx)
                                } else {
                                    statusBanner = if (bridge.isAndroid) {
                                        "Enable Sankalp Accessibility service to capture active screen."
                                    } else {
                                        "Start ReplayKit broadcast first to stream external screen."
                                    }
                                }
                            },
                            onToggleOverlay = {
                                val next = !overlayActive
                                if (next && bridge.isAndroid && !bridge.canDrawSystemOverlay()) {
                                    bridge.requestOverlayPermission()
                                    statusBanner = "Grant Display Over Other Apps, then tap Launch again."
                                } else {
                                    overlayActive = bridge.toggleSystemSkydiveOverlay(next, selectedLang.code)
                                    statusBanner = if (overlayActive) {
                                        "Floating Skydive HUD active. Double-tap pill to stop in 0 ms."
                                    } else {
                                        "Overlay stopped (0 ms kill switch)."
                                    }
                                }
                            },
                            onEmergencyStop = {
                                bridge.stopAudio()
                                overlayActive = bridge.toggleSystemSkydiveOverlay(false, selectedLang.code)
                                lastSkydive = null
                                statusBanner = "Emergency stop completed in 0 ms."
                            },
                            onToggleMic = {
                                if (!isRecordingMic) {
                                    bridge.requestMicAndCameraPermissions()
                                    isRecordingMic = bridge.startMicRecording()
                                    if (!isRecordingMic) statusBanner = "Mic permission required. Tap Allow and retry."
                                } else {
                                    isRecordingMic = false
                                    val wav = bridge.stopMicRecordingWav()
                                    statusBanner = if (wav != null) {
                                        "Captured ${(wav.size / 1024)} KB 16kHz PCM WAV — running Skydive."
                                    } else "No audio captured."
                                    runSkydive()
                                }
                            },
                            onVoteAb = { evalId, vote ->
                                scope.launch {
                                    repo.submitArenaVote(evalId, vote, selectedTrack.num)?.let { ringXp = it }
                                    statusBanner = "Blind vote logged (+2x Ring XP synced)."
                                }
                            }
                        )

                        SankalpTab.STAGE -> StageAndReadScreen(
                            repo = repo,
                            bridge = bridge,
                            selectedLang = selectedLang,
                            onXpRefresh = {
                                scope.launch {
                                    repo.fetchDailyRings()?.let { if (it.ring_xp_json.isNotEmpty()) ringXp = it.ring_xp_json }
                                }
                            }
                        )

                        SankalpTab.CAMERA -> CameraAndDriveScreen(
                            repo = repo,
                            bridge = bridge,
                            selectedLang = selectedLang
                        )

                        SankalpTab.CATALOG -> CatalogAndCoworkScreen(
                            repo = repo,
                            selectedLang = selectedLang,
                            onRunFeatureLive = { feature ->
                                selectedTrack = TrackRing.ALL[feature.trackNum - 1]
                                screenText = "${feature.id} ${feature.title} | Surface: ${feature.surface} | Pipeline: ${feature.sarvamPipeline}"
                                voicePrompt = feature.livePromptPreset
                                activeTab = SankalpTab.SKYDIVE
                                runSkydive(promptOverride = feature.livePromptPreset, featureId = feature.id, screenOverride = screenText)
                            }
                        )

                        SankalpTab.ARENA -> ArenaAndVaultScreen(
                            repo = repo,
                            bridge = bridge,
                            selectedLang = selectedLang,
                            ringXp = ringXp,
                            streakDays = streakDays,
                            onRequestNativeGoogleSignIn = onRequestNativeGoogleSignIn,
                            onRingXpUpdated = { ringXp = it }
                        )
                    }
                }
            }

            if (showLangSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showLangSheet = false },
                    containerColor = SankalpColors.Surface
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text("22 Scheduled Indian Languages + EN", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                        Spacer(Modifier.height(4.dp))
                        Text("Switches Bulbul voice, Mayura/Translate, Dictate, and RTL bidi direction.", fontSize = 13.sp, color = SankalpColors.Muted)
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(modifier = Modifier.height(380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(IndicLanguage.ALL) { lang ->
                                val isSel = lang.code == selectedLang.code
                                Surface(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        selectedLang = lang
                                        showLangSheet = false
                                    },
                                    color = if (isSel) SankalpColors.Accent.copy(alpha = 0.16f) else SankalpColors.Bg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (isSel) SankalpColors.Accent else SankalpColors.Border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(lang.nativeName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                                            Text("${lang.englishName} · ${lang.script} · ${lang.code}", fontSize = 12.sp, color = SankalpColors.Muted)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (lang.isRtl) StatusBadge("RTL", SankalpColors.Warn)
                                            if (lang.supportsMayura) StatusBadge("Mayura", SankalpColors.Ok)
                                            if (lang.supportsBulbul) StatusBadge("TTS", SankalpColors.Accent)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TopStudioBar(
    selectedLang: IndicLanguage,
    realtimeConnected: Boolean,
    arenaBoost: Boolean,
    closedCount: Int,
    onOpenLang: () -> Unit,
    onToggleArena: (Boolean) -> Unit
) {
    Surface(
        color = SankalpColors.Surface,
        border = BorderStroke(0.dp, Color.Transparent),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (realtimeConnected) SankalpColors.Ok else SankalpColors.Warn)
                    )
                    Column {
                        Text("GoldenSankalp 8x", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
                        Text("$closedCount/8 Rings · 11 Sarvam APIs", fontSize = 11.sp, color = SankalpColors.Muted)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = onOpenLang,
                        shape = RoundedCornerShape(999.dp),
                        color = SankalpColors.Bg,
                        border = BorderStroke(1.dp, SankalpColors.BorderStrong)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = "Language", tint = SankalpColors.Accent, modifier = Modifier.size(14.dp))
                            Text(selectedLang.nativeName, fontSize = 12.sp, color = SankalpColors.Text, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Surface(
                        onClick = { onToggleArena(!arenaBoost) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (arenaBoost) SankalpColors.Accent.copy(alpha = 0.2f) else SankalpColors.Bg,
                        border = BorderStroke(1.dp, if (arenaBoost) SankalpColors.Accent else SankalpColors.BorderStrong)
                    ) {
                        Text(
                            if (arenaBoost) "2x A/B" else "A/B",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (arenaBoost) SankalpColors.Accent else SankalpColors.Muted
                        )
                    }
                }
            }
            HorizontalDivider(color = SankalpColors.Border, thickness = 1.dp)
        }
    }
}

@Composable
private fun SkydiveScreen(
    bridge: PlatformBridge,
    repo: SarvamSupabaseRepository,
    selectedLang: IndicLanguage,
    ringXp: Map<String, Int>,
    streakDays: Int,
    selectedTrack: TrackRing,
    overlayActive: Boolean,
    screenText: String,
    voicePrompt: String,
    lastBitDelta: Int,
    lastSkydive: SkydiveResponse?,
    isAnalyzing: Boolean,
    isRecordingMic: Boolean,
    statusBanner: String?,
    onSelectTrack: (TrackRing) -> Unit,
    onScreenTextChange: (String) -> Unit,
    onVoicePromptChange: (String) -> Unit,
    onRunSkydive: () -> Unit,
    onScanActiveApp: () -> Unit,
    onToggleOverlay: () -> Unit,
    onEmergencyStop: () -> Unit,
    onToggleMic: () -> Unit,
    onVoteAb: (String, String) -> Unit
) {
    val scroll = rememberScrollState()
    val overlayGranted = bridge.canDrawSystemOverlay()
    val accessGranted = bridge.isAccessibilityActive()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. 8-Ring Daily Orbit Card
        PanelCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(modifier = Modifier.size(124.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = size.minDimension / 2f - 4f
                        val minInnerRadius = maxRadius * 0.46f
                        val band = (maxRadius - minInnerRadius) / 8f
                        val strokeW = (band * 0.72f).coerceAtLeast(3.5f)
                        TrackRing.ALL.forEachIndexed { idx, track ->
                            val xp = (ringXp[track.xpKey] ?: 0).coerceIn(0, 100)
                            val radius = maxRadius - idx * band
                            val topLeft = Offset(center.x - radius, center.y - radius)
                            val arcSize = Size(radius * 2f, radius * 2f)
                            drawArc(
                                color = SankalpColors.Border,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                            val sweep = 360f * (xp / 100f)
                            if (sweep > 0f) {
                                drawArc(
                                    color = Color(track.colorHex),
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                            }
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${ringXp.values.count { it >= 100 }}/8", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
                        Text("${streakDays}d", fontSize = 10.sp, color = SankalpColors.Muted)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("8-Ring Daily Orbit", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
                    Text(bridge.platformName, fontSize = 12.sp, color = SankalpColors.Accent, fontWeight = FontWeight.SemiBold)
                    Text("All 8 hackathon tracks run as equal peer rings synced live over Supabase Realtime.", fontSize = 12.sp, color = SankalpColors.Muted, lineHeight = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusBadge("pHash ${lastBitDelta}/64", if (lastBitDelta >= 8) SankalpColors.Ok else SankalpColors.Warn)
                        StatusBadge("440 OS", SankalpColors.Accent)
                    }
                }
            }
        }

        // 2. Native System Overlay / ReplayKit Launcher
        PanelCard {
            Text(
                if (bridge.isAndroid) "System-Wide Floating Skydive Pill" else "ReplayKit & Dynamic Island HUD",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = SankalpColors.Text
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(if (overlayGranted) "Overlay ready" else "Overlay needed", if (overlayGranted) SankalpColors.Ok else SankalpColors.Warn)
                StatusBadge(if (accessGranted) "Tree <4ms active" else "Accessibility off", if (accessGranted) SankalpColors.Ok else SankalpColors.Muted)
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onToggleOverlay,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (overlayActive) SankalpColors.Danger else SankalpColors.Accent),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(if (overlayActive) Icons.Rounded.Stop else Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (overlayActive) "Stop Pill" else "Launch HUD", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onScanActiveApp,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, SankalpColors.BorderStrong)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = SankalpColors.Text, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan App", color = SankalpColors.Text, fontSize = 13.sp)
                }
            }
            if (bridge.isAndroid && (!overlayGranted || !accessGranted)) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { bridge.requestAccessibilityPermission() }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                        Text("Enable Accessibility", fontSize = 12.sp, color = SankalpColors.Accent)
                    }
                    TextButton(onClick = { bridge.requestBatteryOptimizationExemption() }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                        Text("Battery Guard", fontSize = 12.sp, color = SankalpColors.Muted)
                    }
                }
            }
        }

        // 3. Equal 8-Track Selector Strip
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrackRing.ALL.forEach { track ->
                val xp = ringXp[track.xpKey] ?: 0
                FilterChip(
                    selected = selectedTrack.num == track.num,
                    onClick = { onSelectTrack(track) },
                    label = { Text("0${track.num} ${track.shortName} · $xp", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(track.colorHex).copy(alpha = 0.2f),
                        selectedLabelColor = SankalpColors.Text,
                        containerColor = SankalpColors.Surface,
                        labelColor = SankalpColors.Muted
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selectedTrack.num == track.num,
                        borderColor = SankalpColors.Border,
                        selectedBorderColor = Color(track.colorHex)
                    )
                )
            }
        }

        // 4. Interactive Vector Ink Canvas
        PanelCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(selectedTrack.sandboxTitle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                    Text(selectedTrack.pipelineSummary, fontSize = 11.sp, color = SankalpColors.Muted)
                }
                IconButton(onClick = onEmergencyStop) {
                    Icon(Icons.Rounded.Close, contentDescription = "0ms Stop", tint = SankalpColors.Danger)
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SankalpColors.Bg)
                    .padding(12.dp)
            ) {
                Text(
                    screenText,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = SankalpColors.Text.copy(alpha = 0.82f),
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val ops = lastSkydive?.inkOps ?: emptyList()
                    ops.forEach { op ->
                        val inkColor = when (op.color) {
                            "red" -> SankalpColors.Danger
                            "emerald" -> SankalpColors.Ok
                            "amber" -> SankalpColors.Warn
                            else -> SankalpColors.Accent
                        }
                        val cx = op.x.coerceIn(0.1f, 0.9f) * size.width
                        val cy = op.y.coerceIn(0.15f, 0.85f) * size.height
                        if (op.type == "arrow") {
                            drawLine(inkColor, Offset(cx - 56f, cy - 42f), Offset(cx - 6f, cy - 4f), strokeWidth = 6f, cap = StrokeCap.Round)
                            drawCircle(inkColor, radius = 10f, center = Offset(cx, cy))
                        } else {
                            drawCircle(inkColor, radius = 38f, center = Offset(cx, cy), style = Stroke(width = 6f))
                        }
                    }
                }
                if (lastSkydive?.inkOps?.isNotEmpty() == true) {
                    Row(
                        modifier = Modifier.align(Alignment.BottomStart).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lastSkydive.inkOps.forEach { op ->
                            val c = when (op.color) {
                                "red" -> SankalpColors.Danger
                                "emerald" -> SankalpColors.Ok
                                "amber" -> SankalpColors.Warn
                                else -> SankalpColors.Accent
                            }
                            StatusBadge(op.label, c)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = voicePrompt,
                onValueChange = onVoicePromptChange,
                label = { Text("Ask in ${selectedLang.englishName} or English") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SankalpColors.Accent,
                    unfocusedBorderColor = SankalpColors.BorderStrong,
                    focusedTextColor = SankalpColors.Text,
                    unfocusedTextColor = SankalpColors.Text
                )
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRunSkydive,
                    enabled = !isAnalyzing,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Accent),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAnalyzing) "Analyzing..." else "Run Skydive", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onToggleMic,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (isRecordingMic) SankalpColors.Danger else SankalpColors.BorderStrong)
                ) {
                    Icon(
                        if (isRecordingMic) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = "Mic",
                        tint = if (isRecordingMic) SankalpColors.Danger else SankalpColors.Text,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isRecordingMic) "Stop" else "Mic", color = SankalpColors.Text, fontSize = 13.sp)
                }
            }
        }

        if (statusBanner != null) {
            Surface(
                color = SankalpColors.SurfaceRaised,
                border = BorderStroke(1.dp, SankalpColors.BorderStrong),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(statusBanner, modifier = Modifier.padding(12.dp), fontSize = 12.sp, color = SankalpColors.Text)
            }
        }

        // 5. Live Response & Prism Telemetry Card
        lastSkydive?.let { res ->
            PanelCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusBadge("Prism noul ${res.prismNoulProb}", if (res.prismNoulProb >= 0.90) SankalpColors.Ok else if (res.isFinancialGuard) SankalpColors.Danger else SankalpColors.Warn)
                        StatusBadge("Score ${res.prismScore10}/10", SankalpColors.Accent)
                    }
                    res.audioBase64?.let { wav ->
                        IconButton(onClick = { bridge.playBase64Wav(wav) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.VolumeUp, contentDescription = "Replay voice", tint = SankalpColors.Accent)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(res.spokenText, fontSize = 16.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                Spacer(Modifier.height(4.dp))
                Text(res.englishSummary, fontSize = 13.sp, color = SankalpColors.Muted)
                if (res.microSteps.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    res.microSteps.forEachIndexed { idx, step ->
                        Text("${idx + 1}. $step", fontSize = 12.sp, color = SankalpColors.Text.copy(alpha = 0.9f), modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "APIs: ${res.apisUsed.joinToString(" · ")} · out_tok=${res.prismOutputTokens} · vault=${res.keySource}",
                    fontSize = 11.sp,
                    color = SankalpColors.Muted
                )
            }

            // Inline Track 08 Blind A/B Card when Beta Boost is active
            res.abPair?.let { pair ->
                val eid = pair.evalId
                if (eid != null) {
                    BlindVoteCard(pair = pair, onVote = { vote -> onVoteAb(eid, vote) })
                }
            }
        }
    }
}

@Composable
private fun StageAndReadScreen(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    onXpRefresh: () -> Unit
) {
    var mode by remember { mutableIntStateOf(0) } // 0 = Karaoke, 1 = Reading Mispronunciation
    var customLine by remember { mutableStateOf("I am shipping a vernacular AI application for India today.") }
    var karaokeRes by remember { mutableStateOf<KaraokePrepResult?>(null) }
    var readRes by remember { mutableStateOf<MispronunciationResult?>(null) }
    var deck by remember { mutableStateOf<List<PronunciationDeckRow>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val samplePassage = remember {
        listOf(
            ViewportWord("epitome", 0.25f, 0.3f, "This architecture is the epitome of clear vernacular engineering."),
            ViewportWord("amortization", 0.55f, 0.45f, "Check the amortization schedule before taking any EMI."),
            ViewportWord("idempotent", 0.72f, 0.6f, "Make every retry webhook endpoint strictly idempotent.")
        )
    }

    LaunchedEffect(mode) {
        if (mode == 1) deck = repo.fetchPronunciationDeck()
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == 0,
                onClick = { mode = 0 },
                label = { Text("Golden Karaoke Stage") },
                leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = mode == 1,
                onClick = { mode = 1 },
                label = { Text("Mispronunciation Co-Pilot") },
                leadingIcon = { Icon(Icons.Rounded.MenuBook, null, modifier = Modifier.size(16.dp)) }
            )
        }

        if (mode == 0) {
            PanelCard {
                Text("Dual-Script Karaoke (${selectedLang.nativeName})", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
                Text("Mayura + Transliterate native script, Roman phonetics, and Bulbul reference audio.", fontSize = 12.sp, color = SankalpColors.Muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = customLine,
                    onValueChange = { customLine = it },
                    label = { Text("English or interview prompt") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "How does Kotlin Multiplatform share 85% code?",
                        "Excuse me, where is the nearest metro station?",
                        "Our system saves 88% credits using 64-bit pHash."
                    ).forEach { preset ->
                        OutlinedButton(onClick = { customLine = preset }, shape = RoundedCornerShape(8.dp)) {
                            Text(preset.take(22) + "...", fontSize = 11.sp, color = SankalpColors.Text)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            runCatching { repo.prepareDualScriptKaraoke(customLine, selectedLang.code, true) }
                                .onSuccess { res ->
                                    karaokeRes = res
                                    res.audioBase64?.let { bridge.playBase64Wav(it) }
                                }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Warn),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Rounded.Translate, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (busy) "Synthesizing..." else "Generate Dual-Script & Speak", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
            karaokeRes?.let { res ->
                PanelCard {
                    StatusBadge("Model: ${res.translationModel}", SankalpColors.Ok)
                    Spacer(Modifier.height(10.dp))
                    Text(res.indicScript, fontSize = 24.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Accent)
                    Spacer(Modifier.height(6.dp))
                    Text(res.romanPhonetic, fontSize = 16.sp, color = SankalpColors.Text)
                    Spacer(Modifier.height(4.dp))
                    Text("Meaning: ${res.englishPrompt}", fontSize = 13.sp, color = SankalpColors.Muted)
                    res.audioBase64?.let { wav ->
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { bridge.playBase64Wav(wav) }) {
                            Icon(Icons.Rounded.PlayArrow, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Replay Bulbul Reference")
                        }
                    }
                }
            }
        } else {
            PanelCard {
                Text("Chapter 26 Reading Co-Pilot", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
                Text("Tap a stumbled word to test phonetic skeleton matching + mother-tongue syllable guide.", fontSize = 12.sp, color = SankalpColors.Muted)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("epitome" to "epi-tome", "amortization" to "amorti-zay-shun", "idempotent" to "idempo-tent").forEach { (word, spoken) ->
                        val vw = samplePassage.first { it.word == word }
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable {
                                val detected = PhoneticWordResolver.detectStumbledViewportWord(spoken, samplePassage)
                                val target = detected?.target ?: vw
                                busy = true
                                scope.launch {
                                    runCatching { repo.resolveMispronunciation(target.word, spoken, target.sentenceContext, selectedLang.code) }
                                        .onSuccess { res ->
                                            readRes = res
                                            res.audioBase64?.let { bridge.playBase64Wav(it) }
                                            deck = repo.fetchPronunciationDeck()
                                            onXpRefresh()
                                        }
                                    busy = false
                                }
                            },
                            color = SankalpColors.Bg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, SankalpColors.BorderStrong)
                        ) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("\"${word}\" ← heard \"${spoken}\"", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                                    Text(vw.sentenceContext, fontSize = 12.sp, color = SankalpColors.Muted)
                                }
                                StatusBadge("Resolve", SankalpColors.Accent)
                            }
                        }
                    }
                }
            }
            if (busy) CircularProgressIndicator(color = SankalpColors.Accent)
            readRes?.let { res ->
                PanelCard {
                    StatusBadge("Word circled · Saved to spaced-repetition deck", SankalpColors.Ok)
                    Spacer(Modifier.height(8.dp))
                    Text(res.card.native_syllable_guide, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Accent)
                    Spacer(Modifier.height(4.dp))
                    Text(res.card.native_meaning, fontSize = 15.sp, lineHeight = 24.sp, color = SankalpColors.Text)
                    Spacer(Modifier.height(4.dp))
                    Text(res.card.everyday_example, fontSize = 13.sp, lineHeight = 20.sp, color = SankalpColors.Muted)
                    res.audioBase64?.let { wav ->
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { bridge.playBase64Wav(wav) }) {
                            Icon(Icons.Rounded.VolumeUp, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Hear Correct Pronunciation")
                        }
                    }
                }
            }
            if (deck.isNotEmpty()) {
                PanelCard {
                    Text("Saved Pronunciation Deck (${deck.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                    Spacer(Modifier.height(6.dp))
                    deck.take(6).forEach { row ->
                        Text("${row.word} → ${row.native_syllables ?: row.native_meaning ?: ""} (${row.mother_tongue})", fontSize = 12.sp, color = SankalpColors.Muted, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraAndDriveScreen(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage
) {
    var selectedMode by remember { mutableStateOf(ExclusiveCameraMode.LIVE_SIGN_MENU_AR) }
    var visionResult by remember { mutableStateOf<CameraVisionResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PanelCard {
            Text("Chapter 28 · Universal 8-Mode Camera AR", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
            Text("Top-bezel bar clears the bottom 164dp shutter zone across native camera, Instagram, Snapchat & WhatsApp.", fontSize = 12.sp, color = SankalpColors.Muted)
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExclusiveCameraMode.entries.forEach { m ->
                    FilterChip(
                        selected = m == selectedMode,
                        onClick = { selectedMode = m },
                        label = { Text("0${m.trackNum} ${m.shortLabel}", fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(selectedMode.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Accent)
            Text(selectedMode.description, fontSize = 12.sp, color = SankalpColors.Muted)
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    bridge.requestMicAndCameraPermissions()
                    bridge.captureCameraJpegDataUri { dataUri ->
                        if (dataUri != null) {
                            busy = true
                            scope.launch {
                                runCatching { repo.analyzeCameraFrame(dataUri, selectedMode, selectedLang.code) }
                                    .onSuccess { res ->
                                        visionResult = res
                                        res.audioBase64?.let { bridge.playBase64Wav(it) }
                                    }
                                busy = false
                            }
                        }
                    }
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Accent),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Rounded.CameraAlt, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (busy) "Analyzing with Gemma 4..." else "Snap & Explain in ${selectedLang.nativeName}", fontWeight = FontWeight.SemiBold)
            }
        }

        visionResult?.let { res ->
            PanelCard {
                StatusBadge("${res.model} · ${res.latencyMs} ms", SankalpColors.Ok)
                Spacer(Modifier.height(8.dp))
                Text(res.caption, fontSize = 14.sp, lineHeight = 22.sp, color = SankalpColors.Text)
            }
        }

        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.VideoLibrary, null, tint = SankalpColors.Accent)
                Text("Chapter 27 · Google Drive Video Bridge", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
            }
            Spacer(Modifier.height(6.dp))
            Text("Piggybacks on your GCP Google Sign-In (${SankalpConfig.GCP_PROJECT_ID}) with drive.file scope for HTTP 206 Byte-Range streaming & Content Studio regional dubbing.", fontSize = 12.sp, color = SankalpColors.Muted, lineHeight = 18.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { bridge.openExternalUrl(repo.buildGoogleOAuthUrl(includeDriveScope = true)) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Connect Google Drive Videos (drive.file)", color = SankalpColors.Text)
            }
        }
    }
}

@Composable
private fun CatalogAndCoworkScreen(
    repo: SarvamSupabaseRepository,
    selectedLang: IndicLanguage,
    onRunFeatureLive: (`in`.goldenskaraoke.sankalp.model.VernacularFeature) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var trackFilter by remember { mutableIntStateOf(0) }
    var coworkTask by remember { mutableStateOf("Break down my GST & ITR filing checklist into 2-minute steps") }
    var coworkResult by remember { mutableStateOf<CoworkRunResult?>(null) }
    var runningCowork by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val filtered = remember(query, trackFilter) { Catalog440.search(query, trackFilter) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = SankalpColors.Muted) },
            placeholder = { Text("Search 440 features (F-001..F-440)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = trackFilter == 0, onClick = { trackFilter = 0 }, label = { Text("All (440)") })
            for (t in 1..8) {
                FilterChip(selected = trackFilter == t, onClick = { trackFilter = t }, label = { Text("0$t (55)") })
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                PanelCard {
                    Text("Track 05 · Cowork Autonomous Runner", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Accent)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = coworkTask, onValueChange = { coworkTask = it }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            runningCowork = true
                            scope.launch {
                                runCatching { repo.executeCoworkTask(coworkTask, selectedLang.code) }
                                    .onSuccess { coworkResult = it }
                                runningCowork = false
                            }
                        },
                        enabled = !runningCowork,
                        colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Accent),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(if (runningCowork) "Running /v2/responses..." else "Delegate to Cowork", fontSize = 12.sp)
                    }
                    coworkResult?.let { cr ->
                        Spacer(Modifier.height(8.dp))
                        Text(cr.summary, fontSize = 12.sp, color = SankalpColors.Ok)
                        cr.steps.forEach { st ->
                            Text("• ${st.step}. ${st.title} (${st.duration})", fontSize = 12.sp, color = SankalpColors.Text)
                        }
                    }
                }
            }
            items(filtered, key = { it.id }) { feat ->
                Surface(
                    color = SankalpColors.Surface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, SankalpColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusBadge(feat.id, SankalpColors.Accent)
                                Text(feat.surface, fontSize = 11.sp, color = SankalpColors.Muted)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(feat.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                            Text(feat.uxBehavior, fontSize = 12.sp, color = SankalpColors.Muted, lineHeight = 16.sp)
                            Text(feat.sarvamPipeline, fontSize = 11.sp, color = SankalpColors.Ok)
                        }
                        OutlinedButton(onClick = { onRunFeatureLive(feat) }, shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                            Text("Run", fontSize = 12.sp, color = SankalpColors.Accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaAndVaultScreen(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    ringXp: Map<String, Int>,
    streakDays: Int,
    onRequestNativeGoogleSignIn: (((String?) -> Unit) -> Unit)?,
    onRingXpUpdated: (Map<String, Int>) -> Unit
) {
    var battlePrompt by remember { mutableStateOf("Explain UPI AutoPay vs standing instruction simply in ${selectedLang.englishName}.") }
    var battlePair by remember { mutableStateOf<BlindAbPair?>(null) }
    var leaderboard by remember { mutableStateOf<List<ArenaLeaderboardRow>>(emptyList()) }
    var smokeMatrix by remember { mutableStateOf<SmokeMatrixResult?>(null) }
    var invariance by remember { mutableStateOf<PrismInvarianceResult?>(null) }
    var socialDraft by remember { mutableStateOf<SocialDraftResult?>(null) }
    var byokKey by remember { mutableStateOf("") }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        leaderboard = repo.fetchArenaLeaderboard()
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Live 11-Product Sarvam Verification Matrix
        PanelCard {
            Text("All 11 Sarvam AI Products Verifier", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        runCatching { repo.run11ProductLiveSmokeTest() }
                            .onSuccess { smokeMatrix = it }
                            .onFailure { infoMsg = it.message }
                        busy = false
                    }
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Ok),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Rounded.CheckCircle, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (busy) "Probing Sarvam APIs..." else "Verify All 11 Sarvam APIs Live", color = Color.Black, fontWeight = FontWeight.Bold)
            }
            smokeMatrix?.let { m ->
                Spacer(Modifier.height(8.dp))
                (m.liveProbes + m.mediaAdapters).forEach { p ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${p.productNum}. ${p.name}", fontSize = 11.sp, color = SankalpColors.Text, modifier = Modifier.weight(1f))
                        Text(if (p.ok) "${p.status} · ${p.latencyMs}ms" else "ERR ${p.status}", fontSize = 11.sp, color = if (p.ok) SankalpColors.Ok else SankalpColors.Danger, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 2. Track 08 Blind A/B Battle & Prism Order-Invariance Probe
        PanelCard {
            Text("Track 08 · Blind A/B Arena", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SankalpColors.Text)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = battlePrompt, onValueChange = { battlePrompt = it }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            runCatching { repo.runArenaBattle(battlePrompt, selectedLang.code, "sarvam-105b-conversations", "gemma4") }
                                .onSuccess { battlePair = it }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Accent),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) { Text("Battle 105B vs Gemma 4", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            runCatching { repo.runPrismInvarianceProbe(battlePrompt) }
                                .onSuccess { invariance = it }
                        }
                    },
                    shape = RoundedCornerShape(8.dp)
                ) { Text("Prism Δ", fontSize = 12.sp, color = SankalpColors.Text) }
            }
            invariance?.let { inv ->
                Spacer(Modifier.height(8.dp))
                StatusBadge("Order Δ=${inv.maxProbabilityDelta} · out_tok=${inv.outputTokens}", if (inv.maxProbabilityDelta < 0.05) SankalpColors.Ok else SankalpColors.Warn)
            }
        }

        battlePair?.let { pair ->
            val eid = pair.evalId
            if (eid != null) {
                BlindVoteCard(pair = pair, onVote = { vote ->
                    scope.launch {
                        repo.submitArenaVote(eid, vote, 8)?.let(onRingXpUpdated)
                        leaderboard = repo.fetchArenaLeaderboard()
                        infoMsg = "Vote saved! Leaderboard refreshed."
                    }
                })
            }
        }

        if (leaderboard.isNotEmpty()) {
            PanelCard {
                Text("Live Elo Leaderboard (Postgres View)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
                Spacer(Modifier.height(6.dp))
                leaderboard.forEach { row ->
                    Text(
                        "T0${row.track_num} ${row.model_a_id} (${row.model_a_wins}W / ${row.avg_model_a_ms}ms) vs ${row.model_b_id} (${row.model_b_wins}W / ${row.avg_model_b_ms}ms)",
                        fontSize = 11.sp,
                        color = SankalpColors.Muted,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }

        // 3. Track 07 Bilingual Post Generator + Native Share
        PanelCard {
            Text("Track 07 · Build-in-Public Post Drafter", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            runCatching { repo.draftBilingualSocialPost("Closed ${ringXp.values.count { it >= 100 }}/8 rings, ${streakDays}d streak on GoldenSankalp 8x native Kotlin Android + iOS!", selectedLang.code) }
                                .onSuccess { socialDraft = it }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Warn),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("Draft Compliant Post", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        val txt = socialDraft?.draft?.x_post ?: "Built GoldenSankalp 8x (Native Kotlin Multiplatform Android & iOS) with all 11 @SarvamAI APIs for @SarvamForDevs #SarvamYearEndHackathon https://github.com/Golden007-prog/goldy"
                        bridge.shareText(txt)
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share", fontSize = 12.sp)
                }
            }
            socialDraft?.draft?.let { d ->
                Spacer(Modifier.height(8.dp))
                Text(d.x_post, fontSize = 12.sp, color = SankalpColors.Text)
                if (d.vernacular_caption.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(d.vernacular_caption, fontSize = 12.sp, color = SankalpColors.Accent)
                }
            }
        }

        // 4. GCP Google Sign-In (goldy-518810) & Supabase Vault BYOK
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Security, null, tint = SankalpColors.Accent)
                Text("Google Sign-In (${SankalpConfig.GCP_PROJECT_ID}) & Vault", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Text)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                repo.signedInEmail ?: "Running in Judge Sandbox mode (zero login required).",
                fontSize = 12.sp,
                color = if (repo.signedInEmail != null) SankalpColors.Ok else SankalpColors.Muted
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (onRequestNativeGoogleSignIn != null) {
                        onRequestNativeGoogleSignIn { idToken ->
                            if (idToken != null) {
                                scope.launch {
                                    val ok = repo.signInWithGoogleIdToken(idToken)
                                    infoMsg = if (ok) "Signed in via Google Credential Manager!" else "Token exchange pending OAuth dashboard setup."
                                }
                            } else {
                                bridge.openExternalUrl(repo.buildGoogleOAuthUrl())
                            }
                        }
                    } else {
                        bridge.openExternalUrl(repo.buildGoogleOAuthUrl())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SankalpColors.Accent),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Sign in with Google", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = byokKey,
                onValueChange = { byokKey = it },
                label = { Text("Optional BYOK Sarvam Indus Key (Vault)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val saved = repo.saveByokKeyToVault(byokKey)
                        infoMsg = if (saved) "Encrypted in Supabase Vault." else "Sign in with Google first to store a personal BYOK key."
                        if (saved) byokKey = ""
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) { Text("Encrypt Key in Supabase Vault", color = SankalpColors.Text) }
            infoMsg?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 12.sp, color = SankalpColors.Accent)
            }
        }
    }
}

@Composable
private fun BlindVoteCard(pair: BlindAbPair, onVote: (String) -> Unit) {
    PanelCard {
        Text("Blind A/B Vote · Seed ${pair.slotSeed} (+2x Ring XP)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SankalpColors.Accent)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(color = SankalpColors.Bg, border = BorderStroke(1.dp, SankalpColors.BorderStrong), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(10.dp)) {
                    StatusBadge("Left · ${pair.left.latencyMs}ms", SankalpColors.Muted)
                    Spacer(Modifier.height(4.dp))
                    Text(pair.left.text, fontSize = 12.sp, lineHeight = 17.sp, color = SankalpColors.Text)
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { onVote("model_a") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        Text("Pick Left", fontSize = 11.sp)
                    }
                }
            }
            Surface(color = SankalpColors.Bg, border = BorderStroke(1.dp, SankalpColors.BorderStrong), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(10.dp)) {
                    StatusBadge("Right · ${pair.right.latencyMs}ms", SankalpColors.Muted)
                    Spacer(Modifier.height(4.dp))
                    Text(pair.right.text, fontSize = 12.sp, lineHeight = 17.sp, color = SankalpColors.Text)
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { onVote("model_b") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        Text("Pick Right", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = SankalpColors.Surface),
        border = BorderStroke(1.dp, SankalpColors.Border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
private fun StatusBadge(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
