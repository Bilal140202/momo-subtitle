package com.momosubtitle.core.ui

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// The family palette, copied from hamza140202/link-vault
// (app/src/main/java/com/momostack/app/ui/theme/Color.kt). MomoTTS, the other
// sibling, is a Flutter app; its shipped snapshot carries the same Tailwind
// ramp (#D97706 amber-600, #059669 emerald-600, #0284C7 sky-600), so both
// siblings agree on the palette family even though they use different toolkits.
// ---------------------------------------------------------------------------
val IndigoPrimary = Color(0xFF4F46E5)
val IndigoPrimaryLight = Color(0xFFEEF2FF)
val IndigoPrimaryDark = Color(0xFF312E81)

val Slate50 = Color(0xFFF8FAFC)
val Slate100 = Color(0xFFF1F5F9)
val Slate200 = Color(0xFFE2E8F0)
val Slate300 = Color(0xFFCBD5E1)
val Slate400 = Color(0xFF94A3B8)
val Slate500 = Color(0xFF64748B)
val Slate600 = Color(0xFF475569)
val Slate700 = Color(0xFF334155)
val Slate800 = Color(0xFF1E293B)
val Slate900 = Color(0xFF0F172A)

val SuccessGreen = Color(0xFF16A34A)
val AmberWarning = Color(0xFFD97706)
val RoseError = Color(0xFFE11D48)

// MomoTTS carries sky-600 for informational states.
val SkyInfo = Color(0xFF0284C7)

// ---------------------------------------------------------------------------
// Interim aliases. Screens still on the old design system keep compiling while
// they move over one at a time; each alias points at a family colour, and every
// screen should end on MaterialTheme.colorScheme instead of these.
// ---------------------------------------------------------------------------
val InkBg = Slate900
val InkSurface = Slate800
val InkSurfaceHigh = Slate700
val InkSurfaceHighest = Slate700
val InkOutline = Slate700
val InkOutlineSoft = Slate800

val Aqua = IndigoPrimary
val AquaDim = IndigoPrimaryDark
val Periwinkle = IndigoPrimaryLight
val CaptionAmber = AmberWarning

val OkGreen = SuccessGreen
val WarnAmber = AmberWarning
val ErrRed = RoseError
val InfoBlue = SkyInfo

val TextPrimary = Slate50
val TextSecondary = Slate400
val TextTertiary = Slate500
