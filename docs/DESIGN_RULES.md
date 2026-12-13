# Momo Subtitle design rules

These are the owner's rules, recorded so every screen change follows them.
They are not suggestions, and a change that breaks one is a defect even if it
looks better.

## 1. No pipeline vocabulary on screen

No internal identifier, engine name, model file name, chunk number or mode
word reaches the user. If a string comes from the pipeline's own vocabulary,
it does not go on screen. The status line says what is happening in the words
a person would use.

- Wrong: `Chunk 2 of 2 · baseq5_t1 · translate`, `The baseq5_t1 model is not installed`
- Right: `Chunk 2 of 2 · translating`, `The speech model is not on this phone yet`
- Identifiers belong in the logs, never in a label, a progress line or an error.

The counts themselves are content the owner asked for (work units done out of
total, lines translated). The unit's *name* is the part that has to be a
person's word.

## 2. A running state is not decoration

Anything the user can collapse, dismiss or hide must stay open while work is
running: a burn in progress, a translation in progress, a download in progress.
States (progress, saved, error) are content. Explanation is not: a control that
needs a sentence to justify itself should open the choice instead of describing
it in place.

## 3. The finished screen is buttons and nothing else

The completion screen carries the next step and the export actions. No prose
about what just happened, no explanation of what a button will do.

## 4. Free tools only

Nothing in the build, the tests or the release may need the owner to do
something personally or to pay for something.

## 5. Do not regress the five studio things he loves

Player smoothness, editing text, dragging captions, adding captions, and
fonts/style. The studio gates measure the first, third and fifth
(`StudioSmoothnessTest`); a change that makes any of them slower does not ship.
