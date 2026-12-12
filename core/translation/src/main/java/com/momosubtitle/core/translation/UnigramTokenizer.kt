package com.momosubtitle.core.translation

import java.io.File

/**
 * The SentencePiece vocabulary these models were trained with, in the form the
 * ONNX graphs expect: a piece per id with its log-probability.
 *
 * SentencePiece's own runtime is C++; this is the piece of it the app needs —
 * Viterbi segmentation over the unigram vocabulary, and the metaspace convention
 * that turns spaces into "▁" on the way in and back on the way out.
 */
class UnigramTokenizer(vocabFile: File) {

    private val pieces: Array<String>
    private val scores: FloatArray
    private val ids: HashMap<String, Int>
    private val maxPiece: Int
    private val unkId: Int

    init {
        val lines = vocabFile.readLines()
        pieces = Array(lines.size) { "" }
        scores = FloatArray(lines.size)
        ids = HashMap(lines.size * 2)
        var longest = 1
        lines.forEachIndexed { i, line ->
            val tab = line.lastIndexOf('\t')
            val piece = if (tab >= 0) line.substring(0, tab) else line
            val score = if (tab >= 0) line.substring(tab + 1).toFloatOrNull() ?: 0f else 0f
            pieces[i] = piece
            scores[i] = score
            if (!ids.containsKey(piece)) ids[piece] = i
            if (piece.length > longest) longest = piece.length
        }
        maxPiece = longest
        unkId = ids["<unk>"] ?: 1
    }

    val size: Int get() = pieces.size

    /** Ids for [text], metaspace applied and the end-of-sequence marker appended. */
    fun encode(text: String, eosId: Int = 0): LongArray {
        val prepared = metaspace(text)
        if (prepared.isEmpty()) return longArrayOf(eosId.toLong())
        val toks = viterbi(prepared)
        val out = LongArray(toks.size + 1)
        toks.forEachIndexed { i, piece -> out[i] = (ids[piece] ?: unkId).toLong() }
        out[toks.size] = eosId.toLong()
        return out
    }

    fun decode(ids: List<Int>, special: Set<Int> = setOf(0, 60715)): String {
        val sb = StringBuilder()
        for (id in ids) {
            if (id in special || id < 0 || id >= pieces.size) continue
            sb.append(pieces[id])
        }
        return sb.toString().replace('\u2581', ' ').trim()
    }

    private fun metaspace(text: String): String {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        return words.joinToString("") { "\u2581" + it }
    }

    private fun viterbi(s: String): List<String> {
        val n = s.length
        val best = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }
        val back = IntArray(n + 1) { -1 }
        val backPiece = arrayOfNulls<String>(n + 1)
        best[0] = 0f
        for (i in 1..n) {
            val from = maxOf(0, i - maxPiece)
            for (j in from until i) {
                if (best[j] == Float.NEGATIVE_INFINITY) continue
                val piece = s.substring(j, i)
                val id = ids[piece] ?: continue
                val score = best[j] + scores[id]
                if (score > best[i]) {
                    best[i] = score
                    back[i] = j
                    backPiece[i] = piece
                }
            }
            if (back[i] == -1) {
                // Unknown character: keep it as one unknown piece so nothing is lost.
                val score = best[i - 1] - 20f
                if (score > best[i]) {
                    best[i] = score
                    back[i] = i - 1
                    backPiece[i] = s.substring(i - 1, i)
                }
            }
        }
        val out = ArrayList<String>()
        var i = n
        while (i > 0) {
            out.add(backPiece[i] ?: s.substring(i - 1, i))
            i = back[i].coerceAtLeast(0)
        }
        out.reverse()
        return out
    }
}
