package `in`.goldenskaraoke.sankalp.ui

import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Goldy v5.0.0 — Kinetic Monochrome Motion Graphics Library.
 * - GoldyLivingOrbHero: 60-tick counter-rotating Vernier precision dial + 3 harmonic monochrome waves
 *   + graduated concentric monochrome arcs + tabular numerals (`tnum`).
 * - GoldyFloatingPillDock: Spring-morphing inverted monochrome pill dock + sonar-pulse Mic FAB.
 * - GoldyNotchedActionDock: Precision notched bottom dock with shimmer monochrome chevrons.
 * - MonochromeBreathingHalo: Interactive 4-4-4 calm breathing & eye-rest kinetic ring.
 * - BulbulWaveformPill, FourPetalThinkingSpinner, AmbientEdgeGlowBarPreview: Full Black/White aware.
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
    val p = LocalGoldyPalette.current
    val avgPct = remember(ringXp) {
        if (ringXp.isEmpty()) 0 else (ringXp.values.sum() / 8).coerceIn(0, 100)
    }
    val rollingPct by animateIntAsState(
        targetValue = avgPct,
        animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
        label = "rollingPct"
    )
    val closedCount = remember(ringXp) { ringXp.values.count { it >= 100 } }

    val inf = rememberInfiniteTransition(label = "monochromeOrb")
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(if (isListening) 1250 else 3800, easing = LinearEasing), RepeatMode.Restart),
        label = "wave"
    )
    val breath by inf.animateFloat(
        initialValue = 0.96f,
        targetValue = if (isListening) 1.07f else 1.02f,
        animationSpec = infiniteRepeatable(tween(if (isListening) 620 else 2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath"
    )
    val outerDialSpin by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (isListening) 9000 else 36000, easing = LinearEasing), RepeatMode.Restart),
        label = "outerDial"
    )
    val innerSpin by inf.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(if (isListening) 6500 else 22000, easing = LinearEasing), RepeatMode.Restart),
        label = "innerSpin"
    )

    val activeInk = if (isListening) p.danger else p.ink

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(236.dp)
            .semantics { stateDescription = "$closedCount of 8 daily goals complete" }
            .goldyClick(onOrbTap),
        contentAlignment = Alignment.Center
    ) {
        // Layer 1: 3 Minimalist Harmonic Monochrome Waveform Threads
        val path = remember { Path() }
        val density = LocalDensity.current
        val waveStroke = remember(isListening, density) {
            with(density) { Stroke(if (isListening) 1.6.dp.toPx() else 1.dp.toPx(), cap = StrokeCap.Round) }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val midY = size.height / 2f
            val level = VoiceLevel.amplitude
            for (i in 0..2) {
                val color = (if (i == 1) p.muted else activeInk).copy(alpha = (if (isListening) 0.56f else 0.34f) - i * 0.1f)
                val amp = (10f - 2.5f * i) * this.density * ((if (isListening) 0.85f else 0.34f) + 2.6f * level)
                val phaseOff = i * 1.72f
                path.reset()
                val step = 10f
                var x = 0f
                while (x <= size.width + step) {
                    val norm = x / size.width.coerceAtLeast(1f)
                    val envelope = sin(norm * PI).toFloat()
                    val y = midY + sin(norm * 2.6f * PI + wavePhase + phaseOff).toFloat() * amp * envelope
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += step
                }
                drawPath(
                    path = path,
                    color = color,
                    style = waveStroke
                )
            }
        }

        val arcStroke = remember(density) { with(density) { Stroke(1.5.dp.toPx(), cap = StrokeCap.Round) } }
        val sweep = remember(activeInk) {
            Brush.sweepGradient(listOf(activeInk.copy(alpha = 0.7f), Color.Transparent, activeInk.copy(alpha = 0.3f), Color.Transparent))
        }
        // Layer 2: Precision 60-Tick Vernier Dial + Graduated Concentric Monochrome Arcs
        Canvas(
            modifier = Modifier
                .size(216.dp)
                .graphicsLayer {
                    scaleX = breath
                    scaleY = breath
                }
        ) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val dialR = size.minDimension * 0.495f

            // Subtle ambient monochrome disc backing behind dial core
            drawCircle(
                color = p.surface,
                radius = size.minDimension * 0.31f,
                center = c
            )

            // Outer 60-tick counter-rotating Vernier scale
            rotate(outerDialSpin, pivot = c) {
                for (i in 0 until 60) {
                    val major = i % 5 == 0
                    val rad = (i * 6.0) * PI / 180.0
                    val len = if (major) 7.dp.toPx() else 3.5.dp.toPx()
                    val start = Offset(
                        c.x + (dialR - len) * cos(rad).toFloat(),
                        c.y + (dialR - len) * sin(rad).toFloat()
                    )
                    val end = Offset(
                        c.x + dialR * cos(rad).toFloat(),
                        c.y + dialR * sin(rad).toFloat()
                    )
                    drawLine(
                        color = activeInk.copy(alpha = if (major) 0.58f else 0.18f),
                        start = start,
                        end = end,
                        strokeWidth = if (major) 1.5.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Concentric monochrome arc tracks (one arc per persisted metric)
            val outerR = size.minDimension * 0.435f
            val innerR = size.minDimension * 0.32f
            val gap = (outerR - innerR) / 7f
            val trackBg = p.border
            for (idx in 0 until 8) {
                val r = outerR - idx * gap
                val tl = Offset(c.x - r, c.y - r)
                val sz = Size(r * 2f, r * 2f)
                val avg = (ringXp[TrackRing.ALL[idx].xpKey] ?: 0).coerceIn(0, 100).toFloat()
                drawArc(trackBg, -90f, 360f, false, tl, sz, style = arcStroke)
                if (avg > 0f) {
                    val alpha = (1.0f - idx * 0.08f).coerceAtLeast(0.35f)
                    drawArc(
                        activeInk.copy(alpha = alpha),
                        -90f,
                        360f * (avg / 100f),
                        false,
                        tl,
                        sz,
                        style = arcStroke
                    )
                }
            }

            // Inner opposite-rotating hairline orbital ring with cardinal dot marker
            rotate(innerSpin, pivot = c) {
                val orbR = size.minDimension * 0.285f
                drawCircle(
                    brush = sweep,
                    radius = orbR,
                    center = c,
                    style = Stroke(width = 1.4.dp.toPx())
                )
                drawCircle(
                    color = activeInk,
                    radius = 3.dp.toPx(),
                    center = Offset(c.x, c.y - orbR)
                )
            }
        }

        // Layer 3: Crisp High-Contrast Core Typography
        Column(Modifier.widthIn(max = 114.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                text = centerHeadline ?: "$rollingPct%",
                style = TextStyle(
                    fontSize = if (centerHeadline != null) 21.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    fontFeatureSettings = "tnum",
                    color = p.text
                )
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = centerSubtitle ?: "$closedCount/8 ready · ${streakDays}d",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isListening) p.danger else p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Interactive Kinetic 4-4-4 Box-Breathing & Eye-Rest Halo (Monochrome Minimalist Motion).
 */
@Composable
fun MonochromeBreathingHalo(modifier: Modifier = Modifier) {
    val p = LocalGoldyPalette.current
    var running by remember { mutableStateOf(false) }
    var phaseIdx by remember { mutableIntStateOf(0) } // 0=Inhale, 1=Hold, 2=Exhale, 3=Hold
    var secsLeft by remember { mutableIntStateOf(4) }
    var cyclesDone by remember { mutableIntStateOf(0) }

    val labels = remember { listOf("Inhale", "Hold", "Exhale", "Rest") }
    LaunchedEffect(running) {
        if (!running) {
            phaseIdx = 0
            secsLeft = 4
            return@LaunchedEffect
        }
        while (running) {
            for (sec in 4 downTo 1) {
                secsLeft = sec
                delay(1000L)
            }
            phaseIdx = (phaseIdx + 1) % 4
            if (phaseIdx == 0) {
                cyclesDone += 1
                if (cyclesDone == 4) running = false
            }
        }
    }

    val targetScale = when {
        !running -> 0.82f
        phaseIdx == 0 || phaseIdx == 1 -> 1.0f
        else -> 0.78f
    }
    val ringScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = if (running) 3400 else 500, easing = FastOutSlowInEasing),
        label = "breathHalo"
    )

    SmokedGlassCard(cornerRadius = 22.dp, emphasized = running) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Calm Breathing (4-4-4-4)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                Text("Four rounds · 64 seconds", fontSize = 12.sp, color = p.muted)
            }
            GoldyGlassBadge("$cyclesDone cycles")
        }
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(144.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension * 0.48f
                drawCircle(p.border, radius = maxR, center = c, style = Stroke(1.dp.toPx()))
                drawCircle(
                    color = p.ink.copy(alpha = 0.08f),
                    radius = maxR * ringScale,
                    center = c
                )
                drawCircle(
                    color = p.ink.copy(alpha = 0.30f),
                    radius = maxR * (ringScale * 0.86f).coerceAtLeast(0.2f),
                    center = c,
                    style = Stroke(1.5.dp.toPx())
                )
                drawCircle(
                    color = p.ink,
                    radius = maxR * (ringScale * 0.75f).coerceAtLeast(0.60f),
                    center = c,
                    style = Stroke(2.2.dp.toPx())
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (running) labels[phaseIdx] else "Ready",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text
                )
                Text(
                    if (running) "${secsLeft}s" else "4s rhythm",
                    style = TextStyle(fontSize = 12.sp, fontFeatureSettings = "tnum", color = p.muted)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                if (!running) cyclesDone = 0
                running = !running
            },
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk)
        ) {
            Text(if (running) "Stop breathing exercise" else "Start breathing exercise", fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * 320ms smooth circular iris reveal when switching tabs or monochrome modes.
 */
@Composable
fun CircularIrisTransitionBox(
    transitionKey: Any,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(1f) }
    val scale = androidx.compose.runtime.rememberCoroutineScope().coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor ?: 1f
    LaunchedEffect(transitionKey, scale) {
        if (scale == 0f) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0.28f)
        progress.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
    }
    val reveal = remember { Path() }
    Box(modifier.drawWithContent {
        val fraction = progress.value
        if (fraction >= 1f) drawContent() else {
            val radius = hypot(size.width * 0.5f, size.height * 0.88f) * fraction
            val cx = size.width * 0.5f
            val cy = size.height * 0.88f
            reveal.reset()
            reveal.addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius))
            clipPath(reveal) { this@drawWithContent.drawContent() }
        }
    }) { content() }
}

