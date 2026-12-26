@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.ShortcutPlan
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

// iOS only offers the public, HTTPS-backed subset in the shortcut list.
internal actual fun launchAppShortcut(plan: ShortcutPlan, result: (Boolean) -> Unit) {
    val url = plan.url?.takeIf { plan.action.publicLink && it.startsWith("https://") }
        ?.let { NSURL.URLWithString(it) }
    if (url == null) {
        result(false)
        return
    }
    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = { result(it) })
}
