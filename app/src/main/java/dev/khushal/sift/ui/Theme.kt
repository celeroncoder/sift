package dev.khushal.sift.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class SiftColors(
    val bg: Color,
    /** The top bar: a step away from [bg] so the header reads as its own surface. */
    val chrome: Color,
    val surface: Color,
    val surfaceHi: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    /** Second brand color: the back bubble of the logo, archive swipes. */
    val accent2: Color,
    val onAccent: Color,
    val danger: Color,
    val scrim: Color,
    val dark: Boolean,
)

/** Platform font (Roboto / Google Sans), so Sift reads like part of the phone. */
private val Sans = FontFamily.Default

@Immutable
data class SiftType(
    val display: TextStyle,
    val title: TextStyle,
    val heading: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val overline: TextStyle,
    val mono: TextStyle,
)

/**
 * Four sizes do all the work: large title 32, row title 17, body 15, meta 13.
 * Sub-screen titles (26) are the only exception, and never share a screen with the large title.
 */
private val Type = SiftType(
    display = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = (-0.02).em, lineHeight = 38.sp),
    title = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.015).em, lineHeight = 32.sp),
    heading = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    body = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodyStrong = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    label = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    caption = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp),
    overline = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.03.em, lineHeight = 17.sp),
    mono = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 0.08.em),
)

/** Spacing tokens on a 4dp grid. Use these, not ad-hoc numbers. */
object Space {
    /** Horizontal screen padding. */
    val gutter = 20.dp
    /** Between header blocks (title, search, chips). */
    val gap = 12.dp
    /** Vertical padding inside a list row; rows land at ~76–96dp. */
    val rowV = 12.dp
    /** Visual height of chips and small controls; their touch area is padded to 48dp. */
    val control = 36.dp
    /** Minimum touch target. */
    val touch = 48.dp
    val avatar = 48.dp
}

val LocalColors = staticCompositionLocalOf { Themes.all.first().dark }
val LocalType = staticCompositionLocalOf { Type }

object Sift {
    val colors: SiftColors @Composable get() = LocalColors.current
    val type: SiftType @Composable get() = LocalType.current
}

/** Tag colours are pastel; on the light theme their text needs a darker ink to stay readable. */
@Composable
fun ink(color: Color): Color = if (Sift.colors.dark) color else lerp(color, Color.Black, 0.5f)

enum class Appearance { SYSTEM, LIGHT, DARK }

/** Resolves the palette for the current theme and appearance, and fades between them when either changes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiftTheme(themeKey: String, appearance: Appearance, content: @Composable () -> Unit) {
    val dark = when (appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val target = Themes.resolve(context, themeKey).let { if (dark) it.dark else it.light }
    val colors = animateColors(target)
    CompositionLocalProvider(LocalColors provides colors, LocalType provides Type) {
        // Material 3 controls (switch, menus, progress, snackbar, ripples) draw from the same palette.
        MaterialTheme(colorScheme = colors.toColorScheme()) {
            CompositionLocalProvider(
                LocalRippleConfiguration provides RippleConfiguration(color = colors.text),
                content = content,
            )
        }
    }
}

/** Maps Sift's roles onto Material 3's, so stock components look like they belong. */
private fun SiftColors.toColorScheme(): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent, onPrimary = onAccent, primaryContainer = surfaceHi, onPrimaryContainer = text,
        inversePrimary = accent,
        secondary = accent2, onSecondary = onAccent, secondaryContainer = surfaceHi, onSecondaryContainer = text,
        tertiary = accent2, onTertiary = onAccent,
        background = bg, onBackground = text,
        surface = surface, onSurface = text, surfaceVariant = surfaceHi, onSurfaceVariant = muted,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = bg, surfaceContainerLow = surface, surfaceContainer = surface,
        surfaceContainerHigh = surfaceHi, surfaceContainerHighest = surfaceHi,
        surfaceBright = surfaceHi, surfaceDim = bg,
        inverseSurface = text, inverseOnSurface = bg,
        outline = faint, outlineVariant = line,
        error = danger, onError = Color.White,
        scrim = scrim,
    )
}

@Composable
private fun animateColors(t: SiftColors): SiftColors {
    val spec = tween<Color>(350)
    @Composable fun a(c: Color) = animateColorAsState(c, spec, label = "theme").value
    return SiftColors(
        bg = a(t.bg), chrome = a(t.chrome), surface = a(t.surface), surfaceHi = a(t.surfaceHi), line = a(t.line),
        text = a(t.text), muted = a(t.muted), faint = a(t.faint), accent = a(t.accent), accent2 = a(t.accent2),
        onAccent = a(t.onAccent), danger = a(t.danger), scrim = t.scrim, dark = t.dark,
    )
}
