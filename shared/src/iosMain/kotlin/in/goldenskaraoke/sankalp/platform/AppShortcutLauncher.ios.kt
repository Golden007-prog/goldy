@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.ShortcutLaunch
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

// iOS only offers the public, HTTPS-backed subset in the shortcut list.
internal actual fun launchAppShortcut(plan: ShortcutLaunch, result: (Boolean) -> Unit) {
    val url = plan.url?.takeIf { it.startsWith("https://") }
        ?.let { NSURL.URLWithString(it) }
    if (url == null) {
        result(false)
        return
    }
    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = { result(it) })
}
