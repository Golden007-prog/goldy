package `in`.goldenskaraoke.sankalp.ui

import android.content.pm.ApplicationInfo
import `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder

internal actual fun cursorDebugBuild(): Boolean {
    val flags = AndroidBridgeHolder.host?.getContext()?.applicationInfo?.flags ?: return false
    return flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
}
