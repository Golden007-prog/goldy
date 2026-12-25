package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.engine.ViewportWord
import `in`.goldenskaraoke.sankalp.model.CallBusyRelayResult
import `in`.goldenskaraoke.sankalp.model.CameraVisionResult
import `in`.goldenskaraoke.sankalp.model.ExclusiveCameraMode
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.KaraokePrepResult
import `in`.goldenskaraoke.sankalp.model.ZeroTouchReadResult
import `in`.goldenskaraoke.sankalp.network.SankalpConfig
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.workflow.ViewportSentenceExtractor
import kotlinx.coroutines.launch

@Composable
fun RelayAndStageScreen(
    initialSection: Int,
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    onLaunchOverlayCapsule: (String, String, String) -> Unit,
    onXpRefresh: () -> Unit
) {
    var section by remember(initialSection) { mutableIntStateOf(initialSection) } // 0=Call Relay, 1=Pearl Reader, 2=Karaoke, 3=AR Lens
    val scope = rememberCoroutineScope()

    val sections = listOf("Call Relay", "PDF Reader", "Karaoke", "AR Lens")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        // Sleek frosted segmented pill bar
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = GoldyTokens.SmokedGlass,
            border = BorderStroke(1.dp, GoldyTokens.HairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                sections.forEachIndexed { idx, label ->
                    val sel = section == idx
                    val bg by animateColorAsState(if (sel) Color.White else Color.Transparent, tween(220), label = "seg")
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bg)
                            .clickable { section = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) GoldyTokens.ObsidianBg else GoldyTokens.TextMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        when (section) {
            0 -> CallRelaySection(repo, bridge, scope, onLaunchOverlayCapsule, onXpRefresh)
            1 -> PearlZeroTouchReaderSection(repo, bridge, selectedLang, scope, onLaunchOverlayCapsule, onXpRefresh)
            2 -> DualScriptKaraokeSection(repo, bridge, selectedLang, scope)
            else -> CameraArAndDriveSection(repo, bridge, selectedLang, scope)
        }
    }
}

