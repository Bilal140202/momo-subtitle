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
 * OPUS-MT (Marian) on ONNX Runtime, int8. One code path for every language
 * pair: the only thing that changes between pairs is which three files are
 * loaded, and every pair goes through the same encoder, first decoder step and
 * cached decoder steps.
 *
 * Decoding is greedy. Beam search reads better on a few sentences and costs
 * about four times the compute on a phone, which is the wrong trade for
 * subtitles: a whole interview is hundreds of lines.
 */
class MarianOnnxTranslator(private val context: Context) : Translator {

    private val store = TranslationModelStore(context)
    private val loaded = HashMap<String, Loaded>()
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    private class Loaded(
        val direction: TranslationDirection,
        val encoder: OrtSession,
        val decoder: OrtSession,
        val decoderWithPast: OrtSession?,
        val tokenizer: UnigramTokenizer,
        /** The target side's vocabulary, or the same one when the pair shares it. */
        val outTokenizer: UnigramTokenizer,
        val hiddenSize: Long,
        val startToken: Long,
        val eosToken: Int,
        val pastInputs: List<String>,
        val pastOutputs: List<String>,
        val firstOutputs: List<String>
    )

    override suspend fun prepare(source: String, target: String) {
        for (hop in TranslationModels.route(source, target)) load(hop)
    }

    override suspend fun translate(text: String, source: String, target: String): String {
        if (text.isBlank()) return ""
        var current = text
        for (hop in TranslationModels.route(source, target)) {
            current = run(hop, current)
        }
        return current
    }

    private suspend fun load(direction: TranslationDirection): Loaded = withContext(Dispatchers.IO) {
        loaded[direction.id]?.let { return@withContext it }
        store.ensure(direction)
        val dir = store.dirFor(direction)
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
        val encoder = env.createSession(File(dir, direction.encoder.name).absolutePath, options)
        val decoder = env.createSession(File(dir, direction.decoder.name).absolutePath, options)
        val decoderWithPast = direction.decoderWithPast?.let {
            env.createSession(File(dir, it.name).absolutePath, options)
        }
        val tokenizer = UnigramTokenizer(File(dir, direction.vocab.name))
        // Two vocabularies when the pair has them: the input is segmented with
        // the source side's pieces, the output read back with the target side's.
        // One shared vocabulary is only right when both sides really are the
        // same language, and Helsinki's pairs are not.
        val outTokenizer = direction.targetVocab
            ?.let { UnigramTokenizer(File(dir, it.name)) }
            ?: tokenizer

        // The graphs are fixed: one encoder output, and the decoder's cache
        // tensors come in pairs per layer. Reading the names once means a
        // different pair cannot silently use the wrong ones.
        val hiddenSize = 512L
        val pastInputs = decoderWithPast?.inputNames
            ?.filter { it.startsWith("past_key_values") }
            ?.sorted()
            .orEmpty()
        val pastOutputs = decoderWithPast?.outputNames
            ?.filter { it.startsWith("present") }
            ?.sorted()
            .orEmpty()
        val firstOutputs = decoder.outputNames.filter { it.startsWith("present") }.sorted()

        Loaded(
            direction = direction,
            encoder = encoder,
            decoder = decoder,
            decoderWithPast = decoderWithPast,
            tokenizer = tokenizer,
            outTokenizer = outTokenizer,
            hiddenSize = hiddenSize,
            startToken = 60715L,
            eosToken = 0,
            pastInputs = pastInputs,
            pastOutputs = pastOutputs,
            firstOutputs = firstOutputs
        ).also { loaded[direction.id] = it }
    }

