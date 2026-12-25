package `in`.goldenskaraoke.sankalp

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.ui.GoldenSankalpApp
import platform.UIKit.UIViewController

object IosOAuthBus {
    var onDeepLink: ((String) -> Unit)? = null
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    val bridge = remember { PlatformBridge() }
    GoldenSankalpApp(bridge)
}

fun handleIosOAuthUrl(url: String) {
    IosOAuthBus.onDeepLink?.invoke(url)
}
