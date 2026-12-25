package `in`.goldenskaraoke.sankalp.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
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
import `in`.goldenskaraoke.sankalp.engine.FrameDeltaGate
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.TrackRing
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.workflow.AmbientWorkflowSpec
import `in`.goldenskaraoke.sankalp.workflow.Catalog1040
import `in`.goldenskaraoke.sankalp.workflow.ScreenArchetype
import `in`.goldenskaraoke.sankalp.workflow.TriggerKind
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkflowAtlasScreen(
    repo: SarvamSupabaseRepository,
    bridge: PlatformBridge,
    selectedLang: IndicLanguage,
    supabaseRegistryCount: Int,
    onLaunchOverlayCapsule: (String, String, String) -> Unit,
    onXpRefresh: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var trackFilter by remember { mutableIntStateOf(0) }
    var triggerFilter by remember { mutableStateOf<TriggerKind?>(null) }
    var activeSpec by remember { mutableStateOf<AmbientWorkflowSpec?>(null) }
    var liveOutput by remember { mutableStateOf<String?>(null) }
    var liveAudio by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var playingAudio by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val filtered = remember(query, trackFilter, triggerFilter) {
        Catalog1040.search(query, trackFilter, triggerFilter)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("1,040 Ambient Atlas", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                Text(
                    "Showing ${filtered.size} of ${Catalog1040.ALL.size} · DB synced: ${if (supabaseRegistryCount > 0) supabaseRegistryCount else 1040}",
                    fontSize = 11.sp,
                    color = GoldyTokens.TextMuted
                )
            }
            GoldyGlassBadge("8 × 130 Equal", GoldyTokens.AuraCyan)
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = GoldyTokens.AuraCyan) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, null, tint = GoldyTokens.TextMuted)
                    }
                }
            },
            placeholder = { Text("Search W-0001..W-1040, BookMyShow, OTP, PDF...", fontSize = 13.sp, color = GoldyTokens.TextSubtle) },
            singleLine = true,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = GoldyTokens.SmokedGlass,
                unfocusedContainerColor = GoldyTokens.SmokedGlass,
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
            FilterChip(
                selected = trackFilter == 0,
                onClick = { trackFilter = 0 },
                label = { Text("All (1,040)", fontSize = 11.sp) },
                shape = RoundedCornerShape(999.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = GoldyTokens.AuraCyan.copy(alpha = 0.22f),
                    selectedLabelColor = GoldyTokens.TextPrimary,
                    containerColor = GoldyTokens.SmokedGlass,
                    labelColor = GoldyTokens.TextMuted
                )
            )
            TrackRing.ALL.forEach { t ->
                val color = Color(t.colorHex)
                FilterChip(
                    selected = trackFilter == t.num,
                    onClick = { trackFilter = t.num },
                    label = { Text("0${t.num} ${t.shortName} (130)", fontSize = 11.sp) },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = color.copy(alpha = 0.24f),
                        selectedLabelColor = GoldyTokens.TextPrimary,
                        containerColor = GoldyTokens.SmokedGlass,
                        labelColor = GoldyTokens.TextMuted
                    )
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = triggerFilter == null,
                onClick = { triggerFilter = null },
                label = { Text("Any Trigger", fontSize = 10.sp) },
                shape = RoundedCornerShape(999.dp)
            )
            TriggerKind.entries.forEach { trig ->
                FilterChip(
                    selected = triggerFilter == trig,
                    onClick = { triggerFilter = if (triggerFilter == trig) null else trig },
                    label = { Text(trig.shortLabel, fontSize = 10.sp) },
                    shape = RoundedCornerShape(999.dp)
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            items(filtered, key = { it.id }) { spec ->
                val trackColor = Color(TrackRing.ALL[(spec.trackNum - 1).coerceIn(0, 7)].colorHex)
                SmokedGlassCard(
                    modifier = Modifier.clickable {
                        activeSpec = spec
                        liveOutput = null
                        liveAudio = null
                        playingAudio = false
                    },
                    cornerRadius = 22.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            GoldyGlassBadge(spec.id, trackColor)
                            GoldyGlassBadge(spec.trigger.shortLabel, GoldyTokens.AuraIndigo)
                        }
                        if (spec.requiresPrismNoul90) {
                            GoldyGlassBadge("noul>=0.90", GoldyTokens.AuraGold)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        spec.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GoldyTokens.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        spec.uxBehavior,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = GoldyTokens.TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${spec.targetContext} · ${spec.sarvamPipeline}",
                            fontSize = 11.sp,
                            color = GoldyTokens.PrismEmerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Preview", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.AuraCyan)
                    }
                }
            }
        }
    }

    activeSpec?.let { spec ->
        ModalBottomSheet(
            onDismissRequest = { activeSpec = null },
            containerColor = Color(0xFF0A0F1E),
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GoldyGlassBadge(spec.id, GoldyTokens.AuraCyan)
                        GoldyGlassBadge(spec.archetype.label, GoldyTokens.AuraIndigo)
                    }
                    if (spec.requiresPrismNoul90) {
                        GoldyGlassBadge("PAYMENT GUARD", GoldyTokens.AuraGold)
                    }
                }

                // Live Archetype Preview Card matching the 133-page Atlas
                when (spec.archetype) {
                    ScreenArchetype.PEARL_READER_HALO -> {
                        PearlSurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.MenuBook, null, tint = GoldyTokens.AuraCobalt, modifier = Modifier.size(18.dp))
                                Text(spec.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.PearlInk)
                            }
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                color = GoldyTokens.AuraCyan.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, GoldyTokens.AuraCyan)
                            ) {
                                Text(
                                    spec.uxBehavior,
                                    modifier = Modifier.padding(10.dp),
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = GoldyTokens.PearlInk
                                )
                            }
                        }
                    }
                    ScreenArchetype.CALL_SCREENING_RELAY -> {
                        SmokedGlassCard(borderBrush = GoldyTokens.AuraBrush) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier.size(32.dp).clip(CircleShape).background(GoldyTokens.PrismEmerald.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Rounded.Call, null, tint = GoldyTokens.PrismEmerald, modifier = Modifier.size(18.dp)) }
                                Column {
                                    Text(spec.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                                    Text("Courteous AI disclosure · Zero-OTP firewall", fontSize = 11.sp, color = GoldyTokens.PrismEmerald)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(spec.uxBehavior, fontSize = 12.sp, lineHeight = 18.sp, color = GoldyTokens.TextMuted)
                        }
                    }
                    ScreenArchetype.CAMERA_164DP_AR_LENS -> {
                        SmokedGlassCard(fillColor = Color(0xFF04060B)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.CameraAlt, null, tint = GoldyTokens.AuraCyan, modifier = Modifier.size(18.dp))
                                Text("164dp Shutter-Clear AR Bar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GoldyTokens.AuraCyan)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(spec.uxBehavior, fontSize = 12.sp, lineHeight = 18.sp, color = GoldyTokens.TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            AmbientEdgeGlowBarPreview(active = true)
                        }
                    }
                    else -> {
                        SapphireGlowBentoTile(
                            modifier = Modifier.fillMaxWidth(),
                            accentColor = if (spec.requiresPrismNoul90) GoldyTokens.AuraGold else GoldyTokens.AuraCyan
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        if (spec.requiresPrismNoul90) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                                        null,
                                        tint = if (spec.requiresPrismNoul90) GoldyTokens.AuraGold else GoldyTokens.AuraCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(spec.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GoldyTokens.TextPrimary)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(spec.uxBehavior, fontSize = 12.sp, lineHeight = 18.sp, color = GoldyTokens.TextMuted)
                                Spacer(Modifier.height(6.dp))
                                Text("Chain: ${spec.sarvamPipeline}", fontSize = 11.sp, color = GoldyTokens.PrismEmerald)
                            }
                        }
                    }
                }

                if (running) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FourPetalThinkingSpinner(size = 24.dp)
                        Text("Executing ${spec.id} via Supabase Vault + Sarvam...", fontSize = 12.sp, color = GoldyTokens.AuraCyan)
                    }
                }

                liveOutput?.let { out ->
                    SmokedGlassCard {
                        Text(out, fontSize = 13.sp, lineHeight = 20.sp, color = GoldyTokens.TextPrimary)
                        liveAudio?.let { wav ->
                            Spacer(Modifier.height(8.dp))
                            BulbulWaveformPill(
                                label = "Bulbul ${selectedLang.code}",
                                isPlaying = playingAudio,
                                onTogglePlay = {
                                    if (playingAudio) {
                                        bridge.stopAudio()
                                        playingAudio = false
                                    } else {
                                        bridge.playBase64Wav(wav)
                                        playingAudio = true
                                    }
                                }
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            running = true
                            scope.launch {
                                runCatching {
                                    val screen = "${spec.id} ${spec.title} | ${spec.targetContext} | ${spec.uxBehavior}"
                                    val hash = FrameDeltaGate.toHex(FrameDeltaGate.hashFromText("$screen|${selectedLang.code}"))
                                    repo.evaluateSkydiveFrame(
                                        screenText = screen,
                                        transcript = "Demonstrate workflow ${spec.id}: ${spec.title} concisely in ${selectedLang.englishName}.",
                                        locale = selectedLang.code,
                                        phash = hash,
                                        arenaBoost = false,
                                        trackHint = spec.trackNum,
                                        featureId = spec.id,
                                        wantTts = true
                                    )
                                }.onSuccess { res ->
                                    liveOutput = "${res.spokenText}\n\n${res.englishSummary}\nPrism noul=${res.prismNoulProb} · Score ${res.prismScore10}/10"
                                    liveAudio = res.audioBase64
                                    res.audioBase64?.let {
                                        bridge.playBase64Wav(it)
                                        playingAudio = true
                                    }
                                    onLaunchOverlayCapsule(
                                        "${spec.id} · ${if (res.isFinancialGuard) "PAYMENT_GUARD" else "LIVE"}",
                                        res.spokenText,
                                        if (res.isFinancialGuard) "payment_guard" else "ripple"
                                    )
                                    onXpRefresh()
                                }.onFailure { err ->
                                    liveOutput = "Live execution error: ${err.message}"
                                }
                                running = false
                            }
                        },
                        enabled = !running,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldyTokens.AuraCyan)
                    ) {
                        Icon(Icons.Rounded.Bolt, null, tint = GoldyTokens.ObsidianBg, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run Live", color = GoldyTokens.ObsidianBg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            onLaunchOverlayCapsule(spec.id, spec.uxBehavior, "reader")
                        },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, GoldyTokens.HairlineBright)
                    ) {
                        Text("HUD Preview", color = GoldyTokens.TextPrimary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
