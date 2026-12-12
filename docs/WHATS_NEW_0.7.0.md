## 0.7.0 — pick the language the captions come out in

Translate mode now asks one thing: **which language do you want to read?**
Sixty-odd languages, plus "keep the spoken language" if you want the transcript
untouched. The spoken language stays a separate choice, and the spoken line can
still be shown above the caption.

Translation runs on Google's on-device translator: about 30 MB per language,
downloaded the first time you use that language, then offline. Nothing is
bundled in the APK and nothing goes to a server.

An offline engine that does not need Play services is built behind the same
interface and is coming in the next build; it is not in this one. On a phone
without Play services this build keeps the spoken language and says so, rather
than shipping a translator that is not ready.

The Studio also took a step forward in this build: tapping a caption moves the
video to it, the caption over the video is drawn by the same renderer that
burns it in, and the line being spoken can be edited in place while it plays.

Same signing key as 0.6.x, so it installs straight over it.
