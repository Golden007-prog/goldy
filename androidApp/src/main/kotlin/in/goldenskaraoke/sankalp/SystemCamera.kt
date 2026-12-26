package `in`.goldenskaraoke.sankalp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore

/** Ordinary camera use leaves Goldy out of the photo path entirely. */
internal object SystemCamera {
    const val SAMSUNG = "com.sec.android.app.camera"

    fun openLiveView(context: Context): Boolean = runCatching {
        val locale = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            .getString("active_voice_locale", "en-IN")
        context.startActivity(Intent(context, TouchlessCameraVisionActivity::class.java).apply {
            putExtra(TouchlessCameraVisionActivity.EXTRA_LOCALE, locale)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }.isSuccess

    @Suppress("DEPRECATION")
    fun capturePackage(context: Context): String? = runCatching {
        val manager = context.packageManager
        val request = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
        val preferred = manager.resolveActivity(request, flags)?.activityInfo?.packageName
        val installed = manager.queryIntentActivities(request, flags).map { it.activityInfo.packageName }
        if (SAMSUNG in installed) SAMSUNG else CameraPolicy.preferredPackage(preferred, installed)
    }.getOrNull()

    fun open(context: Context, front: Boolean = false, video: Boolean = false): Boolean {
        fun launch(target: String?): Boolean = runCatching {
            val action = if (video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
            context.startActivity(Intent(action).apply {
                if (front) {
                    putExtra("android.intent.extras.CAMERA_FACING", 1)
                    putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                }
                if (target != null) setPackage(target)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.isSuccess
        val target = capturePackage(context)
        return (target != null && launch(target)) || launch(null)
    }
}

/** The window must still have the same identity, position and size after the camera callback. */
internal data class FinderWindow(val id: Int, val left: Int, val top: Int, val width: Int, val height: Int) {
    fun fits(w: Int, h: Int) = id >= 0 && w in 360..4096 && h in 360..4096 && width == w && height == h
    val edge get() = minOf(width, height) * 4 / 5
    val offsetX get() = (width - edge) / 2
    val offsetY get() = (height - edge) / 2

    /** Accessibility bounds use screen coordinates, but a window screenshot starts at (0, 0). */
    fun intersectsCrop(x: Int, y: Int, right: Int, bottom: Int): Boolean {
        if (x >= right || y >= bottom) return true // Missing geometry cannot rule out overlap.
        val cropLeft = left + offsetX
        val cropTop = top + offsetY
        return x < cropLeft + edge && right > cropLeft && y < cropTop + edge && bottom > cropTop
    }
}

internal object LiveViewPolicy {
    private val privateDetail = Regex(
        """(?i)\b(?:qr|prescription|medicine|medication|dose|dosage|pills?|insulin|licen[cs]e plate|who is this person)\b|""" +
            """आधार|दवाई|दवा की|खुराक|पासपोर्ट|ওষুধ|আধার|மருந்து|మందులు|://|www\.|@|₹"""
    )

    fun privateRequest(question: String) = question.length > 400 || question.count(Char::isDigit) >= 4 ||
        CameraPolicy.sensitive(question) || privateDetail.containsMatchIn(question)
}
