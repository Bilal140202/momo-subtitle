# Momo Subtitle 0.9.2

**The processing screen tells you what it is doing, how far along it is, and
what to do next.** That is now the rule for this screen, not a patch on one
label.

- **Every stage is named and lit while it runs**: Extract, Transcribe,
  Translate, Build. There is no moment where the screen shows nothing.
- **The count is in the work's own units**: chunks while transcribing, "line 24
  of 49" while translating, percent while extracting. The percentage, the bar,
  the pill and the counts all come from one counter, so they cannot disagree.
- **Time left is measured on your phone**, from how fast the current stage is
  actually going. For the first few seconds it says it is working it out instead
  of showing a number that jumps.
- **Translation happens as each chunk lands**, so the captions you read while
  the job runs are the captions you are going to get, in the language you chose.
  It used to run once, at the very end, which is why the list showed the spoken
  language while the stage line claimed translation was on.
- **The bar no longer draws a dot at the end when it is empty**, which read as a
  full bar at 0%.
- **When it finishes it tells you what to do**: read the captions, fix any line,
  choose a style, export, with the button to do it.
- **When something fails it says what failed, in plain words, and offers the
  fix**: try the rest again, or open the models when the model is the problem. A
  translator that cannot start now gives up within a bounded time and ends the
  run partial, instead of sitting on a label forever.

**Whisper's sound annotations are gone.** Lines that were only `*beep*` or
`*music*` no longer appear; lines that mix one with speech keep the words.
