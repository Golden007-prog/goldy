package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.KnownAppEntry
import `in`.goldenskaraoke.sankalp.brain.NoticeDigest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.StatusBarNotification
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android owns the listener. This accessor never requests system access, wakes
 * the screen, executes notification intents or retains notification contents. */
actual object NoticeAccess {
    @Volatile private var listener: WeakReference<NotificationListenerService>? = null

    @Synchronized fun attach(service: NotificationListenerService) {
        if (listener?.get() === service) return
        listener = WeakReference(service)
        NoticeDigest.invalidate()
    }

    @Synchronized fun detach(service: NotificationListenerService) {
        if (listener?.get() !== service) return
        listener = null
        NoticeDigest.invalidate()
    }

    /** No notification text is requested by these callbacks. The foreground
     * UI decides if and when to refresh once the device is unlocked. */
    fun onChanged(service: NotificationListenerService, packageName: String, sameUser: Boolean) {
        if (!sameUser || listener?.get() !== service) return
        val bridge = PlatformBridge()
        val account = owner(bridge) ?: return
        val stored = bridge.getLocalPref(key(account))
        if (stored.isNotBlank() && "$packageName," in stored &&
            NoticeDigest.decode(stored).any { it.packageName == packageName } &&
            account == owner(bridge)) NoticeDigest.invalidate()
    }

    private fun app() = AndroidAudioCoordinator.resolveContext()?.applicationContext

    actual fun connected(): Boolean {
        val service = listener?.get() ?: return false
        return runCatching {
            Build.VERSION.SDK_INT < 27 || service.getSystemService(NotificationManager::class.java)
                ?.isNotificationListenerAccessGranted(ComponentName(service, service.javaClass)) == true
        }.getOrDefault(false)
    }

    actual fun unlocked(): Boolean {
        val context = app() ?: return false
        return runCatching {
            val lock = context.getSystemService(KeyguardManager::class.java) ?: return false
            val users = context.getSystemService(UserManager::class.java) ?: return false
            val personal = when {
                Build.VERSION.SDK_INT >= 33 -> !users.isProfile
                Build.VERSION.SDK_INT >= 30 -> !users.isManagedProfile
                else -> users.isSystemUser
            }
            personal && users.isUserUnlocked && !lock.isDeviceLocked && !lock.isKeyguardLocked &&
                context.getSystemService(PowerManager::class.java)?.isInteractive == true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun installed(context: Context): Map<String, Int> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val current = Process.myUserHandle()
        return buildMap {
            for (candidate in context.packageManager.queryIntentActivities(launcher, 0)) {
                val activity = candidate.activityInfo ?: continue
                val info = activity.applicationInfo ?: continue
                if (info.enabled && activity.enabled && info.packageName in NoticeDigest.catalog &&
                    UserHandle.getUserHandleForUid(info.uid) == current) put(info.packageName, info.uid)
            }
        }
    }

    actual suspend fun installedApps(): List<KnownAppEntry> = withContext(Dispatchers.IO) {
        val context = app() ?: return@withContext emptyList()
        if (!unlocked()) return@withContext emptyList()
        val apps = runCatching {
            installed(context).keys.mapNotNull { NoticeDigest.catalog[it] }.sortedBy { it.canonicalName.lowercase() }
        }.getOrDefault(emptyList())
        if (unlocked()) apps else emptyList()
    }

    private fun owner(bridge: PlatformBridge): String? =
        bridge.getLocalPref("auth_user_id").takeIf { it.isNotBlank() &&
            bridge.getLocalPref("auth_access_token").isNotBlank() }

    private fun key(account: String) = "notice_rules_v1_$account"

    actual fun rules(bridge: PlatformBridge): List<NoticeDigest.Rule> {
        val account = owner(bridge) ?: return emptyList()
        if (!unlocked()) return emptyList()
        val result = NoticeDigest.decode(bridge.getLocalPref(key(account)))
        return if (account == owner(bridge)) result else emptyList()
    }

    actual fun save(bridge: PlatformBridge, rules: List<NoticeDigest.Rule>): Boolean {
        val account = owner(bridge) ?: return false
        val encoded = NoticeDigest.encode(rules) ?: return false
        if (!unlocked() || account != owner(bridge)) return false
        bridge.setLocalPref(key(account), encoded)
        if (account != owner(bridge) || bridge.getLocalPref(key(account)) != encoded) return false
        NoticeDigest.invalidate()
        return true
    }

    actual fun canOpen(bridge: PlatformBridge, packageName: String): Boolean {
        val context = app() ?: return false
        val account = owner(bridge) ?: return false
        if (!connected() || rules(bridge).none { it.packageName == packageName }) return false
        val found = runCatching {
            context.packageManager.getLaunchIntentForPackage(packageName)?.component?.packageName == packageName
        }.getOrDefault(false)
        return found && unlocked() && owner(bridge) == account
    }

    /** Only invoked by an explicit tap. Build a fresh launcher intent, never
     * reuse the notification content intent, actions, data, or extras. */
    @Suppress("DEPRECATION")
    actual fun open(bridge: PlatformBridge, packageName: String): Boolean {
        val context = app() ?: return false
        val account = owner(bridge) ?: return false
        if (!canOpen(bridge, packageName)) return false
        return runCatching {
            val manager = context.packageManager
            val target = manager.getLaunchIntentForPackage(packageName)?.component ?: return false
            if (target.packageName != packageName) return false
            val intent = Intent.makeMainActivity(target).setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val info = manager.resolveActivity(intent, 0)?.activityInfo ?: return false
            if (info.packageName != packageName || !info.enabled || !info.exported ||
                UserHandle.getUserHandleForUid(info.applicationInfo.uid) != Process.myUserHandle()) return false
            if (account != owner(bridge) || !connected() || rules(bridge).none { it.packageName == packageName } ||
                !unlocked()) return false
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun permissionMissing() = NoticeDigest.Result("To check alerts, allow notification access for Goldy in Settings.")
    private fun hidden() = NoticeDigest.Result("Unlock your phone to check alerts.")

    actual suspend fun read(bridge: PlatformBridge): NoticeDigest.Result {
        if (!unlocked()) return hidden()
        val account = owner(bridge) ?: return NoticeDigest.Result("Sign in to check your selected apps.")
        val preferences = bridge.getLocalPref(key(account))
        val rules = NoticeDigest.decode(preferences)
        if (rules.isEmpty()) return NoticeDigest.Result("Choose an app and a rule first.")
        val service = listener?.get() ?: return permissionMissing()
        fun valid() = unlocked() && connected() && listener?.get() === service &&
            account == owner(bridge) && bridge.getLocalPref(key(account)) == preferences

        val digest = withContext(Dispatchers.IO) {
            try {
                if (!valid()) return@withContext hidden()
                val packages = installed(service)
                val allowed = rules.map { it.packageName }.filter { it in packages }.toSet()
                if (allowed.isEmpty()) return@withContext NoticeDigest.Result("No selected apps are installed.")
                val rankings = service.currentRanking ?: return@withContext permissionMissing()
                if (!valid()) return@withContext hidden()
                val posted = service.activeNotifications ?: return@withContext permissionMissing()
                val signals = posted.asSequence().mapNotNull { notification ->
                    runCatching { project(notification, allowed, packages, rankings) }.getOrNull()
                }
                NoticeDigest.summarize(signals, rules, System.currentTimeMillis())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                NoticeDigest.Result("I couldn’t check alerts. Try again in a moment.")
            }
        }
        return if (valid()) digest else hidden()
    }

    private fun excludedVisibility(value: Int) =
        value == Notification.VISIBILITY_PRIVATE || value == Notification.VISIBILITY_SECRET

    @Suppress("DEPRECATION")
    private fun project(
        entry: StatusBarNotification, allowed: Set<String>, installed: Map<String, Int>,
        rankings: NotificationListenerService.RankingMap
    ): NoticeDigest.Signal? {
        val pkg = entry.packageName
        if (pkg !in allowed || entry.user != Process.myUserHandle() ||
            (Build.VERSION.SDK_INT >= 29 && (installed[pkg] != entry.uid || entry.opPkg != pkg))) return null
        val notification = entry.notification ?: return null
        if (notification.visibility != Notification.VISIBILITY_PUBLIC ||
            notification.flags and (Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY) != 0 ||
            notification.category in ignoredCategories) return null
        val ranking = Ranking()
        if (!rankings.getRanking(entry.key, ranking) || ranking.importance !in 1..5 ||
            (Build.VERSION.SDK_INT >= 28 && ranking.isSuspended) ||
            (Build.VERSION.SDK_INT >= 31 && excludedVisibility(ranking.lockscreenVisibilityOverride))) return null
        val channel = ranking.channel ?: return null
        if (excludedVisibility(channel.lockscreenVisibility)) return null

        // Only approved, public notifications reach this point. Keep all text
        // local to classification, including hidden previews and button labels.
        val extras = notification.extras ?: return null
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.takeIf { it.isNotBlank() } ?: return null
        if (body.length > 4096) return null
        val fields = StringBuilder()
        fun add(value: CharSequence?) {
            if (value == null) return
            require(value.length <= 4096 - fields.length - 1)
            fields.append(' ').append(value)
        }
        for (name in visibleFields) add(extras.getCharSequence(name))
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach(::add)
        for (name in messageFields) {
            extras.getParcelableArray(name)?.forEach {
                val message = it as? Bundle ?: return null
                add(message.getCharSequence("text"))
                add(message.getCharSequence("sender"))
            }
        }
        notification.actions?.forEach { add(it.title) }
        val sender = when {
            (Build.VERSION.SDK_INT >= 28 && extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) ||
                (Build.VERSION.SDK_INT < 28 && extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null) ->
                NoticeDigest.Sender.GROUP
            (Build.VERSION.SDK_INT >= 28 && !(extras.get(Notification.EXTRA_PEOPLE_LIST) as? List<*>).isNullOrEmpty()) ||
                !extras.getStringArray(Notification.EXTRA_PEOPLE).isNullOrEmpty() -> NoticeDigest.Sender.DIRECT
            else -> NoticeDigest.Sender.APP
        }
        val category = when {
            Build.VERSION.SDK_INT >= 31 && notification.category == Notification.CATEGORY_MISSED_CALL ->
                NoticeDigest.Type.MISSED_CALL
            notification.category == Notification.CATEGORY_EVENT -> NoticeDigest.Type.MEETING
            notification.category == Notification.CATEGORY_REMINDER -> NoticeDigest.Type.REMINDER
            else -> null
        }
        return NoticeDigest.classify(pkg, entry.key, entry.postTime, ranking.importance, sender,
            !notification.actions.isNullOrEmpty(), visible = true, sameUser = true, allowed = allowed,
            body = body.toString(), extra = fields.toString(), category = category)
    }

    private val ignoredCategories = setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_SERVICE,
        Notification.CATEGORY_SYSTEM, Notification.CATEGORY_PROMO, Notification.CATEGORY_PROGRESS,
        Notification.CATEGORY_TRANSPORT)
    private val visibleFields = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG,
        Notification.EXTRA_BIG_TEXT, Notification.EXTRA_INFO_TEXT, Notification.EXTRA_SUMMARY_TEXT,
        Notification.EXTRA_SUB_TEXT, Notification.EXTRA_CONVERSATION_TITLE)
    private val messageFields = listOf(Notification.EXTRA_MESSAGES, Notification.EXTRA_HISTORIC_MESSAGES)
}
