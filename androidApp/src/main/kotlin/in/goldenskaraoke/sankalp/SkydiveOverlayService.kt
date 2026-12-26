package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.ui.GoldyDarkMonochromePalette
import `in`.goldenskaraoke.sankalp.ui.GoldyLightMonochromePalette
import android.Manifest
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.content.ContextCompat
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import `in`.goldenskaraoke.sankalp.engine.FrameDeltaGate
import `in`.goldenskaraoke.sankalp.model.ExclusiveCameraMode
import `in`.goldenskaraoke.sankalp.model.InkOverlayOp
import `in`.goldenskaraoke.sankalp.network.SarvamSupabaseRepository
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.math.sin

/**
 * Goldy Skydive v2.0 Minimal-Optimal Dual-Window Glass Overlay.
 *
 * Window 1 (Full-screen FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE):
 *   - Dormant state: Razor-thin 2.5dp shimmering cyan-indigo-gold AmbientEdgeGlowBar at bottom edge (0% screen obstruction).
 *   - Active state: 4.5dp edge glow + luminous target halo + 350ms cyan touch ripple + warm gold PAYMENT_GUARD_STOP ring.
 *
 * Window 2 (Compact bottom micro-handle -> gliding 26dp-radius smoked-glass GoldyAmbientCapsule):
 *   - Dormant: Tiny 64dp x 10dp smoked-glass wake handle at bottom center (tap = wake, double-tap = 0ms emergency stop).
 *   - Active: Spring slide-up smoked-glass capsule with live waveform bars & 6-second auto-fade back into the 2.5dp edge bar.
 *   - Camera mode: Top-bezel 8-mode AR lens bar clearing bottom 164dp shutter zone.
 *
 * Android 14/15 Safety: Started strictly with FOREGROUND_SERVICE_TYPE_SPECIAL_USE (never mediaProjection without prior consent).
 */
class SkydiveOverlayService : Service() {

    companion object {
        const val ACTION_STOP = "in.goldenskaraoke.sankalp.STOP_OVERLAY"
        const val EXTRA_LOCALE = "locale"

        @Volatile
        var instance: SkydiveOverlayService? = null
        @Volatile
        var isRunning: Boolean = false
        var appForeground by mutableStateOf(false)
    }

    private lateinit var wm: WindowManager
    private lateinit var lifecycleOwner: OverlayLifecycleOwner
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo = SarvamSupabaseRepository()
    private val bridge = PlatformBridge()
    private val json = Json { ignoreUnknownKeys = true }

    private var edgeCanvasView: ComposeView? = null
    private var capsuleView: ComposeView? = null
    private var capsuleParams: WindowManager.LayoutParams? = null
    private var autoFadeJob: Job? = null
    private var pendingVoiceReply: Job? = null
    private var pendingScreenRead: Job? = null
    private var voiceEngine: GoldyTouchlessVoiceEngine? = null

    private var callTakeoverVisible by mutableStateOf(false)
    private var callSourceLabel by mutableStateOf("WhatsApp Voice")
    private var callCallerName by mutableStateOf("")
    private var callStatusText by mutableStateOf("")

    private val activeInkOps = mutableStateListOf<InkOverlayOp>()
    private var capsuleVisible by mutableStateOf(false)
    private var capsuleTitle by mutableStateOf("GOLDY LIVE")
    private var capsuleSubtitle by mutableStateOf("")
    private var capsuleMode by mutableStateOf("idle") // idle | listening | ripple | payment_guard | call_relay | reader
    private var locale by mutableStateOf("hi-IN")
    private var isCameraBarMode by mutableStateOf(false)
    private var activeCameraMode by mutableStateOf(ExclusiveCameraMode.LIVE_SIGN_MENU_AR)
    private var targetNormX by mutableStateOf(0.5f)
    private var targetNormY by mutableStateOf(0.45f)
    private var isBusy by mutableStateOf(false)

    private val themePrefs by lazy { getSharedPreferences("goldy_v3_prefs", MODE_PRIVATE) }
    private var light by mutableStateOf(false)
    private val themeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { pref, key ->
        if (key == "ui_monochrome_light") light = pref.getString(key, "false") == "true"
    }

