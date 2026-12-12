## 0.5.1 — the Import screen asks at the right moment

One fix, and it matters on every phone running Android 13 or newer.

### What was wrong

The Import screen requested the notification permission on its first
composition. On Android 13+ that puts a system dialog on screen the instant the
screen opens, before it has drawn anything: the activity pauses behind the
dialog and the person sees a blank screen with a permission question over it.
On the API 35 emulator this was reproducible every time, and it is what two
Import tests had been failing on.

### What it does now

The request happens when a run starts, which is the moment the progress
notification is about to matter. Opening Import asks nothing. Declining still
transcribes; the foreground service runs either way, it just cannot show
progress in the notification bar.

### Everything else

Identical to 0.5.0: the family icon, the real poster frame on Home, versionCode
9 so it installs over 0.5.0, same release key
(846d7863…b45e) so the update is accepted.

### Verified

- Android 30 and Android 35 emulator runs: all 8 instrumented tests pass on both.
- The Import screen renders on API 35 with no dialog over it.
- Still not seen on a real phone.
