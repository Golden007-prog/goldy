package `in`.goldenskaraoke.sankalp

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import `in`.goldenskaraoke.sankalp.brain.*

/** Reachable only on the same-signed debug fixture, following two full window reads. */
internal object CursorFixtureActions {
    fun matches(nodes: CursorNodes, expected: String?): Boolean {
        if (!BuildConfig.DEBUG || expected == null || nodes.screen.app != CursorApp.Fixture) return false
        val target = nodes.screen.targets.singleOrNull { it.label == CursorLabel.Query } ?: return false
        val editor = nodes.node(target) ?: return false
        if (!editor.refresh() || !CursorNodes.ordinaryEditor(editor) || editor.windowId != nodes.screen.windowId) return false
        val value = if (editor.isShowingHintText) "" else editor.text?.toString().orEmpty()
        return value == expected
    }

    fun change(
        original: CursorNodes, fresh: CursorNodes, step: CursorStep.Change, draft: String?,
        stillCurrent: () -> Boolean
    ): String? {
        if (!BuildConfig.DEBUG || original.screen != fresh.screen || fresh.screen != step.selection.screen ||
            fresh.screen.app != CursorApp.Fixture || fresh.screen.mode != CursorMode.Direct) return null
        val command = step.command
        if (command is CursorCommand.Scroll) {
            val list = fresh.list ?: return null
            val action = if (command.forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (original.list != list || SankalpAccessibilityService.isUnsafeActionTarget(list) || !list.refresh() ||
                list.windowId != fresh.screen.windowId || list.viewIdResourceName != "${CursorApp.Fixture.packageId}:id/results" ||
                !list.isScrollable || list.actionList.none { it.id == action } || !stillCurrent()) return null
            return if (list.performAction(action)) "" else null
        }
        if (command !is CursorCommand.Edit || draft == null || !matches(fresh, draft)) return null
        val editor = fresh.node(step.selection.target) ?: return null
        if (editor != original.node(step.selection.target) || SankalpAccessibilityService.isUnsafeActionTarget(editor) ||
            !matches(fresh, draft) || editor.textSelectionStart != editor.textSelectionEnd ||
            editor.textSelectionStart !in setOf(-1, draft.length)) return null
        val updated = if (command.replace) command.text else draft + command.text
        if (updated.length !in 1..180 || !NativeActionPolicy.canPreview(updated) || CommandSafety.isSensitiveLabel(updated) || CommandSafety.redactOtp(updated).second ||
            CommandSafety.blocksCommand(updated) || (editor.maxTextLength > 0 && updated.length > editor.maxTextLength)) return null
        val payload = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
        }
        if (!stillCurrent()) return null
        return if (editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, payload)) updated else null
    }
}
