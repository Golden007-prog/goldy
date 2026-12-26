package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import `in`.goldenskaraoke.sankalp.brain.SnapStreak

@Composable
internal actual fun SnapCardEditor(owner: String, person: SnapStreak, onBack: () -> Unit) {
    // No Android Sharesheet on iOS. The common list hides this action.
    LaunchedEffect(Unit) { onBack() }
}
