package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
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
 * Goldy v5.0.0 — High-Contrast Dual Monochrome Minimalist Design System.
 *
 * Explicit 6-number foundation:
 * - Black Mode ("Obsidian & Chalk"): #050505 bg / #0F0F11 surface / #27272A border / #A1A1AA muted / #FAFAFA text / #FFFFFF ink
 * - White Mode ("Gallery Paper & Jet Ink"): #FAFAFA bg / #FFFFFF surface / #E4E4E7 border / #52525B muted / #09090B text / #09090B ink
 * - Typography: System SansSerif with tabular numerals (`tnum`) on counters, clocks, and metrics
 * - Spacing: 8-pt grid (8 / 16 / 24 / 32 dp)
 * - Shape: 22dp cards, 14dp inputs, 999dp docks/pills, crisp 1dp hairline borders
 * - Semantic colors ONLY for functional meaning: Live (Emerald), Stop/Rec (Red), Payment Guard (Amber)
 */
@Immutable
data class GoldyMonochromePalette(
    val isLight: Boolean,
    val bg: Color,
    val bgElevated: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val dockBg: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val muted: Color,
    val subtle: Color,
    val ink: Color,
    val onInk: Color,
    val live: Color,
    val danger: Color,
    val caution: Color,
    val scrimBottom: Color
) {
    val hairlineBrush: Brush
        get() = Brush.linearGradient(listOf(borderStrong.copy(alpha = if (isLight) 0.18f else 0.34f), border))

    val accentBrush: Brush
        get() = Brush.linearGradient(listOf(ink, muted, ink.copy(alpha = 0.72f)))

    val backdropBrush: Brush
        get() = Brush.verticalGradient(
            listOf(bg, bg, bgElevated)
        )
}

val GoldyDarkMonochromePalette = GoldyMonochromePalette(
    isLight = false,
    bg = Color(0xFF050505),
    bgElevated = Color(0xFF0A0A0C),
    surface = Color(0xFF0F0F11),
    surfaceSubtle = Color(0xFF18181B),
    dockBg = Color(0xF5111113),
    border = Color(0xFF27272A),
    borderStrong = Color(0x88FFFFFF),
    text = Color(0xFFFAFAFA),
    muted = Color(0xFFA1A1AA),
    subtle = Color(0xFF8B8B93), // >= 5.7:1 on #050505 and >= 5.2:1 on #0F0F11
    ink = Color(0xFFFFFFFF),
    onInk = Color(0xFF050505),
    live = Color(0xFF10B981),
    danger = Color(0xFFEF4444),
    caution = Color(0xFFF59E0B),
    scrimBottom = Color(0xFF050505)
)

val GoldyLightMonochromePalette = GoldyMonochromePalette(
    isLight = true,
    bg = Color(0xFFFAFAFA),
    bgElevated = Color(0xFFF4F4F5),
    surface = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFF1F1F4),
    dockBg = Color(0xF7FFFFFF),
    border = Color(0xFFE4E4E7),
    borderStrong = Color(0xFF09090B),
    text = Color(0xFF09090B),
    muted = Color(0xFF52525B),
    subtle = Color(0xFF63636B), // >= 5.7:1 on #FFFFFF and >= 5.4:1 on #FAFAFA
    ink = Color(0xFF09090B),
    onInk = Color(0xFFFFFFFF),
    live = Color(0xFF047857),
    danger = Color(0xFFB91C1C),
    caution = Color(0xFF92400E),
    scrimBottom = Color(0xFFFAFAFA)
)

val LocalGoldyPalette = staticCompositionLocalOf { GoldyDarkMonochromePalette }

/**
 * Legacy compatibility tokens mapped strictly onto the high-contrast monochrome palette.
 * New composables should read `LocalGoldyPalette.current` directly so White and Black modes invert cleanly.
 */
object GoldyTokens {
    val ObsidianBg = Color(0xFF050505)
    val DeepSapphire = Color(0xFF0A0A0C)
    val SmokedGlass = Color(0xFF0F0F11)
    val SmokedGlassStrong = Color(0xFF141416)
    val SapphireBentoBg = Color(0xFF111113)
    val FloatingDockBg = Color(0xF5111113)
    val HairlineBorder = Color(0xFF27272A)
    val HairlineBright = Color(0x66FFFFFF)

    val PearlCanvas = Color(0xFFFAFAFA)
    val AlabasterCanvas = Color(0xFFF4F4F5)
    val PearlSurface = Color(0xFFFFFFFF)
    val PearlBorder = Color(0xFFE4E4E7)
    val PearlInk = Color(0xFF09090B)
    val PearlMuted = Color(0xFF52525B)

    val TextPrimary = Color(0xFFFAFAFA)
    val TextMuted = Color(0xFFA1A1AA)
    val TextSubtle = Color(0xFF8B8B93)

    // Monochrome structural accent + strictly semantic state colors
    val AuraCyan = Color(0xFFFFFFFF)
    val AuraCobalt = Color(0xFF18181B)
    val AuraIndigo = Color(0xFFD4D4D8)
    val AuraGold = Color(0xFFF59E0B)
    val AuraCoral = Color(0xFFEF4444)
    val PrismEmerald = Color(0xFF10B981)

