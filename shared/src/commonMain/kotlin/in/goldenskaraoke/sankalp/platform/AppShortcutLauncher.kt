package `in`.goldenskaraoke.sankalp.platform

import `in`.goldenskaraoke.sankalp.brain.ShortcutLaunch

/** A true callback means the OS accepted the handoff. It says nothing about sending or saving. */
internal expect fun launchAppShortcut(plan: ShortcutLaunch, result: (Boolean) -> Unit)
