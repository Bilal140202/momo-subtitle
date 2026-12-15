package com.momosubtitle.app

import com.momosubtitle.core.subtitles.CueBuilder
import com.momosubtitle.core.subtitles.SubtitleRules
import com.momosubtitle.core.subtitles.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What happens to a caption that is too long for the frame.
 *
 * It used to be cut: the words past the second line were dropped, and the last
 * word was sliced at the character limit. A viewer then read half a sentence and
 * a broken word. A long segment now becomes as many cues as it needs, each inside
 * the character and line limits, sharing the segment's time, with every word kept.
 */
class CueSplittingTest {

    private val rules = SubtitleRules()
    private val long = "aaj ki video me hum baat karenge about the new update aur main " +
        "aapko dikhaunga ki ise use kaise karna hai taki aap bhi apni videos me " +
        "captions laga sake without paying for anything"

    @Test
    fun everyWordSurvivesTheSplit() {
        val cues = CueBuilder.build(listOf(SubtitleSegment(0, 9000, long)), rules)
        val rebuilt = cues.joinToString(" ") { it.text.replace("\n", " ") }
            .split(Regex("\\s+")).filter { it.isNotBlank() }
        assertEquals(long.split(Regex("\\s+")), rebuilt)
    }

    @Test
    fun everyLineFitsTheFrame() {
        val cues = CueBuilder.build(listOf(SubtitleSegment(0, 9000, long)), rules)
        assertTrue("a long sentence must become more than one cue", cues.size > 1)
        for (cue in cues) {
            assertTrue("no cue may exceed ${rules.maxLines} lines: ${cue.lines}", cue.lines.size <= rules.maxLines)
            for (line in cue.lines) {
                assertTrue("no line may exceed ${rules.maxCharsPerLine} chars: $line", line.length <= rules.maxCharsPerLine)
            }
        }
    }

    @Test
    fun theSplitStaysInsideTheSegmentsTime() {
        val cues = CueBuilder.build(listOf(SubtitleSegment(0, 9000, long)), rules)
        assertTrue(cues.first().startMs >= 0)
        assertTrue(cues.last().endMs <= 9000)
        for (i in 1 until cues.size) {
            assertTrue("cues must not overlap", cues[i].startMs >= cues[i - 1].endMs)
        }
    }

    @Test
    fun aShortCaptionIsLeftExactlyAsItWas() {
        val cues = CueBuilder.build(listOf(SubtitleSegment(0, 2000, "Hello there.")), rules)
        assertEquals(1, cues.size)
        assertEquals(listOf("Hello there."), cues[0].lines)
    }
}