    private suspend fun run(direction: TranslationDirection, text: String): String =
        withContext(Dispatchers.Default) {
            val d = load(direction)
            val ids = d.tokenizer.encode(text, eosId = d.eosToken)
            if (ids.size <= 1) return@withContext ""
            val seq = ids.size.toLong()
            val encoderInputs = mapOf(
                "input_ids" to longTensor(ids, longArrayOf(1, seq)),
                "attention_mask" to longTensor(LongArray(ids.size) { 1L }, longArrayOf(1, seq))
            )
            val hidden: FloatArray
            d.encoder.run(encoderInputs).use { result ->
                hidden = readFloats(result.get("last_hidden_state").get() as OnnxTensor)
            }
            encoderInputs.values.forEach { it.close() }

            // No with-past graph: decode by feeding the whole prefix to the one
            // decoder every step. Slower per line and correct, which is the right
            // trade for subtitle lines, and it keeps a 55 MB file out of every
            // download.
            if (d.decoderWithPast == null) {
                return@withContext decodeWithoutCache(d, ids, hidden, seq)
            }

            val hiddenTensor = floatTensor(hidden, longArrayOf(1, seq, d.hiddenSize))
            val mask = longTensor(LongArray(ids.size) { 1L }, longArrayOf(1, seq))

            val cache = HashMap<String, FloatArray>()
            var decoderSeq = 0L
            var lastToken = d.startToken
            val out = ArrayList<Int>()
            var first = true
            try {
                for (step in 0 until MAX_TOKENS) {
                    // Only the tensors created inside this iteration are closed
                    // below: the mask and the encoder hidden state are reused by
                    // every step, and closing them here is a use-after-free that
                    // takes the native runtime down with a SIGSEGV.
                    val perStep = ArrayList<OnnxTensor>(d.pastInputs.size + 1)
                    val inputs = HashMap<String, OnnxTensor>()
                    inputs["encoder_attention_mask"] = mask
                    val idsTensor = longTensor(longArrayOf(lastToken), longArrayOf(1, 1))
                    perStep += idsTensor
                    inputs["input_ids"] = idsTensor
                    if (first) {
                        inputs["encoder_hidden_states"] = hiddenTensor
                    } else {
                        for (name in d.pastInputs) {
                            val key = name.removePrefix("past_key_values.")
                            val values = cache[key] ?: FloatArray(0)
                            val isDecoder = name.contains(".decoder.")
                            val length = if (isDecoder) decoderSeq else seq
                            val tensor = floatTensor(values, longArrayOf(1, HEADS, length, HEAD_DIM))
                            perStep += tensor
                            inputs[name] = tensor
                        }
                    }
                    val session = if (first) d.decoder else d.decoderWithPast
                    var next = -1
                    session.run(inputs).use { result ->
                        val logits = result.get("logits").get() as OnnxTensor
                        next = argmaxLastRow(readFloats(logits), logits.info.shape.last().toInt())
                        val names = if (first) d.firstOutputs else d.pastOutputs
                        for (name in names) {
                            val tensor = result.get(name).get() as OnnxTensor
                            cache[name.removePrefix("present.")] = readFloats(tensor)
                        }
                    }
                    perStep.forEach { it.close() }
                    if (next == d.eosToken || next == PAD_TOKEN) break
                    out.add(next)
                    lastToken = next.toLong()
                    decoderSeq += 1
                    first = false
                }
            } finally {
                mask.close()
                hiddenTensor.close()
            }
            d.outTokenizer.decode(out, special = setOf(d.eosToken, PAD_TOKEN))
        }

    /**
     * Decoding without a cache: every step re-runs the decoder over the tokens so
     * far. No past inputs, no present outputs to carry, so one graph is enough.
     */
    private fun decodeWithoutCache(d: Loaded, ids: LongArray, hidden: FloatArray, seq: Long): String {
        val hiddenTensor = floatTensor(hidden, longArrayOf(1, seq, d.hiddenSize))
        val mask = longTensor(LongArray(ids.size) { 1L }, longArrayOf(1, seq))
        val tokens = ArrayList<Long>()
        tokens.add(d.startToken)
        val out = ArrayList<Int>()
        try {
            for (step in 0 until MAX_TOKENS) {
                val idsTensor = longTensor(tokens.toLongArray(), longArrayOf(1, tokens.size.toLong()))
                var next = -1
                try {
                    val inputs = HashMap<String, OnnxTensor>()
                    inputs["encoder_attention_mask"] = mask
                    inputs["input_ids"] = idsTensor
                    inputs["encoder_hidden_states"] = hiddenTensor
                    d.decoder.run(inputs).use { result ->
                        val logits = result.get("logits").get() as OnnxTensor
                        next = argmaxLastRow(readFloats(logits), logits.info.shape.last().toInt())
                    }
                } finally {
                    idsTensor.close()
                }
                if (next < 0 || next == d.eosToken) break
                out.add(next)
                tokens.add(next.toLong())
            }
        } finally {
            mask.close()
            hiddenTensor.close()
        }
        return d.outTokenizer.decode(out, special = setOf(d.eosToken, PAD_TOKEN))
    }

    private fun argmaxLastRow(logits: FloatArray, vocab: Int): Int {
        val offset = logits.size - vocab
        var best = 0
        var bestScore = Float.NEGATIVE_INFINITY
        for (i in 0 until vocab) {
            // The pad token is what Marian starts from and must never be emitted:
            // without this the model picks it on the first step and the caption
            // comes back empty.
            if (i == PAD_TOKEN) continue
            val v = logits[offset + i]
            if (v > bestScore) {
                bestScore = v
                best = i
            }
        }
        return best
    }

    private fun readFloats(tensor: OnnxTensor): FloatArray {
        val buffer: FloatBuffer = tensor.floatBuffer
        val copy = FloatArray(buffer.remaining())
        buffer.get(copy)
        return copy
    }

    private fun longTensor(values: LongArray, shape: LongArray): OnnxTensor =
        OnnxTensor.createTensor(env, LongBuffer.wrap(values), shape)

    private fun floatTensor(values: FloatArray, shape: LongArray): OnnxTensor =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(values), shape)

    override fun close() {
        loaded.values.forEach {
            runCatching { it.encoder.close() }
            runCatching { it.decoder.close() }
            runCatching { it.decoderWithPast?.close() }
        }
        loaded.clear()
    }

    private companion object {
        const val MAX_TOKENS = 96
        const val PAD_TOKEN = 60715
        const val HEADS = 8L
        const val HEAD_DIM = 64L
    }
}
