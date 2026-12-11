package com.momosubtitle.core.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Momo Subtitle is dark-first (professional media utility).
 *
 * One colour system, one type scale, one shape language. Elevation is surface
 * tone, not shadow. Colour never carries meaning on its own: every status is
 * paired with a word.
 */
private val DarkColors = darkColorScheme(
    primary = Aqua,
    onPrimary = Color(0xFF00333A),
    primaryContainer = AquaDim,
    onPrimaryContainer = Color(0xFFD6FBFF),
    secondary = Periwinkle,
    onSecondary = Color(0xFF1B2450),
    secondaryContainer = Color(0xFF2B3566),
    onSecondaryContainer = Color(0xFFE4E7FF),
    tertiary = CaptionAmber,
    onTertiary = Color(0xFF3A2600),
    tertiaryContainer = Color(0xFF5A3D05),
    onTertiaryContainer = Color(0xFFFFE9C4),
    background = InkBg,
    onBackground = TextPrimary,
    surface = InkSurface,
    onSurface = TextPrimary,
    surfaceVariant = InkSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = InkBg,
    surfaceContainerLow = InkSurface,
    surfaceContainer = InkSurface,
    surfaceContainerHigh = InkSurfaceHigh,
    surfaceContainerHighest = InkSurfaceHighest,
    outline = InkOutline,
    outlineVariant = InkOutlineSoft,
    error = ErrRed,
    onError = Color(0xFF3B0A0A)
)

/**
 * Type scale with a job for every size:
 *  - display  : the one number that matters on a screen (percent, count)
 *  - headline : screen titles
 *  - title    : card and section titles
 *  - body     : captions and prose
 *  - label    : chips, metadata, buttons
 * Monospace is reserved for data that must line up: timestamps, codecs, counts.
 */
val MomoTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp,
            lineHeight = 44.sp
        ),
        headlineMedium = headlineMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.6).sp,
            lineHeight = 34.sp
        ),
        headlineSmall = headlineSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp
        ),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
        bodyLarge = bodyLarge.copy(lineHeight = 24.sp),
        bodyMedium = bodyMedium.copy(lineHeight = 21.sp),
        bodySmall = bodySmall.copy(lineHeight = 18.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
        labelMedium = labelMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
        labelSmall = labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
    )
}

/** Shape language: 10 chips, 16 cards, 22 sheets and players, pill for tags. */
val MomoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** Monospace styles for timestamps, codecs and counts. */
val MonoSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
val MonoBody = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp)
val MonoLabel = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.6.sp
)

@Composable
fun MomoSubtitleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = MomoTypography,
        shapes = MomoShapes,
        content = content
    )
}