data class DockDestination(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Minimalist Monochrome Floating Pill Dock + Sonar-Pulse Detached Mic FAB.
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
    val p = LocalGoldyPalette.current
    val inf = rememberInfiniteTransition(label = "sonarMic")
    val micScale by inf.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecordingMic) 1.09f else 1.0f,
        animationSpec = infiniteRepeatable(tween(560, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "micScale"
    )
    val sonar by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "sonar"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(999.dp),
            color = p.dockBg,
            border = BorderStroke(1.dp, p.border)
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEach { dest ->
                    val selected = dest.id == activeId
                    val pillBg by animateColorAsState(
                        if (selected) p.ink else Color.Transparent,
                        tween(220),
                        label = "pillBg"
                    )
                    val tint by animateColorAsState(
                        if (selected) p.onInk else p.muted,
                        tween(220),
                        label = "tint"
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .sizeIn(minHeight = 44.dp, minWidth = 44.dp)
                            .goldyClick { onSelect(dest.id) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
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

        // Detached circular Sonar-Pulse Monochrome Mic FAB
        Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            if (isRecordingMic) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r1 = 24.dp.toPx() + 18.dp.toPx() * sonar
                    val r2 = 24.dp.toPx() + 18.dp.toPx() * ((sonar + 0.5f) % 1f)
                    drawCircle(p.danger.copy(alpha = (1f - sonar) * 0.55f), r1, c, style = Stroke(2.dp.toPx()))
                    drawCircle(p.danger.copy(alpha = (1f - ((sonar + 0.5f) % 1f)) * 0.45f), r2, c, style = Stroke(1.5.dp.toPx()))
                }
            }
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .graphicsLayer {
                        scaleX = micScale
                        scaleY = micScale
                    }
                    .clip(CircleShape)
                    .background(if (isRecordingMic) p.danger else p.ink)
                    .goldyClick(onClick = onMicTap),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isRecordingMic) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (isRecordingMic) "Stop listening" else "Speak to Goldy",
                    tint = if (isRecordingMic) Color.White else p.onInk,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
    }
}

