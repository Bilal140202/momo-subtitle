package com.momosubtitle.app

import com.momosubtitle.core.common.batch.BatchNames
import com.momosubtitle.core.subtitles.CueBuilder
import com.momosubtitle.core.subtitles.SrtFormatter
import com.momosubtitle.core.subtitles.SrtParser
import com.momosubtitle.core.subtitles.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The caption half of a batch item, end to end minus Android: segments come out
 * of a transcription, become cues, become a file with the queue's name, and read
 * back as the same captions.
 *
 * This is the part of the queue that can be proven on this machine, so it is the
 * part that gets proven. The burn and the service that sequences them cannot be.
 */
class BatchCaptionOutputTest {

    private val segments = listOf(
        SubtitleSegment(0, 1400, "aaj ki video me hum baat karenge about the new update"),
        SubtitleSegment(1400, 3400, "aur main aapko dikhaunga ki ise use kaise karna hai"),
        SubtitleSegment(3400, 5200, "chaliye shuru karte hain")
    )

    @Test
    fun aClipBecomesACaptionFileThatReadsBackTheSame() {
        val cues = CueBuilder.build(segments)
        val text = SrtFormatter.format(cues)

        assertTrue("an SRT starts with its first block number", text.startsWith("1\n"))
        assertTrue("and carries a timestamped arrow", text.contains(" --> "))

        val parsed = SrtParser.parse(text)
        assertEquals("every caption survives the write and the read", cues.size, parsed.size)
        assertEquals(cues.first().text, parsed.first().text)
        assertEquals(cues.last().endMs, parsed.last().endMs)
    }

    @Test
    fun theFileIsNamedForTheQueueNotForTheLastClip() {
        val name = BatchNames.captionFile("content://tree/primary/Movies/trip/clip.mp4", 7)
        assertEquals("07-clip.srt", name)
    }

    @Test
    fun aLongClipSplitsIntoMoreCuesWithoutLosingWords() {
        val long = SubtitleSegment(
            0, 12000,
            "ye ek lamba sentence hai jo do lines me fit nahi hoga aur isliye " +
                "ise do ya teen captions me todna padega taki koi shabd na chhoote " +
                "aur viewer ko aadha sentence padhne par majboor na hona pade"
        )
        val cues = CueBuilder.build(listOf(long))
        assertTrue("a long line becomes several captions", cues.size > 1)
        val words = cues.joinToString(" ") { it.text.replace("\n", " ") }
            .split(Regex("\\s+")).filter { it.isNotBlank() }
        assertEquals(long.text.split(Regex("\\s+")), words)
    }
}