    override fun onCreate() {
        super.onCreate()
        light = themePrefs.getString("ui_monochrome_light", "false") == "true"
        themePrefs.registerOnSharedPreferenceChangeListener(themeListener)
        instance = this
        isRunning = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        lifecycleOwner = OverlayLifecycleOwner().also { it.onCreate() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            emergencyStop()
            return START_NOT_STICKY
        }
        intent?.getStringExtra(EXTRA_LOCALE)?.let { locale = it }

        val notif = NotificationHelper.buildNotification(
            this,
            "Goldy Hands-Free active · Double-tap edge handle to stop"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val fgsType = if (hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            try {
                startForeground(NotificationHelper.NOTIF_ID, notif, fgsType)
            } catch (_: Throwable) {
                startForeground(NotificationHelper.NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            }
        } else {
            startForeground(NotificationHelper.NOTIF_ID, notif)
        }

        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.initContext(applicationContext)
        if (edgeCanvasView == null) {
            mountDualGlassWindows()
        }
        if (voiceEngine == null) {
            voiceEngine = GoldyTouchlessVoiceEngine(
                context = this,
                onCommand = { handleTouchlessVoiceCommand(it) },
                onEmergencyStop = { handleVoiceEmergencyStop(turnOffAlwaysListen = true) },
                onPauseSpeechOnly = { handleVoiceEmergencyStop(turnOffAlwaysListen = false) },
                onWakeListening = {
                    // Never speak TTS on bare wake — ACK chime already guards echo!
                    showAmbientCapsule("Listening...", "Speak your command now.", "listening")
                },
                onDictationText = { spoken ->
                    val res = PhoneVoiceController.executeDictatedPayload(this, spoken)
                    `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.lastActionSummary = res
                    showAmbientCapsule("Typed for You", res, "ripple")
                }
            )
        }
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onPauseBackgroundVoice = {
            voiceEngine?.pauseTemporarily()
        }
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onResumeBackgroundVoice = {
            voiceEngine?.resumeIfActive()
        }
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onEmergencyStopAll = {
            handleVoiceEmergencyStop(turnOffAlwaysListen = true)
        }
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onArmDictationWindow = { ms ->
            voiceEngine?.armDictationWindow(ms)
        }
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onUpdateVoiceLocale = { loc, strict ->
            updateVoiceLocale(loc, strict)
        }
        GoldyClonedCallAutopilot.loadConfig(this)
        val v3Prefs = getSharedPreferences("goldy_v3_prefs", MODE_PRIVATE)
        val savedLocale = v3Prefs.getString("active_voice_locale", locale).orEmpty().ifBlank { locale }
        val strictLang = v3Prefs.getString("voice_strict_lang", "true") != "false"
        locale = savedLocale
        val shouldListen = ReminderReceiver.currentOwner(this) != null && getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE)
            .getBoolean("always_listen_v43", false)
        if (shouldListen) {
            voiceEngine?.start(savedLocale, strictLang)
        } else {
            voiceEngine?.stop()
        }
        return START_STICKY
    }

    private fun mountDualGlassWindows() {
        // Window 1: Full-screen click-through ambient edge bar + halo + 350ms ripple + payment guard ring
        val edgeParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        edgeCanvasView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                val palette = if (light) GoldyLightMonochromePalette else GoldyDarkMonochromePalette
                if (appForeground && activeInkOps.isEmpty()) return@setContent
                val active = capsuleVisible || isBusy || activeInkOps.isNotEmpty()
                if (!active) {
                    if (!appForeground) Canvas(Modifier.fillMaxSize()) {
                        drawRect(palette.ink.copy(alpha = 0.5f),
                            topLeft = Offset(0f, size.height - 2.dp.toPx()),
                            size = Size(size.width, 2.dp.toPx()))
                    }
                    return@setContent
                }
                val inf = rememberInfiniteTransition(label = "edgeAura")
                val shift by inf.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
                    label = "shift"
                )
                val pulse by inf.animateFloat(
                    initialValue = 0.78f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                    label = "pulse"
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // 1. Minimalist monochrome bottom AmbientEdgeGlowBar (2dp dormant, 3.5dp active)
                    val barHeight = if (capsuleVisible || isBusy) 3.5.dp.toPx() else 2.dp.toPx()
                    val edgeBrush = Brush.horizontalGradient(
                        colors = when (capsuleMode) {
                            "payment_guard" -> listOf(Color(0xFFD97706), palette.caution, palette.danger, palette.caution)
                            "call_relay" -> listOf(Color(0xFF059669), palette.live, palette.ink, palette.live)
                            else -> listOf(palette.border, palette.ink, palette.muted, palette.border)
                        },
                        startX = -size.width * shift,
                        endX = size.width * (2f - shift)
                    )
                    drawRect(
                        brush = edgeBrush,
                        topLeft = Offset(0f, size.height - barHeight),
                        size = Size(size.width, barHeight)
                    )
                    // Subtle upward monochrome bloom
                    val glowH = if (capsuleVisible || isBusy) 14.dp.toPx() else 6.dp.toPx()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x33FFFFFF)),
                            startY = size.height - glowH,
                            endY = size.height
                        ),
                        topLeft = Offset(0f, size.height - glowH),
                        size = Size(size.width, glowH)
                    )

                    // 2. Target halo / ripple / warm gold PAYMENT_GUARD_STOP ring
                    if (capsuleVisible && (capsuleMode == "ripple" || capsuleMode == "payment_guard" || capsuleMode == "reader")) {
                        val cx = targetNormX.coerceIn(0.1f, 0.9f) * size.width
                        val cy = targetNormY.coerceIn(0.15f, 0.85f) * size.height
                        when (capsuleMode) {
                            "payment_guard" -> {
                                val r = 56.dp.toPx() * pulse
                                drawRoundRect(
                                    color = palette.caution,
                                    topLeft = Offset(cx - r * 1.4f, cy - 28.dp.toPx()),
                                    size = Size(r * 2.8f, 56.dp.toPx()),
                                    cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                                    style = Stroke(width = 3.5.dp.toPx())
                                )
                            }
                            "ripple" -> {
                                val r = 18.dp.toPx() + 34.dp.toPx() * shift
                                drawCircle(
                                    color = palette.ink.copy(alpha = (1f - shift) * 0.9f),
                                    radius = r,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 3.dp.toPx())
                                )
                                drawCircle(
                                    color = palette.ink,
                                    radius = 9.dp.toPx(),
                                    center = Offset(cx, cy)
                                )
                            }
                            "reader" -> {
                                drawRoundRect(
                                    color = palette.ink.copy(alpha = 0.25f),
                                    topLeft = Offset(cx - 110.dp.toPx(), cy - 18.dp.toPx()),
                                    size = Size(220.dp.toPx(), 36.dp.toPx()),
                                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                                )
                                drawRoundRect(
                                    color = palette.ink,
                                    topLeft = Offset(cx - 110.dp.toPx(), cy - 18.dp.toPx()),
                                    size = Size(220.dp.toPx(), 36.dp.toPx()),
                                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                            }
                        }
                    }

                    // 3. Vector ink callouts from Skydive Router
                    activeInkOps.forEach { op ->
                        val c = when (op.color) {
                            "red" -> palette.danger
                            "emerald" -> palette.live
                            "amber" -> palette.caution
                            else -> palette.ink
                        }
                        val pt = Offset(
                            op.x.coerceIn(0.08f, 0.92f) * size.width,
                            op.y.coerceIn(0.12f, 0.88f) * size.height
                        )
                        if (op.type == "arrow") {
                            drawLine(c, Offset(pt.x - 64f, pt.y - 64f), Offset(pt.x - 8f, pt.y - 8f), strokeWidth = 6f, cap = StrokeCap.Round)
                            drawCircle(c, radius = 10f, center = pt)
                        } else {
                            drawCircle(c, radius = 52f * pulse, center = pt, style = Stroke(width = 5f))
                        }
                    }
                }
            }
        }
        runCatching { wm.addView(edgeCanvasView, edgeParams) }

        // Window 2: Minimal wake micro-handle <-> gliding 26dp smoked-glass capsule <-> top 8-mode camera bar
        val cParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 14
        }
        capsuleParams = cParams

        capsuleView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                val palette = if (light) GoldyLightMonochromePalette else GoldyDarkMonochromePalette
                if (appForeground && !callTakeoverVisible && !isCameraBarMode) return@setContent
                val inf = rememberInfiniteTransition(label = "waveAnim")
                val phase by inf.animateFloat(
                    initialValue = 0f,
                    targetValue = 6.283185f,
                    animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
                    label = "phase"
                )
                if (isCameraBarMode) {
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExclusiveCameraMode.entries.forEach { m ->
                                Surface(
                                    onClick = {
                                        activeCameraMode = m
                                        showAmbientCapsule("Camera AR · ${m.shortLabel}", m.description, "reader", 0.5f, 0.4f)
                                    },
                                    color = if (m == activeCameraMode) palette.ink else palette.surface,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        m.shortLabel,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        fontSize = 11.sp,
                                        color = if (m == activeCameraMode) palette.onInk else palette.text,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Priority Floating Cloned-Voice Call Takeover Card (SIM & WhatsApp)
                        AnimatedVisibility(
                            visible = callTakeoverVisible,
                            enter = slideInVertically(spring(dampingRatio = 0.78f, stiffness = 400f)) { it / 2 } + fadeIn(tween(180)),
                            exit = slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(180))
                        ) {
                            Surface(
                                color = palette.surface,
                                shadowElevation = 18.dp,
                                shape = RoundedCornerShape(26.dp),
                                border = BorderStroke(1.5.dp, palette.live),
                                modifier = Modifier
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .width(340.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "$callSourceLabel · $callCallerName",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.live,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            when {
                                                GoldyClonedCallAutopilot.awaitingPickup -> "Ringing"
                                                GoldyClonedCallAutopilot.isMicBlockedByGoldy -> "Muted"
                                                else -> "Preview"
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.caution
                                        )
                                    }
                                    Text(
                                        callStatusText,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = palette.text
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = { GoldyClonedCallAutopilot.confirmStartTalking(this@SkydiveOverlayService) },
                                            modifier = Modifier.weight(1.4f).height(44.dp),
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.ink, contentColor = palette.onInk)
                                        ) {
                                            Text("Start Talking", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                GoldyClonedCallAutopilot.switchModeAndSpeak(this@SkydiveOverlayService, "busy_converse", locale)
                                            },
                                            modifier = Modifier.weight(1f).height(44.dp),
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, palette.ink)
                                        ) {
                                            Text("Busy reply", fontSize = 11.sp, color = palette.ink)
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = capsuleVisible,
                            enter = slideInVertically(spring(dampingRatio = 0.78f, stiffness = 380f)) { it / 2 } + fadeIn(tween(220)),
                            exit = slideOutVertically(tween(280)) { it / 2 } + fadeOut(tween(240))
                        ) {
                            val rimColor = when (capsuleMode) {
                                "payment_guard" -> palette.caution
                                "call_relay", "listening" -> palette.live
                                else -> palette.ink
                            }
                            Surface(
                                color = palette.surface,
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.dp, rimColor.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .width(328.dp)
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onTap = { dismissCapsule() },
                                            onDoubleTap = { emergencyStop() }
                                        )
                                    }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(rimColor))
                                            Text(
                                                capsuleTitle,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = rimColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (capsuleMode == "listening") {
                                            Canvas(Modifier.width(40.dp).height(18.dp)) {
                                                val level = VoiceLevel.amplitude
                                                for (i in 0 until 8) {
                                                    val x = (i + 0.5f) * size.width / 8f
                                                    val y = size.height * (0.08f + level * (0.28f + 0.13f * sin(phase + i * 0.85f)))
                                                    drawLine(rimColor, Offset(x, center.y - y), Offset(x, center.y + y),
                                                        2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                                }
                                            }
                                        }
                                    }
                                    if (capsuleSubtitle.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            capsuleSubtitle,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            color = palette.text,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Double-tap to stop",
                                        fontSize = 10.sp,
                                        color = palette.muted
                                    )
                                }
                            }
                        }

                        // The full app already has a microphone button and a Stop action.
                        if (!appForeground) Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isBusy) palette.ink else palette.borderStrong
                            ),
                            modifier = Modifier
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { analyzeForegroundScreen() },
                                        onDoubleTap = { emergencyStop() }
                                    )
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(72.dp)
                                    .height(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(34.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isBusy) palette.muted else palette.ink)
                                )
                            }
                        }
                    }
                }
            }
        }
        runCatching { wm.addView(capsuleView, cParams) }
    }

    private fun analyzeForegroundScreen() {
        if (isBusy) return
        val summary = SankalpAccessibilityService.instance?.dumpActiveScreenSummary().orEmpty()
        if (summary.isBlank()) {
            showAmbientCapsule(
                title = "GOLDY AMBIENT • $locale",
                subtitle = "2.5dp edge bar active. Enable Accessibility for live zero-touch screen reading.",
                mode = "idle"
            )
            return
        }
        isBusy = true
        showAmbientCapsule("GOLDY LISTENING • $locale", "Scanning active screen...", "listening")
        pendingScreenRead = serviceScope.launch {
            runCatching {
                val hash = FrameDeltaGate.toHex(FrameDeltaGate.hashFromText(summary))
                repo.evaluateSkydiveFrame(
                    screenText = summary,
                    transcript = "Guide me concisely on the most important element on this screen.",
                    locale = locale,
                    phash = hash,
                    arenaBoost = false,
                    trackHint = 5,
                    wantTts = true
                )
            }.onSuccess { res ->
                activeInkOps.clear()
                activeInkOps.addAll(res.inkOps)
                showAmbientCapsule(
                    title = if (res.isFinancialGuard) "Pause Before Paying" else "Goldy Assistant",
                    subtitle = res.spokenText.ifBlank { res.englishSummary },
                    mode = if (res.isFinancialGuard) "payment_guard" else "ripple",
                    targetX = res.inkOps.firstOrNull()?.x ?: 0.5f,
                    targetY = res.inkOps.firstOrNull()?.y ?: 0.45f
                )
                res.audioBase64?.let { bridge.playBase64Wav(it) }
            }.onFailure {
                showAmbientCapsule("GOLDY READY", "Network busy — tap edge bar to retry.", "idle")
            }
            isBusy = false
        }
    }

    fun showAmbientCapsule(
        title: String,
        subtitle: String,
        mode: String = "idle",
        targetX: Float = 0.5f,
        targetY: Float = 0.45f
    ) {
        serviceScope.launch {
            capsuleTitle = `in`.goldenskaraoke.sankalp.brain.CommandSafety.redactOtp(title).first
            capsuleSubtitle = `in`.goldenskaraoke.sankalp.brain.CommandSafety.redactOtp(subtitle).first
            capsuleMode = mode
            VoiceLevel.capsule.value = VoiceLevel.Capsule(capsuleTitle, capsuleSubtitle, mode == "listening")
            targetNormX = targetX
            targetNormY = targetY
            capsuleVisible = true
            autoFadeJob?.cancel()
            autoFadeJob = serviceScope.launch {
                delay(6_000L)
                capsuleVisible = false
                VoiceLevel.capsule.value = null
                activeInkOps.clear()
                capsuleMode = "idle"
            }
        }
    }

    fun presentIncomingCallRelaySheet(callerLabel: String, busyHint: String) {
        showAmbientCapsule(
            title = "Call · $callerLabel",
            subtitle = "Suggested reply · $busyHint",
            mode = "call_relay"
        )
    }

    fun notifyReaderDetected(pkgName: String) {
        val label = when {
            pkgName.contains("adobe") -> "Adobe PDF"
            pkgName.contains("docs") -> "Drive PDF"
            pkgName.contains("kindle") -> "Kindle"
            else -> "Reader"
        }
        showAmbientCapsule(
            title = "Reading Helper · $label",
            subtitle = "Speak any hard word to hear its simple meaning in your language.",
            mode = "reader",
            targetX = 0.5f,
            targetY = 0.36f
        )
    }

    private fun dismissCapsule() {
        autoFadeJob?.cancel()
        capsuleVisible = false
        VoiceLevel.capsule.value = null
        activeInkOps.clear()
        capsuleMode = "idle"
    }

    fun presentClonedCallTakeover(source: String, caller: String, statusLine: String) {
        serviceScope.launch {
            callSourceLabel = source
            callCallerName = caller
            callStatusText = statusLine
            callTakeoverVisible = true
            capsuleVisible = false
        }
    }

    fun dismissCallTakeover(showMicLive: Boolean = true) {
        serviceScope.launch {
            callTakeoverVisible = false
            if (showMicLive) showAmbientCapsule("Mic Live", "You are talking now. Say 'Goldy stop' anytime.", "call_relay")
        }
    }

    private fun handleVoiceEmergencyStop(turnOffAlwaysListen: Boolean = true) {
        serviceScope.launch {
            autoFadeJob?.cancel()
            activeInkOps.clear()
            callTakeoverVisible = false
            pendingVoiceReply?.cancel()
            pendingScreenRead?.cancel()
            isBusy = false
            if (turnOffAlwaysListen) {
                getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).edit()
                    .putBoolean("always_listen_v43", false)
                    .putBoolean("always_listen_v42", false)
                    .putBoolean("always_listen_v41", false)
                    .putBoolean("always_listen", false)
                    .apply()
                voiceEngine?.stop()
                bridge.stopAudio()
                GoldyClonedCallAutopilot.stop(this@SkydiveOverlayService)
                showAmbientCapsule("Goldy stopped", "Listening and replies paused.", "idle")
                stopSelf()
            } else {
                `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.pauseActiveSpeechOnly()
                GoldyClonedCallAutopilot.stop(this@SkydiveOverlayService)
                showAmbientCapsule("Paused Speaking", "Still listening for 'Hey Goldy' anytime.", "idle")
            }
        }
    }

    private fun handleTouchlessVoiceCommand(rawText: String) {
        pendingVoiceReply?.cancel()
        if (!VoiceIdentityVerifier.isReadyForHandsFree(this)) return
        val v3Prefs = getSharedPreferences("goldy_v3_prefs", MODE_PRIVATE)
        val selectedVoiceId = v3Prefs.getString("selected_voice_id", "").orEmpty()
        val selectedVoiceModel = v3Prefs.getString("selected_voice_model", "").orEmpty()
        val clonedVoiceId = v3Prefs.getString("cloned_voice_id", "").orEmpty()
        val voicePace = v3Prefs.getString("voice_pace", "1.0")?.toFloatOrNull() ?: 1.0f
        val dialectLabel = v3Prefs.getString("selected_dialect_label", locale).orEmpty()
        val refAudio = if (selectedVoiceId == "cloned_owner" && !clonedVoiceId.startsWith("svc-")) {
            VoiceIdentityVerifier.getReferenceWavBase64(this)
        } else ""

        when (val out = PhoneVoiceController.executeLocalOrRoute(this, rawText)) {
            is PhoneVoiceController.CommandOutcome.EmergencyStop -> handleVoiceEmergencyStop()
            is PhoneVoiceController.CommandOutcome.ArmDictationMode -> {
                voiceEngine?.armDictationWindow(15_000L)
                `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.speakQuickLocal("Go ahead, I will type what you say.")
                showAmbientCapsule("Typing Mode Ready", "Speak now — Goldy will type into the active box.", "listening")
            }
            is PhoneVoiceController.CommandOutcome.HandledLocally -> {
                if (out.message.startsWith("__NAV__:")) {
                    val payload = out.message.removePrefix("__NAV__:")
                    val op = payload.substringBefore("|")
                    val msg = payload.substringAfter("|", "Done.")
                    val ops = op.split(',').map { step ->
                        if (step.startsWith("theme:")) {
                            val current = v3Prefs.getString("ui_monochrome_light", "false") == "true"
                            val light = step == "theme:light" || (step == "theme:toggle" && !current)
                            v3Prefs.edit().putString("ui_monochrome_light", light.toString()).apply()
                            if (light) "theme:light" else "theme:dark"
                        } else step
                    }
                    LocalCommands.pendingNavigation.value = LocalCommands.NAV + ops.joinToString(",") + "|" + msg
                    if (ops.any { !it.startsWith("theme:") }) runCatching {
                        startActivity(Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    }
                    `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.lastActionSummary = msg
                    showAmbientCapsule("Goldy", msg, "ripple")
                    `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.speakQuickLocal(msg)
                } else {
                    `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.lastActionSummary = out.message
                    showAmbientCapsule("Goldy", out.message, "ripple")
                    if (out.message.length <= 120) {
                        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.speakQuickLocal(out.message)
                    }
                }
            }
            is PhoneVoiceController.CommandOutcome.NeedsCameraVision -> {
                val camIntent = Intent(this, TouchlessCameraVisionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(TouchlessCameraVisionActivity.EXTRA_QUESTION, out.question)
                    putExtra(TouchlessCameraVisionActivity.EXTRA_LOCALE, locale)
                }
                runCatching { startActivity(camIntent) }
            }
            is PhoneVoiceController.CommandOutcome.NeedsKindleExplain -> {
                val pageText = SankalpAccessibilityService.instance?.dumpActiveScreenSummary().orEmpty()
                showAmbientCapsule("Explaining Sentence...", "Matching on-screen text in your language.", "reader")
                pendingVoiceReply = serviceScope.launch {
                    val reply = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val conn = (java.net.URL("${`in`.goldenskaraoke.sankalp.network.SankalpConfig.SUPABASE_URL}/functions/v1/skydive-router").openConnection() as java.net.HttpURLConnection).apply {
                                requestMethod = "POST"
                                connectTimeout = 10_000
                                readTimeout = 25_000
                                doOutput = true
                                setRequestProperty("Content-Type", "application/json")
                                setRequestProperty("Authorization", "Bearer ${`in`.goldenskaraoke.sankalp.network.SankalpConfig.SUPABASE_REALTIME_JWT}")
                            }
                            val body = kotlinx.serialization.json.buildJsonObject {
                                put("action", kotlinx.serialization.json.JsonPrimitive("kindle_sentence_explain"))
                                put("spokenUtterance", kotlinx.serialization.json.JsonPrimitive(out.spokenSentence))
                                put("viewportParagraph", kotlinx.serialization.json.JsonPrimitive(pageText.take(2000)))
                                put("locale", kotlinx.serialization.json.JsonPrimitive(locale))
                                if (selectedVoiceId.isNotBlank()) put("speakerId", kotlinx.serialization.json.JsonPrimitive(selectedVoiceId))
                                if (selectedVoiceModel.isNotBlank()) put("ttsModel", kotlinx.serialization.json.JsonPrimitive(selectedVoiceModel))
                                if (clonedVoiceId.isNotBlank()) put("voiceId", kotlinx.serialization.json.JsonPrimitive(clonedVoiceId))
                                if (refAudio.isNotBlank()) put("refAudioBase64", kotlinx.serialization.json.JsonPrimitive(refAudio))
                                put("pace", kotlinx.serialization.json.JsonPrimitive(voicePace.toDouble()))
                            }.toString()
                            conn.outputStream.use { it.write(body.toByteArray()) }
                            val raw = conn.inputStream.bufferedReader().readText()
                            json.decodeFromString(kotlinx.serialization.json.JsonObject.serializer(), raw)
                        }.getOrNull()
                    }
                    val meaning = reply?.get("simpleMeaningNative")?.toString()?.trim('"').orEmpty()
                    val audioB64 = reply?.get("audioBase64")?.toString()?.trim('"').orEmpty()
                    if (meaning.isNotBlank()) {
                        showAmbientCapsule("Sentence Meaning", meaning, "reader")
                    }
                    if (audioB64.length > 100 && audioB64 != "null") {
                        bridge.playBase64Wav(audioB64)
                    }
                }
            }
            is PhoneVoiceController.CommandOutcome.NeedsAssistant -> {
                showAmbientCapsule("Thinking...", out.query.take(90), "listening")
                pendingVoiceReply = serviceScope.launch {
                    val reply = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val conn = (java.net.URL("${`in`.goldenskaraoke.sankalp.network.SankalpConfig.SUPABASE_URL}/functions/v1/skydive-router").openConnection() as java.net.HttpURLConnection).apply {
                                requestMethod = "POST"
                                connectTimeout = 10_000
                                readTimeout = 25_000
                                doOutput = true
                                setRequestProperty("Content-Type", "application/json")
                                setRequestProperty("Authorization", "Bearer ${`in`.goldenskaraoke.sankalp.network.SankalpConfig.SUPABASE_REALTIME_JWT}")
                            }
                            val screen = SankalpAccessibilityService.instance?.dumpActiveScreenSummary().orEmpty().take(2500)
                            val body = kotlinx.serialization.json.buildJsonObject {
                                put("action", kotlinx.serialization.json.JsonPrimitive("assistant_chat"))
                                put("userQuery", kotlinx.serialization.json.JsonPrimitive(out.query))
                                put("screenText", kotlinx.serialization.json.JsonPrimitive(screen))
                                put("locale", kotlinx.serialization.json.JsonPrimitive(locale))
                                put("dialectLabel", kotlinx.serialization.json.JsonPrimitive(dialectLabel))
                                put("wantTts", kotlinx.serialization.json.JsonPrimitive(true))
                                if (selectedVoiceId.isNotBlank()) put("speakerId", kotlinx.serialization.json.JsonPrimitive(selectedVoiceId))
                                if (selectedVoiceModel.isNotBlank()) put("ttsModel", kotlinx.serialization.json.JsonPrimitive(selectedVoiceModel))
                                if (clonedVoiceId.isNotBlank()) put("voiceId", kotlinx.serialization.json.JsonPrimitive(clonedVoiceId))
                                if (refAudio.isNotBlank()) put("refAudioBase64", kotlinx.serialization.json.JsonPrimitive(refAudio))
                                put("pace", kotlinx.serialization.json.JsonPrimitive(voicePace.toDouble()))
                            }.toString()
                            conn.outputStream.use { it.write(body.toByteArray()) }
                            val raw = conn.inputStream.bufferedReader().readText()
                            json.decodeFromString(kotlinx.serialization.json.JsonObject.serializer(), raw)
                        }.getOrNull()
                    }
                    val text = reply?.get("replyText")?.toString()?.trim('"').orEmpty()
                    val audioB64 = reply?.get("audioBase64")?.toString()?.trim('"').orEmpty()
                    if (text.isNotBlank()) {
                        showAmbientCapsule("Goldy", text.take(180), "ripple")
                    } else {
                        showAmbientCapsule("Goldy", "Could not reach assistant right now.", "idle")
                    }
                    if (audioB64.length > 100 && audioB64 != "null") {
                        bridge.playBase64Wav(audioB64)
                    }
                }
            }
        }
    }

    fun pauseVoiceTemporarily(pause: Boolean) {
        if (pause) voiceEngine?.pauseTemporarily() else voiceEngine?.resumeIfActive()
    }

    fun setAlwaysListeningEnabled(enabled: Boolean, newLocale: String, strict: Boolean = true) {
        locale = newLocale.ifBlank { locale }
        getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).edit()
            .putBoolean("always_listen_v43", enabled)
            .putBoolean("always_listen_v42", enabled)
            .putBoolean("always_listen_v41", enabled)
            .putBoolean("always_listen", enabled)
            .apply()
        if (enabled && VoiceIdentityVerifier.isReadyForHandsFree(this)) voiceEngine?.start(locale, strict)
        else {
            pendingVoiceReply?.cancel()
            pendingScreenRead?.cancel()
            voiceEngine?.stop()
        }
    }

    fun updateVoiceLocale(newLocale: String, strict: Boolean) {
        locale = newLocale.ifBlank { locale }
        voiceEngine?.updateLocale(locale, strict)
    }

    fun armDictationWindow(durationMs: Long = 15_000L) {
        voiceEngine?.armDictationWindow(durationMs)
    }

    fun ensureListeningIfArmed(newLocale: String, strict: Boolean = true) {
        locale = newLocale.ifBlank { locale }
        val shouldListen = ReminderReceiver.currentOwner(this) != null && getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE)
            .getBoolean("always_listen_v43", false)
        if (shouldListen && !`in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.isManualRecording) {
            voiceEngine?.start(locale, strict)
        }
    }

    private fun emergencyStop() {
        getSharedPreferences("goldy_v4_voice_bio", MODE_PRIVATE).edit().putBoolean("always_listen_v43", false).apply()
        VoiceLevel.stops.tryEmit(Unit)
        pendingVoiceReply?.cancel()
        pendingScreenRead?.cancel()
        GoldyClonedCallAutopilot.stop(this)
        autoFadeJob?.cancel()
        activeInkOps.clear()
        bridge.stopAudio()
        voiceEngine?.stop()
        stopSelf()
    }

    fun setCameraHudMode(active: Boolean, mode: ExclusiveCameraMode) {
        serviceScope.launch {
            isCameraBarMode = active
            activeCameraMode = mode
            capsuleParams?.let { lp ->
                lp.gravity = if (active) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                lp.y = if (active) 110 else 14
                lp.x = 0
                runCatching { wm.updateViewLayout(capsuleView, lp) }
            }
        }
    }

    fun updateInkFromJson(jsonOps: String) {
        serviceScope.launch {
            runCatching {
                val ops = json.decodeFromString(ListSerializer(InkOverlayOp.serializer()), jsonOps)
                activeInkOps.clear()
                activeInkOps.addAll(ops)
                ops.firstOrNull()?.let {
                    showAmbientCapsule("GOLDY INK · ${it.label}", "Tap edge handle to dismiss.", if (it.color == "amber" || it.color == "red") "payment_guard" else "ripple", it.x, it.y)
                }
            }
        }
    }

    fun updateNotificationText(summary: String, closedRings: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            NotificationHelper.NOTIF_ID,
            NotificationHelper.buildNotification(this, summary.take(56))
        )
    }

    override fun onDestroy() {
        VoiceLevel.capsule.value = null
        themePrefs.unregisterOnSharedPreferenceChangeListener(themeListener)
        GoldyClonedCallAutopilot.stop(this)
        isRunning = false
        instance = null
        autoFadeJob?.cancel()
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onPauseBackgroundVoice = null
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onResumeBackgroundVoice = null
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onEmergencyStopAll = null
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onArmDictationWindow = null
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.onUpdateVoiceLocale = null
        voiceEngine?.stop()
        voiceEngine = null
        serviceScope.cancel()
        runCatching { edgeCanvasView?.let { wm.removeViewImmediate(it) } }
        runCatching { capsuleView?.let { wm.removeViewImmediate(it) } }
        edgeCanvasView = null
        capsuleView = null
        lifecycleOwner.onDestroy()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
