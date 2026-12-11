package com.momosubtitle.core.ui

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// Tonal ramp. Dark-first, one hue family for surfaces (blue-graphite) so
// elevation reads as light, not as a different colour. Elevation is expressed
// by surface tone, never by drop shadows.
// ---------------------------------------------------------------------------
val InkBg = Color(0xFF0B0E13)
val InkSurface = Color(0xFF11151C)
val InkSurfaceHigh = Color(0xFF171D26)
val InkSurfaceHighest = Color(0xFF1F2733)
val InkOutline = Color(0xFF2A3441)
val InkOutlineSoft = Color(0xFF1E2632)

// ---------------------------------------------------------------------------
// Accents. One primary (aqua, the app's voice) and one secondary that belongs
// to the captions themselves, so a caption on video and a control in the UI
// never compete for the same colour.
// ---------------------------------------------------------------------------
val Aqua = Color(0xFF6FE3F0)
val AquaDim = Color(0xFF2E8F99)
val Periwinkle = Color(0xFFC3CBFF)
val CaptionAmber = Color(0xFFFFC46B)

// Semantic status colours: always paired with a label, never colour alone.
val OkGreen = Color(0xFF57D9A3)
val WarnAmber = Color(0xFFFFC46B)
val ErrRed = Color(0xFFFF7A7A)
val InfoBlue = Color(0xFF7FB2FF)

// Text ramp.
val TextPrimary = Color(0xFFE8EDF4)
val TextSecondary = Color(0xFF9FADBE)
val TextTertiary = Color(0xFF6B7889)
