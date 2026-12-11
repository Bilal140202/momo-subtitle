package com.momosubtitle.core.processing

import com.momosubtitle.core.media.WavFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * A hard 30 s cut slices words; the snapped plan has to move each boundary into
 * the quiet part of the audio without changing the total length or leaving gaps.
 */
class SilenceSnapperTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun boundariesMoveIntoTheQuietPartOfTheAudio() {
        // 60 s of tone with a real gap at 28.0-29.2 s and another at the very end.
        val wav = writeToneWav(seconds = 60, silentMs = listOf(28_000..29_200, 58_000..60_000))

        val ranges = SilenceSnapper.plan(wav, totalMs = 60_000, chunkSeconds = 30)

        assertEquals("still two chunks", 2, ranges.size)
        val cut = ranges[0].endMs
        assertTrue(
            "the 30 s boundary should land inside the 28.0-29.2 s gap, landed at ${cut}ms",
            cut in 27_900..29_300
        )
    }

    @Test
    fun chunksStayContiguousAndCoverTheWholeFile() {
        val wav = writeToneWav(seconds = 60, silentMs = listOf(28_000..29_200))

        val ranges = SilenceSnapper.plan(wav, totalMs = 60_000, chunkSeconds = 30)

        assertEquals("first chunk starts at zero", 0L, ranges.first().startMs)
        assertEquals("last chunk ends at the end", 60_000L, ranges.last().endMs)
        ranges.zipWithNext().forEach { (a, b) ->
            assertEquals("no gap and no overlap", a.endMs, b.startMs)
        }
        ranges.forEachIndexed { index, range ->
            assertEquals("indices stay in order", index, range.index)
            assertTrue("no empty chunk", range.endMs > range.startMs)
        }
    }

    @Test
    fun anUnreadableWavFallsBackToThePlainPlan() {
        val missing = File(tmp.root, "not-there.wav")

        val snapped = SilenceSnapper.plan(missing, totalMs = 60_000, chunkSeconds = 30)

        assertEquals(ChunkPlanner.plan(60_000, 30), snapped)
    }

    @Test
    fun aSingleChunkIsLeftAlone() {
        val wav = writeToneWav(seconds = 20, silentMs = emptyList())

        val ranges = SilenceSnapper.plan(wav, totalMs = 20_000, chunkSeconds = 30)

        assertEquals(1, ranges.size)
        assertEquals(0L, ranges[0].startMs)
        assertEquals(20_000L, ranges[0].endMs)
    }

    private fun writeToneWav(seconds: Int, silentMs: List<IntRange>): File {
        val sampleCount = seconds * WavFile.SAMPLE_RATE
        val file = tmp.newFile("tone-$seconds.wav")
        val payload = ByteArray(sampleCount * WavFile.BYTES_PER_SAMPLE)
        for (i in 0 until sampleCount) {
            val timeMs = (i.toLong() * 1000 / WavFile.SAMPLE_RATE).toInt()
            val silent = silentMs.any { timeMs in it }
            val value = if (silent) {
                0
            } else {
                (sin(2.0 * PI * 440.0 * i / WavFile.SAMPLE_RATE) * 8_000).toInt()
            }
            payload[i * 2] = (value and 0xFF).toByte()
            payload[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        file.outputStream().use { out ->
            WavFile.writeHeader(
                out,
                WavFile.SAMPLE_RATE,
                1,
                sampleCount.toLong() * WavFile.BYTES_PER_SAMPLE
            )
            out.write(payload)
        }
        return file
    }
}
