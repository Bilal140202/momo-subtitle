# Momo Subtitle 0.9.1

**The captions look how you want them to look.** The editor used to offer three
presets and then burn its own idea of clean over the top when you exported. That
is fixed: what the preview shows is what the video gets, because both now go
through the same renderer.

You can now set, per project:

- **Font**, from three that ship with the app: Poppins, Mukta and Bebas Neue.
  Mukta draws Devanagari properly, so Hindi captions are no longer borrowed
  glyphs.
- **Size, colour, bold.**
- **Outline**, with its own colour and width.
- **Shadow.**
- **A box behind the text**, with colour, transparency and corner rounding.
- **Position**: top, middle or bottom, and drag the caption anywhere on the
  video to place it exactly.
- **Alignment** left, centre or right, and letter and line spacing.
- **Uppercase**, if you want it.

The style is saved with each project, so a project reopens looking the way you
left it, and the burned-in export uses it.

**Install fix.** Release packages now carry all three Android signature schemes
(v1, v2 and v3) instead of only v2. A phone that refused 0.9.0 with "package
appears to be invalid" should take this one.

Everything from 0.9.0 is still here: direct translation that keeps names and
places, editing in place with undo, and SRT, VTT, text, soft-track or burned-in
export.
