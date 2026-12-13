package com.momosubtitle.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Momo Subtitle is dark-first: the work happens on a dark bench, and the
 * studio, the player and the caption list are where the colour and the craft
 * go. Import and processing stay quiet and readable.
 *
 * One colour system, one type scale, one shape language. Elevation is surface
 * tone, not shadow. Colour never carries meaning on its own: every status is
 * paired with a word. One accent, the tally amber, marks what is running.
 */
private val LightColors = lightColorScheme(
    // Primary actions are ink: near-black on paper, an off-white raised surface
    // in the dark. Amber is never a fill.
    primary = PaperInk,
    onPrimary = Color.White,
    primaryContainer = PaperVariant,
    onPrimaryContainer = PaperInk,
    secondaryContainer = PaperVariant,
    onSecondaryContainer = PaperInk,
    background = Paper,
    surface = PaperSurface,
    surfaceVariant = PaperVariant,
    onSurface = PaperInk,
    onSurfaceVariant = PaperInkSecondary,
    outline = PaperOutline,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = Paper,
    surfaceContainer = PaperVariant,
    surfaceContainerHigh = PaperVariant,
    surfaceContainerHighest = Color(0xFFE9E6DF),
    error = RoseError
)

private val DarkColors = darkColorScheme(
    // Ink, not amber: a filled primary control is an off-white surface with dark
    // text, and amber stays for the tally that marks what is running.
    primary = Ink0,
    onPrimary = Ink900,
    primaryContainer = Ink700,
    onPrimaryContainer = Ink0,
    secondaryContainer = Ink700,
    onSecondaryContainer = Ink0,
    background = Ink900,
    surface = Ink900,
    surfaceVariant = Ink800,
    onSurface = Ink0,
    onSurfaceVariant = Ink300,
    outline = Ink700,
    // Surface steps carry depth; there are no shadows on the bench.
    surfaceContainerLowest = Ink950,
    surfaceContainerLow = Ink850,
    surfaceContainer = Ink850,
    surfaceContainerHigh = Ink800,
    surfaceContainerHighest = Ink700,
    error = RoseError,
    onError = Color(0xFF2A0F0C)
)

/**
 * The family type scale, copied from link-vault: six sizes, system sans, one
 * job each. Monospace is only ever for timecodes.
 */
val MomoTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

/** Monospace, for timecodes only. */
val MonoSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
val MonoBody = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp)
val MonoLabel = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.6.sp)

@Composable
fun MomoSubtitleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // No wallpaper palette. Dynamic colour would repaint the app in the phone's
    // colours on Android 12 and up, and then it stops looking like itself. The
    // app has its own palette (the cutting room) and keeps it on every device,
    // so the option is gone rather than merely switched off.
    val colors = if (darkTheme) DarkColors else LightColors
    // Material 3 default shapes: neither sibling overrides them.
    MaterialTheme(colorScheme = colors, typography = MomoTypography, content = content)
}
