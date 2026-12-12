# Store assets

Everything a store listing needs, produced from one master (`icon-master-512.png`
is the rendered master; the SVG sources live beside the build script that made
them, in the design note in `docs/WHATS_NEW_0.5.0.md`).

| File | Size | Used for |
| --- | --- | --- |
| `play-store-icon-512.png` | 512×512, 32-bit, no alpha | Play Console app icon |
| `feature-graphic-1024x500.png` | 1024×500 | Play Console feature graphic |
| `icon-master-512.png` | 512×512 | Reference render of the squircle mark |
| `screenshots/` | 1080x1920 phone screenshots | Play Console phone screenshots |

The launcher assets themselves live in the app, not here:
`app/src/main/res/mipmap-*/ic_launcher*.png` plus the adaptive icon XML in
`mipmap-anydpi-v26/`.

## Geometry, so the next asset matches

- Squircle radius 120 of 512 (23.4%), the family radius.
- The mark's bounding box is 56% of the visible icon width.
- Adaptive foreground is the mark at 72/108 scale, which puts it at the same 56%
  of the mask's visible area that the legacy icon shows.
- Background is the full-bleed sunset gradient `#FF6B8B → #FF8E53 → #FFAE33`;
  the launcher mask, not the artwork, rounds the corners on API 26+.
- Monochrome layer: one colour, head silhouette with the caption pill cut out.

## Store screenshots

Four captures from the real app on the Android 35 emulator, 1080x1920 (9:16, which
is a valid Play phone screenshot): `00-launcher.png` (the app in the launcher),
`01-home.png`, `02-settings.png`, `03-models.png`. They are taken by
`scripts/ci/capture_screens.py`, which resizes the emulator to 1080x1920, starts
the app on its own Home, and taps each tab by the bounds uiautomator reports.

The Android 30 leg of the same run captures at 640x1280 (the API 30 image will
not accept the size override), which is not a valid Play aspect, so those are
not used as store assets.
