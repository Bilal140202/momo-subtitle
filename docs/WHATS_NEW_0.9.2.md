# Momo Subtitle 0.9.2

**The progress screen tells the truth now.** The percentage, the bar, the
"3/5" pill and the "3 done · 0 failed · 2 pending" line are all read from one
counter, so they can no longer disagree with each other. Before, the first three
came from the run record and the last came from the chunk records, and a moment
where those two were written apart showed a screen contradicting itself.

**It moves while the audio is being extracted.** Extraction used to report its
progress only in the small stage line, so the big number sat at 0% while the
app was working. The number and the bar now follow extraction too, and the pill
says "audio" instead of "0/0" until the first chunk exists.

**The bar no longer draws a dot at the end when it is empty.** At 0% it drew a
rounded cap at the far right of the track, which read as finished or as a stuck
job. The bar is drawn by the app now: an empty track at zero, and a fill that
grows from the left.

**A failed chunk is counted once**, in the same place as the finished ones, so
"1 failed" and the percentage always add up.

The notification uses the same number as the screen.
