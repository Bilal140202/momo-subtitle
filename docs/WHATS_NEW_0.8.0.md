## 0.8.0 — one download per phone, and a translator that works without Play services

Two things changed under the hood, and one of them matters on a phone with no
Google Play services.

**The offline translator is in.** Where Play services is present the app still
uses Google's on-device translator (about 30 MB per language). Where it is not,
it now falls back to OPUS-MT running on ONNX Runtime, with models fetched from
this project's own release and checked by SHA-256. Nothing goes to a server
either way, and the app chooses by itself — you never pick an engine.

The offline path is heavier the first time: about 164 MB per direction, so
Japanese to Hindi is roughly 330 MB once, then it works offline forever. The
picker only offers languages the phone can actually produce.

**One APK per architecture.** The download is now split by phone architecture
instead of shipping every one of them to everybody, which is what keeps the
app small now that a translation runtime is inside it. A universal build is
still published for anyone who wants a single file that installs anywhere.

Same signing key, installs straight over 0.7.x.
