# Play listing

Everything the Play Console asks for, answered from what the app actually does.
The console itself is the source of truth for field limits and policy wording;
this file is the content, not a substitute for reading the console.

## Identity

- App name: Momo Subtitle
- Package: com.momosubtitle.app
- Category: Video Players & Editors
- Privacy policy: https://bilal140202.github.io/momo-subtitle/PRIVACY.html
- Contact email: the developer account email on the listing (not chosen yet)

## Short description

Captions on any video, on your phone. No account, no upload.

## Full description

Momo Subtitle puts captions on a video and writes the captions into the video
itself, so the file plays with subtitles in any player, gallery or social app.

It runs on your phone. There is no account, no sign-in and no server: your videos,
your audio and your captions never leave the device. The only time Momo uses the
internet is to download the speech and translation models the first time you need
them, and after that it works offline.

What you can do:

- Import a video or audio file, or share one to Momo from another app.
- Get captions in the spoken language, or translated into English or Hindi.
- Fix any line in the editor, with the video right there.
- Style the captions and see the same style in the export.
- Export with the captions burned in, at the quality you choose, with a real
  progress bar and a time left measured from the render.
- Leave the app while it exports: the work continues and the notification shows
  the same progress. The finished file gets a notification with a play button.

Everything runs on the device: speech recognition with whisper.cpp, translation
with on-device models, and the burn-in with Android's Media3.

## Data safety

Answers, each one traceable to the code:

- Does your app collect or share any of the required user data types? No.
  There is no account, no analytics SDK, no crash reporter and no advertising
  library in the dependency list.
- Is all of the user data encrypted in transit? Not applicable, because no
  user data is transmitted.
- Does your app provide a way for users to request that their data be deleted?
  Not applicable. The data is on the user's own device; uninstalling or
  deleting the file removes it, and the app offers a button that clears its
  temporary files.
- Data types collected: none. Data types shared: none.

Two things that are not user data collection but are worth being ready to
explain if the console asks:

- Model downloads: the app fetches model files from their hosting service on
  first use. The host sees a file download, as any download does. No user content
  is sent.
- Google ML Kit: used on device for the first translation attempt on phones with
  Play services. The text is not sent to Google, but the library is Google's
  software under Google's ML Kit terms.

## Permissions, and why

- INTERNET: downloading models once.
- FOREGROUND_SERVICE, FOREGROUND_SERVICE_DATA_SYNC: transcription in the
  background with progress.
- FOREGROUND_SERVICE_MEDIA_PROCESSING: exporting in the background with progress.
- POST_NOTIFICATIONS: showing that progress.

No storage, camera, microphone or location permission is requested.

## Graphics

- App icon: store/play-store-icon-512.png
- Feature graphic: store/feature-graphic-1024x500.png
- Phone screenshots: store/screenshots/ holds the existing 1080x1920 captures
  from the Android 35 emulator. The 1.0 set should show: home, the studio with
  captions on the video, the export screen mid-render with the percentage and
  time left, the finished export, and the notification while the app is closed.
  The frames in the design record are 320x640 captures from the small test
  emulator: they are evidence that the screens work, not store art, and they must
  not be scaled up into the listing.
- The capture pass for the listing uses the frame workflow with
  `profile=pixel_2`, which produces 1080x1920 (9:16) frames, inside Play's
  320 to 3840 px bounds and the 9:16 portrait shape its guidance asks for.
  Pixel 5 gives 1080x2340 (9:19.5), which fits the pixel bounds but is not 9:16,
  so it is not used for store art.

## Content rating

No user-generated content is shared, there is no chat, no advertising and no
in-app purchase. The questionnaire should come out at the lowest rating band.

## What still needs the user

- The developer contact email for the listing.
- The decision to publish.
- A versionName bump to 1.0 from prep: the About card reads the version from the
  build, so the listing and the app will agree only when the build says 1.0.

## What must not be claimed

- No claim about downloading from streaming sites.
- No claim that translation covers every language: the app offers only the
  languages it has models for, and the listing copy names English and Hindi.
