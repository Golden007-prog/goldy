package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.ShortcutPlan

/** A true callback means the OS accepted the handoff. It says nothing about sending or saving. */
internal expect fun launchAppShortcut(plan: ShortcutPlan, result: (Boolean) -> Unit)
