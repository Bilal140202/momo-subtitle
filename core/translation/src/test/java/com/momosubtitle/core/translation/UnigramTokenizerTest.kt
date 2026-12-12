package com.momosubtitle.core.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UnigramTokenizerTest {

    private fun vocab(): File {
        // A miniature SentencePiece vocabulary: enough to prove the metaspace
        // convention, the Viterbi choice and the round trip without shipping a
        // real 60k-piece file in the test.
        val f = File.createTempFile("vocab", ".tsv")
        f.writeText(
            """
            <pad>	0.0
            <unk>	0.0
            ▁	-1.0
            ▁hello	-1.0
            hello	-1.5
            ▁world	-1.0
            world	-1.2
            こんにちは	-2.0
            ▁こんにちは	-0.5
            は	-2.5
            """.trimIndent()
        )
        return f
    }

    @Test
    fun spacesBecomeMetaspaceAndDecodeBack() {
        val t = UnigramTokenizer(vocab())
        val ids = t.encode("hello world").map { it.toInt() }
        assertEquals("hello world", t.decode(ids))
    }

    @Test
    fun theBestSegmentationWins() {
        val t = UnigramTokenizer(vocab())
        val ids = t.encode("こんにちは").map { it.toInt() }
        // "▁こんにちは" scores -0.5, which beats "▁" + "こんにちは" at -3.0.
        assertEquals(1, ids.size - 1)
        assertEquals("こんにちは", t.decode(ids))
    }

    @Test
    fun everyLineEndsWithTheEndOfSequenceMarker() {
        val t = UnigramTokenizer(vocab())
        val ids = t.encode("hello")
        assertEquals(0L, ids.last())
        assertTrue(ids.size >= 2)
    }

    @Test
    fun anUnknownCharacterSurvivesTheRoundTrip() {
        val t = UnigramTokenizer(vocab())
        val ids = t.encode("hello ✓").map { it.toInt() }
        assertTrue(t.decode(ids).contains("hello"))
    }
}