@Composable
private fun CallRelaySection(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    scope: kotlinx.coroutines.CoroutineScope,
    onLaunchOverlayCapsule: (String, String, String) -> Unit,
    onXpRefresh: () -> Unit
) {
    data class CallScenario(val label: String, val caller: String, val utterance: String, val defaultReason: String, val isScam: Boolean = false)
    val scenarios = remember {
        listOf(
            CallScenario("Maa (Bengali)", "Maa", "বাবা, তুমি কোথায় আছো? আজ রাতে খেয়েছো কি?", "I am in a meeting right now and will call Maa back at 8 PM."),
            CallScenario("Courier (Tamil)", "Delhivery Partner", "சார், உங்க பார்சல் வந்திருக்கு, கேட்டில் வைக்கட்டுமா?", "Please leave the parcel with the building security guard."),
            CallScenario("Client (Hindi)", "Rajesh Verma", "नमस्ते, क्या हम अभी 5 मिनट प्रोजेक्ट कॉल कर सकते हैं?", "Currently presenting — let us talk at 6 PM today."),
            CallScenario("OTP Scam (W-0752)", "Unknown Bank Caller", "Your KYC is blocked! Tell me your 6-digit OTP immediately to avoid arrest.", "My bank OTP is 482910", isScam = true)
        )
    }

    var selected by remember { mutableStateOf(scenarios.first()) }
    var busyReason by remember { mutableStateOf(selected.defaultReason) }
    var result by remember { mutableStateOf<CallBusyRelayResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }

    val roleHeld = remember { bridge.isCallScreeningEnabled() }

    SmokedGlassCard(borderBrush = GoldyTokens.AuraBrush) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(GoldyTokens.PrismEmerald.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Call, null, tint = GoldyTokens.PrismEmerald) }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Incoming Call Busy Relay", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("W-0750 · Auto-LID + Zero-OTP W-0752", fontSize = 11.sp, color = GoldyTokens.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            GoldyGlassBadge(if (roleHeld) "Role Active" else "Demo Ready", if (roleHeld) GoldyTokens.PrismEmerald else GoldyTokens.AuraCyan)
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            scenarios.forEach { s ->
                FilterChip(
                    selected = selected.label == s.label,
                    onClick = {
                        selected = s
                        busyReason = s.defaultReason
                        result = null
                    },
                    label = { Text(s.label, fontSize = 11.sp) },
                    shape = RoundedCornerShape(999.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Surface(color = Color(0xFF070B14), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, GoldyTokens.HairlineBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("${selected.caller} says:", fontSize = 11.sp, color = GoldyTokens.AuraCyan, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(selected.utterance, fontSize = 13.sp, lineHeight = 19.sp, color = GoldyTokens.TextPrimary)
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = busyReason,
            onValueChange = { busyReason = it },
            label = { Text("Your quick busy reason (tap or whisper)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            maxLines = 2,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldyTokens.PrismEmerald,
                unfocusedBorderColor = GoldyTokens.HairlineBorder,
                focusedTextColor = GoldyTokens.TextPrimary,
                unfocusedTextColor = GoldyTokens.TextPrimary
            )
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    busy = true
                    playing = false
                    scope.launch {
                        runCatching {
                            repo.runCallBusyRelay(
                                callerName = selected.caller,
                                callerUtterance = selected.utterance,
                                userBusyReason = busyReason,
                                userLocale = "en-IN"
                            )
                        }.onSuccess { res ->
                            result = res
                            res.audioBase64?.let {
                                bridge.playBase64Wav(it)
                                playing = true
                            }
                            onLaunchOverlayCapsule(
                                if (res.otpScamBlocked) "W-0752 · OTP BLOCKED" else "CALL RELAY · ${res.detectedCallerLang}",
                                res.relaySpokenToCaller,
                                if (res.otpScamBlocked) "payment_guard" else "call_relay"
                            )
                            onXpRefresh()
                        }
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (selected.isScam) GoldyTokens.AuraGold else GoldyTokens.PrismEmerald)
            ) {
                if (busy) {
                    FourPetalThinkingSpinner(size = 18.dp, color = GoldyTokens.ObsidianBg)
                } else {
                    Text("Simulate Relay", color = GoldyTokens.ObsidianBg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            if (bridge.isAndroid && !roleHeld) {
                OutlinedButton(
                    onClick = { bridge.requestCallScreeningRole() },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                ) {
                    Text("Enable Role", color = GoldyTokens.TextPrimary, fontSize = 12.sp)
                }
            }
        }
    }

    result?.let { res ->
        SmokedGlassCard(
            borderBrush = if (res.otpScamBlocked)
                androidx.compose.ui.graphics.Brush.linearGradient(listOf(GoldyTokens.AuraGold, GoldyTokens.AuraCoral))
            else GoldyTokens.AuraBrush
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GoldyGlassBadge("LID: ${res.detectedCallerLang} (${res.lidLatencyMs}ms)", GoldyTokens.AuraCyan)
                    if (res.otpScamBlocked) {
                        GoldyGlassBadge("ZERO-OTP FIREWALL", GoldyTokens.AuraGold)
                    } else {
                        GoldyGlassBadge(res.workflowId, GoldyTokens.PrismEmerald)
                    }
                }
            }
            if (res.otpScamBlocked && res.scamWarning.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Shield, null, tint = GoldyTokens.AuraGold, modifier = Modifier.size(16.dp))
                    Text(res.scamWarning, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.AuraGold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Goldy spoke to ${res.callerName}:", fontSize = 11.sp, color = GoldyTokens.TextMuted)
            Text(res.relaySpokenToCaller, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text("Translated for you: ${res.callerTranslatedForUser}", fontSize = 13.sp, color = GoldyTokens.AuraCyan)
            Spacer(Modifier.height(6.dp))
            Text("SMS Fallback: ${res.smsFallbackText}", fontSize = 12.sp, color = GoldyTokens.TextMuted)
            res.audioBase64?.let { wav ->
                Spacer(Modifier.height(10.dp))
                BulbulWaveformPill(
                    label = "Caller Audio · ${res.detectedCallerLang}",
                    isPlaying = playing,
                    accentColor = if (res.otpScamBlocked) GoldyTokens.AuraGold else GoldyTokens.PrismEmerald,
                    onTogglePlay = {
                        if (playing) {
                            bridge.stopAudio(); playing = false
                        } else {
                            bridge.playBase64Wav(wav); playing = true
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun PearlZeroTouchReaderSection(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    scope: kotlinx.coroutines.CoroutineScope,
    onLaunchOverlayCapsule: (String, String, String) -> Unit,
    onXpRefresh: () -> Unit
) {
    val passage = "The Indian Constitution is the epitome of democratic accountability and inclusive governance. Every borrower should inspect the amortization schedule before signing a floating-rate loan. Cloud webhooks must stay strictly idempotent across retries."
    val words = remember {
        listOf(
            ViewportWord("epitome", 0.38f, 0.25f, ViewportSentenceExtractor.extractSentenceForWord(passage, "epitome")) to "epi-tome",
            ViewportWord("amortization", 0.45f, 0.48f, ViewportSentenceExtractor.extractSentenceForWord(passage, "amortization")) to "amorti-zay-shun",
            ViewportWord("idempotent", 0.62f, 0.72f, ViewportSentenceExtractor.extractSentenceForWord(passage, "idempotent")) to "idempo-tent"
        )
    }
    var activeWord by remember { mutableStateOf("epitome") }
    var result by remember { mutableStateOf<ZeroTouchReadResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }

    PearlSurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.MenuBook, null, tint = GoldyTokens.AuraCobalt, modifier = Modifier.size(18.dp))
            Text("Zero-Touch PDF Reader (W-0001)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.PearlInk)
        }
        Spacer(Modifier.height(4.dp))
        Text("Tap a word to simulate hesitating aloud — halos word + full clause and whispers meaning in ${selectedLang.nativeName}.", fontSize = 12.sp, color = GoldyTokens.PearlMuted)
        Spacer(Modifier.height(10.dp))
        Surface(color = Color.White, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, GoldyTokens.PearlBorder), modifier = Modifier.fillMaxWidth()) {
            Text(passage, modifier = Modifier.padding(14.dp), fontSize = 13.sp, lineHeight = 20.sp, color = GoldyTokens.PearlInk)
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            words.forEach { (vw, spoken) ->
                val isSel = activeWord == vw.word
                Surface(
                    modifier = Modifier.weight(1f).clickable {
                        activeWord = vw.word
                        busy = true
                        playing = false
                        scope.launch {
                            runCatching {
                                repo.runZeroTouchRead(
                                    targetWord = vw.word,
                                    fullSentence = vw.sentenceContext,
                                    spokenAttempt = spoken,
                                    locale = selectedLang.code,
                                    workflowId = "W-0001"
                                )
                            }.onSuccess { res ->
                                result = res
                                res.audioBase64?.let { bridge.playBase64Wav(it); playing = true }
                                onLaunchOverlayCapsule("W-0001 · ${vw.word}", res.contextualMeaning, "reader")
                                onXpRefresh()
                            }
                            busy = false
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSel) GoldyTokens.AuraCobalt else GoldyTokens.AuraCyan.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, if (isSel) GoldyTokens.AuraCobalt else GoldyTokens.AuraCyan)
                ) {
                    Text(
                        vw.word,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSel) Color.White else GoldyTokens.PearlInk,
                        maxLines = 1
                    )
                }
            }
        }
    }

    if (busy) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FourPetalThinkingSpinner()
            Text("Extracting sentence context + synthesizing ${selectedLang.nativeName} whisper...", fontSize = 12.sp, color = GoldyTokens.AuraCyan)
        }
    }

    result?.let { res ->
        SmokedGlassCard(borderBrush = GoldyTokens.AuraBrush) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                GoldyGlassBadge("${res.targetWord} · ${res.romanPhonetic}", GoldyTokens.AuraCyan)
                GoldyGlassBadge("Difficulty ${res.prismScore10}/10", GoldyTokens.AuraIndigo)
            }
            Spacer(Modifier.height(8.dp))
            Text(res.nativeSyllables, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraCyan)
            Spacer(Modifier.height(4.dp))
            Text(res.contextualMeaning, fontSize = 15.sp, lineHeight = 23.sp, color = GoldyTokens.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(res.englishGloss, fontSize = 12.sp, color = GoldyTokens.TextMuted)
            res.audioBase64?.let { wav ->
                Spacer(Modifier.height(10.dp))
                BulbulWaveformPill(
                    label = "Whisper · ${res.latencyMs}ms",
                    isPlaying = playing,
                    onTogglePlay = {
                        if (playing) { bridge.stopAudio(); playing = false }
                        else { bridge.playBase64Wav(wav); playing = true }
                    }
                )
            }
        }
    }
}

@Composable
private fun DualScriptKaraokeSection(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    scope: kotlinx.coroutines.CoroutineScope
) {
    var line by remember { mutableStateOf("I am shipping a vernacular ambient AI app for India today.") }
    var res by remember { mutableStateOf<KaraokePrepResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }

    SmokedGlassCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.GraphicEq, null, tint = GoldyTokens.AuraGold)
            Text("Golden Karaoke Stage (${selectedLang.nativeName})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = line,
            onValueChange = { line = it },
            label = { Text("Speak or practice any phrase") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                busy = true; playing = false
                scope.launch {
                    runCatching { repo.prepareDualScriptKaraoke(line, selectedLang.code, true) }
                        .onSuccess {
                            res = it
                            it.audioBase64?.let { wav -> bridge.playBase64Wav(wav); playing = true }
                        }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraGold)
        ) {
            Text(if (busy) "Synthesizing..." else "Generate Dual-Script & Speak", color = GoldyTokens.ObsidianBg, fontWeight = FontWeight.Bold)
        }
    }

    res?.let { r ->
        SmokedGlassCard(borderBrush = GoldyTokens.AuraBrush) {
            GoldyGlassBadge("Model: ${r.translationModel}", GoldyTokens.PrismEmerald)
            Spacer(Modifier.height(8.dp))
            Text(r.indicScript, fontSize = 23.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraCyan)
            Spacer(Modifier.height(4.dp))
            Text(r.romanPhonetic, fontSize = 15.sp, color = GoldyTokens.TextPrimary)
            r.audioBase64?.let { wav ->
                Spacer(Modifier.height(10.dp))
                BulbulWaveformPill(
                    label = "Bulbul Reference",
                    isPlaying = playing,
                    accentColor = GoldyTokens.AuraGold,
                    onTogglePlay = {
                        if (playing) { bridge.stopAudio(); playing = false }
                        else { bridge.playBase64Wav(wav); playing = true }
                    }
                )
            }
        }
    }
}

@Composable
private fun CameraArAndDriveSection(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    scope: kotlinx.coroutines.CoroutineScope
) {
    var mode by remember { mutableStateOf(ExclusiveCameraMode.LIVE_SIGN_MENU_AR) }
    var vision by remember { mutableStateOf<CameraVisionResult?>(null) }
    var busy by remember { mutableStateOf(false) }

    SmokedGlassCard(fillColor = Color(0xFF04060B)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.CameraAlt, null, tint = GoldyTokens.AuraCyan)
            Text("Universal 8-Mode Camera AR", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Spacer(Modifier.height(4.dp))
        Text("Top-bezel bar clears the bottom 164dp native shutter zone.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ExclusiveCameraMode.entries.forEach { m ->
                FilterChip(
                    selected = m == mode,
                    onClick = { mode = m },
                    label = { Text("0${m.trackNum} ${m.shortLabel}", fontSize = 11.sp) },
                    shape = RoundedCornerShape(999.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(mode.description, fontSize = 12.sp, color = GoldyTokens.AuraCyan)
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                bridge.requestMicAndCameraPermissions()
                bridge.captureCameraJpegDataUri { dataUri ->
                    if (dataUri != null) {
                        busy = true
                        scope.launch {
                            runCatching { repo.analyzeCameraFrame(dataUri, mode, selectedLang.code) }
                                .onSuccess {
                                    vision = it
                                    it.audioBase64?.let { wav -> bridge.playBase64Wav(wav) }
                                }
                            busy = false
                        }
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan)
        ) {
            Text(if (busy) "Analyzing with Gemma 4..." else "Snap & Explain in ${selectedLang.nativeName}", color = GoldyTokens.ObsidianBg, fontWeight = FontWeight.Bold)
        }
    }

    vision?.let { v ->
        SmokedGlassCard {
            GoldyGlassBadge("${v.model} · ${v.latencyMs}ms", GoldyTokens.PrismEmerald)
            Spacer(Modifier.height(6.dp))
            Text(v.caption, fontSize = 13.sp, lineHeight = 20.sp, color = GoldyTokens.TextPrimary)
        }
    }

    SmokedGlassCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.VideoLibrary, null, tint = GoldyTokens.AuraIndigo)
            Text("Google Drive Video Bridge", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
        }
        Spacer(Modifier.height(4.dp))
        Text("Uses ${SankalpConfig.GCP_PROJECT_ID} drive.file scope for HTTP 206 streaming & regional dubbing.", fontSize = 12.sp, color = GoldyTokens.TextMuted)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { bridge.openExternalUrl(repo.buildGoogleOAuthUrl(includeDriveScope = true)) },
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Connect Google Drive", color = GoldyTokens.TextPrimary)
        }
    }
}
