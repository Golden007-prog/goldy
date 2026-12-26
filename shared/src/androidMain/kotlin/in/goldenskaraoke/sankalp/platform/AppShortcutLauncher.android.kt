package `in`.goldenskaraoke.sankalp.platform

import android.app.Activity
import android.app.KeyguardManager
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import `in`.goldenskaraoke.sankalp.brain.AppShortcut
import `in`.goldenskaraoke.sankalp.brain.ShortcutForm
import `in`.goldenskaraoke.sankalp.brain.ShortcutLaunch
import `in`.goldenskaraoke.sankalp.brain.ShortcutPlan

// https://developer.android.com/guide/components/intents-common
// https://developer.android.com/identity/providers/calendar-provider
// No phone numbers, recipients, calendar writes, installed-app lookup or accessibility gestures.
private fun shortcutIntent(plan: ShortcutLaunch, ownPackage: String): Intent {
    plan.url?.let { url ->
        val uri = Uri.parse(url)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
        return Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    }
    require(plan is ShortcutPlan)
    val action = plan.action
    return when (action.form) {
        ShortcutForm.Message, ShortcutForm.Note -> if (action == AppShortcut.Sms) {
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", plan.input)
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage(requireNotNull(action.packageName))
                putExtra(Intent.EXTRA_TEXT, plan.input)
            }
        }
        ShortcutForm.Mail -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            setPackage(requireNotNull(action.packageName))
            if (plan.subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, plan.subject)
            putExtra(Intent.EXTRA_TEXT, plan.input)
        }
        ShortcutForm.Event -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
            putExtra(CalendarContract.Events.TITLE, plan.input)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, plan.beginMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, plan.endMillis)
        }
        ShortcutForm.Agenda -> Intent(Intent.ACTION_VIEW,
            ContentUris.withAppendedId(Uri.withAppendedPath(CalendarContract.CONTENT_URI, "time"), plan.beginMillis))
        ShortcutForm.Settings -> when (action) {
            AppShortcut.Captions -> Intent(Settings.ACTION_CAPTIONING_SETTINGS)
            AppShortcut.Alerts -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ownPackage)
            AppShortcut.Accessibility -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            AppShortcut.Night -> Intent(Settings.ACTION_NIGHT_DISPLAY_SETTINGS)
            AppShortcut.Keyboard -> Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
            AppShortcut.Language -> Intent(Settings.ACTION_LOCALE_SETTINGS)
            AppShortcut.DefaultApps -> Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            AppShortcut.Storage -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            AppShortcut.Privacy -> Intent(Settings.ACTION_PRIVACY_SETTINGS)
            else -> error("Unknown setting")
        }
        else -> error("Missing public destination")
    }
}

internal actual fun launchAppShortcut(plan: ShortcutLaunch, result: (Boolean) -> Unit) {
    val host = AndroidBridgeHolder.host?.getContext() as? Activity
    if (host == null || host.isFinishing || host.isDestroyed ||
        host.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false) {
        result(false)
        return
    }
    val accepted = try {
        host.startActivity(shortcutIntent(plan, host.packageName))
        true
    } catch (_: RuntimeException) {
        // Includes missing apps and restricted handlers. Do not redirect a draft to a browser.
        false
    }
    result(accepted)
}
