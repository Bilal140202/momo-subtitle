package com.momosubtitle.core.ui

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// The cutting room.
//
// The app belongs to a dark bench with film on it: ink neutrals, a hair warm
// rather than blue, and one warm tally light that marks what is actually
// running and nothing else. The previous palette was Tailwind indigo on
// Tailwind slate, which is the colour a model reaches for by default and could
// belong to any app. See docs/DESIGN_RULES.md and the 0.9.3 design direction.
//
// The old names below are kept as interim aliases so screens that still
// reference them pick up the new values; new code should use
// MaterialTheme.colorScheme and the Ink / Tally tokens.
// ---------------------------------------------------------------------------

/** Ink ramp: background, surfaces, hairlines and text, all from one neutral. */
val Ink950 = Color(0xFF0B0B0C)
val Ink900 = Color(0xFF141416)
val Ink850 = Color(0xFF1A1A1D)
val Ink800 = Color(0xFF212125)
val Ink700 = Color(0xFF2C2C31)
val Ink600 = Color(0xFF3B3B41)

/** Three text roles, and no fourth. */
val Ink0 = Color(0xFFF2F1EE)
val Ink300 = Color(0xFFB4B3B6)
val Ink400 = Color(0xFF8A8A90)

/** Paper, for the light theme. */
val Paper = Color(0xFFFAF9F7)
val PaperSurface = Color(0xFFFFFFFF)
val PaperVariant = Color(0xFFF1EFEA)
val PaperOutline = Color(0xFFE3E1DA)
val PaperInk = Color(0xFF17171A)
val PaperInkSecondary = Color(0xFF55555C)

/**
 * The tally light. One accent, used for what is running: the live stage, the
 * playhead, a burn in progress. Never as decoration.
 */
val TallyAmber = Color(0xFFE8A33D)
val TallyAmberDim = Color(0xFF7A5418)
val TallyAmberTint = Color(0xFFF6D9A8)

/** Amber as ink on paper, dark enough to read as text. */
val TallyAmberInk = Color(0xFF9A5B00)

/** Text on a filled tally control. */
val OnTally = Color(0xFF1A1206)

/** Semantic colour, toned down so it sits inside the ramp. */
val SuccessGreen = Color(0xFF4FA96B)
val ClayWarning = Color(0xFFB8873A)
val RoseError = Color(0xFFD4665A)
val SkyInfo = Color(0xFF6E9BB5)

// --- interim aliases -------------------------------------------------------
// Deprecated on purpose: each one points at a token above. Screens should end
// on MaterialTheme.colorScheme or the Ink / Tally tokens, and this block goes
// away when the last screen has moved.

// The old brand indigo is gone. What used it was mostly selection, badges and
// small accents, and those are ink now: amber is a signal, never a fill, and
// never a surface. See docs/DESIGN_RULES.md.
@Deprecated("Use Ink0", ReplaceWith("Ink0"))
val IndigoPrimary = Ink0

@Deprecated("Use Ink0", ReplaceWith("Ink0"))
val IndigoPrimaryLight = Ink0

@Deprecated("Use Ink700", ReplaceWith("Ink700"))
val IndigoPrimaryDark = Ink700

@Deprecated("Use Ink0", ReplaceWith("Ink0"))
val Slate50 = Ink0

@Deprecated("Use Ink800", ReplaceWith("Ink800"))
val Slate100 = Ink800

@Deprecated("Use Ink700", ReplaceWith("Ink700"))
val Slate200 = Ink700

@Deprecated("Use Ink600", ReplaceWith("Ink600"))
val Slate300 = Ink600

@Deprecated("Use Ink300", ReplaceWith("Ink300"))
val Slate400 = Ink300

@Deprecated("Use Ink400", ReplaceWith("Ink400"))
val Slate500 = Ink400

@Deprecated("Use Ink400", ReplaceWith("Ink400"))
val Slate600 = Ink400

@Deprecated("Use Ink700", ReplaceWith("Ink700"))
val Slate700 = Ink700

@Deprecated("Use Ink850", ReplaceWith("Ink850"))
val Slate800 = Ink850

@Deprecated("Use Ink900", ReplaceWith("Ink900"))
val Slate900 = Ink900

@Deprecated("Use ClayWarning", ReplaceWith("ClayWarning"))
val AmberWarning = ClayWarning

@Deprecated("Use Ink900", ReplaceWith("Ink900"))
val InkBg = Ink900

@Deprecated("Use Ink850", ReplaceWith("Ink850"))
val InkSurface = Ink850

@Deprecated("Use Ink800", ReplaceWith("Ink800"))
val InkSurfaceHigh = Ink800

@Deprecated("Use Ink700", ReplaceWith("Ink700"))
val InkSurfaceHighest = Ink700

@Deprecated("Use Ink700", ReplaceWith("Ink700"))
val InkOutline = Ink700

@Deprecated("Use Ink850", ReplaceWith("Ink850"))
val InkOutlineSoft = Ink850

@Deprecated("Use TallyAmber", ReplaceWith("TallyAmber"))
val Aqua = TallyAmber

@Deprecated("Use TallyAmberDim", ReplaceWith("TallyAmberDim"))
val AquaDim = TallyAmberDim

@Deprecated("Use TallyAmberTint", ReplaceWith("TallyAmberTint"))
val Periwinkle = TallyAmberTint

@Deprecated("Use TallyAmber", ReplaceWith("TallyAmber"))
val CaptionAmber = TallyAmber

@Deprecated("Use SuccessGreen", ReplaceWith("SuccessGreen"))
val OkGreen = SuccessGreen

@Deprecated("Use ClayWarning", ReplaceWith("ClayWarning"))
val WarnAmber = ClayWarning

@Deprecated("Use RoseError", ReplaceWith("RoseError"))
val ErrRed = RoseError

@Deprecated("Use SkyInfo", ReplaceWith("SkyInfo"))
val InfoBlue = SkyInfo

@Deprecated("Use Ink0", ReplaceWith("Ink0"))
val TextPrimary = Ink0

@Deprecated("Use Ink300", ReplaceWith("Ink300"))
val TextSecondary = Ink300

@Deprecated("Use Ink400", ReplaceWith("Ink400"))
val TextTertiary = Ink400