/**
 * Monochrome Precision Notched Bottom Action Dock with animated shimmer chevrons.
 */
@Composable
fun GoldyNotchedActionDock(
    title: String,
    subtitle: String,
    armed: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGoldyPalette.current
    val inf = rememberInfiniteTransition(label = "chevShimmer")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val badgeBg = if (armed) p.live else p.ink
    val badgeFg = if (armed) Color.White else p.onInk
    val borderColor = if (armed) p.live.copy(alpha = 0.6f) else p.border

    val density = LocalDensity.current
    Box(modifier = modifier.fillMaxWidth().height(104.dp), contentAlignment = Alignment.BottomCenter) {
        val notchedShape = remember(density) {
            with(density) {
                val r = 24.dp.toPx()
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(notchedShape)
                .background(p.surface)
                .border(1.dp, borderColor, notchedShape)
                .goldyClick(onClick = onAction)
                .padding(start = 20.dp, end = 16.dp, top = 48.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
                Text(
                    title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (i in 0..2) {
                    val alpha = (1f - ((phase - i + 3f) % 3f) / 3f).coerceIn(0.22f, 1f)
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = (if (armed) p.live else p.ink).copy(alpha = alpha),
                        modifier = Modifier.size(20.dp).offset(x = (-6 * (2 - i)).dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(42.dp)
                .clip(CircleShape)
                .background(badgeBg)
                .border(1.dp, borderColor, CircleShape)
                .goldyClick(onClick = onAction),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (armed) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                contentDescription = title,
                tint = badgeFg,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

/**
 * Monochrome audio waveform playback pill.
 */
@Composable
fun BulbulWaveformPill(
    label: String,
    isPlaying: Boolean,
    accentColor: Color? = null,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGoldyPalette.current
    val resolvedAccent = if (accentColor == GoldyTokens.PrismEmerald) p.live else p.ink
    val resolvedIconTint = if (accentColor == GoldyTokens.PrismEmerald) Color.White else p.onInk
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
        color = p.surfaceSubtle,
        border = BorderStroke(1.dp, p.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(resolvedAccent)
                    .goldyClick(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = label,
                    tint = resolvedIconTint,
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
                        (base * 0.58f).dp
                    }
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(h)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (idx % 3 == 0) resolvedAccent else p.muted.copy(alpha = 0.55f))
                    )
                }
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.muted,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
    }
}

/**
 * Geometric monochrome 4-dot rotating thinking bloom spinner.
 */
@Composable
fun FourPetalThinkingSpinner(
    size: Dp = 24.dp,
    color: Color? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalGoldyPalette.current
    val resolved = color ?: p.ink
    val inf = rememberInfiniteTransition(label = "monoSpin")
    val angle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "angle"
    )
    Canvas(modifier = modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val petalR = this.size.minDimension * 0.19f
        val dist = this.size.minDimension * 0.25f
        rotate(angle, pivot = c) {
            drawCircle(resolved, petalR, Offset(c.x, c.y - dist))
            drawCircle(resolved.copy(alpha = 0.68f), petalR, Offset(c.x + dist, c.y))
            drawCircle(resolved.copy(alpha = 0.42f), petalR, Offset(c.x, c.y + dist))
            drawCircle(resolved.copy(alpha = 0.22f), petalR, Offset(c.x - dist, c.y))
        }
    }
}

/**
 * Crisp monochrome specular bottom edge progress bar (2dp dormant, 3.5dp active).
 */
@Composable
fun AmbientEdgeGlowBarPreview(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val p = LocalGoldyPalette.current
    if (!active) return
    val inf = rememberInfiniteTransition(label = "monoEdge")
    val shift by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "shift"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(if (active) 3.5.dp else 2.dp)
    ) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(p.border, p.ink, p.muted, p.border),
                startX = -size.width * shift,
                endX = size.width * (2f - shift)
            )
        )
    }
}

/** Foreground equivalent of the system overlay. It takes layout space above the dock. */
@Composable
internal fun VoiceStatusPill(visible: Boolean) {
    if (!visible) return
    val message = VoiceLevel.capsule.collectAsState().value ?: return
    val p = LocalGoldyPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).goldyClick { VoiceLevel.capsule.value = null },
        shape = RoundedCornerShape(22.dp), color = p.surface, border = BorderStroke(1.dp, p.border)
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (message.listening) message.title else message.detail.ifBlank { message.title },
                modifier = Modifier.weight(1f), color = if (message.listening) p.live else p.text,
                fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (message.listening) {
                val phase by rememberInfiniteTransition(label = "meter").animateFloat(
                    0f, 2f * PI.toFloat(), infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "level")
                Canvas(Modifier.width(48.dp).height(18.dp)) {
                    val level = VoiceLevel.amplitude
                    repeat(8) { i ->
                        val x = size.width * (i + 0.5f) / 8f
                        val h = size.height * (0.08f + level * (0.28f + 0.13f * sin(phase + i * 0.85f)))
                        drawLine(p.live, Offset(x, center.y - h), Offset(x, center.y + h), 2.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
        }
    }
}
