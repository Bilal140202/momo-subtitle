## 0.7.1 — smaller again

The offline translation engine and the runtime it needed are out of this build.
That runtime alone was 74 MB in the APK, and the engine it served could not run
yet, so the app went from 89 MB back to the size it should be.

Everything 0.7.0 added is still here: the caption-language picker, on-device
translation where Google Play services is available, and the full path from
import to exported subtitles and burned video.

The offline engine (OPUS-MT) is not in this build. On a phone without Play
services, captions stay in the spoken language and the app says so instead of
pretending. It comes back when it runs.

Same signing key, installs straight over 0.7.0.
