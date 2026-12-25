package `in`.goldenskaraoke.sankalp

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Chapter 11 & 28: Dual-Window Split Overlay for real Android 12-15 phones.
 * Window 1: Full-screen FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE click-through vector ink canvas.
 * Window 2: Compact draggable pill (morphs into top-bezel 8-mode Camera AR bar clearing bottom 164dp shutter!).
 * Started strictly with microphone|specialUse foreground types so Android 14/15 never hits SecurityException.
 */
class SkydiveOverlayService : Service() {

    companion object {
        const val ACTION_STOP = "in.goldenskaraoke.sankalp.STOP_OVERLAY"
        const val EXTRA_LOCALE = "locale"

        @Volatile
        var instance: SkydiveOverlayService? = null
        @Volatile
        var isRunning: Boolean = false
    }

    private lateinit var wm: WindowManager
    private lateinit var lifecycleOwner: OverlayLifecycleOwner
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo = SarvamSupabaseRepository()
    private val bridge = PlatformBridge()
    private val json = Json { ignoreUnknownKeys = true }

    private var inkCanvasView: ComposeView? = null
    private var pillView: ComposeView? = null
    private var pillParams: WindowManager.LayoutParams? = null

    private val activeInkOps = mutableStateListOf<InkOverlayOp>()
    private var statusText by mutableStateOf("Sankalp · Tap")
    private var locale by mutableStateOf("hi-IN")
    private var isCameraBarMode by mutableStateOf(false)
    private var activeCameraMode by mutableStateOf(ExclusiveCameraMode.LIVE_SIGN_MENU_AR)
    private var isBusy by mutableStateOf(false)

    override fun onCreate() {
        super.onCreate()
        instance = this
        isRunning = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        lifecycleOwner = OverlayLifecycleOwner().also { it.onCreate() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        intent?.getStringExtra(EXTRA_LOCALE)?.let { locale = it }

        val notif = NotificationHelper.buildNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.NOTIF_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NotificationHelper.NOTIF_ID, notif)
        }

        if (inkCanvasView == null) {
            mountDualWindows()
        }
        return START_STICKY
    }

    private fun mountDualWindows() {
        // Window 1: Full-screen click-through vector ink layer
        val inkParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        inkCanvasView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    activeInkOps.forEach { op ->
                        val c = when (op.color) {
                            "red" -> Color(0xFFEF4444)
                            "emerald" -> Color(0xFF10B981)
                            "amber" -> Color(0xFFF59E0B)
                            else -> Color(0xFF3186FF)
                        }
                        val pt = Offset(op.x.coerceIn(0.08f, 0.92f) * size.width, op.y.coerceIn(0.12f, 0.88f) * size.height)
                        if (op.type == "arrow") {
                            drawLine(c, Offset(pt.x - 80f, pt.y - 80f), Offset(pt.x - 8f, pt.y - 8f), strokeWidth = 8f, cap = StrokeCap.Round)
                            drawCircle(c, radius = 14f, center = pt)
                        } else {
                            drawCircle(c, radius = 64f, center = pt, style = Stroke(width = 8f))
                        }
                    }
                }
            }
        }
        runCatching { wm.addView(inkCanvasView, inkParams) }

        // Window 2: Draggable floating pill / top-bezel camera AR bar
        val pParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 220
        }
        pillParams = pParams

        pillView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                if (isCameraBarMode) {
                    Surface(
                        color = Color(0xE0111827),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color(0xFF3186FF)),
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
                                    onClick = { activeCameraMode = m; statusText = m.shortLabel },
                                    color = if (m == activeCameraMode) Color(0xFF3186FF) else Color(0xFF0B0F19),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        m.shortLabel,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        fontSize = 11.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        color = Color(0xE6111827),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, if (isBusy) Color(0xFFF59E0B) else Color(0xFF3186FF)),
                        modifier = Modifier
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { analyzeForegroundScreen() },
                                    onDoubleTap = {
                                        activeInkOps.clear()
                                        bridge.stopAudio()
                                        stopSelf()
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    pillParams?.let { lp ->
                                        lp.x -= dragAmount.x.toInt()
                                        lp.y += dragAmount.y.toInt()
                                        runCatching { wm.updateViewLayout(pillView, lp) }
                                    }
                                }
                            }
                    ) {
                        Text(
                            statusText,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFF8FAFC)
                        )
                    }
                }
            }
        }
        runCatching { wm.addView(pillView, pParams) }
    }

    private fun analyzeForegroundScreen() {
        if (isBusy) return
        val summary = SankalpAccessibilityService.instance?.dumpActiveScreenSummary().orEmpty()
        if (summary.isBlank()) {
            statusText = "Enable Accessibility"
            return
        }
        isBusy = true
        statusText = "Thinking..."
        serviceScope.launch {
            runCatching {
                val hash = FrameDeltaGate.toHex(FrameDeltaGate.hashFromText(summary))
                repo.evaluateSkydiveFrame(
                    screenText = summary,
                    transcript = "Highlight the most important button or fee on this screen.",
                    locale = locale,
                    phash = hash,
                    arenaBoost = false,
                    trackHint = 5,
                    wantTts = true
                )
            }.onSuccess { res ->
                activeInkOps.clear()
                activeInkOps.addAll(res.inkOps)
                statusText = "R0${res.trackNum} · ${res.prismNoulProb}"
                res.audioBase64?.let { bridge.playBase64Wav(it) }
            }.onFailure {
                statusText = "Retry Tap"
            }
            isBusy = false
        }
    }

    fun setCameraHudMode(active: Boolean, mode: ExclusiveCameraMode) {
        serviceScope.launch {
            isCameraBarMode = active
            activeCameraMode = mode
            pillParams?.let { lp ->
                lp.gravity = if (active) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.TOP or Gravity.END
                lp.y = if (active) 120 else 220
                lp.x = if (active) 0 else 24
                runCatching { wm.updateViewLayout(pillView, lp) }
            }
        }
    }

    fun updateInkFromJson(jsonOps: String) {
        serviceScope.launch {
            runCatching {
                val ops = json.decodeFromString(ListSerializer(InkOverlayOp.serializer()), jsonOps)
                activeInkOps.clear()
                activeInkOps.addAll(ops)
            }
        }
    }

    fun updateNotificationText(summary: String, closedRings: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            NotificationHelper.NOTIF_ID,
            NotificationHelper.buildNotification(this, "$closedRings/8 Rings · ${summary.take(42)}")
        )
    }

    override fun onDestroy() {
        isRunning = false
        instance = null
        serviceScope.cancel()
        runCatching { inkCanvasView?.let { wm.removeViewImmediate(it) } }
        runCatching { pillView?.let { wm.removeViewImmediate(it) } }
        inkCanvasView = null
        pillView = null
        lifecycleOwner.onDestroy()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
