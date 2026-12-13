# Import screen: language choice as a picker, not a wall of chips

**Screen:** the import media screen, `feature/import/.../ImportScreen.kt`, the
"Caption language" and "Spoken language" groups.

**Raised:** 13 December 2026, by the app's owner.

**Status:** noted only. Not started, not scheduled, and nothing on that screen is
to be touched until this is picked up on purpose.

## What he said

Relayed by the assistant he was talking to, not quoted: he thinks the language
options on the main import media studio would be better as a dropdown than the
way they are shown now.

## What it does now

Both groups render every choice at once as a `FlowRow` of `FilterChip`s. Spoken
language lists 27 entries. Caption language lists whatever the active
translation engine supports, so the number changes with the engine and with
whether a language's model has been downloaded.

## Direction for when it is picked up

Not a plain dropdown. A searchable select:

- one row showing the language currently chosen, which opens the picker;
- the detected language first, when there is one;
- then recent choices;
- then a search field, because the model carries about a hundred languages and
  a plain list is a long scroll.

Whatever replaces the chips has to keep the group notes under each choice, since
they carry the "this downloads a model, about 30 MB" and "stay on Auto detect for
mixed-language interviews" explanations.
