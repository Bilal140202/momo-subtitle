# Test plan

## Unit tests (run in CI: `./gradlew :core:subtitles:test`)

- `CueBuilderTest` — line wrapping ≤42 chars, ≤2 lines, minimum duration,
  overlap clamping, micro-caption merging, blank-segment dropping.
- `SrtFormatterTest` — `00:00:02,100` comma-milliseconds formatting, WebVTT
  dot-milliseconds + header, chronological numbered blocks.

## Milestone acceptance matrix (blueprint §13)

| Test | Acceptance criteria | Status |
| ---- | ------------------- | ------ |
| Korean interview | English subtitles generated | device QA |
| Mandarin interview | English subtitles generated | device QA |
| Thai interview | English subtitles generated | device QA |
| Japanese interview | English subtitles generated | device QA |
| Korean + English | Language switching preserved (`auto` per chunk) | device QA |
| Multiple speakers | Dialogue retained; speaker labels are Phase 5 | partial |
| Background music | Recognition evaluated, reported in benchmark | device QA |
| Two-hour interview | Complete processing + recovery | device QA |
| App force-stop | Resume from saved chunk | device QA |
| Screen locked | Background behavior verified (FGS in Phase 2) | known limitation |
| Low storage | Graceful error, no silent data loss | code review |
| SRT export | Valid syntax, chronological timestamps | unit-tested |
| VTT export | Valid WebVTT format | unit-tested |
| Offline mode | No network dependency during processing | by design (INTERNET only for downloads) |

## Quality metrics (measured separately — never one blended accuracy number)

- WER for original-language transcription, per language.
- Translation quality via human-reviewed bilingual samples.
- Timestamp alignment error.
- Subtitle reading speed (CPS) distribution.
- Processing speed as RTF (0.5 = 60 min audio in ~30 min).
- Peak RSS + thermal behavior (`benchmark/` methodology).

## Device QA loop

1. `adb install app-debug.apk`.
2. Download Base multilingual Q5_1 in-app (verify SHA-256 toast/log).
3. Import test media, run, export SRT; validate syntax with `srt` tooling or
   manual inspection.
4. Kill the process mid-run; reopen; resume; confirm chunk skip counts.
5. Record RTF + RAM into `benchmark/reports/`.

## Settled questions — do not re-open without new evidence

**Per-chunk translation on ML Kit works.** `LiveTranslationScreenTest` once
failed with "Hindi appeared only after the run finished, not while it ran" on the
mlkit leg and passed on opus-mt. That looked like an engine-specific product bug
and was not one: the test polls the database every 2 seconds, and the clip it
runs is a single 30-second chunk, so the per-chunk write and the end of the run
can land inside the same poll. The evidence is `progress-hindi-live.txt`, which
the test writes at the moment the first Hindi caption is seen and which now comes
out with the emulator artifact (run 49205620739):

    status at capture: TRANSCRIBING
    0 | CAPTION: 11 नवंबर, 10:18 में से आधा | SPOKEN: 11月11日、10時18分の半

The run was still transcribing with Hindi already on the first caption, on both
the mlkit and opus-mt legs, and the test passed on both. If it fails again, read
that file before touching the app: a failure with `status at capture: DONE` is
the real thing, and a pass with TRANSCRIBING is this test doing its job.

**Korean to English is not available offline.** The OPUS-MT release
(`mt-models-v1`) publishes `ja-en` and `en-hi` only, and `TranslationModels.kt`
catalogs exactly those. On a phone without Play services, Korean captions
therefore stay Korean and the run ends PARTIAL. That is the model gap, not a
translation bug, and `BilingualProofTest` failing on the opus-mt leg with "the
caption line should be English" is it showing up. It goes green when a `ko-en`
pair is published and cataloged.

## A red test is a question about the app first

Three times now, a failing instrumented test has turned out to be a real defect
behind a plausible test-shaped explanation, and each one would have shipped if the
test had been relaxed:

- **The 32-bit APK.** `ndk.abiFilters` left armeabi-v7a out while the split still
  shipped, so the v7a download installed and then died at transcription. The test
  that caught it looked like a translation failure.
- **The share-import crash.** A shared file auto-starts a run and the import
  screen pushes `processing/{runId}`; destroying the activity mid-push made
  Navigation throw moving an entry from INITIALIZED to DESTROYED and took the
  process with it.
- **The invisible transcript.** On a 640x1280 screen the editor laid its caption
  list out at y=1280 with zero height, because the half above it was a Column with
  `weight(1f, fill = false)` and a `verticalScroll` inside: a column that scrolls
  internally measures its whole content and takes every pixel. The app had the
  transcript and drew it where nobody could see it. The API-35 emulator is tall
  enough that it never showed.

So before a failing test is made to wait longer, skipped, or reworded: read the
semantics tree and the database state at the failure. `StudioTest` writes both
(`studio-no-cue-rows-tree.txt`, `studio-no-cue-rows-db.txt`) and the emulator keeps
crash.txt, logcat.txt and the memory state for every leg. A diagnostic must not
change what it photographs either: the first version of that capture sent BACK to
dismiss the keyboard and photographed the launcher, which cost a wrong diagnosis.
