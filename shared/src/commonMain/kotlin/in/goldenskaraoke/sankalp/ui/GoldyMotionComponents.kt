package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.model.TrackRing
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Centerpiece hero combining:
 * - Reference Video 2: Stacked undulating cyan-indigo-coral-gold acoustic wave ribbons
 * - Reference Image 1: Breathing multi-halo pulsing core orb + concentric 8-Ring daily orbit
 * - Reference Video 1: Rolling tabular integer percentage counter
 */
@Composable
fun GoldyLivingOrbHero(
    ringXp: Map<String, Int>,
    streakDays: Int,
    isListening: Boolean,
    isLightMode: Boolean,
    onOrbTap: () -> Unit,
    modifier: Modifier = Modifier,
    centerHeadline: String? = null,
    centerSubtitle: String? = null
) {
    val avgPct = remember(ringXp) {
        if (ringXp.isEmpty()) 0 else (ringXp.values.sum() / 8).coerceIn(0, 100)
    }
    val rollingPct by animateIntAsState(
        targetValue = avgPct,
        animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
        label = "rollingPct"
    )
    val closedCount = remember(ringXp) { ringXp.values.count { it >= 100 } }

    val inf = rememberInfiniteTransition(label = "orbHero")
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(if (isListening) 1500 else 3600, easing = LinearEasing), RepeatMode.Restart),
        label = "wave"
    )
    val breath by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = if (isListening) 1.09f else 1.03f,
        animationSpec = infiniteRepeatable(tween(if (isListening) 650 else 2100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath"
    )
    val slowSpin by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(232.dp)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onOrbTap
            ),
        contentAlignment = Alignment.Center
    ) {
        // Layer 1: Undulating Acoustic Wave Ribbons (Reference Video 2)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val midY = size.height / 2f
            val ribbons = listOf(
                Triple(GoldyTokens.AuraCyan.copy(alpha = 0.34f), 22f, 0f),
                Triple(GoldyTokens.AuraIndigo.copy(alpha = 0.30f), 16f, 1.3f),
                Triple(GoldyTokens.AuraGold.copy(alpha = 0.25f), 12f, 2.5f),
                Triple(GoldyTokens.AuraCoral.copy(alpha = 0.22f), 18f, 3.8f)
            )
            ribbons.forEach { (color, ampDp, phaseOff) ->
                val amp = ampDp * (if (isListening) 1.45f else 0.9f)
                val path = Path()
                val step = 12f
                var x = 0f
                while (x <= size.width + step) {
                    val norm = x / size.width.coerceAtLeast(1f)
                    val env = sin(norm * PI).toFloat()
                    val y = midY + sin(norm * 2.4f * PI + wavePhase + phaseOff).toFloat() * amp * env
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += step
                }
                drawPath(path, color = color, style = Stroke(width = if (isListening) 3.2.dp.toPx() else 2.2.dp.toPx(), cap = StrokeCap.Round))
            }
        }

        // Layer 2: Multi-Halo Concentric 8-Ring Orbit around Breathing Orb
        Canvas(
            modifier = Modifier
                .size(216.dp)
                .graphicsLayer {
                    scaleX = breath
                    scaleY = breath
                }
        ) {
            val c = Offset(size.width / 2f, size.height / 2f)
            // Soft outer aura bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isListening) GoldyTokens.AuraCoral.copy(alpha = 0.32f) else GoldyTokens.AuraCyan.copy(alpha = 0.28f),
                        GoldyTokens.AuraIndigo.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = c,
                    radius = size.minDimension * 0.56f
                ),
                radius = size.minDimension * 0.56f,
                center = c
            )

            // 8 Equal Peer Concentric Rings (clear center core for text!)
            val outerR = size.minDimension * 0.48f
            val innerR = size.minDimension * 0.29f
            val band = (outerR - innerR) / 8f
            val strokeW = (band * 0.68f).coerceAtLeast(3.dp.toPx())
            val trackBg = if (isLightMode) Color(0x220F172A) else Color(0x28F8FAFC)
            TrackRing.ALL.forEachIndexed { idx, track ->
                val r = outerR - idx * band
                val tl = Offset(c.x - r, c.y - r)
                val sz = Size(r * 2f, r * 2f)
                drawArc(trackBg, -90f, 360f, false, tl, sz, style = Stroke(strokeW, cap = StrokeCap.Round))
                val xp = (ringXp[track.xpKey] ?: 0).coerceIn(0, 100)
                if (xp > 0) {
                    drawArc(Color(track.colorHex), -90f, 360f * (xp / 100f), false, tl, sz, style = Stroke(strokeW, cap = StrokeCap.Round))
                }
            }

            // Rotating inner spectral halo ring
            rotate(slowSpin, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(GoldyTokens.AuraCyan, GoldyTokens.AuraIndigo, GoldyTokens.AuraGold, GoldyTokens.AuraCyan)
                    ),
                    radius = innerR - 4.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }

        // Layer 3: Core Orb Readout (Tabular rolling % counter or custom headline)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerHeadline ?: "$rollingPct%",
                style = TextStyle(
                    fontSize = if (centerHeadline != null) 22.sp else 31.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                    color = if (isLightMode) GoldyTokens.PearlInk else GoldyTokens.TextPrimary
                )
            )
            Text(
                text = if (isListening) "Listening..." else (centerSubtitle ?: "$closedCount/8 Ready · ${streakDays}d"),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isListening) GoldyTokens.AuraCoral else if (isLightMode) GoldyTokens.PearlMuted else GoldyTokens.AuraCyan
            )
        }
    }
}

