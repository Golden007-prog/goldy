package `in`.goldenskaraoke.sankalp

import android.Manifest
import `in`.goldenskaraoke.sankalp.brain.CursorDraft
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import `in`.goldenskaraoke.sankalp.brain.CursorBox
import `in`.goldenskaraoke.sankalp.brain.CursorEvidence
import `in`.goldenskaraoke.sankalp.brain.CursorDispatch
import `in`.goldenskaraoke.sankalp.brain.CursorLabel
import `in`.goldenskaraoke.sankalp.brain.CursorSpeed
import `in`.goldenskaraoke.sankalp.brain.CursorAppearance
import `in`.goldenskaraoke.sankalp.brain.CursorFeedbackMode
import `in`.goldenskaraoke.sankalp.brain.CursorApp
import `in`.goldenskaraoke.sankalp.brain.CursorCommand
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.brain.CursorMode
import `in`.goldenskaraoke.sankalp.brain.CursorMark
import `in`.goldenskaraoke.sankalp.brain.CursorOptions
import `in`.goldenskaraoke.sankalp.brain.CursorPolicy
import `in`.goldenskaraoke.sankalp.brain.CursorScreen
import `in`.goldenskaraoke.sankalp.brain.CursorSelection
import `in`.goldenskaraoke.sankalp.brain.CursorStep
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder
import `in`.goldenskaraoke.sankalp.ui.CursorAnchors

