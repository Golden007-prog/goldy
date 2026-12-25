package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SankalpColors {
    val Bg = Color(0xFF0B0F19)
    val Surface = Color(0xFF111827)
    val SurfaceRaised = Color(0xFF161F30)
    val Border = Color(0xFF1F2937)
    val BorderStrong = Color(0xFF334155)
    val Muted = Color(0xFF94A3B8)
    val Text = Color(0xFFF8FAFC)
    val Accent = Color(0xFF3186FF)
    val Ok = Color(0xFF10B981)
    val Warn = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
}

private val SankalpColorScheme = darkColorScheme(
    primary = SankalpColors.Accent,
    onPrimary = Color.White,
    background = SankalpColors.Bg,
    onBackground = SankalpColors.Text,
    surface = SankalpColors.Surface,
    onSurface = SankalpColors.Text,
    surfaceVariant = SankalpColors.SurfaceRaised,
    onSurfaceVariant = SankalpColors.Muted,
    outline = SankalpColors.BorderStrong,
    error = SankalpColors.Danger
)

@Composable
fun GoldenSankalpTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SankalpColorScheme, content = content)
}
