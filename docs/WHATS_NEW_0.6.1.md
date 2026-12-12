## 0.6.1 — the original language, kept beside the English

Translate mode has a new switch on the Import screen: **Also keep what was
said**. It is off by default. With it on, the audio is transcribed twice, once
into English as before and once in the language being spoken, and every caption
carries the original line above the English one, in the preview, in SRT/VTT/TXT
export and in burned-in video.

- Cost: the second pass roughly doubles how long a run takes. The switch says
  so on the Import screen.
- Quality: the model does the translating, and the small Base model translates
  Japanese poorly. On the 20-second Japanese test clip the English came out as
  fragments ("21 11, john 18") while the Japanese line was accurate. If you
  translate often, download the Small model: it is a better translator at
  several times the size. The original line is worth having for exactly this
  reason.
- When the translating pass hears nothing over a stretch where the spoken-
  language pass does hear speech, that caption shows the original line alone
  rather than disappearing.

Two burn-in fixes came with it:

- Captions are centred on the frame again. Each line had been drawn centred on
  its own right edge, so longer lines hung off the left of the picture.
- Japanese, Chinese and Korean have no spaces, so one line could run past the
  frame. Those lines are now broken to fit, the same way English is.

Same signing key as 0.6.0, so it installs straight over it.
