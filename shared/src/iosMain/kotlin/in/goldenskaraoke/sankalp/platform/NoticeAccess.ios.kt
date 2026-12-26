package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.KnownAppEntry
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest

actual object NoticeAccess {
    actual suspend fun installedApps(): List<KnownAppEntry> = emptyList()
    actual fun connected() = false
    actual fun unlocked() = false
    actual fun rules(bridge: PlatformBridge): List<NoticeDigest.Rule> = emptyList()
    actual fun save(bridge: PlatformBridge, rules: List<NoticeDigest.Rule>) = false
    actual suspend fun read(bridge: PlatformBridge) =
        NoticeDigest.Result("On iPhone, check Notification Centre for updates from other apps.")
    actual fun canOpen(bridge: PlatformBridge, packageName: String) = false
    actual fun open(bridge: PlatformBridge, packageName: String) = false
}
