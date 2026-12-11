# The Momo family UI language

Read from `Bilal140202/momostack` and `Bilal140202/momotts` (both are the
official site plus release hub) and from MomoStack's own app screenshots in
`assets/screenshots/`. This replaces the design system this repo invented for
0.4.0; the aqua-on-blue-graphite palette in `core/ui/Color.kt` is not the
family language.

## What is constant across the family

- Editorial structure: hairline rules, one duotone accent pair with tinted
  fills (8 to 12 percent), cards at 18 radius, pills for chips, generous
  vertical rhythm, mono reserved for data and never for app chrome.
- Type: a display face with real character for headings, a plain sans for
  body, mono only where numbers must line up.
- Motion: an expo-out ease, not Material's default curve.

## MomoStack ("Obsidian Editorial")

Canvas `#05060A`, surface `#090C15`, card `rgba(13,17,28,0.66)`, hairlines
`rgba(255,255,255,0.07)` and `rgba(255,255,255,0.16)`. Primary indigo
`#6366F1`, deep `#4F46E5`, light `#A5B4FC`, violet `#8B5CF6`, rose `#F43F5E`,
amber `#F59E0B`, emerald `#10B981`, cyan `#06B6D4`. Text `#F2F4FA`, muted
`#98A2B8`, dim `#5D6779`. Space Grotesk display, Instrument Serif accents,
Inter body, JetBrains Mono data. 8pt grid. Ease `cubic-bezier(0.16,1,0.3,1)`.

In the app (screenshots): warm near-black plum canvas, cards at about 18-20
radius with a 1px hairline and a faint tinted fill rather than a flat panel,
chips as hairline pills that fill solid indigo when selected, a search field as
a large rounded rect with a hairline, a top bar of mascot avatar plus bold title
plus grey subtitle with a small pill on the right, and a bottom nav whose middle
slot is a raised circular indigo FAB for the primary action.

## MomoTTS

Paper `#F7F2E9` / `#EFE7D6`, ink `#1D1912`, tangerine `#FF4D1C`, pink
`#FF2E93`, amber `#F2A61C`, leaf `#2E7D5B`; tints at 8 to 12 percent; cards 18
radius, pill 999; Fraunces display, Archivo body, Space Mono data.

## What Momo Subtitle keeps from the 0.4.0 attempt

The spacing scale, the caption-over-video stage, the cue time rail, and the
empty states. Everything else about the palette, the mono-everywhere labels and
the flat card treatment goes.
