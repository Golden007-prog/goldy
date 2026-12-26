package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.model.AssistantChatResult
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable
internal fun SkydiveHeader(
    name: String, language: String, onProfile: () -> Unit, onLanguage: () -> Unit, onTheme: () -> Unit
) {
    val p = LocalGoldyPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(44.dp).semantics { contentDescription = "Profile" }.clip(CircleShape)
            .background(p.surfaceSubtle).goldyClick(onProfile), contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).uppercase().ifEmpty { "G" }, fontSize = 16.sp, color = p.text, fontWeight = FontWeight.Bold)
        }
        Text("Goldy", fontSize = 22.sp, color = p.text, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold,
            letterSpacing = (-0.9).sp, maxLines = 1)
        Row(Modifier.heightIn(min = 44.dp).clip(CircleShape).goldyClick(onLanguage).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Language, "Choose language", tint = p.muted, modifier = Modifier.size(18.dp))
            Text(language, fontSize = 13.sp, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 84.dp))
        }
        IconButton(onClick = onTheme) {
            Icon(if (p.isLight) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                if (p.isLight) "Use black mode" else "Use white mode", tint = p.text, modifier = Modifier.size(21.dp))
        }
    }
}

/** Cross-sections of a tilted, rippling surface. Only the draw pass reads the animation clock. */
@Composable
private fun SkydiveSignal(active: Boolean, busy: Boolean, onTap: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalGoldyPalette.current
    val phase by rememberInfiniteTransition(label = "voice").animateFloat(
        0f, (PI * 2).toFloat(), infiniteRepeatable(tween(if (active || busy) 2500 else 9200, easing = LinearEasing)), label = "pulse"
    )
    val scale by animateFloatAsState(if (active) 1.06f else if (busy) 0.84f else 1f,
        spring(dampingRatio = 0.85f, stiffness = 270f), label = "voice mode")
    val reduced = rememberCoroutineScope().coroutineContext[androidx.compose.ui.MotionDurationScale]?.scaleFactor == 0f
    val path = remember { Path() }
    val stroke = remember(LocalDensity.current) { Stroke(2.2f) }
    val coords = remember { FloatArray(97) { cos(it * PI / 48).toFloat() } }
    val sines = remember { FloatArray(97) { sin(it * PI / 48).toFloat() } }
    val wave = remember(p) { Brush.linearGradient(listOf(p.ink, p.subtle, p.ink, p.muted, p.ink)) }
    val haze = remember(p) { Brush.radialGradient(listOf(p.muted.copy(alpha = 0.14f), p.bg.copy(alpha = 0f))) }
    Canvas(modifier.semantics { contentDescription = if (active) "Finish voice command" else "Talk to Goldy" }.goldyClick(onTap)) {
        val level = if (reduced) 0f else VoiceLevel.amplitude
        val t = if (reduced) 0f else phase
        val r = size.minDimension * 0.43f * scale * (1f + sin(t) * 0.026f)
        val cx = center.x
        val cy = center.y
        drawCircle(haze, r * 1.1f)
        for (i in 0..29) {
            val v = i / 29f
            val a = v * 2 - 1
            val k = t + v * 3.5f
            val width = r * sqrt(1 - a * a * 0.946f) * (0.91f + 0.067f * sin(k * 3f))
            val y = cy + a * r * 0.83f
            val dx = cos(k) * r * 0.09f
            val slope = sin(k + 0.2f) * (0.22f + level * 0.15f)
            val twist = (0.052f + level * 0.22f) * sin(k * 2f)
            val depth = 0.16f + cos(k) * 0.075f
            path.reset()
            for (j in coords.indices) {
                val u = coords[j]
                val w = sines[j]
                val x = cx + dx + width * (u + 0.13f * w * slope)
                val z = y + width * (w * depth + u * slope + twist * (2 * u * u - 1))
                if (j == 0) path.moveTo(x, z) else path.lineTo(x, z)
            }
            path.close()
            val glint = 0.5f + 0.5f * cos(v * 10f - 2 * t)
            drawPath(path, wave, alpha = 0.33f + glint * 0.65f, style = stroke)
        }
    }
}

