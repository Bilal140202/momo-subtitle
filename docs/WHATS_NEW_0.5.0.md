## 0.5.0 — a real icon, and a real frame on Home

Two things that were placeholders are now the real thing, and the app carries a
version number that says so.

### The launcher icon

Momo Subtitle now has the family mark instead of a generic subtitle panel: the
Momo mascot on the family sunset squircle, with the caption pill — a play
triangle and two caption lines — on its own face. It is built from the same
source as MomoStack's and MomoTTS's icons (`momo_master_icon.svg` in each
repo): same gradients, same mascot, same 120/512 corner radius, same paws and
sparkle. Only the accessory differs, and it is the caption bar.

Shipped as a complete icon set:

- `play-store-icon-512.png`, 512×512, no alpha, for the store listing.
- Adaptive icon: separate background and foreground layers at every density
  (mdpi 108 dp through xxxhdpi 432 dp), so the launcher's own mask decides the
  shape and the mark keeps the same share of the visible area.
- A monochrome layer for themed icons: the head silhouette with the caption pill
  punched out of it, which stays readable when the launcher paints the whole
  icon one colour.
- Round icon for launchers that ask for one, and legacy PNGs at 48, 72, 96, 144
  and 192 for launchers that predate adaptive icons.
- A 1024×500 feature graphic and the store screenshots, in `store/`.

The card version of the mark was dropped: at 48 px its caption lines and paws
collapse into the card, and in monochrome its card turns into a solid block that
eats the mascot's chin. The face pill is one solid shape at every size.

### Home's poster tile is a frame from the video

`Thumbnailer` (core/media) pulls one frame out of the source video — a tenth of
the way in, so an opening black frame is not the poster — scales it to 480 px
wide, and writes it once to the app's own storage. Home decodes that file for
the 80×60 tile. When no frame can be had (the file moved, the codec is not
supported, the project predates the feature) the tile falls back to the play
glyph instead of an empty box.

### Verified

- CI builds, signs with the release key and runs the emulator job on Android 30
  and Android 35.
- `HomePosterTest` renders Home with a real 10-second 640×360 H.264 clip
  (Big Buck Bunny, CC-BY 3.0) and asserts a poster frame appears, then renders
  the no-video case and asserts the fallback. Both screenshots are attached to
  the CI run.
- The icon was inspected at 512, 192, 96, 72 and 48 px, and as a monochrome
  silhouette, before it went in.

### Not verified

- Still no real phone. Everything here was seen on emulators.
- Themed icons depend on the launcher: the monochrome layer is shipped, but
  whether a given launcher tints it is the launcher's decision.
- The poster frame is one frame, chosen by position, not a "best" frame.
