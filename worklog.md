# Momo Subtitle — worklog

Rules (AGENTS.md §2): this file is updated after EVERY task, with IST
timestamps, issue references, results, and an explicit "Next" item. A fresh
session resumes from the last section of this file.

---

## Session 1 — 2026-11-04 (Asia/Kolkata)

### 10:05 — [#2][#3] Toolchain + third-party pins
- Installed on-server: Android cmdline-tools, platform-35, build-tools 35.0.0,
  NDK 27.2.12479018, CMake 3.22.1, Gradle 8.11.1 (`/home/z/my-project/sdk`,
  `/home/z/my-project/gradle-8.11.1`).
- Vendored whisper.cpp **v1.7.4** (commit `8a9ad7844d6e2a10cddf4b92de4089d7ac2b14a9`)
  into `native/whisper/whisper` (include/src/ggml/LICENSE only, 7.3 MB).
- Fetched REAL model sizes + SHA-256 from HuggingFace API for tiny/base/small
  Q5_1 → hardcoded in `core/models/ModelCatalog.kt`.
- Learned: background processes do NOT survive between tool calls on this
  server → all installs/builds must run in foreground long calls.

### 11:00 — [#1][#2][#3][#4][#5][#6][#7][#8] Milestone 0.1 code
- Repo skeleton: 18 Gradle modules (app, 10 core incl. core/ui, 7 feature),
  version catalog with pinned versions, CI workflow (build + tests + release).
- Native: `native/whisper/CMakeLists.txt` (CPU backend defines mirrored from
  ggml CMake: GGML_USE_CPU, GGML_USE_CPU_AARCH64, GGML_SCHED_MAX_COPIES=4) and
  `jni/momo_jni.c` (strict 16k mono WAV loader, whisper_full with
  no_context=true per chunk, JSON segments output, centisecond→ms conversion).
- Core: MediaCodec→16 kHz mono WAV extractor with linear resampler (streamed,
  bounded RAM); WAV slicer that reads only the needed byte range; WhisperEngine
  (model opened once per job); ChunkPlanner + TranscriptionJobManager with
  per-chunk Room checkpoints, resume, PARTIAL status for failed chunks (no
  silent data loss); ModelRepository (Range-resume .part downloads, second-pass
  SHA-256 verify); CueBuilder/SRT/VTT/TXT with 6 unit tests; Room schema
  (projects/runs/chunks/segments); DataStore settings.
- UI: dark-first M3 theme (ramp from the operator's repos, cyan/indigo accents,
  mono timestamps), bottom nav (Home/Models/Settings), import flow (SAF, mode/
  language/chunk/model selection), processing dashboard (slim progress strip,
  per-chunk stats, pause/resume/cancel, SRT/VTT/TXT export via SAF), model
  manager (download progress, set active, delete), settings (threads, chunk,
  device info, storage), editor read-only preview (Phase 3 placeholder).