@Composable
internal fun SkydiveHome(
    profile: UserOnboardingProfile, bridge: PlatformBridge, isRecording: Boolean, isThinking: Boolean,
    lastReply: AssistantChatResult?, playingAudio: Boolean, statusNote: String?, onOrbTap: () -> Unit,
    onCancelMic: () -> Unit, onSubmitQuery: (String) -> Unit, onRoute: (String) -> Unit, onToggleAudio: () -> Unit,
    onDismissReply: () -> Unit
) {
    val p = LocalGoldyPalette.current
    val focus = LocalFocusManager.current
    var input by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf(bridge.isOwnerVoiceEnrolled() && bridge.isOwnerVoiceLockEnabled()) }
    var handsFree by remember { mutableStateOf(bridge.isTouchlessAlwaysListening()) }
    val capsule by VoiceLevel.capsule.collectAsState()
    val live = capsule?.listening == true
    LaunchedEffect(Unit) {
        while (true) {
            ready = bridge.isOwnerVoiceEnrolled() && bridge.isOwnerVoiceLockEnabled()
            handsFree = bridge.isTouchlessAlwaysListening() && bridge.getVoiceLiveStatus().startsWith("true")
            delay(1600)
        }
    }
    fun send() {
        val query = input.trim()
        if (query.isBlank()) return
        focus.clearFocus()
        input = ""
        onSubmitQuery(query)
    }
    val compact = lastReply != null || isThinking || input.isNotEmpty()
    val name = profile.fullName.trim().substringBefore(" ").take(22)
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp).padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Spacer(Modifier.height(8.dp))
            val heroHeight by animateDpAsState(if (compact) 132.dp else 246.dp,
                tween(300, easing = FastOutSlowInEasing), label = "answer")
            SkydiveSignal(isRecording || live, isThinking, onOrbTap, Modifier.fillMaxWidth().height(heroHeight))
            Spacer(Modifier.height(8.dp))
            Text(when {
                isRecording || live -> "Listening…"
                isThinking -> "One moment…"
                lastReply != null -> "Goldy"
                handsFree -> "Say “Hey Goldy”"
                else -> if (name.isEmpty()) "How can I help?" else "Hi, $name"
            }, color = p.text, fontSize = if (compact) 22.sp else 30.sp, letterSpacing = (-1).sp,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 36.sp)
            Spacer(Modifier.height(8.dp))
            if (isRecording) {
                Text("Tap the mic to finish", color = p.muted, fontSize = 15.sp)
                SelectPill("Cancel", false, onCancelMic)
            } else if (!isThinking && lastReply != null) {
                Text(lastReply.replyText, color = p.text, lineHeight = 24.sp, fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (lastReply.audioBase64 != null) SelectPill(if (playingAudio) "Stop audio" else "Listen", true, onToggleAudio)
                    if (lastReply.targetRoute != "goldy" && lastReply.suggestedQuickAction.isNotBlank())
                        SelectPill(lastReply.suggestedQuickAction, false, { onRoute(lastReply.targetRoute) })
                    SelectPill("Done", false, onDismissReply)
                }
            } else if (!isThinking) {
                Text(when {
                    live -> "What would you like to do?"
                    handsFree -> "Only your voice • Say “Goldy stop” to pause"
                    else -> "Tap the mic or type a request"
                }, color = p.muted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                if (bridge.isAndroid) {
                    SelectPill(when { handsFree -> "Pause hands-free"; ready -> "Resume hands-free"; else -> "Set up my voice" },
                        !handsFree && !ready, onClick = {
                            if (!ready) onRoute("voice:setup") else if (handsFree) {
                                bridge.stopAllVoiceNow()
                                handsFree = false
                            } else onRoute("voice:listen")
                        })
                }
            }
            if (!isRecording && !isThinking && !statusNote.isNullOrBlank() && statusNote != lastReply?.replyText) {
                Text(statusNote, fontSize = 13.sp, color = p.muted, lineHeight = 19.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(p.surfaceSubtle).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { focus.clearFocus(); onRoute("camera") }) {
                Icon(Icons.Rounded.CameraAlt, "Camera", tint = p.text)
            }
            androidx.compose.foundation.text.BasicTextField(
                value = input, onValueChange = { input = it.take(2048) }, singleLine = true, modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(p.ink),
                textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 16.sp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (input.isEmpty()) Text("Ask Goldy", color = p.muted, fontSize = 16.sp)
                        field()
                    }
                })
            IconButton(onClick = { if (input.isNotBlank() && !isRecording) send() else { focus.clearFocus(); onOrbTap() } },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(if (isRecording) p.danger else p.ink)) {
                Icon(when { isRecording -> Icons.Rounded.Stop; input.isNotBlank() -> Icons.Rounded.Send; else -> Icons.Rounded.Mic },
                    when { isRecording -> "Finish recording"; input.isNotBlank() -> "Send"; else -> "Speak to Goldy" }, tint = p.onInk)
            }
        }
    }
}

@Composable
internal fun SkydiveDock(tab: String, onSelect: (String) -> Unit) {
    val p = LocalGoldyPalette.current
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("goldy", "Home", Icons.Rounded.AutoAwesome), Triple("goals", "Goals", Icons.Rounded.GridView),
            Triple("voice", "Voice", Icons.Rounded.RecordVoiceOver)).forEach { (id, title, icon) ->
            val current = id == tab || (id == "goals" && tab !in listOf("voice", "goldy"))
            val bg by androidx.compose.animation.animateColorAsState(if (current) p.ink else p.bg, tween(200), label = "section")
            val fg by androidx.compose.animation.animateColorAsState(if (current) p.onInk else p.muted, tween(200), label = "section icon")
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(bg)
                .semantics { selected = current }.goldyClick { onSelect(id) }.padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
