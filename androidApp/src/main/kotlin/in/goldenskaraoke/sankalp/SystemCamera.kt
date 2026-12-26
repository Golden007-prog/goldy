package `in`.goldenskaraoke.sankalp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore

/** Ordinary camera use leaves Goldy out of the photo path entirely. */
internal object SystemCamera {
    @Suppress("DEPRECATION")
    fun capturePackage(context: Context): String? {
        val manager = context.packageManager
        val request = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
        val preferred = manager.resolveActivity(request, flags)?.activityInfo?.packageName
        val installed = manager.queryIntentActivities(request, flags).map { it.activityInfo.packageName }
        return CameraPolicy.preferredPackage(preferred, installed)
    }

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
        val target = runCatching { capturePackage(context) }.getOrNull()
        return (target != null && launch(target)) || launch(null)
    }
}
