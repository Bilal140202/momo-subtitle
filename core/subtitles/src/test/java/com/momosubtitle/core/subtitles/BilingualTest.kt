package com.momosubtitle.core.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilingualTest {

    private fun seg(start: Long, end: Long, text: String) = SubtitleSegment(start, end, text)

    @Test
    fun originalGoesToTheEnglishSegmentThatContainsItsMidpoint() {
        val english = listOf(seg(0, 4000, "Hello there."), seg(4000, 8000, "How are you?"))
        val original = listOf(seg(0, 1800, "こんにちは"), seg(2000, 3800, "そこの人"), seg(4200, 7600, "お元気ですか"))
        val out = SegmentPairing.pair(english, original)
        assertEquals("こんにちは そこの人", out[0].originalText)
        assertEquals("お元気ですか", out[1].originalText)
        assertEquals("Hello there.", out[0].text)
    }

    @Test
    fun anOriginalInAGapGoesToTheNearestEnglishSegment() {
        // Equal counts, so the English pass is the skeleton. The second original
        // line sits in the silence between the two English captions and has to
        // land on the nearer one instead of vanishing.
        val english = listOf(seg(0, 2000, "One."), seg(6000, 8000, "Two."))
        val out = SegmentPairing.pair(
            english,
            listOf(seg(0, 1800, "ひとつ"), seg(3000, 3400, "gap line"))
        )
        assertEquals(2, out.size)
        assertEquals("ひとつ gap line", out[0].originalText)
        assertNull(out[1].originalText)
        assertEquals("Two.", out[1].text)
    }

    @Test
    fun theCoarserPassIsTheSkeletonSoNoCaptionHasOnlyOneLanguage() {
        val english = listOf(
            seg(0, 3000, "One"), seg(3000, 6000, "two"), seg(6000, 9000, "three"),
            seg(9000, 12000, "four"), seg(12000, 15000, "five")
        )
        val original = listOf(seg(0, 8000, "前半"), seg(8000, 15000, "後半"))
        val out = SegmentPairing.pair(english, original)
        assertEquals(2, out.size)
        assertEquals("前半", out[0].originalText)
        assertEquals("One two three", out[0].text)
        assertEquals("後半", out[1].originalText)
        assertEquals("four five", out[1].text)
        assertEquals(0L, out[0].startMs)
        assertEquals(8000L, out[0].endMs)
    }

    @Test
    fun noEnglishKeepsTheOriginalWithAnEmptyEnglishLine() {
        val out = SegmentPairing.pair(emptyList(), listOf(seg(0, 1000, "  words  ")))
        assertEquals(1, out.size)
        assertEquals("", out[0].text)
        assertEquals("words", out[0].originalText)
    }

    @Test
    fun noOriginalLeavesTheEnglishUntouched() {
        val english = listOf(seg(0, 1000, "Only English."))
        assertEquals(english, SegmentPairing.pair(english, emptyList()))
    }

    @Test
    fun bilingualPutsTheOriginalAboveTheEnglishAndLeavesPlainCuesAlone() {
        val cues = listOf(
            Cue(0, 2000, listOf("Hello."), "こんにちは"),
            Cue(2000, 4000, listOf("Same."), "Same."),
            Cue(4000, 6000, listOf("No original."), null)
        )
        val out = Bilingual.withOriginalLine(cues)
        assertEquals(listOf("こんにちは", "Hello."), out[0].lines)
        assertEquals(listOf("Same."), out[1].lines)
        assertEquals(listOf("No original."), out[2].lines)
        val srt = SrtFormatter.format(out)
        assertEquals(true, srt.contains("こんにちは\nHello."))
    }

    @Test
    fun aJapaneseLineWithNoSpacesIsBrokenSoItFitsTheFrame() {
        val original = "イナグラの田田は、長野県、上田市の北東部に位置する田田。"
        val lines = Bilingual.wrapOriginal(original, 42)
        assertEquals(2, lines.size)
        assertEquals(original, lines.joinToString(""))
        assertTrue(lines.all { line -> line.sumOf { Bilingual.displayWidth(it) } <= 42 })
    }

    @Test
    fun aShortOriginalStaysOneLine() {
        assertEquals(listOf("こんにちは"), Bilingual.wrapOriginal("こんにちは", 42))
    }

    @Test
    fun mergingTinyCuesKeepsBothOriginals() {
        val segs = listOf(
            SubtitleSegment(0, 1500, "A long enough first caption here", "一つ目"),
            SubtitleSegment(1600, 2200, "Ok.", "はい")
        )
        val cues = CueBuilder.build(segs)
        assertEquals(1, cues.size)
        assertEquals("一つ目 はい", cues[0].originalText)
    }
}