- Docs: full set written (ARCHITECTURE, PROCESSING_PIPELINE, MODEL_STRATEGY,
  TEST_PLAN, DESIGN_SYSTEM, UI_REFERENCE, RELEASE_CHECKLIST) + AGENTS.md
  (operating contract incl. operator's session rules) + this worklog.

### 11:35 — [#9] Local build green, APK produced
- Fixed on the way (all committed):
  - system java was JRE-only → installed Temurin JDK 17 under
    `/home/z/my-project/jdk17`; setup_sdk.sh now ensures it for future sessions.
  - KDoc containing `whisper/*.bin` opened a nested Kotlin comment (syntax
    error) → reworded.
  - MediaExtractor `.use` unavailable → explicit try/finally release.
  - `json` name shadowing in WhisperEngine → `jsonFormat`.
  - DataStore `Preferences` leaked through SettingsRepository's public API
    (inferred return types + public keys) → explicit Unit setters, private
    companion; consumers no longer need the DataStore dependency.
  - activity-compose dependency added to feature/import + feature/processing.
  - Memory tuning for the 4 GB server: parallel=false, in-process Kotlin
    compilation, 1280 m daemon heap, MaxMetaspace 384 m.
- Result: `:app:assembleDebug` BUILD SUCCESSFUL; `:core:subtitles:test` 9/9
  passing; APK 15.4 MB with libmomo_whisper_jni.so for arm64-v8a + x86_64;
  aapt2 badging verified (com.momosubtitle.app, minSdk 26, target 35).
- Tag `v0.1.0-m0.1` + GitHub Release with APK asset; APK + source ZIP copied
  to `/home/z/my-project/download/`.

### Next
- Device QA pass on the Moto G85 5G (docs/TEST_PLAN.md matrix) — needs the
  physical device.
- Phase 1: overlap merging, FFmpeg extraction, bilingual export.
- Scheduled autosave/health agent job armed (every 30 min).

---

## Session 2 — 2026-11-08 (Asia/Kolkata)

### 10:05 — Server wiped again; full recovery
- `/home/z/my-project` was reset by the platform: repo, JDK, SDK all gone.
- Re-cloned `superz1402/momo-subtitle` from GitHub (HEAD `067b3af` — nothing
  lost; the "commit everything" rule paid off). Healthcheck cron handled the
  clone + dropped a file-mode-noise checkpoint via `core.fileMode=false`.
- git credentials re-provisioned via `git credential store` (token kept in
  `~/.git-credentials`, OUTSIDE the repo).

### 10:20 — [#10][#11][#12] Operator request: background + Play-ready UI + releases
- Created GitHub issues #10 (foreground service + notification progress),
  #11 (UI rehaul), #12 (release v0.1.1).
- Rebuilt toolchain with new idempotent `scripts/setup_sdk.sh` (now committed
  in-repo): Temurin JDK 17.0.21, cmdline-tools, platform-35, build-tools
  35.0.0, NDK 27.2.12479018, CMake 3.22.1.
- UI study (issue #11 prep): cloned owner repos (Your-Files-Redesign, nexpdf,
  tabit-android, HeyYou) and extracted design tokens + 12 actionable rules;
  stored patterns in the design report (dark-first, 16dp cards, alpha-tinted
  icon tiles, splash on 31+, edge-to-edge, no device-info clutter).

### 11:55 — [#10] Foreground service shipped
- `TranscriptionService` (dataSync FGS): progress notification with per-chunk
  %, stage text, Pause/Resume/Cancel actions, terminal "Subtitles ready"
  notification; channel IMPORTANCE_LOW, silent, onlyAlertOnce.
- Entry points installed via `AppServicesBridge.TranscriptionRunner` so
  feature modules and the notification share one control path (ImportScreen
  starts it; ProcessingScreen routes pause/resume/cancel through it).
- POST_NOTIFICATIONS runtime request on first import (API 33+).
- Manifest: FOREGROUND_SERVICE + FOREGROUND_SERVICE_DATA_SYNC +
  POST_NOTIFICATIONS; service registered `exported=false`.

### 12:30 — [#11] UI rehaul shipped
- `core/ui`: Spacing/Radius/Motion tokens; M3 Shapes (10/16/20dp); real
  Typography (weight-contrast, tightened display tracking); shared
  EmptyStateView / SectionLabel / MomoBackHeader.
- App shell: edge-to-edge cleaned theme XML (no pinned bar colors), API 31+
  splash (brand bg + launcher icon).
- Home: stat tiles + hero CTA + EmptyStateView; model/mode mono clutter moved
  off card titles. Models: letter tiles, delete confirm dialog, `refresh:`
  debug leak removed. Processing: hero percent + animated bar +
  Extract→Transcribe→Build stepper. Import: drop-zone sheet + file card.
  Settings: Device card (ABI/cores/systemInfo) removed. Editor: "Planned
  capabilities" roadmap card removed. Nav: Models tab uses Build icon.

### 12:40 — [#12] Build green, tests green, release published
- Build resilience: Maven Central 429-rate-limits the server → JetBrains
  cache-redirector + Aliyun mirrors first in settings.gradle.kts; daemon heap
  1536m + workers.max=2 for 4 GB hosts.
- Compile fixes on the way: feature/import missing Surface import + core:ui
  ref inlined; feature/models missing remember import; :app missing Build
  icon import.
- `:app:assembleDebug` BUILD SUCCESSFUL (349 tasks) — APK 15.4 MB, badging
  verified (com.momosubtitle.app, v0.1.1, vc2, FGS perms, service with
  dataSync type, libmomo_whisper_jni.so arm64+x86_64).
- `test` all modules: 2 suites, 9/9 passing.
- Committed (the 12:31 cron checkpoint b497194 swept mid-edit work; follow-up
  7e52d78 adds the last fixes), pushed, tagged **v0.1.1**, GitHub Release
  438239382 with `momo-subtitle-v0.1.1-debug.apk` asset. APK also copied to
  `/home/z/my-project/download/`.

### Next
- Device QA on the Moto G85 5G (docs/TEST_PLAN.md): notification behavior
  under Doze, backgrounded 1 h+ run, RTF/thermals — needs physical device.
- Issue #10 follow-up: service restart-after-process-death (START_STICKY +
  auto-resume from checkpoint) if QA shows kills.
