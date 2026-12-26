package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.KnownAppEntry
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest

/** Explicit user checks only. No permission changes or notification actions. */
expect object NoticeAccess {
    suspend fun installedApps(): List<KnownAppEntry>
    fun connected(): Boolean
    fun unlocked(): Boolean
    fun rules(bridge: PlatformBridge): List<NoticeDigest.Rule>
    fun save(bridge: PlatformBridge, rules: List<NoticeDigest.Rule>): Boolean
    suspend fun read(bridge: PlatformBridge): NoticeDigest.Result
    fun canOpen(bridge: PlatformBridge, packageName: String): Boolean
    fun open(bridge: PlatformBridge, packageName: String): Boolean
}
