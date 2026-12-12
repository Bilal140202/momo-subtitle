# The Momo family UI language

Read from source, not from screenshots:

- `hamza140202/Momo-Voice` (package `com.babymomo.voice`) is the direct sibling:
  offline speech-to-text with whisper.cpp. Its theme is
  `app/src/main/java/com/babymomo/voice/ui/theme/`.
- `hamza140202/link-vault` (package `com.momostack.app`) is MomoStack.

An earlier version of this file described a derived "editorial" system from the
landing-page CSS and app screenshots. That was inference and it was wrong; it is
replaced by the values below, which are copied from the two apps' Kotlin.

## Momo-Voice tokens (used verbatim by Momo Subtitle)

MomoPurple `0xFF7C3AED`, MomoPurpleLight `0xFFA78BFA`, MomoPurpleDark
`0xFF5B21B6`, MomoPink `0xFFEC4899`, MomoPinkLight `0xFFF9A8D4`, DarkSurface
`0xFF1A1A2E`, DarkSurfaceVariant `0xFF16213E`, LightBackground `0xFFFAFAFA`,
LightSurface `0xFFFFFFFF`, LightOnSurface `0xFF1C1B1F`, RecordingRed
`0xFFEF4444`, SuccessGreen `0xFF22C55E`, WarningAmber `0xFFF59E0B`, ErrorRed
`0xFFDC2626`.

Type, system sans, seven sizes: displayLarge 32/40 Bold, headlineMedium 24/32
SemiBold, titleLarge 20/28 SemiBold, titleMedium 16/24 Medium, bodyLarge 16/24,
bodyMedium 14/20, labelLarge 14/20 at 0.1 letter spacing.

No Shapes file, so Material 3 defaults (4/8/12/16/28). Dynamic colour on for
Android 12+. Dark scheme: primary MomoPurple, secondary MomoPink, background and
surface DarkSurface, surfaceVariant DarkSurfaceVariant.

## link-vault, for comparison

Indigo `0xFF4F46E5` on a Tailwind Slate ramp (50 to 900), SuccessGreen
`0xFF16A34A`, AmberWarning `0xFFD97706`, RoseError `0xFFE11D48`; six type steps;
again no custom shapes and dynamic colour on. Same skeleton, different accent.

## Rules that follow

- Plain Material 3. No custom shape language, no elevation tricks.
- One accent pair per app; the family shares the structure, not the hue.
- Monospace only for timecodes. Never for labels or section headers.
- The primary action on a home screen is one large circular button with its
  label underneath, as in Momo-Voice's HomeScreen.
