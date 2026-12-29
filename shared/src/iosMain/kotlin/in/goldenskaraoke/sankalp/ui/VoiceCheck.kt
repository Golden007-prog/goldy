package `in`.goldenskaraoke.sankalp.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal actual suspend fun runVoiceCheck(block: () -> Boolean): Boolean =
    withContext(Dispatchers.Default) {
        ensureActive()
        val verdict = block()
        ensureActive()
        verdict
    }