/**
 * Reference Video 1: 380ms circular iris reveal transition triggered whenever switching tabs or modes.
 */
@Composable
fun CircularIrisTransitionBox(
    transitionKey: Any,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(transitionKey) {
        progress.snapTo(0.22f)
        progress.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
    }
    val shape = remember(progress.value) {
        GenericShape { size, _ ->
            val maxR = hypot(size.width.toDouble(), size.height.toDouble()).toFloat()
            val curR = maxR * progress.value
            val cx = size.width / 2f
            val cy = size.height * 0.88f
            addOval(Rect(cx - curR, cy - curR, cx + curR, cy + curR))
        }
    }
    Box(
        modifier = modifier
            .clip(shape)
            .graphicsLayer { alpha = 0.7f + 0.3f * progress.value }
    ) {
        content()
    }
}

data class DockDestination(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Reference Image 1 + Reference Video 3:
 * Translucent dark charcoal floating pill bottom dock where the active tab smoothly expands
 * into a crisp white inner pill ([Icon] Label) paired beside a detached circular Mic FAB.
 */
@Composable
fun GoldyFloatingPillDock(
    destinations: List<DockDestination>,
    activeId: String,
    isRecordingMic: Boolean,
    onSelect: (String) -> Unit,
    onMicTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "micPulse")
    val micScale by inf.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecordingMic) 1.12f else 1.0f,
        animationSpec = infiniteRepeatable(tween(580, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "micScale"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(999.dp),
            color = GoldyTokens.FloatingDockBg,
            border = BorderStroke(1.dp, GoldyTokens.HairlineRimBrush)
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .animateContentSize(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEach { dest ->
                    val selected = dest.id == activeId
                    val pillBg by animateColorAsState(
                        if (selected) Color.White else Color.Transparent,
                        tween(240),
                        label = "pillBg"
                    )
                    val tint by animateColorAsState(
                        if (selected) GoldyTokens.ObsidianBg else GoldyTokens.TextMuted,
                        tween(240),
                        label = "tint"
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .clickable { onSelect(dest.id) }
                            .padding(horizontal = if (selected) 14.dp else 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = dest.label,
                            tint = tint,
                            modifier = Modifier.size(19.dp)
                        )
                        if (selected) {
                            Text(
                                text = dest.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Detached circular pulsing Mic Wake FAB (Reference Video 3)
        Box(
            modifier = Modifier
                .size(54.dp)
                .graphicsLayer {
                    scaleX = micScale
                    scaleY = micScale
                }
                .clip(CircleShape)
                .background(
                    if (isRecordingMic) Brush.linearGradient(listOf(GoldyTokens.AuraCoral, GoldyTokens.AuraGold))
                    else Brush.linearGradient(listOf(GoldyTokens.AuraCyan, GoldyTokens.AuraIndigo))
                )
                .clickable(onClick = onMicTap),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isRecordingMic) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = if (isRecordingMic) "Stop listening" else "Speak to Goldy",
                tint = GoldyTokens.ObsidianBg,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Reference Video 1 + Atlas Archetype 2:
 * Signature notched curved bottom action dock with top-center semicircular concave cutout
 * cradling a floating circular status/shield badge + animated triple-chevron >>> shimmer.
 */
@Composable
fun GoldyNotchedActionDock(
    title: String,
    subtitle: String,
    armed: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "chevShimmer")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val accentColor = if (armed) GoldyTokens.PrismEmerald else GoldyTokens.AuraCyan

    val density = LocalDensity.current
    Box(modifier = modifier.fillMaxWidth().height(104.dp), contentAlignment = Alignment.BottomCenter) {
        val notchedShape = remember(density) {
            with(density) {
                val r = 28.dp.toPx()
                val notchR = 25.dp.toPx()
                val topY = 20.dp.toPx()
                val padN = 10.dp.toPx()
                GenericShape { size, _ ->
                    val cx = size.width / 2f
                    moveTo(r, topY)
                    lineTo(cx - notchR - padN, topY)
                    cubicTo(cx - notchR, topY, cx - notchR, topY + notchR, cx, topY + notchR)
                    cubicTo(cx + notchR, topY + notchR, cx + notchR, topY, cx + notchR + padN, topY)
                    lineTo(size.width - r, topY)
                    arcTo(Rect(size.width - r * 2, topY, size.width, topY + r * 2), -90f, 90f, false)
                    lineTo(size.width, size.height - r)
                    arcTo(Rect(size.width - r * 2, size.height - r * 2, size.width, size.height), 0f, 90f, false)
                    lineTo(r, size.height)
                    arcTo(Rect(0f, size.height - r * 2, r * 2, size.height), 90f, 90f, false)
                    lineTo(0f, topY + r)
                    arcTo(Rect(0f, topY, r * 2, topY + r * 2), 180f, 90f, false)
                    close()
                }
            }
        }

        // Dock Surface
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(notchedShape)
                .background(if (armed) Color(0xD80A1F24) else GoldyTokens.SmokedGlassStrong)
                .border(1.dp, accentColor.copy(alpha = 0.55f), notchedShape)
                .clickable(onClick = onAction)
                .padding(start = 20.dp, end = 16.dp, top = 48.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
                Text(
                    title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldyTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = GoldyTokens.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (i in 0..2) {
                    val alpha = (1f - ((phase - i + 3f) % 3f) / 3f).coerceIn(0.25f, 1f)
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = accentColor.copy(alpha = alpha),
                        modifier = Modifier.size(20.dp).offset(x = (-6 * (2 - i)).dp)
                    )
                }
            }
        }

        // Cradled circular shield badge inside top-center semicircular notch
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(42.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(accentColor, GoldyTokens.AuraIndigo)))
                .clickable(onClick = onAction),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (armed) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                contentDescription = title,
                tint = GoldyTokens.ObsidianBg,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Reference Video 2: Sleek dark charcoal Bulbul audio playback waveform pill
 * ([Play/Stop Circle] |||||l||l|||l|| 0:06).
 */
@Composable
fun BulbulWaveformPill(
    label: String,
    isPlaying: Boolean,
    accentColor: Color = GoldyTokens.AuraCyan,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "bulbulWave")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
        label = "bWave"
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF10141F),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accentColor)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = label,
                    tint = GoldyTokens.ObsidianBg,
                    modifier = Modifier.size(18.dp)
                )
            }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val baseHeights = remember { listOf(8, 16, 12, 22, 14, 24, 10, 18, 26, 15, 20, 11, 24, 16, 9, 20, 13, 22, 12, 16, 8) }
                baseHeights.forEachIndexed { idx, base ->
                    val h = if (isPlaying) {
                        (6f + (base * 0.85f) * ((sin(phase + idx * 0.55f) + 1.1f) / 2.1f)).dp
                    } else {
                        (base * 0.62f).dp
                    }
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(h)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (idx % 3 == 0) accentColor else GoldyTokens.TextMuted.copy(alpha = 0.65f))
                    )
                }
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = GoldyTokens.TextMuted,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
    }
}

