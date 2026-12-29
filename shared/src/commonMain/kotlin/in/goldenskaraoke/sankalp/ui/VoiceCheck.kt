package `in`.goldenskaraoke.sankalp.ui

/** Keep JVM thread interruption out of common Kotlin. Cancelled checks cannot update a caller. */
internal expect suspend fun runVoiceCheck(block: () -> Boolean): Boolean
