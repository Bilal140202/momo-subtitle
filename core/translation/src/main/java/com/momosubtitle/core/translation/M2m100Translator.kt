package com.momosubtitle.core.translation

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * M2M100-418M on ONNX Runtime: any language straight to any other, in one step.
 *
 * The OPUS pairs route through English because that is the only coverage that
 * exists for them, and that hop is what invented a place name that exists in
 * neither language. One multilingual model has no hop to lose the sentence in.
 *
 * Greedy decoding, no cache: the exported decoder recomputes its prefix each
 * step. Caption lines are short, and one file is one download instead of three.
 */
class M2m100Translator(private val context: Context) : Translator {

    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private var loaded: Loaded? = null

    private class Loaded(
        val encoder: OrtSession,
        val decoder: OrtSession,
        val tokenizer: M2m100Tokenizer,
        val hiddenSize: Long
    )

    override suspend fun prepare(source: String, target: String) {
        load()
    }

    override suspend fun translate(text: String, source: String, target: String): String {
        if (text.isBlank()) return ""
        val sourceId = M2m100Models.languageId(source) ?: return ""
        val targetId = M2m100Models.languageId(target) ?: return ""
        if (sourceId == targetId) return text
        val l = load()
        return withContext(Dispatchers.Default) { run(l, text, sourceId, targetId) }
    }

    override fun close() {
        loaded?.let {
            it.encoder.close()
            it.decoder.close()
        }
        loaded = null
    }

    private suspend fun load(): Loaded = withContext(Dispatchers.IO) {
        loaded?.let { return@withContext it }
        val dir = M2m100Models.dir(context)
        TranslationModelStore(context).ensureBundle(M2m100Models.files, dir)
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
        val encoder = env.createSession(File(dir, M2m100Models.encoder.name).absolutePath, options)
        val decoder = env.createSession(File(dir, M2m100Models.decoder.name).absolutePath, options)
        val tokenizer = M2m100Tokenizer(
            File(dir, M2m100Models.vocab.name),
            File(dir, M2m100Models.merges.name)
        )
        Loaded(encoder, decoder, tokenizer, 1024L).also { loaded = it }
    }

    private fun run(l: Loaded, text: String, sourceId: Int, targetId: Int): String {
        val ids = l.tokenizer.encode(text, sourceId)
        val length = ids.size.toLong()
        val maskValues = LongArray(ids.size) { 1L }

        val hidden = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, length)).use { input ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(maskValues), longArrayOf(1, length)).use { mask ->
                l.encoder.run(mapOf("input_ids" to input, "attention_mask" to mask)).use { out ->
                    flatten((out[0] as OnnxTensor).value as Array<Array<FloatArray>>, l.hiddenSize)
                }
            }
        }

        val produced = ArrayList<Int>(MAX_NEW_TOKENS)
        var current = longArrayOf(M2m100Models.EOS.toLong())
        OnnxTensor.createTensor(env, LongBuffer.wrap(maskValues), longArrayOf(1, length)).use { mask ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(hidden), longArrayOf(1, length, l.hiddenSize)).use { h ->
                for (step in 0 until MAX_NEW_TOKENS) {
                    val next = OnnxTensor.createTensor(
                        env, LongBuffer.wrap(current), longArrayOf(1, current.size.toLong())
                    ).use { cur ->
                        l.decoder.run(
                            mapOf(
                                "input_ids" to cur,
                                "encoder_attention_mask" to mask,
                                "encoder_hidden_states" to h
                            )
                        ).use { out ->
                            val logits = (out[0] as OnnxTensor).value as Array<Array<FloatArray>>
                            if (step == 0) targetId else argmax(logits[0][logits[0].size - 1])
                        }
                    }
                    if (next == M2m100Models.EOS) break
                    produced.add(next)
                    current = current.copyOf(current.size + 1).also { it[it.size - 1] = next.toLong() }
                }
            }
        }
        return l.tokenizer.decode(produced)
    }

    private fun flatten(batch: Array<Array<FloatArray>>, hidden: Long): FloatArray {
        val rows = batch[0]
        val out = FloatArray(rows.size * hidden.toInt())
        for (i in rows.indices) System.arraycopy(rows[i], 0, out, i * hidden.toInt(), rows[i].size)
        return out
    }

    /**
     * The best token that can be a word. Padding, unknown and the language
     * tokens are all things the model likes to emit and none belong in a caption.
     */
    private fun argmax(row: FloatArray): Int {
        var best = M2m100Models.EOS
        var bestScore = Float.NEGATIVE_INFINITY
        for (id in row.indices) {
            // End of sequence must stay reachable. Masking everything at or
            // below <unk> also masked EOS, and the model then had no way to
            // stop: it filled the token budget repeating the last clause.
            if (id == M2m100Models.BOS || id == M2m100Models.PAD ||
                id == M2m100Models.UNK || id >= 128000
            ) continue
            val score = row[id]
            if (score > bestScore) {
                bestScore = score
                best = id
            }
        }
        return best
    }

    companion object {
        private const val MAX_NEW_TOKENS = 96
    }
}
