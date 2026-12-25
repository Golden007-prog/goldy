package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import `in`.goldenskaraoke.sankalp.model.ExclusiveCameraMode

/**
 * Chapter 28: Dynamically detects every installed camera & social-camera app
 * (Samsung, Pixel, Xiaomi, Instagram, Snapchat, WhatsApp) and morphs the floating
 * Skydive pill into a top-bezel 8-mode AR lens bar clearing the bottom 164dp shutter zone.
 */
class UniversalCameraHudController(context: Context) {

    private val cameraPackages: Set<String> = buildSet {
        runCatching {
            val pm = context.packageManager
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            pm.queryIntentActivities(intent, 0).forEach { add(it.activityInfo.packageName) }
        }
        addAll(
            listOf(
                "com.sec.android.app.camera",
                "com.android.camera",
                "com.android.camera2",
                "com.google.android.GoogleCamera",
                "com.oneplus.camera",
                "com.oplus.camera",
                "com.instagram.android",
                "com.snapchat.android",
                "com.whatsapp"
            )
        )
    }

    fun isCameraPackage(pkg: String): Boolean = pkg in cameraPackages

    fun onForegroundPackageChanged(pkgName: String) {
        if (pkgName == "in.goldenskaraoke.sankalp") return
        if (isCameraPackage(pkgName)) {
            SkydiveOverlayService.instance?.setCameraHudMode(true, ExclusiveCameraMode.LIVE_SIGN_MENU_AR)
        } else {
            SkydiveOverlayService.instance?.setCameraHudMode(false, ExclusiveCameraMode.LIVE_SIGN_MENU_AR)
        }
    }
}
