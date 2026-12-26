package `in`.goldenskaraoke.sankalp

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

/** A question samples the active viewfinder once. Merely entering Camera never reads pixels. */
internal object UniversalCameraHudController {
    private const val CAMERA = "com.sec.android.app.camera"
    private const val NO_VIEW = "I can’t see this preview. Try Live view in Goldy’s Voice tab."
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var inCamera = false
    private var current: BookPageReader? = null
    private var work: Job? = null

    fun onForegroundPackageChanged(pkg: String) {
        val active = pkg == CAMERA
        if (!active && (inCamera || current != null)) cancel()
        if (inCamera != active) {
            inCamera = active
            SkydiveOverlayService.instance?.setCameraHudMode(active)
        }
    }

    fun cancel() {
        current?.cancel()
        current = null
        work?.cancel()
        work = null
    }

    fun isSceneFollowUp(text: String) = inCamera && WakeWordMatcher.extractAfterWake(text).second in setOf(
        "what is happening", "what is going on", "what's going on", "and now", "what about now",
        "ab kya dikh raha hai", "अब क्या दिख रहा है", "এখন কী দেখছো"
    )

    private fun optedIn(ctx: Context, owner: String) =
        ctx.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            .getString("camera_questions_v1_" + owner, "") == "yes"

    fun ask(context: Context, question: String, locale: String): String {
        if (CameraPolicy.sensitive(question)) return "Keep private details out of view."
        if (TouchlessCameraVisionActivity.askIfVisible(question)) return ""
        val owner = ReminderReceiver.currentOwner(context) ?: return "Sign in to use camera questions."
        if (CameraPolicy.startsWithBook(question)) {
            return runCatching {
                context.startActivity(Intent(context, TouchlessCameraVisionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(TouchlessCameraVisionActivity.EXTRA_QUESTION, question)
                    .putExtra(TouchlessCameraVisionActivity.EXTRA_LOCALE, locale))
                "Opening the page reader."
            }.getOrDefault(NO_VIEW)
        }
        val service = SankalpAccessibilityService.instance
        if (Build.VERSION.SDK_INT < 34 || service == null || !optedIn(context, owner)) {
            if (!inCamera) SystemCamera.open(context)
            return "In Goldy, open Voice, then Camera to enable questions."
        }
        if (!inCamera && service.rootInActiveWindow?.packageName != CAMERA) {
            if (!SystemCamera.open(context)) return NO_VIEW
            return "Point the camera and ask, Hey Goldy, what do you see?"
        }
        val window = windowId(service, owner) ?: return NO_VIEW
        if (current != null) return "I’m still checking the view."
        val request = BookPageReader()
        current = request
        SkydiveOverlayService.instance?.showAmbientCapsule("Looking…", "Keep the subject in the centre.", "reader")
        fun finish(result: PhotoResult) {
            if (current !== request) return
            current = null
            work?.cancel()
            if (window != windowId(service, owner)) return
            SkydiveOverlayService.instance?.showAmbientCapsule("Camera", result.text, "reader")
            if (!result.speech.isNullOrBlank()) AndroidAudioCoordinator.playBase64Wav(result.speech)
            else AndroidAudioCoordinator.speakQuickLocal(result.text.take(300))
        }
        work = scope.launch {
            delay(18_000)
            if (current === request) {
                request.cancel()
                finish(PhotoResult("The view took too long. Ask again when you’re ready."))
            }
        }
        try {
            service.takeScreenshotOfWindow(window, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onFailure(errorCode: Int) = finish(PhotoResult(NO_VIEW))
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val hardware = result.hardwareBuffer
                    if (current !== request || windowId(service, owner) != window) {
                        hardware.close()
                        if (current === request) cancel()
                        return
                    }
                    scope.launch {
                        try {
                            val bitmap = withContext(Dispatchers.Default) {
                                runCatching { crop(result) }.getOrNull()
                            }
                            if (bitmap == null) return@launch finish(PhotoResult(NO_VIEW))
                            try {
                                val jpeg = withContext(Dispatchers.Default) {
                                    val output = ByteArrayOutputStream()
                                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
                                    output.toByteArray()
                                }
                                try {
                                    if (current !== request || windowId(service, owner) != window) return@launch
                                    val reply = withContext(Dispatchers.IO) {
                                        request.read(service, ReviewedPage(jpeg, bitmap, owner), false, false, question, locale)
                                    }
                                    finish(reply)
                                } finally { jpeg.fill(0) }
                            } finally { bitmap.recycle() }
                        } catch (_: Exception) {
                            finish(PhotoResult(NO_VIEW))
                        } finally {
                            hardware.close()
                            if (current === request) cancel()
                        }
                    }
                }
            })
        } catch (_: Exception) {
            cancel()
            return NO_VIEW
        }
        return ""
    }

    // Fail closed on lock, overlays, secure/absent windows, gallery, app changes and unknown camera UIs.
    @RequiresApi(34)
    private fun windowId(service: SankalpAccessibilityService, owner: String): Int? = runCatching {
        if (service !== SankalpAccessibilityService.instance || owner != ReminderReceiver.currentOwner(service) ||
            !optedIn(service, owner) || service.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !service.getSystemService(PowerManager::class.java).isInteractive ||
            GoldyClonedCallAutopilot.activeSession() != null) return null
        val root = service.rootInActiveWindow ?: return null
        if (root.packageName?.toString() != CAMERA || !root.isVisibleToUser) return null
        val win = root.window ?: return null
        if (!win.isActive || !win.isFocused || win.type != AccessibilityWindowInfo.TYPE_APPLICATION || win.id < 0) return null
        fun visible(name: String) = root.findAccessibilityNodeInfosByViewId("$CAMERA:id/$name")
            .any { it.isVisibleToUser && it.packageName?.toString() == CAMERA }
        if (!visible("normal_center_button") || !visible("zoom_button_list_layout") || !visible("shooting_mode_list")) return null
        win.id
    }.getOrNull()

    @RequiresApi(34)
    private fun crop(result: AccessibilityService.ScreenshotResult): Bitmap? {
        val source = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) ?: return null
        try {
            val w = source.width
            val h = source.height
            if (w !in 360..4096 || h !in 360..4096) return null
            // Centre square excludes the gallery thumbnail, shutter, status icons and mode controls.
            val edge = minOf(w, h) * 4 / 5
            val middle = Bitmap.createBitmap(source, (w - edge) / 2, (h - edge) / 2, edge, edge)
            val view = try { middle.copy(Bitmap.Config.ARGB_8888, false) } finally { middle.recycle() } ?: return null
            var low = 255
            var high = 0
            for (x in edge / 8 until edge * 7 / 8 step 19) for (y in edge / 8 until edge * 7 / 8 step 19) {
                val v = Color.green(view.getPixel(x, y))
                low = minOf(low, v)
                high = maxOf(high, v)
            }
            if (high - low < 14) { view.recycle(); return null }
            return view
        } finally { source.recycle() }
    }
}
