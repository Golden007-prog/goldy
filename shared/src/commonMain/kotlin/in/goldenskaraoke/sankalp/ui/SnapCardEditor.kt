package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.runtime.Composable
import `in`.goldenskaraoke.sankalp.brain.SnapStreak

/** Called exclusively from the Android streak list. Sharing requires an actual rendered preview. */
@Composable
internal expect fun SnapCardEditor(owner: String, person: SnapStreak, onBack: () -> Unit)