/**
 * Reference Video 3: Rotating 4-petal geometric thinking bloom spinner.
 */
@Composable
fun FourPetalThinkingSpinner(
    size: Dp = 26.dp,
    color: Color = GoldyTokens.AuraCyan,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "petalSpin")
    val angle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart),
        label = "angle"
    )
    Canvas(modifier = modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val petalR = this.size.minDimension * 0.22f
        val dist = this.size.minDimension * 0.24f
        rotate(angle, pivot = c) {
            drawCircle(color, petalR, Offset(c.x, c.y - dist))
            drawCircle(GoldyTokens.AuraIndigo, petalR, Offset(c.x + dist, c.y))
            drawCircle(GoldyTokens.AuraGold, petalR, Offset(c.x, c.y + dist))
            drawCircle(GoldyTokens.PrismEmerald, petalR, Offset(c.x - dist, c.y))
        }
    }
}

/**
 * Ambient 2.5dp (4.5dp active) shimmering gradient edge bar preview inside the app.
 */
@Composable
fun AmbientEdgeGlowBarPreview(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "edgePrev")
    val shift by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "shift"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(if (active) 4.5.dp else 2.5.dp)
    ) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(GoldyTokens.AuraCyan, GoldyTokens.AuraIndigo, GoldyTokens.AuraGold, GoldyTokens.AuraCyan),
                startX = -size.width * shift,
                endX = size.width * (2f - shift)
            )
        )
    }
}
