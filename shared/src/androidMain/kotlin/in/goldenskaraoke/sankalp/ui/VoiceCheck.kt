package `in`.goldenskaraoke.sankalp.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal actual suspend fun runVoiceCheck(block: () -> Boolean): Boolean =
    runInterruptible(Dispatchers.Default, block)
