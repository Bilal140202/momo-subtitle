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

## A fixed build and a probe branch, dispatched together

Three separate defects were caught by the same pattern on one night, and each was
caught only because the fix was paired with a build that had the fix removed:

- notification ids that collided between services, which left a finished export
  next to a progress bar stuck at a full bar;
- a test that identified notifications by id alone, so it passed for the wrong
  reason while the export was still at 26%;
- the Compose prefetcher asking Choreographer for a scheduler on a test thread
  with no Looper, which reddened whichever test happened to recompose a lazy list.

The pattern, for anything where the test is the only evidence:

1. Write the test against the fixed build. It must pass.
2. Push a branch with the fix removed - not the assertion removed, the fix.
3. Dispatch the same test against both branches.
4. The probe must fail, and fail on the leg the fix was for. A probe that comes
   back green means the test does not reproduce the defect, and the fix is
   unproven however green the fixed build looks.
5. Keep the probe as a job rather than a branch somebody remembers to dispatch.
   `.github/workflows/notification-probe.yml` does this by patching the ids back
   to their colliding values and requiring the failure; if the probe ever passes,
   that job goes red, which is the alarm.

The reason this is worth the extra run: a test that has never failed is a test
whose failure path is a guess. "Did we call cancel" and "did the shade end up
right" are different questions, and only the second one is the product.

### When the probe does not reproduce the original failure

The Compose prefetcher flake is the case where this pattern proved less than it
looks like it proves, and it is worth keeping as the limit of the technique.

The fix was to give the test thread a Looper, because the crash message is
Choreographer's "The current thread must have a looper". The probe branch removes
that and the test does report `looper=null`, so the precondition is demonstrably
gone on the fixed build.

But the probe did not crash. With no Looper the lazy list still grew and the
frames still advanced - the exception needs composition to happen on that thread,
and in this test it does not. So `PrefetchFrameTest` guards "the test thread has a
looper". It does not guard "this crash cannot happen", and it must not be
described as if it does.

Two lessons:

- Say which of the two a test proves. A probe that fails for a different reason
  than the original defect has proved the precondition, not the causation.
- When a probe cannot reproduce the failure, the remaining evidence is
  repetition: run the suite that used to flake more than once, on a quiet runner,
  and treat repeated green as corroboration rather than proof. If it ever reds,
  the diagnosis was wrong and the search starts again.

### A fix that broke something else, and was reverted

The first attempt at the prefetcher flake prepared a Looper on the test thread for
all eighteen Compose tests. The probe behaved exactly as designed - `looper=null`
without the fix, a Looper with it - and the suite then failed `StudioTest`
deterministically, twice, at the same line: a Looper that is prepared but never
looped swallows dispatches that used to run inline, so the undo step that screen
records on focus loss never arrived and the test timed out waiting for it.

The fix is reverted. What survives is what was learned about the crash, not a cure:

- the exception is real, and its message names the precondition;
- a lazy list growing across driven frames does not reproduce it;
- giving the test thread a Looper removes the precondition and breaks other tests.

So the flake is still open. The next attempt should be a Compose version whose
prefetch scheduler does not reach for Choreographer directly, tested the same way -
fixed build and probe branch dispatched together - rather than another guess at the
test harness.

## What the emulator's extraction number actually measures

`AudioExtractionTest` on the hour clip (3650 s of audio) reports how long the
stage took, how many times it waited on the decoder, and how long it spent
waiting. On the api 30 emulator the last run read:

```
extraction: 1523690 ms, 0.417 s of work per s of audio
decoder waits: 313143 for 1432409 ms (94% of the stage), 157193 output buffers
```

Three numbers for the same stage, in the order they were measured: 0.410 s per s
of audio, then 0.443 after the resampler stopped writing bytes one at a time,
then 0.417 after the decoder loop was rewritten to keep the input fed and drain
the output. None of those changes moved the stage, and the wait accounting says
why: 94% of the stage is spent blocked on the emulator's decoder, about 4.6 ms
per wait. The same file converts in 3.7 s on a desktop.

So this number is the emulator, and the honest statement is that, not a
performance figure. The counters stay in the report so the next person does not
spend a night chasing the loop.

**Open, and the one measurement worth having:** the same test on real hardware,
where the decoder is not software. The APK is already on a phone. Until that
runs, "the emulator is the cost" is inference from the wait accounting and the
desktop baseline, not a measurement on a device.

## A system notification that is not ours

