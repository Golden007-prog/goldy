package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.runtime.Composable
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge

@Composable
internal expect fun VoicePracticeCard(bridge: PlatformBridge, routineId: Int? = null)
