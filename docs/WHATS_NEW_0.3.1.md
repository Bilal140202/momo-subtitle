# Momo Subtitle 0.3.1

A small release with one real fix in it. 0.3.0 shipped a share path that crashed
the first time someone shared a video into the app.

## Fixed

- **Sharing a video into the app no longer crashes it.** The share path asked
  the navigation controller to open the Import screen before the navigation
  graph existed, which throws. The app now starts on Import instead. Found by the
  instrumented test that launches the app with a real `ACTION_SEND` video intent
  and requires the Import screen to show that file; that test now runs on every
  push.
- The Import screen shows the file's real name when the provider does not report
  a display name, instead of "shared media".
- The Studio says "1 caption", not "1 captions".

## Added since 0.3.0

- The emulator run publishes what the screens actually look like: the Studio
  with a caption over the player (`studio.png`) and the caption editor open
  (`studio-edit.png`), alongside the exported video and the frames decoded from
  it.

## What 0.3.1 contains from 0.3.0

Burning captions into the video (Clean / Social / Boxed presets), the Studio
that plays the video with captions over it and lets any line be edited, nudged,
deleted and undone, share-sheet and Open-with import with the one-tap model
download, and chunk boundaries that snap to quiet audio instead of the clock.

## Verified on

The CI emulator, API 30, x86_64, software video encoding. Four instrumented
tests pass on every push: the burn-in export (checked by decoding the exported
MP4 and requiring the caption in the lower third of the frame), the Studio, the
burn-in card, and the share-sheet import.

## Not verified

Speed on a real phone. Every result above comes from an emulator using software
encoding, so how long a burn-in takes on the Moto G85 5G is unknown until
someone runs it on the device. Burn-in also re-encodes the whole video and needs
the app to stay open; there is no background service for it yet.
