## 0.7.0 — pick the language the captions come out in

Translate mode now asks one thing: **which language do you want to read?**
Sixty-odd languages, plus "keep the spoken language" if you want the transcript
untouched. The spoken language stays a separate choice, and the spoken line can
still be shown above the caption.

The app picks its own translation engine, once, when it starts:

- **Phones with Google Play services** use Google's on-device translator. About
  30 MB per language, downloaded the first time you use it.
- **Phones without Play services** use OPUS-MT (Apache-2.0) running on ONNX
  Runtime, fetched from this project's own release and checked by SHA-256. About
  164 MB per direction, so Japanese to Hindi is roughly 330 MB the first time
  and free after that.

Nothing is bundled in the APK, nothing goes to a server, and the two engines
share one interface, so a run behaves the same either way. A run never stops
half-translated: if the model is not on the phone yet it is fetched first, the
same way the speech model is.

The Studio also took a step forward in this build: tapping a caption moves the
video to it, the caption over the video is drawn by the same renderer that
burns it in, and the line being spoken can be edited in place while it plays.

Same signing key as 0.6.x, so it installs straight over it.
