## 0.4.0 — the UI rehaul

Every screen in Momo Subtitle now uses the same visual language as the rest of
the Momo family, read from the source of the two apps it belongs with:
`hamza140202/link-vault` (MomoStack) and `hamza140202/momo-tts-app` (MomoTTS).

### What it looks like now

- Indigo on slate: `IndigoPrimary #4F46E5`, the full Slate 50 to 900 ramp,
  `SuccessGreen #16A34A`, `AmberWarning #D97706`, `RoseError #E11D48`. These are
  MomoStack's own values, copied, not approximated.
- Six type sizes with one job each, the system sans, and monospace kept for one
  thing only: timecodes.
- Material 3 default shapes, cards at 16 dp with a 1 dp hairline border at 60
  percent, exactly as MomoStack builds its cards.
- Home follows MomoStack's home: a badge, the app name and a subtitle, a count
  pill, three small figures, and projects as left-aligned cards with a poster
  tile, the duration, the file name and a status word.
- The primary action is the centre button in the bottom bar, a 50 dp indigo
  circle, with Home and Models either side. Settings moved to a header icon.
- Models, Import, Settings, Processing and the Studio all sit on the same card
  treatment.
- The Studio keeps the caption drawn over the video, in the same look the burn-in
  writes onto the exported file, and the cue list as a time rail.

### Not verified

- Everything here was seen on an emulator (API 30, x86_64, software encoding).
  Nobody has looked at 0.4.0 on a real phone yet, so the export speed on a Moto
  G85 is still unknown.
- The poster tile on Home's project cards is a play glyph, not a frame from the
  video. Frame extraction does not exist yet; this is not a thumbnail and the
  screen does not pretend it is.
- Dynamic colour is off by default. Both sibling apps leave it on, and on a phone
  that repaints the app in the wallpaper's colours, which defeats the point of
  the three apps looking like a set. The setting is still there to turn on.

### What did not change

Transcription, the burn-in export, the share-sheet import, silence snapping and
the model manager behave exactly as they did in 0.3.1.
