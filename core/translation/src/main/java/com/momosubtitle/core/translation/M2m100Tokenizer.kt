package com.momosubtitle.core.translation

import java.io.File

/**
 * M2M100's own tokenizer: BPE over the vocabulary the model was exported with.
 *
 * Two things make this more than a lookup table.
 *
 * The vocabulary order is not the sentencepiece file's order. facebook/m2m100_418M
 * ships both, they disagree, and feeding sentencepiece ids to the model produces
 * fluent multilingual garbage: every word a real token, every sentence nonsense.
 * Everything here is built from tokenizer.json's order, which is what the graph
 * was exported against.
 *
 * The segmentation is sentencepiece's metaspace convention: every whitespace-separated
 * word is prefixed with the metaspace character, and BPE merges run over the
 * characters of that form. A character the vocabulary does not know becomes <unk>,
 * which is what the model was trained to see.
 */
class M2m100Tokenizer(vocabFile: File, mergesFile: File) {

    private val pieces: Array<String>
    private val ids: HashMap<String, Int>
    private val mergeRank: HashMap<Long, Int>
    private val mergeResult: HashMap<Long, Int>

    init {
        val lines = vocabFile.readLines()
        var maxId = 0
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab > 0) {
                val id = line.substring(0, tab).toIntOrNull()
                if (id != null && id > maxId) maxId = id
            }
        }
        pieces = Array(maxId + 1) { "" }
        ids = HashMap(maxId * 2)
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val id = line.substring(0, tab).toIntOrNull() ?: continue
            val piece = line.substring(tab + 1)
            if (id < 0 || id >= pieces.size) continue
            pieces[id] = piece
            if (piece.isNotEmpty()) ids[piece] = id
        }

        mergeRank = HashMap(600_000)
        mergeResult = HashMap(600_000)
        var rank = 0
        mergesFile.forEachLine { line ->
            if (line.isNotEmpty()) {
                val space = line.indexOf(' ')
                if (space > 0) {
                    val a = line.substring(0, space)
                    val b = line.substring(space + 1)
                    val ia = ids[a]
                    val ib = ids[b]
                    if (ia != null && ib != null) {
                        val merged = ids[a + b]
                        if (merged != null) {
                            val key = key(ia, ib)
                            if (!mergeRank.containsKey(key)) {
                                mergeRank[key] = rank
                                mergeResult[key] = merged
                            }
                        }
                    }
                }
            }
            rank++
        }
    }

    val size: Int get() = pieces.size

    /**
     * Ids for [text]: the source language token, the pieces, then end of sequence.
     * The language token is not optional; without it the model has no idea what it
     * is reading.
     */
    fun encode(text: String, sourceLanguage: Int): LongArray {
        val merged = bpe(symbols(text))
        val out = LongArray(merged.size + 2)
        out[0] = sourceLanguage.toLong()
        for (i in merged.indices) out[i + 1] = merged[i].toLong()
        out[merged.size + 1] = M2m100Models.EOS.toLong()
        return out
    }

    /** Text for [ids], with special tokens and language tokens dropped. */
    fun decode(ids: List<Int>): String {
        val sb = StringBuilder()
        for (id in ids) {
            if (id <= M2m100Models.UNK || id >= 128000 || id >= pieces.size) continue
            sb.append(pieces[id])
        }
        return sb.toString().replace('\u2581', ' ').trim()
    }

    private fun symbols(text: String): IntArray {
        val out = ArrayList<Int>(text.length + 2)
        val metaspace = ids["\u2581"] ?: M2m100Models.UNK
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length) break
            out.add(metaspace)
            while (i < text.length && !text[i].isWhitespace()) {
                val cp = text.codePointAt(i)
                val piece = String(Character.toChars(cp))
                out.add(ids[piece] ?: M2m100Models.UNK)
                i += Character.charCount(cp)
            }
        }
        return out.toIntArray()
    }

    private fun bpe(start: IntArray): IntArray {
        var syms = start
        while (syms.size > 1) {
            var bestRank = Int.MAX_VALUE
            var bestAt = -1
            for (i in 0 until syms.size - 1) {
                val r = mergeRank[key(syms[i], syms[i + 1])] ?: continue
                if (r < bestRank) {
                    bestRank = r
                    bestAt = i
                }
            }
            if (bestAt < 0) break
            val merged = mergeResult[key(syms[bestAt], syms[bestAt + 1])] ?: break
            val next = IntArray(syms.size - 1)
            var k = 0
            var i = 0
            while (i < syms.size) {
                if (i == bestAt) {
                    next[k++] = merged
                    i += 2
                } else {
                    next[k++] = syms[i]
                    i++
                }
            }
            syms = next
        }
        return syms
    }

    private fun key(a: Int, b: Int): Long = (a.toLong() shl 32) or (b.toLong() and 0xffffffffL)
}
