package `in`.goldenskaraoke.sankalp

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import `in`.goldenskaraoke.sankalp.ui.GoldenSankalpApp
import platform.UIKit.UIViewController
import `in`.goldenskaraoke.sankalp.platform.GoogleBrowser
import `in`.goldenskaraoke.sankalp.platform.GoogleSecrets

fun installGoogleLogin(
    create: () -> String,
    read: (String) -> String,
    store: (String, String) -> String
) {
    GoogleSecrets.createPair = create
    GoogleSecrets.load = read
    GoogleSecrets.save = store
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    val bridge = remember { PlatformBridge() }
    GoldenSankalpApp(bridge)
}

fun handleIosOAuthUrl(url: String) {
    GoogleBrowser.receive(url)
}

internal var rustLocal: ((String, String) -> String?)? = null

/** Installed by the native host before the first render. No keys or profiles cross this boundary. */
fun installRustLocal(handler: (String, String) -> String?) {
    rustLocal = handler
}

fun installRustExercises(handler: (String) -> String?) {
    `in`.goldenskaraoke.sankalp.brain.PracticeRuntime.install(handler)
}

fun installPrivateCheck(handler: (String) -> String) {
    `in`.goldenskaraoke.sankalp.platform.PrivateLevelCheck.install(handler)
}
