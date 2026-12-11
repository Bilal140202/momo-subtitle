# Momo Subtitle 0.3.0 — what changed

Draft release notes. Written while the GitHub account that hosts this repo was
suspended, so the CI evidence below is what the tests are built to prove; the
line marked **unproven** has not been observed on a device yet.

## Burn the captions into the video

The app used to produce a subtitle file and leave the video alone. It now writes
a new MP4 with the captions on the frames, so they show in any player, gallery
or social app with no sidecar file.

- Engine: `:core:render`. Media3 Transformer decodes the source, each caption is
  drawn onto the frame (outline, fill, optional box) and the result is re-encoded
  to H.264/AAC. Everything runs on the device.
- Sizes come from the frame's own height, so the same style looks the same at
  360p and 1080p.
- Presets: **Clean** (white text, soft box, bottom third), **Social** (large,
  bold, no box), **Boxed** (smaller, solid box).
- Where: Processing screen, after a run completes. Progress and cancel included;
  the finished file goes wherever the user picks in the system file picker.
- A file with no video track gets a plain message and a pointer to SRT/VTT
  export, not a broken export.

## The Studio: watch it, then fix it

The Subtitle Studio existed in the code but nothing opened it and it only
listed text. It now:

- plays the project's video with the caption drawn over it at the current
  position, in the same look the burn-in uses, so sync is checked rather than
  guessed;
- lets any line be corrected: change the words, nudge start or end by half a
  second, delete it, and undo the last change;
- seeks to a line when it is tapped.

Reached from the Processing screen once a run is done.

## A video can land in the app without the picker

- Momo Subtitle appears in **Share to** and in **Open with** for video and audio
  files.
- The shared file is copied into app storage first, because a share grant is
  transient and the pipeline may still be reading the file later.
- The run then starts by itself. When no model is installed, the screen offers
  one button: "Download the 57 MB model and start", and it starts on its own
  when the download finishes.

## Chunks end on quiet audio, not on the clock

A hard cut every 30 seconds slices words, and Whisper invents text at both edges
of the seam. `SilenceSnapper` moves each boundary to the quietest 40 ms window
within 1.5 s of the nominal cut, with a fallback to the plain plan so a run never
fails because of it. Unit tested against a synthetic WAV with a known gap.

## Two honesty fixes

- Home's media tile clipped its value to `00:0` on a narrow screen; it now reads
  `0 min` / `1.4 h`.
- Models labelled the selected model `ACTIVE` before its weights were
  downloaded; it now says `SELECTED` until the file is really there.

## How this is verified

Run on the CI emulator (API 30, x86_64), not on a phone yet:

- `BurnInTest` burns one caption into a real 640x360 H.264+AAC clip, then decodes
  the **exported MP4** and requires: no bright pixels in the caption band at
  1.0 s, the caption present at 2.5 s, resolution 640x360, duration within
  3.4–4.6 s, audio track still present. It leaves `burned.mp4` and the two
  decoded frames as CI artifacts.
- `BurnInExportCardTest` renders the burn-in card and checks its action and
  presets.
- `StudioTest` drives the Studio against a real run in the database: the caption
  appears over the video and in the list, and tapping a line opens the editor.
- `SilenceSnapperTest` covers boundary placement, contiguity and the fallback.

**Unproven until someone looks at it:** the exported MP4 from a real device. The
emulator run that was supposed to produce it was cut off by the account
suspension before the instrumented tests ran. Do not call burn-in proven until
`burned.mp4` and the decoded frames have been inspected, and say which device
produced them.

## Known limits

- Burn-in re-encodes the whole video, so a long file takes a while and the app
  must stay open; there is no background service for it yet.
- No font choice, no per-word styling, no animated captions.
- Translation is still English-only, via Whisper's own translate task.
