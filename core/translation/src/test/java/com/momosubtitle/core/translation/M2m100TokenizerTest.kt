package com.momosubtitle.core.translation

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The expected ids are not invented: they are what the model's own tokenizer
 * produces for these lines, checked against a reference implementation before
 * any Kotlin existed. If this test fails, the model is being fed something it
 * was never trained on and the captions will be nonsense.
 *
 * M2M100_DIR points at the directory holding vocab_by_id.tsv and merges.txt.
 * The build fetches the two small assets and sets it.
 */
class M2m100TokenizerTest {

    private fun tokenizer(): M2m100Tokenizer {
        val dir = System.getenv("M2M100_DIR")
        assumeTrue("M2M100_DIR not set; skipping the tokenizer check", dir != null)
        return M2m100Tokenizer(File(dir!!, "vocab_by_id.tsv"), File(dir, "merges.txt"))
    }

    private val ja: Int get() = M2m100Models.languageIds.getValue("ja")

    @Test
    fun `encodes the date line the way the model expects`() {
        assertArrayEquals(
            longArrayOf(128046, 736, 1623, 2289, 1273, 42, 1353, 3997, 2565, 2545, 242, 12750, 2),
            tokenizer().encode("11月11日、10時18分の半", ja)
        )
    }

    @Test
    fun `encodes the place line the way the model expects`() {
        assertArrayEquals(
            longArrayOf(
                128046, 22, 6467, 16160, 17976, 7199, 242, 18271, 18271, 545, 42,
                6966, 16846, 19506, 42, 1122, 18271, 3643, 242, 10623, 20268, 4148,
                474, 34457, 2328, 18271, 18271, 37, 2
            ),
            tokenizer().encode("イナグラの田田は、長野県、上田市の北東部に位置する田田。", ja)
        )
    }

    @Test
    fun `decodes a line back to the words it started with`() {
        val tok = tokenizer()
        val ids = tok.encode("11月11日、10時18分の半", ja).map { it.toInt() }
        assertEquals("11月11日、10時18分の半", tok.decode(ids))
    }

    /**
     * Telugu, Maltese and Esperanto are in the picker but are not M2M100 languages. They are
     * listed here rather than quietly dropped so the gap is visible until the
     * picker stops offering them.
     */
    private val notInModel = setOf("te", "mt", "eo")

    @Test
    fun `knows a language id for every caption language the model can speak`() {
        val missing = CaptionLanguages.targets
            .map { it.code }
            .filter { it != CaptionLanguages.NONE && it !in notInModel }
            .filter { M2m100Models.languageId(it) == null }
        assertEquals("languages with no M2M100 token: $missing", emptyList<String>(), missing)
    }
}
