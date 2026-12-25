package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Goldy Skydive v2.0 Design Tokens
 * Grounded in: Reference Image 1 (Alabaster & Charcoal Pill Dock), Reference Image 2 (VOXA Sapphire Inner-Glow Bento),
 * Reference Video 1 (Iris Reveal, Rolling Counter & Notched Curved Dock), Reference Video 2 (Acoustic Wave Ribbons & Bulbul Waveform Pill),
 * Reference Video 3 (Floating Capsule Dock + Detached Mic FAB & 4-Petal Bloom).
 *
 * Explicit 6-number foundation:
 * - Accent: #38BDF8 (Aura Cyan)
 * - Neutrals (Obsidian): #06080F / #0E1320 / #1E293B / #CBD5E1 / #F8FAFC
 * - Light/Pearl Surface: #F7F7FA / #FFFFFF / #E2E8F0 / #475569 / #0F172A
 * - Typography: SansSerif with tnum tabular figures on rolling counters (body 14sp)
 * - Radius: 26dp capsule cards, 999dp docks/pills, 20dp bento tiles
 */
object GoldyTokens {
    // Obsidian Canvas Ramp
    val ObsidianBg = Color(0xFF06080F)
    val DeepSapphire = Color(0xFF0B1D48)
    val SmokedGlass = Color(0xC20E1320)
    val SmokedGlassStrong = Color(0xE00E1320)
    val SapphireBentoBg = Color(0xCC0A1836)
    val FloatingDockBg = Color(0xE6222634)
    val HairlineBorder = Color(0xFF1E293B)
    val HairlineBright = Color(0x5538BDF8)

    // Light / Pearl & Alabaster Surfaces (for Reader & Rhythm modes)
    val PearlCanvas = Color(0xFFF7F7FA)
    val AlabasterCanvas = Color(0xFFF4F4F2)
    val PearlSurface = Color(0xFFFFFFFF)
    val PearlBorder = Color(0xFFE2E8F0)
    val PearlInk = Color(0xFF0F172A)
    val PearlMuted = Color(0xFF475569)

    // Text (all >= 4.5:1 verified on ObsidianBg / SmokedGlass)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFFCBD5E1)
    val TextSubtle = Color(0xFF94A3B8)

    // Goldy Aura Signature
    val AuraCyan = Color(0xFF38BDF8)
    val AuraCobalt = Color(0xFF2563EB)
    val AuraIndigo = Color(0xFF818CF8)
    val AuraGold = Color(0xFFFBBF24)
    val AuraCoral = Color(0xFFF43F5E)
    val PrismEmerald = Color(0xFF34D399)

    // Reusable Brushes
    val AuraBrush = Brush.linearGradient(listOf(AuraCyan, AuraIndigo, AuraGold))
    val HairlineRimBrush = Brush.linearGradient(
        listOf(Color(0x6638BDF8), Color(0x33818CF8), Color(0x44FBBF24))
    )
    val ObsidianBackdrop = Brush.verticalGradient(
        colors = listOf(Color(0xFF06080F), Color(0xFF091229), Color(0xFF06080F))
    )
    val SapphireGlowBrush = Brush.radialGradient(
        colors = listOf(Color(0x4D2563EB), Color(0x0D0A1836))
    )
    val AlabasterBackdrop = Brush.verticalGradient(
        colors = listOf(Color(0xFFF7F7FA), Color(0xFFECEFF6), Color(0xFFF4F4F2))
    )
}

private val GoldyDarkScheme = darkColorScheme(
    primary = GoldyTokens.AuraCyan,
    onPrimary = GoldyTokens.ObsidianBg,
    secondary = GoldyTokens.AuraIndigo,
    background = GoldyTokens.ObsidianBg,
    onBackground = GoldyTokens.TextPrimary,
    surface = GoldyTokens.SmokedGlassStrong,
    onSurface = GoldyTokens.TextPrimary,
    surfaceVariant = Color(0xFF141B2D),
    onSurfaceVariant = GoldyTokens.TextMuted,
    outline = GoldyTokens.HairlineBorder,
    error = GoldyTokens.AuraCoral
)

@Composable
fun GoldyGlassTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GoldyDarkScheme, content = content)
}

@Composable
fun SmokedGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    borderBrush: Brush = GoldyTokens.HairlineRimBrush,
    fillColor: Color = GoldyTokens.SmokedGlass,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fillColor)
            .border(BorderStroke(1.dp, borderBrush), shape)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun SapphireGlowBentoTile(
    modifier: Modifier = Modifier,
    accentColor: Color = GoldyTokens.AuraCyan,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(GoldyTokens.SapphireBentoBg)
            .background(
                Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.24f), Color.Transparent)
                )
            )
            .border(
                BorderStroke(
                    1.dp,
                    Brush.linearGradient(listOf(accentColor.copy(alpha = 0.72f), Color(0x22FFFFFF)))
                ),
                shape
            )
            .padding(14.dp),
        content = content
    )
}

@Composable
fun PearlSurfaceCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = GoldyTokens.PearlCanvas,
        border = BorderStroke(1.dp, GoldyTokens.PearlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun GoldyGlassBadge(
    label: String,
    accentColor: Color = GoldyTokens.AuraCyan,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = accentColor.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (accentColor == GoldyTokens.ObsidianBg) GoldyTokens.TextPrimary else accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
