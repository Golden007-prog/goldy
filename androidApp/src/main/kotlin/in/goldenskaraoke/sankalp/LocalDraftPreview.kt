package `in`.goldenskaraoke.sankalp

import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.VoiceLevel
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The generic typing route has no selected target. Offer a local, unsent draft in Goldy only. */
internal object LocalDraftPreview {
    private fun activity(context: Context): MainActivity? {
        val host = AndroidBridgeHolder.host as? MainActivity ?: return null
        if (Looper.myLooper() != Looper.getMainLooper() || host.isFinishing || host.isDestroyed ||
            !host.hasWindowFocus() || !SkydiveOverlayService.appForeground || host.isInMultiWindowMode ||
            (context !== host && context !== SkydiveOverlayService.instance) ||
            host.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false ||
            host.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false ||
            GoldyClonedCallAutopilot.activeSession() != null || AndroidAudioCoordinator.isManualRecording) return null
        return host
    }

    fun available(context: Context) = activity(context) != null && ReminderReceiver.currentOwner(context) != null

    fun show(context: Context, text: String): String {
        if (!NativeActionPolicy.canPreview(text)) return LocalCommands.BLOCKED
        val owner = ReminderReceiver.currentOwner(context) ?: return NativeActionPolicy.NO_FIELD
        val host = activity(context) ?: return NativeActionPolicy.NO_FIELD
        val epoch = AndroidAudioCoordinator.interruptionEpoch
        val prefs = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        val editor = EditText(host).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_NONE
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            isSaveEnabled = false
            minLines = 3
            maxLines = 8
            hint = "Edit your draft"
            setText(text)
            setSelection(text.length)
        }
        val dialog = AlertDialog.Builder(host)
            .setTitle("Review your draft")
            .setMessage("Edit here. Nothing is sent or copied. Closing discards the draft.")
            .setView(editor)
            .setNegativeButton("Close", null)
            .create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            if (owner != ReminderReceiver.currentOwner(context)) dialog.dismiss()
        }
        if (owner != ReminderReceiver.currentOwner(context) || activity(context) !== host ||
            epoch != AndroidAudioCoordinator.interruptionEpoch) return NativeActionPolicy.NO_FIELD
        if (runCatching { dialog.show() }.isFailure) return NativeActionPolicy.NO_FIELD
        prefs.registerOnSharedPreferenceChangeListener(listener)
        val stopped = host.lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) {
            VoiceLevel.stops.first()
            dialog.dismiss()
        }
        val destroy = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = dialog.dismiss()
        }
        host.lifecycle.addObserver(destroy)
        dialog.setOnDismissListener {
            stopped.cancel()
            host.lifecycle.removeObserver(destroy)
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            editor.text?.clear()
        }
        return "Review the draft in Goldy."
    }
}