/** One short-lived selection. All UI changes and clicks are serialized on the main thread. */
internal object GoldyCursor {
    private data class Session(
        val selection: CursorSelection, val revision: Long, val pointer: CursorPointer,
        val draft: String?, val hint: String
    )
    private data class Pending(val evidence: CursorEvidence, val screen: CursorScreen, val draft: String?, var expected: CursorScreen? = null)
    @Volatile private var pending: Pending? = null
    private val dispatch = CursorDispatch()
    private data class Frame(val screen: CursorScreen, val nodes: CursorNodes? = null)
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = clear()
    }
    @Volatile private var session: Session? = null
    val revision get() = CursorControls.revision
    @Volatile private var homeDraft: RustCursor.Draft? = null
    val active: Boolean get() = homeDraft?.lease?.active(SystemClock.elapsedRealtime(), revision) == true ||
        pending?.evidence?.valid(SystemClock.elapsedRealtime(), revision) == true || session?.let {
        it.revision == revision && it.selection.current(SystemClock.elapsedRealtime(), it.selection.screen)
    } == true

    fun recognizes(text: String) = CursorControls.parse(text, active) != null

    private fun options(context: Context, owner: String) = CursorOptions.decode(
        context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            .getString(CursorOptions.key(owner), null).orEmpty()
    )

    private fun appearance(context: Context) = CursorAppearance.decode(
        context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            .getString(CursorAppearance.key(ReminderReceiver.currentOwner(context).orEmpty()), null).orEmpty()
    )
    fun speak(context: Context) = CursorAppearance.allowSpeech(ReminderReceiver.currentOwner(context).orEmpty()) { key ->
        context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE).getString(key, null).orEmpty()
    }
    fun caption(context: Context) = appearance(context).feedback != CursorFeedbackMode.Spoken

    fun enabled(context: Context) = ReminderReceiver.currentOwner(context)?.let { options(context, it).enabled } == true

    fun clear() {
        CursorControls.invalidate()
        homeDraft = null
        pending = null
        val stale = session ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) remove(stale) else main.post { remove(stale) }
    }

    private fun remove(stale: Session) {
        if (session !== stale) return
        session = null
        main.removeCallbacks(checkVisible)
        runCatching { stale.pointer.context.unregisterReceiver(screenOff) }
        CursorAnchors.onScreenExit = null
        stale.pointer.hide()
    }

    private fun finish(message: String): String {
        clear()
        return message
    }

    private fun safe(context: Context, owner: String, typedGuide: Boolean = false): Boolean {
        val lock = context.getSystemService(KeyguardManager::class.java) ?: return false
        if (lock.isDeviceLocked || lock.isKeyguardLocked ||
            context.getSystemService(PowerManager::class.java)?.isInteractive != true ||
            context.getSystemService(AudioManager::class.java)?.mode != AudioManager.MODE_NORMAL ||
            GoldyClonedCallAutopilot.activeSession() != null || UniversalCameraHudController.previewActive() ||
            AndroidAudioCoordinator.isManualRecording || owner != ReminderReceiver.currentOwner(context)) return false
        if (context is MainActivity) return context === AndroidBridgeHolder.host && context.hasWindowFocus()
        if (context !== SkydiveOverlayService.instance || !SkydiveOverlayService.isRunning ||
            !Settings.canDrawOverlays(context)) return false
        if (typedGuide) return true
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            context.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE).getBoolean("always_listen_v43", false) &&
            VoiceIdentityVerifier.isReadyForHandsFree(context)
    }

    private fun frame(context: Context, owner: String, typedGuide: Boolean = false): Frame? {
        if (!safe(context, owner, typedGuide)) return null
        val options = options(context, owner)
        if (!options.enabled) return null
        if (SkydiveOverlayService.appForeground) {
            val activity = AndroidBridgeHolder.host as? MainActivity ?: return null
            val parent = activity.window.decorView
            if (!activity.hasWindowFocus() || !parent.isShown || !parent.isAttachedToWindow ||
                activity.isInPictureInPictureMode || activity.isInMultiWindowMode) return null
            val bars = ViewCompat.getRootWindowInsets(parent)?.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()) ?: return null
            val area = CursorBox(bars.left, bars.top, parent.width - bars.right, parent.height - bars.bottom)
            val display = parent.display ?: return null
            if (!area.valid() || display.displayId != 0) return null
            val controls = CursorAnchors.visible(owner).filter(area::contains)
            // No registered controls means a private sheet, sign-in, or an unsettled layout.
            if (controls.isEmpty()) return null
            return Frame(CursorScreen(owner, CursorApp.Goldy, options.goldy, System.identityHashCode(parent) and Int.MAX_VALUE,
                controls, area, parent.resources.displayMetrics.density,
                display.rotation, display.displayId, parent.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL))
        }
        if (context !== SkydiveOverlayService.instance ||
            (options.youtube == CursorMode.Off && options.maps == CursorMode.Off && options.fixture == CursorMode.Off)) return null
        val service = SankalpAccessibilityService.instance ?: return null
        val nodes = CursorNodes.read(service, owner, options, session?.pointer?.overlayWindowId) ?: return null
        if (nodes.screen.targets.isEmpty() && nodes.screen.resultNumber == null) return null
        return Frame(nodes.screen, nodes)
    }

    /** The microphone-off capsule can only request visual guidance. No path from here to activate(). */
    fun typedGuide(context: SkydiveOverlayService, text: String): String {
        if (Looper.myLooper() != Looper.getMainLooper()) return finish(CursorPolicy.STALE)
        val intent = CursorControls.parse(text)
        if (intent == CursorCommand.Hide || intent == CursorCommand.Yield) return finish("Cursor hidden.")
        if (intent !is CursorCommand.Point && intent != CursorCommand.Show && intent != CursorCommand.Grid)
            return finish(CursorPolicy.MANUAL)
        NativeActionPolicy.halt(text)?.let { return finish(CursorPolicy.MANUAL) }
        LocalCommands.handleChecked(text) { LocalCommands.Step.Halt(CursorPolicy.MANUAL) }?.let { return finish(it) }
        return runCatching {
            val owner = ReminderReceiver.currentOwner(context) ?: return finish(CursorPolicy.MANUAL)
            val stamp = revision
            val screen = frame(context, owner, typedGuide = true)?.screen ?: return finish(CursorPolicy.UNAVAILABLE)
            val step = RustCursor(owner, SystemClock.elapsedRealtimeNanos(), stamp, SystemClock.elapsedRealtime(),
                text, intent, screen, null, options(context, owner), appearance(context), typedGuide = true).resolve()
            if (stamp != revision || !safe(context, owner, typedGuide = true) ||
                options(context, owner).mode(screen.app) != screen.mode) return finish(CursorPolicy.STALE)
            when (step) {
                is CursorStep.Highlight -> highlight(step.selection, step.message)
                is CursorStep.End -> finish(step.message)
                else -> finish(CursorPolicy.MANUAL)
            }
        }.getOrElse { finish(CursorPolicy.UNAVAILABLE) }
    }

    /** The cursor never creates a recording, opens an app, stores node objects or schedules an action. */
    fun handle(context: Context, text: String, requestId: Long = SystemClock.elapsedRealtimeNanos()): String {
        if (Looper.myLooper() != Looper.getMainLooper()) return finish(CursorPolicy.STALE)
        val command = CursorControls.parse(text, active)
        when (command) {
            CursorCommand.Yield -> return finish("You’re in control.")
            CursorCommand.Hide -> return finish("Cursor hidden.")
            CursorCommand.FontHelp -> return finish("Open Settings, then Display and Font size. Move the size slider right.")
            CursorCommand.Blocked -> return finish(LocalCommands.BLOCKED)
            null, CursorCommand.Unsupported -> return finish("Try “Point to Search” on its own.")
            else -> Unit
        }
        return runCatching {
            val owner = ReminderReceiver.currentOwner(context) ?: return finish("Sign in to use Goldy Cursor.")
            if (!dispatch.claim(owner, requestId)) return "Already handled."
            if (pending != null) return finish("Screen changed. Please ask again.")
            if (!options(context, owner).enabled) return finish("Turn on Goldy Cursor in Voice, then Cursor.")
            val stamp = revision
            val visual = command != CursorCommand.Activate && command != CursorCommand.OpenResult &&
                command != CursorCommand.SearchNow && command !is CursorCommand.Edit && command !is CursorCommand.Scroll
            val previous = session?.takeIf { it.revision == stamp && it.pointer.aligned(it.selection.target, arriving = visual) }
            if ((command is CursorCommand.Move || command == CursorCommand.Activate) && previous == null)
                return finish(CursorPolicy.STALE)
            val first = frame(context, owner) ?: return finish("Use Goldy or an allowed app on an unlocked screen.")
            val prefs = appearance(context)
            val resolver = RustCursor(owner, requestId, stamp, SystemClock.elapsedRealtime(), text, command,
                first.screen, previous?.selection, options(context, owner), prefs)
            val draft = homeDraft
            if (first.screen.app == CursorApp.Goldy && draft != null &&
                (command is CursorCommand.Edit || command == CursorCommand.Undo || command == CursorCommand.Redo)) {
                if (!resolver.allowsDraft(draft) || draft !== homeDraft || stamp != revision)
                    return finish(CursorPolicy.STALE)
                val changed = draft.lease.apply(first.screen, command, stamp, SystemClock.elapsedRealtime(), requestId) {
                    identity, before, after ->
                    stamp == revision && safe(context, owner) && options(context, owner).goldy == CursorMode.Direct &&
                        (after.isEmpty() || NativeActionPolicy.canPreview(after)) &&
                        CursorAnchors.replace(owner, identity, before, after)
                }
                return if (changed) "Draft updated. Nothing sent." else finish(CursorPolicy.STALE)
            }
            val step = resolver.resolve()
            if (stamp != revision || !safe(context, owner) ||
                options(context, owner).mode(first.screen.app) != first.screen.mode) return finish(CursorPolicy.STALE)
            if (step is CursorStep.Change && command is CursorCommand.Scroll &&
                first.screen.app in setOf(CursorApp.YouTube, CursorApp.Maps) &&
                previous?.selection?.current(SystemClock.elapsedRealtime(), first.screen) == true &&
                first.screen.mode == CursorMode.Direct && revision == stamp) {
                clear()
                return NativeListScroll.request(SankalpAccessibilityService.instance,
                    if (command.forward) "scroll down" else "scroll up")
            }
            if (step is CursorStep.Highlight && command == CursorCommand.Slower) context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
                .edit().putString(CursorAppearance.key(owner), prefs.copy(speed = CursorSpeed.Slow).encode()).apply()
            if (step is CursorStep.Highlight && command == CursorCommand.Freeze && previous != null) {
                val tip = previous.pointer.tip()
                return highlight(CursorSelection(first.screen, first.screen.viewport.point(tip.first, tip.second),
                    SystemClock.elapsedRealtime()), "Paused here.")
            }
            if (stamp != revision) return finish(CursorPolicy.STALE)
            when (step) {
                is CursorStep.End -> finish(step.message)
                is CursorStep.Change -> change(context, step, first, stamp, previous?.draft)
                is CursorStep.Highlight -> highlight(step.selection, step.message)
                is CursorStep.Activate -> {
                    val selected = step.selection
                    val ok = activate(context, selected, first, stamp, command == CursorCommand.OpenResult)
                    if (ok && selected.screen.app == CursorApp.Goldy && selected.target.label == CursorLabel.Search) {
                        clear()
                        // Only the Home search field supplies a focused editor callback.
                        val lease = RustCursor.Draft(selected, CursorDraft(selected, revision, SystemClock.elapsedRealtime()))
                        homeDraft = lease
                        main.postDelayed({ if (homeDraft === lease) clear() }, CursorSelection.LIFETIME_MS)
                        "Search selected. Review before sending."
                    } else if (ok && selected.screen.app == CursorApp.Fixture)
                        observe(selected, command, if (selected.target.label == CursorLabel.Search) "" else null)
                    else finish(if (ok) "Requested ${selected.target.label.title}. Check the screen." else CursorPolicy.STALE)
                }
            }
        }.getOrElse { finish(CursorPolicy.UNAVAILABLE) }
    }

    private fun highlight(selection: CursorSelection, message: String = "", draft: String? = session?.draft): String {
        val previous = session?.takeIf { it.revision == revision && it.selection.screen == selection.screen }
        val start = previous?.pointer?.tip()
        val pinned = previous?.takeIf {
            selection.mark == CursorMark.Note && it.selection.target == selection.target
        }?.hint
        clear()
        val inside = selection.screen.app == CursorApp.Goldy
        val context = if (inside) AndroidBridgeHolder.host as? MainActivity else SankalpAccessibilityService.instance
        if (context == null) return CursorPolicy.UNAVAILABLE
        val hint = pinned ?: message.ifBlank {
            if (selection.target.label == CursorLabel.Pointer) "Cursor ready."
            else "Pointing to ${selection.target.label.title}."
        }
        val pointer = CursorPointer(context, selection, appearance(context), hint, start)
        session = Session(selection, revision, pointer, draft, hint)
        ContextCompat.registerReceiver(context, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        if (inside) {
            val parent = (context as MainActivity).window.decorView as? ViewGroup ?: return finish(CursorPolicy.UNAVAILABLE)
            pointer.showInside(parent)
            CursorAnchors.onScreenExit = ::clear
        } else {
            SkydiveOverlayService.instance?.avoidCursor(selection.target.y)
            pointer.showOutside()
        }
        if (!main.postDelayed(checkVisible, 250L)) return finish(CursorPolicy.UNAVAILABLE)
        return hint
    }

    private fun activate(context: Context, selected: CursorSelection, first: Frame, stamp: Long,
                         explicitResult: Boolean = false): Boolean {
        val screen = selected.screen
        if (screen.mode != CursorMode.Direct || screen != first.screen) return false
        val target = selected.target
        if (first.nodes?.permits(target.label, explicitResult) == false) return false
        val node = first.nodes?.node(target)
        if (screen.app != CursorApp.Goldy && (node == null || SankalpAccessibilityService.isUnsafeActionTarget(node))) return false
        val latest = frame(context, screen.owner) ?: return false
        if (!selected.current(SystemClock.elapsedRealtime(), latest.screen) || stamp != revision) return false
        if (screen.app == CursorApp.Goldy) return CursorAnchors.activate(screen.owner, target)
        if (latest.nodes?.permits(target.label, explicitResult) != true) return false
        val fresh = latest.nodes.node(target) ?: return false
        if (fresh != node || SankalpAccessibilityService.isUnsafeActionTarget(fresh) || !fresh.refresh() || !fresh.isVisibleToUser || !fresh.isEnabled || !fresh.isClickable ||
            fresh.isPassword || fresh.isEditable || fresh.isCheckable || fresh.childCount != 0 ||
            fresh.windowId != screen.windowId || fresh.packageName?.toString() != screen.app.packageId ||
            CursorNodes.actionLabel(screen.app, fresh) != target.label ||
            (target.label == CursorLabel.Result && fresh.text?.toString() != "Result ${target.identity.substringAfterLast(':')}") ||
            (android.os.Build.VERSION.SDK_INT >= 34 && fresh.isAccessibilityDataSensitive) ||
            SankalpAccessibilityService.privateForCursor(fresh) ||
            fresh.actionList.none { it.id == AccessibilityNodeInfo.ACTION_CLICK && it.label.isNullOrBlank() }) return false
        val bounds = android.graphics.Rect().also(fresh::getBoundsInScreen)
        if (bounds != android.graphics.Rect(target.left, target.top, target.right, target.bottom) ||
            !safe(context, screen.owner) || options(context, screen.owner).mode(screen.app) != CursorMode.Direct ||
            stamp != revision) return false
        if (target.label == CursorLabel.Find && (!CursorFixtureActions.matches(latest.nodes, session?.draft) ||
                session?.selection?.target?.label != CursorLabel.Query || revision != stamp)) return false
        return fresh.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun change(context: Context, step: CursorStep.Change, first: Frame, stamp: Long, draft: String?): String {
        val screen = first.screen
        val before = first.nodes ?: return finish(CursorPolicy.MANUAL)
        val latest = frame(context, screen.owner)?.nodes ?: return finish(CursorPolicy.STALE)
        fun current() = stamp == revision && safe(context, screen.owner) &&
            options(context, screen.owner).mode(screen.app) == CursorMode.Direct &&
            step.selection.current(SystemClock.elapsedRealtime(), latest.screen)
        if (!current()) return finish(CursorPolicy.STALE)
        if (step.command !is CursorCommand.Scroll &&
            (!before.permits(CursorLabel.Query) || !latest.permits(CursorLabel.Query))) return finish(CursorPolicy.MANUAL)
        if (step.command == CursorCommand.SearchNow) {
            val find = screen.targets.singleOrNull { it.label == CursorLabel.Find } ?: return finish(CursorPolicy.STALE)
            if (draft.isNullOrBlank() || !CursorFixtureActions.matches(latest, draft) ||
                !activate(context, step.selection.copy(target = find), first, stamp)) return finish(CursorPolicy.MANUAL)
            return observe(step.selection, step.command, null)
        }
        val expected = CursorFixtureActions.change(before, latest, step, draft, ::current)
            ?: return finish(CursorPolicy.MANUAL)
        return observe(step.selection, step.command, expected.takeIf { step.command is CursorCommand.Edit })
    }

    /** Only the requested action runs synchronously. Delayed work may verify a result, never repeat an effect. */
    private fun observe(selected: CursorSelection, command: CursorCommand, draft: String?): String {
        clear()
        val receipt = Pending(CursorEvidence(selected, command, revision, SystemClock.elapsedRealtime()), selected.screen, draft)
        pending = receipt
        if (!main.postDelayed({ confirm(receipt) }, 230L)) return finish(CursorPolicy.STALE)
        return "Checking…"
    }

    private fun confirm(receipt: Pending) {
        if (pending !== receipt) return
        val context = SkydiveOverlayService.instance
        val now = SystemClock.elapsedRealtime()
        if (context == null || !receipt.evidence.valid(now, revision)) {
            clear()
            return
        }
        val nodes = runCatching { frame(context, receipt.screen.owner)?.nodes }.getOrNull()
        if (nodes == null || nodes.screen.windowId != receipt.screen.windowId || nodes.screen.app != receipt.screen.app) {
            clear()
            return
        }
        val evidence = runCatching {
            receipt.evidence.match(now, revision, nodes.screen, CursorFixtureActions.matches(nodes, receipt.draft))
        }.getOrNull()
        if (pending !== receipt) return
        if (evidence != null && receipt.expected != evidence.selection.screen) {
            receipt.expected = evidence.selection.screen
            if (!main.postDelayed({ confirm(receipt) }, 180L)) clear()
            return
        }
        if (evidence != null) {
            runCatching {
                val result = highlight(evidence.selection, evidence.message, receipt.draft)
                AndroidAudioCoordinator.lastActionSummary = result
                if (speak(context)) AndroidAudioCoordinator.speakQuickLocal(result)
            }.onFailure { clear() }
        } else if (!receipt.evidence.valid(now + 220L, revision) || !main.postDelayed({ confirm(receipt) }, 220L)) {
            clear()
            AndroidAudioCoordinator.lastActionSummary = "Check the screen. I couldn’t confirm the result."
        }
    }

    private val checkVisible = object : Runnable {
        override fun run() {
            val pending = session ?: return
            val screen = pending.selection.screen
            val valid = runCatching {
                val context = pending.pointer.context
                val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return@runCatching false
                active && !keyguard.isKeyguardLocked && !keyguard.isDeviceLocked &&
                    context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
                    context.getSystemService(AudioManager::class.java)?.mode == AudioManager.MODE_NORMAL &&
                    screen.owner == ReminderReceiver.currentOwner(context) && options(context, screen.owner).mode(screen.app) == screen.mode &&
                    pending.pointer.aligned(pending.selection.target, arriving = true) &&
                    !AndroidAudioCoordinator.isManualRecording && !UniversalCameraHudController.previewActive() &&
                    GoldyClonedCallAutopilot.activeSession() == null &&
                    (if (screen.app == CursorApp.Goldy) SkydiveOverlayService.appForeground &&
                        CursorAnchors.visible(screen.owner).filter(screen.viewport::contains) == screen.targets
                     else !SkydiveOverlayService.appForeground && context === SankalpAccessibilityService.instance &&
                        SkydiveOverlayService.isRunning && Settings.canDrawOverlays(context))
            }.getOrDefault(false)
            if (!valid || !main.postDelayed(this, 250L)) clear()
        }
    }

    fun onEvent(event: AccessibilityEvent?) {
        if (SkydiveOverlayService.appForeground) return // MainActivity handles physical touch.
        this.pending?.let { receipt ->
            if (event == null || event.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED ||
                (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                    (event.windowId != receipt.screen.windowId || event.packageName?.toString() != receipt.screen.app.packageId)))
                clear()
            return
        }
        val pending = session
        if (pending == null) {
            // A direct command still being transcribed must not follow the user to a new app.
            if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) CursorControls.invalidate()
            return
        }
        if (pending.selection.screen.app == CursorApp.Goldy) return
        if (event != null && event.packageName == pending.pointer.context.packageName &&
            event.windowId == pending.pointer.overlayWindowId) return
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (event.windowId != pending.selection.screen.windowId) return
                // Do not poll accessibility trees while waiting. Only inspect the changed
                // region's geometry. The next explicit request resolves the full control set.
                val region = runCatching {
                    event.source?.let { source -> android.graphics.Rect().also(source::getBoundsInScreen) }
                }.getOrNull()
                val target = pending.selection.target
                if (region == null || region.isEmpty ||
                    region.intersects(target.left, target.top, target.right, target.bottom)) clear()
            }
            else -> clear()
        }
    }
}
