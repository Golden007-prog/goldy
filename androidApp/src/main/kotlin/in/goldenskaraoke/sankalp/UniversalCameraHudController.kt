package `in`.goldenskaraoke.sankalp

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

/** A question samples the active viewfinder once. Merely entering Camera never reads pixels. */
internal object UniversalCameraHudController {
    private const val CAMERA = SystemCamera.SAMSUNG
    private const val NO_VIEW = "I can’t read this preview. Say “Hey Goldy, open Live view” or choose Live view in Voice."
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var inCamera = false
    @Volatile private var approved = false
    private var turn = 0L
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
        SnapchatSupport.clearPreview()
        turn++
        approved = false
        GoldyTouchlessVoiceEngine.clearCameraFollowUp()
        current?.cancel()
        current = null
        work?.cancel()
        work = null
    }

    // Read from the recorder thread. Window and consent checks run again on the main thread.
    fun previewActive() = (inCamera && approved) || TouchlessCameraVisionActivity.voicePreviewActive()

    fun cameraForeground(): Boolean {
        val service = SankalpAccessibilityService.instance ?: return false
        val pkg = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        return if (pkg == null) inCamera else pkg == CAMERA
    }

    fun isSceneFollowUp(text: String) = previewActive() && BasicActions90kEngine.cameraFollowUp(text) != null

    fun followUpQuestion(text: String) = if (inCamera || TouchlessCameraVisionActivity.voicePreviewActive())
        BasicActions90kEngine.cameraFollowUp(text) else null

    private fun optedIn(ctx: Context, owner: String) =
        ctx.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            .getString("camera_questions_v1_" + owner, "") == "yes"

    fun ask(context: Context, question: String, locale: String): String {
        if (LiveViewPolicy.privateRequest(question)) return "Keep private details out of view. Only ask about ordinary objects or signs."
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
        if (Build.VERSION.SDK_INT < 34 || SystemCamera.capturePackage(context) != CAMERA) return NO_VIEW
        if (!optedIn(context, owner)) return "Open Voice, then Camera in Goldy to allow Samsung Camera questions."
        if (service == null) return "Use Live view in Voice, or allow camera questions in Accessibility."
        if (!inCamera && runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull() != CAMERA) {
            if (!SystemCamera.open(context)) return NO_VIEW
            return "Point the camera at the subject. Say “Hey Goldy” and ask your question again."
        }
        val window = viewfinder(service, owner) ?: return NO_VIEW
        if (current != null) return "I’m still checking the view."
        onForegroundPackageChanged(CAMERA)
        GoldyTouchlessVoiceEngine.clearCameraFollowUp()
        approved = false
        val started = ++turn
        val request = BookPageReader()
        current = request
        fun visible() = inCamera && started == turn && window == viewfinder(service, owner)
        SkydiveOverlayService.instance?.showAmbientCapsule("Looking…", "Keep the subject in the centre.", "reader")
        fun finish(result: PhotoResult) {
            if (current !== request) return
            current = null
            work?.cancel()
            if (!visible()) return
            SkydiveOverlayService.instance?.showAmbientCapsule("Camera", result.text, "reader")
            if (!result.answered) {
                AndroidAudioCoordinator.speakQuickLocal(result.text)
                return
            }
            AndroidAudioCoordinator.playCameraAnswer(result.speech, result.text) {
                scope.launch {
                    if (visible()) {
                        approved = true
                        GoldyTouchlessVoiceEngine.armCameraFollowUp(service, owner)
                    }
                }
            }
        }
        work = scope.launch {
            delay(18_000)
            if (current === request) {
                request.cancel()
                finish(PhotoResult("The view took too long. Ask again when you’re ready."))
            }
        }
        try {
            service.takeScreenshotOfWindow(window.id, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onFailure(errorCode: Int) = finish(PhotoResult(NO_VIEW))
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val hardware = result.hardwareBuffer
                    if (current !== request || !visible()) {
                        hardware.close()
                        if (current === request) cancel()
                        return
                    }
                    scope.launch {
                        try {
                            val bitmap = withContext(Dispatchers.Default) {
                                runCatching { crop(result, window) }.getOrNull()
                            }
                            if (bitmap == null) return@launch finish(PhotoResult(NO_VIEW))
                            try {
                                val jpeg = withContext(Dispatchers.Default) {
                                    val output = ByteArrayOutputStream()
                                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
                                    output.toByteArray()
                                }
                                try {
                                    if (current !== request || !visible()) return@launch
                                    val reply = withContext(Dispatchers.IO) {
                                        request.read(service, ReviewedPage(jpeg, bitmap, owner), false, false, question, locale) {
                                            current === request && visible()
                                        }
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
    private fun viewfinder(service: SankalpAccessibilityService, owner: String): FinderWindow? = runCatching {
        val lock = service.getSystemService(KeyguardManager::class.java) ?: return null
        if (service !== SankalpAccessibilityService.instance || owner != ReminderReceiver.currentOwner(service) ||
            !optedIn(service, owner) || lock.isKeyguardLocked || lock.isDeviceLocked ||
            !service.getSystemService(PowerManager::class.java).isInteractive ||
            service.getSystemService(AudioManager::class.java)?.mode != AudioManager.MODE_NORMAL ||
            GoldyClonedCallAutopilot.activeSession() != null) return null
        val root = service.rootInActiveWindow ?: return null
        if (!root.refresh() || root.packageName?.toString() != CAMERA || !root.isVisibleToUser) return null
        val win = root.window ?: return null
        if (!win.isActive || !win.isFocused || win.type != AccessibilityWindowInfo.TYPE_APPLICATION ||
            win.id < 0 || win.id != root.windowId || win.displayId != 0 || win.isInPictureInPictureMode) return null
        val bounds = Rect().also { win.getBoundsInScreen(it) }
        val window = FinderWindow(win.id, bounds.left, bounds.top, bounds.width(), bounds.height())
        if (!window.fits(bounds.width(), bounds.height())) return null
        fun controls(name: String) = root.findAccessibilityNodeInfosByViewId("$CAMERA:id/$name")
            .filter { it.isVisibleToUser && it.windowId == win.id && it.packageName?.toString() == CAMERA }
        val shutter = controls("normal_center_button")
        if (shutter.size != 1 || controls("zoom_button_list_layout").isEmpty() ||
            controls("shooting_mode_list").isEmpty()) return null
        // A small thumbnail beside the shutter is normal. The crop must not include either one.
        for (control in shutter + controls("quick_view") + controls("thumbnail_button") +
            controls("gallery_view") + controls("image_review")) {
            val area = Rect().also { control.getBoundsInScreen(it) }
            if (window.intersectsCrop(area.left, area.top, area.right, area.bottom)) return null
        }
        window
    }.getOrNull()

    @RequiresApi(34)
    private fun crop(result: AccessibilityService.ScreenshotResult, window: FinderWindow): Bitmap? {
        val source = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) ?: return null
        try {
            val w = source.width
            val h = source.height
            if (!window.fits(w, h)) return null
            // Centre square excludes the gallery thumbnail, shutter, status icons and mode controls.
            val edge = window.edge
            val middle = Bitmap.createBitmap(source, window.offsetX, window.offsetY, edge, edge)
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