    val AuraBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFF71717A), Color(0xFFFFFFFF)))
    val HairlineRimBrush = Brush.linearGradient(listOf(Color(0x44FFFFFF), Color(0xFF27272A)))
    val ObsidianBackdrop = Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF050505), Color(0xFF0B0B0D)))
    val SapphireGlowBrush = Brush.radialGradient(listOf(Color(0x22FFFFFF), Color.Transparent))
    val AlabasterBackdrop = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFAFAFA), Color(0xFFF1F1F4)))
}

private val GoldyDarkScheme = darkColorScheme(
    primary = GoldyDarkMonochromePalette.ink,
    onPrimary = GoldyDarkMonochromePalette.onInk,
    secondary = GoldyDarkMonochromePalette.muted,
    onSecondary = GoldyDarkMonochromePalette.onInk,
    background = GoldyDarkMonochromePalette.bg,
    onBackground = GoldyDarkMonochromePalette.text,
    surface = GoldyDarkMonochromePalette.surface,
    onSurface = GoldyDarkMonochromePalette.text,
    surfaceVariant = GoldyDarkMonochromePalette.surfaceSubtle,
    onSurfaceVariant = GoldyDarkMonochromePalette.muted,
    outline = GoldyDarkMonochromePalette.border,
    error = GoldyDarkMonochromePalette.danger
)

private val GoldyLightScheme = lightColorScheme(
    primary = GoldyLightMonochromePalette.ink,
    onPrimary = GoldyLightMonochromePalette.onInk,
    secondary = GoldyLightMonochromePalette.muted,
    onSecondary = GoldyLightMonochromePalette.onInk,
    background = GoldyLightMonochromePalette.bg,
    onBackground = GoldyLightMonochromePalette.text,
    surface = GoldyLightMonochromePalette.surface,
    onSurface = GoldyLightMonochromePalette.text,
    surfaceVariant = GoldyLightMonochromePalette.surfaceSubtle,
    onSurfaceVariant = GoldyLightMonochromePalette.muted,
    outline = GoldyLightMonochromePalette.border,
    error = GoldyLightMonochromePalette.danger
)

@Composable
fun GoldyGlassTheme(
    isLightMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val target = if (isLightMode) GoldyLightMonochromePalette else GoldyDarkMonochromePalette
    val bg = animateColorAsState(target.bg, tween(240), label = "canvas").value
    val surface = animateColorAsState(target.surface, tween(240), label = "surface").value
    val layer = animateColorAsState(target.surfaceSubtle, tween(240), label = "layer").value
    val ink = if (bg.red > 0.5f) GoldyLightMonochromePalette else GoldyDarkMonochromePalette
    val palette = ink.copy(bg = bg, surface = surface, surfaceSubtle = layer, scrimBottom = bg)
    val scheme = if (isLightMode) GoldyLightScheme else GoldyDarkScheme
    CompositionLocalProvider(LocalGoldyPalette provides palette) {
        MaterialTheme(colorScheme = scheme) {
            androidx.compose.material3.ProvideTextStyle(
                androidx.compose.material3.LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                content = content
            )
        }
    }
}

@Composable
fun goldyFieldColors() = LocalGoldyPalette.current.let { p ->
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = p.ink,
        unfocusedBorderColor = p.border,
        focusedTextColor = p.text,
        unfocusedTextColor = p.text,
        focusedLabelColor = p.text,
        unfocusedLabelColor = p.muted,
        focusedPlaceholderColor = p.subtle,
        unfocusedPlaceholderColor = p.subtle,
        cursorColor = p.ink,
        focusedContainerColor = p.surface,
        unfocusedContainerColor = p.surfaceSubtle
    )
}

@Composable
fun SmokedGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    borderBrush: Brush? = null,
    fillColor: Color? = null,
    emphasized: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalGoldyPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedFill = fillColor ?: p.surface
    val resolvedBorder = borderBrush ?: if (emphasized) {
        Brush.linearGradient(listOf(p.ink.copy(alpha = if (p.isLight) 0.24f else 0.42f), p.border))
    } else {
        Brush.linearGradient(listOf(p.border, p.border))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(resolvedFill)
            .border(BorderStroke(1.dp, resolvedBorder), shape)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun SapphireGlowBentoTile(
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val p = LocalGoldyPalette.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(p.surface)
            .border(BorderStroke(1.dp, if (accentColor != null) accentColor.copy(alpha = 0.45f) else p.border), shape)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun PearlSurfaceCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalGoldyPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = p.surface,
        border = BorderStroke(1.dp, p.border)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun GoldyGlassBadge(
    label: String,
    accentColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalGoldyPalette.current
    val isSemantic = accentColor == GoldyTokens.PrismEmerald ||
        accentColor == GoldyTokens.AuraCoral ||
        accentColor == GoldyTokens.AuraGold ||
        accentColor == p.live ||
        accentColor == p.danger ||
        accentColor == p.caution

    val resolvedTextColor = when {
        !isSemantic -> p.text
        accentColor == GoldyTokens.PrismEmerald || accentColor == p.live -> p.live
        accentColor == GoldyTokens.AuraCoral || accentColor == p.danger -> p.danger
        else -> p.caution
    }
    val resolvedBg = if (isSemantic) resolvedTextColor.copy(alpha = if (p.isLight) 0.11f else 0.16f) else p.surfaceSubtle
    val resolvedBorder = if (isSemantic) resolvedTextColor.copy(alpha = 0.42f) else p.border

    Surface(
        modifier = modifier,
        color = resolvedBg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, resolvedBorder)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = resolvedTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
