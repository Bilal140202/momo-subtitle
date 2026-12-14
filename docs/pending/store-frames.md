# Store frames: what the set is, and what would make it better

The five frames for the Play listing come from run 49402590177 on `e8ffab1`,
captured by `scripts/ci/capture_screens.py --store-only` on the API 35 leg. The
walk imports 15 s of "Joan Avoids a Cold" (1947, Prelinger Archives, public
domain) through the app's own share path, runs it, and photographs what the app
draws:

| frame | what it shows |
| --- | --- |
| `05-home-one-project.png` | Home, one project `joan-avoids-a-cold.mp4`, real film frame as the poster |
| `06-run-finished.png` | the run screen at 100%, Done, and the captions the app produced |
| `09-export-running.png` | the export at 36%, "about 7 s left" |
| `10-export-notification.png` | the shade with the app's saved-file notification |
| `11-export-finished.png` | the saved-file screen, Play and Export another |

Two follow-ups, neither blocking:

1. **`10-export-notification.png` should be re-shot if the stale notification is
   fixed.** The shade shows the finished "Saved ..." notification with a second,
   stale progress notification for the same export underneath it. That is the
   app not cancelling its progress notification, and a store frame showing a
   stuck bar under a finished one is the sort of thing a picky reviewer notices.
   Re-shooting means one run of the same walk; nothing else changes.

2. **`05-home-one-project.png` is provisional, and the studio frame is still
   missing.** The Home card has no trailing control because the menu button lives
   in the app-feature commits that were not picked; the studio frame was held
   back because the editing card is clipped on this branch. Both want one
   re-shoot after the merge, on this same clip and this same name, so the set
   reads as one app.

The clip's window (94.04 s in, 15.6 s long) was chosen because the narration
resumes on a sentence there and the transcript comes out as complete, correct
English. An earlier window produced "Mother is the seat and gym looking so well
this morning", which is the app getting it wrong and must not be photographed.
If the clip is ever replaced, check the caption text in `06` before using the
frame: the lines that are visible have to be right.