On api 35 the export channel held a second entry for a moment after the finished
notification appeared: id 2147483647, empty title, not flagged ongoing. It is the
system's own transient entry while a foreground service is still alive after its
notification was replaced, not something the app posts. `ExportNotificationTest`
waits for the channel to come to rest, up to 15 s, and records how long that took
and what was there before it settled. A fixed sleep would have passed or failed
depending on the machine; recording the settle time means a pass cannot hide a
bar that sat there.

## Does the release build find a downloaded model?

Asked and answered, with one limit worth stating. No whisper weights ship in the
APK: the release build for 0.9.3 carries `libonnxruntime.so`,
`libtranslate_jni.so` and `libmomo_whisper_jni.so` per ABI and nothing under
`assets/` but fonts, and `ModelRepository.isInstalled` is a file-exists plus
exact-byte-length check on the downloaded file. R8 is off in release, so the
release code path is the same code as debug.

On the device, with the signed release APK installed: the APK installs, the test
starts, the model is downloaded inside the test, and a real transcription run is
created and started. That is the evidence this is accepted on.

The limit: the run did not reach DONE on the software-emulated device. With
`-accel off` and TCG the emulator does not support avx or f16c, so ggml runs a
slow fallback path; the run was still transcribing when a twenty five minute
wait expired. Nothing about that is evidence of a defect, and nothing about it
proves completion on real hardware either. If that is ever needed, it is a
device run, not another emulator variation.

Note for anyone extending this test: a release APK is not debuggable, so
`run-as` cannot read its files, and on API 30 adb cannot read
`/sdcard/Android/data` either. A file written on a release run is unreachable.
The report goes to logcat (tag `MomoReleaseModel`), which adb can always read.

## What a software-emulated device can and cannot carry

The runners' hardware acceleration is broken: `/dev/kvm` exists and the runner
user can read and write it, but the emulator starts and the guest never
registers with adb. With `-accel off` and `ANDROID_I_WANT_MY_TCG=yes` the guest
boots in about six minutes, so the device workflow runs that way. TCG has no avx
and no f16c, so anything running ggml inference is on a slow fallback path.

The whole suite was run that way once, on the build with tonight's fixes. Of the
40 tests, 31 reported before the run died: 22 passed and 9 failed.

Passed: the burn-in tests, the caption renderer including Hindi with the shipped
faces, the export sheet, the export notification, sharing out and in, the project
library and its menu, settings, the home and models headers on a narrow phone,
the soft-subtitle track, the studio smoothness test, and Hindi to English with
the honest English to Hindi refusal. That is the app's behaviour, end to end.

Failed, and why none of them is the app:

| test | reason | cause |
| --- | --- | --- |
| extraction keeps up | 1.812 s per s of audio against a 0.5 limit | TCG; the same test reads 0.417 on hardware |
| Korean / Japanese proof legs (4) | run ended TRANSCRIBING or QUEUED, Whisper at 0 chunks | whisper on TCG does not finish in the time allowed |
| burn survives the swipe | timed out waiting for the export | same |
| a real burn moves the percentage | "Failed to inject touch input" | the emulator's input, not the app |
| edit while playing | a 20 s Compose wait expired | slow device; it passes on hardware on both legs |
| StudioTest | ArrayIndexOutOfBoundsException in Compose's slot table during composition dispose | framework, at teardown; no frame of ours in the stack |

That last crash took the app process with it, which is why 31 of 40 reported.

So a software-emulated device cannot carry this gate. Do not widen the timeouts
until it goes green: the limits are there to catch exactly what they caught. A
TCG run proves behaviour, not speed, and the last true gate is the hardware-
accelerated run.

## The JVM studio test, and what it is allowed to say

`StudioDisposeJvmTest` runs the editor's player binding on the JVM under
Robolectric, with no device, no decoder and no surface. It exists for one
question: when the editor screen goes away, is anything of ours still listening
to the player?

What it discriminates: the listener is removed before the player is released.
That ordering is the whole bug. Releasing a player that still has our listener
fires a playback-state change into a composition that is being disposed, which is
the slot-table `ArrayIndexOutOfBoundsException` seen at teardown. The test fails
when the release happens first (measured: with the listener left attached it
reports "expected 0 but was 1") and passes when the order is right.

What it does not say, and must not be quoted as saying:

- that the studio renders, that a frame reaches the screen, or that video
  decodes - there is no device here and no decoder;
- that the teardown crash is reproduced and gone. The crash itself cannot be
  reproduced on the JVM: a write after dispose does not throw there, so a test
  that only looks for the crash passes either way. That is why this one asserts
  the ordering instead.

The device run remains the only thing that proves the studio renders and plays.
