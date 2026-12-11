package com.momosubtitle.core.ui

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// The Momo family palette, copied verbatim from Momo-Voice
// (app/src/main/java/com/babymomo/voice/ui/theme/Color.kt). Momo Subtitle is
// the third app in that set, so it uses the same named colours rather than a
// palette of its own.
// ---------------------------------------------------------------------------
val MomoPurple = Color(0xFF7C3AED)
val MomoPurpleLight = Color(0xFFA78BFA)
val MomoPurpleDark = Color(0xFF5B21B6)
val MomoPink = Color(0xFFEC4899)
val MomoPinkLight = Color(0xFFF9A8D4)

val DarkSurface = Color(0xFF1A1A2E)
val DarkSurfaceVariant = Color(0xFF16213E)

val LightBackground = Color(0xFFFAFAFA)
val LightSurface = Color(0xFFFFFFFF)
val LightOnSurface = Color(0xFF1C1B1F)

val RecordingRed = Color(0xFFEF4444)
val SuccessGreen = Color(0xFF22C55E)
val WarningAmber = Color(0xFFF59E0B)
val ErrorRed = Color(0xFFDC2626)

// ---------------------------------------------------------------------------
// Interim aliases. Screens still on the old design system keep compiling while
// they are moved over one at a time; every alias points at a family colour, and
// each screen should end up on MaterialTheme.colorScheme instead of these.
// ---------------------------------------------------------------------------
val InkBg = DarkSurface
val InkSurface = DarkSurface
val InkSurfaceHigh = DarkSurfaceVariant
val InkSurfaceHighest = DarkSurfaceVariant
val InkOutline = Color(0xFF3A3A55)
val InkOutlineSoft = Color(0xFF2C2C44)

val Aqua = MomoPurple
val AquaDim = MomoPurpleDark
val Periwinkle = MomoPurpleLight
val CaptionAmber = WarningAmber

val OkGreen = SuccessGreen
val WarnAmber = WarningAmber
val ErrRed = ErrorRed
val InfoBlue = MomoPurpleLight

val TextPrimary = Color.White
val TextSecondary = Color(0xFFB4B4C7)
val TextTertiary = Color(0xFF8A8AA0)