- Phase 1 features (overlap merging, FFmpeg extraction, bilingual export) —
  start only on operator go-ahead.
- Rotate the GitHub PAT pasted in chat (shared in plaintext).

## 2026-11-09 01:30 — RECOVERY: v0.2.0 commits lost in sandbox recycle; push unblocked

- Operator re-supplied the GitHub PAT; credential store now lives outside the
  repo (`/home/z/my-project/.secrets/git-credentials`) and `git ls-remote`
  + Releases API auth are verified working.
- **Data loss:** the v0.2.0 work from the 2026-11-08 15:30 session was never
  pushed (push then failed: no credentials) and that sandbox was recycled and
  re-cloned — commits b3d0fb9 + e51b744, the in-repo keystore, the signed
  v0.2.0 APKs and docs/ISSUES_DRAFT.md are all gone. Origin still has only
  v0.1.1 (fef2649); no v0.2.0 branch/tag/release exists on GitHub (checked).
- Lost work to rebuild (all was green: tests 9/9, release 12.0 MB):
  1. Background model download (WorkManager + FGS, notification progress)
  2. POST_NOTIFICATIONS runtime permission flow
  3. Download retry w/ backoff + HTTP Range resume (fixes "software caused
     connection abort")
  4. Work isolation for downloads vs transcription
  5. Taste-rule UI polish; same-key signing (keystore committed in-repo,
     versionCode 3, v0.2.0); issues #13–#16; tag v0.2.0 + Release.
- **Lesson enforced from now on:** push after EVERY completed task — never
  let finished work sit unpushed across sessions.
- Next: rebuild v0.2.0 feature set in a working session (build → test →
  commit → PUSH each step), then tag v0.2.0 and publish the Release.
- Reminder: rotate the PAT (same one pasted in plaintext again).

## 2026-11-09 02:15 — v0.2.0 REBUILT and RELEASED (issues #13–#16 closed)

- The lost 2026-11-08 v0.2.0 work was fully rebuilt and shipped:
  - **#13** `ModelDownloadService` (dataSync FGS): notification progress
    (%, MB, ETA, 500 ms throttle), Cancel action, terminal success/error,
    `START_REDELIVER_INTENT` auto-resume; `AppServicesBridge.ModelDownloadRunner`
    entry points; `ModelRepository.shared()` single instance shared by
    screen + service; POST_NOTIFICATIONS rationale dialog on Models screen
    ("Not now" still downloads).
  - **#14** `ModelRepository.download()`: 6 attempts, backoff 1/2/4/8/15/30 s
    + jitter, HTTP Range resume from `.part`, `Accept-Encoding: identity`,
    HTTP 416 → restart, friendly error strings, 512 KB emission throttle,
    speed B/s → ETA.
  - **#15** downloads run in the service's scope (repo I/O on Dispatchers.IO),
    UI only intents + StateFlow; both long jobs are dataSync FGS.
  - **#16** in-repo keystore (`keystore/momo-release.jks` + `momo.properties`),
    `momo` signingConfig on release AND debug; cert SHA-256
    `e9f67c10…be4e08` verified identical on both APKs via apksigner.
- Build green: `:app:assembleDebug :app:assembleRelease test` BUILD
  SUCCESSFUL; tests 9/9. Badging: vc3, v0.2.0, both services dataSync,
  POST_NOTIFICATIONS + FGS perms. Release APK 12.0 MB, debug 15.5 MB.
- Build fix on the way: gradle.properties metaspace 384m→768m (OOM: Metaspace
  with in-process Kotlin compiler on 4 GB host).
- Pushed every step this time (lesson enforced): 5c37e1e (wip) → 1c670bc
  (v0.2.0) → tag v0.2.0. Release 438427677 published with both APKs; issues
  #13–#16 closed via commit message + API.
- One-time operator note: uninstall v0.1.1 before installing v0.2.0 (old key
  was lost); v0.2.0 onward updates install over each other.
- Next: Moto G85 device QA (docs/TEST_PLAN.md — download through Doze +
  Wi-Fi-drop retry, notification behavior, RTF/thermals); START_STICKY
  follow-up only if QA shows kills; Phase 1 only on operator go-ahead;
  rotate the PAT (same one again pasted in plaintext).

## 2026-11-09 02:40 — [#13] Branded notification icon (operator feedback)

- Both services used `android.R.drawable.stat_sys_download` — the system
  download arrow ("like Chrome"). Added `res/drawable/ic_notification.xml`:
  monochrome white subtitle-panel glyph (rounded frame + two caption bars,
  evenOdd), matching the launcher brand mark. Verified by rasterizing the
  path — renders correctly as a silhouette.
- `TranscriptionService` + `ModelDownloadService`: progress, terminal
  success and error notifications all use `R.drawable.ic_notification`.
- Rebuilt both APKs; same cert SHA-256 `e9f67c10…` (installs over).
- v0.2.0 tag force-moved to 79082ec; release 438427677 assets replaced
  (old APKs deleted, icon-fixed APKs uploaded); follow-up comment on #13.
- Next: Moto G85 device QA; Phase 1 only on operator go-ahead.

## 2026-12-12 17:45 — [0.5.0] Family icon, real poster frames, two-API CI

- **Icon.** The launcher mark is now the family mark: the Momo mascot on the
  sunset squircle with the caption pill (play triangle + two caption lines) on
  its face, built from `momo_master_icon.svg` in the MomoStack repo so the
  gradients, mascot, 120/512 radius, paws and sparkle are the family's, not a
  lookalike. The card version that was offered first was dropped: at 48 px its
  caption lines and paw highlights collapse, and its monochrome silhouette is a
  solid block over the mascot's chin. The face pill is one solid shape at every
  size and cuts a clean slot out of the head in monochrome.
- Shipped: play-store 512 (no alpha), adaptive background + foreground +
  monochrome at mdpi 108 through xxxhdpi 432, round icon, legacy 48/72/96/144/192,
  1024x500 feature graphic, `store/` README with the geometry. The old vector
  `drawable/ic_launcher_foreground.xml` is gone; the API 31 splash points at the
  mipmap foreground.
- **Poster tile.** `core/media/Thumbnailer` pulls a frame (10% in, so an opening
  black frame is not the poster), scales to 480 px, writes it once to
  `files/posters/<projectId>.jpg`. Home decodes it into the 80x60 tile; any
  failure falls back to the play glyph. `feature:home` now depends on
  `:core:media`.
- **Test.** `HomePosterTest` renders Home against a real 10 s 640x360 H.264 clip
  (Big Buck Bunny, CC-BY 3.0, `androidTest/assets/real-clip.mp4`) and asserts a
  poster frame appears, then the no-video case and the fallback. Both shots land
  in `files/burnin/home-thumb.png` and `home-fallback.png` for the CI artifact.
- **CI.** The emulator job is a matrix over API 30 and API 35 (targetSdk), with
  per-API artifact names, and pulls the two new Home screenshots.
- **Version.** versionCode 8, versionName 0.5.0; notes in
  `docs/WHATS_NEW_0.5.0.md`.
- Next: real-phone QA (unchanged), and a Play listing pass once the operator
  wants the store entry.

## 2026-12-12 18:30 — [0.5.1] Import asked for notifications before it drew

- Found while adding the API 35 leg: the Import screen launched the
  POST_NOTIFICATIONS request on first composition, so on Android 13+ a system
  dialog covered a screen that had not drawn yet, the activity paused behind it
  and the screen stayed blank until it was answered. Two Import tests timed out
  on 35 for exactly this reason (screenshot in the 35 emulator evidence).
- Fix: ask when a run starts (`askForNotifications()` inside `startRun()`),
  which is when the progress notification becomes relevant. Declining still
  transcribes; the FGS runs regardless.
- 0.5.1, versionCode 9, same key. CI: 8/8 instrumented tests on Android 30 and
  Android 35, release published.
- CI capture script: retry the uiautomator dump and the tab lookup after the
  screen-size override, which is why the Settings and Models shots were missing
  from the API 35 run.
- Next: real-phone QA (unchanged); a full store screenshot set from a capture
  pass at 1080x1920.

## 2026-12-12 23:59 — [0.6.0] Signing key rotated again, with a backup
- Live key had no readable keystore copy (CI secret only). Replaced it: new PKCS12 keystore, backed up privately to Drive (apps/momosubtitle) before the CI secrets were set. Retired keys stay as they were.
- 0.6.0, versionCode 10. 0.5.x does not update over it (one uninstall).

## 2026-12-13 02:10 — [0.6.1] Original-language line, and two burn-in fixes
- Feature: Translate mode gets an opt-in switch, "Also keep what was said"
  (default off). `ImportRequest.withOriginal` → `runs.withOriginal` (Room
  migration 1→2). `TranscriptionJobManager` runs a second pass over each chunk
  in the spoken language and pairs it with the English pass
  (`SegmentPairing`), `Bilingual.withOriginalLine` puts the original above the
  English in the Processing preview, exports and burn-in.
- Pairing: the coarser of the two passes becomes the caption skeleton so the
  finer one is distributed into it; an original that lands in a silence goes to
  the nearest caption. A caption whose English is missing shows the original
  line alone instead of vanishing.
- Proof: `app/src/androidTest/.../BilingualTest.kt` runs the real Base model on
  20 s of spoken Japanese (Wikimedia Commons recording, CC BY-SA 4.0, muxed
  under a 640x360 test picture) with the switch on: 3 captions, 2 carrying both
  lines, Japanese above English in the burned frame, both Android 30 and 35.
- Base-model Japanese→English is poor ("21 11, john 18"); the original line is
  accurate. Noted in the release notes with the Small-model suggestion.
- Burn-in fixes found through the frame evidence: `CaptionOverlay` set
  `Paint.Align.CENTER` on a `StaticLayout` that already centres lines, so every
  line was drawn centred on its own right edge and long lines ran off the left
  of the picture. Paint is left-aligned now. Space-less CJK lines are broken by
  display width (`Bilingual.wrapOriginal`) so they fit the frame.
- CI: the heavy bilingual test now runs in its own instrumentation pass after
  the UI suite (`-e notClass` / `-e class`), which stopped the UI tests from
  colliding with the transcription still running in the app process.
- Next: real-phone QA (unchanged); Small-model translation comparison.

## 2026-12-13 03:45 — [0.7.0 wip] The caption language is a choice
- Pipeline: Whisper now only transcribes (`translate=false` always). A new
  stage 6 fills the caption line: `Translation.engine(context)` returns a
  `Translator` and `MlKitTranslator` is the only file that knows ML Kit exists,
  so a bundled offline engine can replace it without touching the pipeline,
  the editor or the exporter.
- `ImportRequest.targetLanguage` ("en", "hi", … or "none" to keep the spoken
  language), `runs.targetLanguage` (migration 2→3). Import screen: "Caption
  language" picker replaces the old output-mode chips; the spoken line switch
  no longer costs a second pass because the transcript is the first pass.
- The second Whisper pass is gone, so a bilingual run is no longer ~2x slower;
  the cost is one on-device translation call per caption.
- Failure handling: a translation that cannot run (no Play services, model
  download refused) leaves the spoken line intact and ends the run PARTIAL with
  "N of M captions translated — <reason>".
- Proof: `TranslationTest` runs the real Base model on the 20 s Japanese clip
  with target Hindi and the spoken line kept; both Android 30 and 35 green.
  Captions came out in Devanagari with the Japanese line above them; the same
  entry point produced English for the first line ("November 11th, half of
  10:18"). CI emulator images are now google_apis_playstore because the engine
  needs Play services; the test skips itself when they are absent.
- Next: the editor pass (tap seeks only, in-place editing, burn preset over the
  video, add caption, undo across navigation, Studio from Home), then export
  from the editor.

## 2026-12-13 04:40 — [0.7.0] Caption language, two engines behind one interface
- `Translator` (prepare/translate/close) with `Translation.engine(context)` as the
  only entry point. ML Kit when Google Play services is present, OPUS-MT int8 on
  ONNX Runtime when it is not; chosen once, never surfaced in the UI.
- OPUS-MT: Helsinki-NLP opus-mt-ja-en and opus-mt-en-hi, Apache-2.0, int8 ONNX.
  Per direction: encoder 50.7 MB + first-step decoder 57.6 MB + cached decoder
  54.4 MB + vocab 1.8 MB. Served from this repo's own release `mt-models-v1`,
  SHA-256 checked by the app, resumable .part download like the speech model.
  The merged single-decoder graph would have been 108 MB per direction but its
  int8 export fails on a zero-length KV reshape, so both decoder graphs ship.
- Tokenizer: Unigram Viterbi over the model's own vocabulary (vocab.tsv), with
  the metaspace convention; unit tested in :core:translation.
- Routing goes through English (no direct ja-hi model exists): ja->en then
  en->hi. Greedy decoding with the KV cache: beam search reads slightly better
  and costs about four times the compute on a phone.
- Import screen: caption-language picker now offers only what the device's
  engine can actually produce.
- CI: two emulator legs, one without Play services (proves OPUS) and one with
  (proves ML Kit), each asserting the engine it got.
- Next: the editor pass on top (in-place editing is in; tap-seeks-only, add-line,
  undo across navigation and the Home entry need verification), then export from
  the editor.

## 2026-12-13 06:00 — [0.7.0 shipped, 0.7.1 slims it]
- 0.7.0 published: caption-language picker, ML Kit engine, full path, cert
  696fa0bd, versionCode 12. Both emulator legs green (UI suite on both, plus the
  translation test on the Play-enabled leg: Hindi captions with the Japanese
  line kept).
- The OPUS-MT engine is written and wired but segfaults inside
  libonnxruntime.so on the emulator, so it shipped disabled and 0.7.0 came out
  at 88.9 MB because ONNX Runtime was linked in anyway.
- 0.7.1 removes the runtime and the engine from the build (source kept at
  docs/pending/MarianOnnxTranslator.kt.txt and in git at 171f869), versionCode
  13. Next: find the crash with ORT verbose logging, ABI splits and the opset,
  then bring the engine back and prove the no-Play-services leg.

## 2026-12-13 08:50 — [0.8.0] Both engines proven, one APK per architecture
- OPUS-MT is back and proven: the segfault was a use-after-free in my decode loop
  (the encoder mask and hidden state were closed at the end of every step and
  reused by the next), and the empty captions were the pad token being emitted
  because it was not masked. Both fixed in MarianOnnxTranslator.
- ABI splits (armeabi-v7a, arm64-v8a, x86_64) plus a universal APK: arm64 48.8 MB,
  armeabi-v7a 36.6 MB, x86_64 52.6 MB, universal 88.9 MB.
- CI legs now prove each engine on the device class that would use it: api-30
  `default` (no Play services) asserts engine "opus-mt", api-35 Play-enabled
  asserts "mlkit", and the test writes the engine name into the artifact.
- Both engines on the same clip, Hindi captions: OPUS reads more fluently and
  drifts on names; ML Kit keeps the Japanese proper nouns untranslated. The
  ja->en->hi double hop costs meaning either way.
- Next: the editor pass (StudioTest still held out), then export from the editor.

## 2026-12-13 14:45 — [engine] M2M100 direct, and the editor opened up
- The English hop was inventing place names, so the engine is M2M100-418M (MIT)
  on ONNX Runtime: one step from any of its 97 languages to any other. Model
  files on the m2m100-v1 release, downloaded at first use with resume and a
  SHA-256 check, never bundled.
- The tokenizer is built from the model's own tokenizer.json order. The
  sentencepiece file shipped with the same model has a different id order and
  produces fluent garbage if used; that is now a unit test with the reference ids.
- Memory gate: 4 GB of RAM gets M2M100, below that ML Kit where Play services
  exists, below that the OPUS hop. The app says which engine ran and why.
- Two decode defects found on the emulator and fixed: the mask hid EOS so
  captions repeated until the token budget ran out, and the encoder output was
  flattened as a batch instead of the first row of one.
- Editor: the caption list had zero height because the player and editing card
  took the whole screen (proved with a semantics-tree probe, since removed);
  pressing play now closes the line being edited; an added line is undoable the
  moment it exists; renumbering is one transaction.
- Home: the conditional empty-state item made the list shrink from three items to
  two and crashed the lazy list. It is a permanent slot now.
- Export from the editor: SRT/VTT/TXT, a soft subtitle track muxed with
  MediaMuxer (no re-encode), and burn-in. The three format buttons wrap.

## 2026-12-13 15:35 — [0.9.0] Release prep: models move to the mirror
- Model downloads now come from the reelsforge mirror; the files were copied
  byte for byte, and the four small ones were hashed against the pins before the
  base changed (vocab_by_id, merges, ja-en-vocab, en-hi-vocab: all match).
- ModelSource.RELEASES is the single constant, so this was one line plus the
  CI tokenizer fetch.
- versionCode 15, versionName 0.9.0. Builds and the release run on the mirror;
  the source repository is only read from.

## 2026-12-13 15:44 — [0.9.0] Published on the mirror
- Release: https://github.com/reelsforge/momo-subtitle/releases/tag/v0.9.0
  (release id 480288750), built from 4247cde on the reelsforge account. The
  source repository is only read from; no workflow runs on it.
- Assets: arm64-v8a 48,860,812 B, armeabi-v7a 36,604,632 B, x86_64 52,656,658 B,
  universal 88,931,333 B, plus SHA256SUMS.txt.
- Verified after publication, not assumed: the downloaded arm64 APK's SHA-256
  matches SHA256SUMS.txt (52b24d4e...), and the signing block carries
  certificate 696fa0bd...0d73fb, CN=Momo Subtitle, O=Ansari Bilal, C=IN, the same
  key as the GitHub backup and the Drive copy.
- Model downloads now come from reelsforge; the four small assets were hashed
  against the pins before the base moved.
