package com.momosubtitle.core.translation

/** One file of a translation model, as published on our own release. */
data class ModelFile(
    val name: String,
    val bytes: Long,
    val sha256: String,
    val url: String
)

/** One direction of a translation model: source language to target language. */
data class TranslationDirection(
    val id: String,
    val source: String,
    val target: String,
    val encoder: ModelFile,
    val decoder: ModelFile,
    /**
     * The decoder that takes its own cache back in. Optional: today's exporters
     * give an encoder and one decoder, and the engine decodes without a cache in
     * that case. Pairs that ship it keep using it - a pair that suddenly got
     * slower because the engine ignored the graph it shipped with would be a
     * regression nobody asked for.
     */
    val decoderWithPast: ModelFile? = null,
    /**
     * The pair's one vocabulary. A Marian export folds both sentencepiece models
     * into a single joint id space (61,127 pieces for the Hindi/English pairs)
     * and the decoder's logits are indexed by it, so both sides read this one
     * table. A table per side built from source.spm and target.spm gives 32,000
     * rows each in a different order, so every id lands on the wrong piece and
     * the output is word salad in the right language.
     */
    val vocab: ModelFile,
    /**
     * Where the decoder starts: the model's pad id, which is 61126 for the
     * Hindi/English pairs and 60715 for ja->en. Starting on another pair's id
     * produces fluent-looking nonsense, so it travels with the direction.
     */
    val startToken: Long,
    /** The id the decoder stops at. */
    val eosToken: Int = 0,
    /** The release this direction's files were published in. */
    val tag: String = "mt-models-v1"
) {
    val files: List<ModelFile>
        get() = listOfNotNull(encoder, decoder, decoderWithPast, vocab)
    val bytes: Long get() = files.sumOf { it.bytes }
}

/**
 * The translation models the app can fetch. They are OPUS-MT (Helsinki-NLP,
 * Apache-2.0) exported to int8 ONNX, served from this project's own release so
 * no third party can rate-limit or withdraw them, and checked by SHA-256 after
 * the download exactly like the speech model.
 *
 * Only pairs that are actually published appear here. Everything routes through
 * English, because that is how the pair coverage exists.
 */
object TranslationModels {

    /**
     * Where each pair lives. Pairs are published as they are built, so they are
     * not all in one release: the older two are in mt-models-v1, and the two
     * built by the pair workflow are in mt-models-v2. The tag travels with the
     * direction so a new pair cannot inherit an old pair's release and 404.
     */
    private const val TAG_V1 = "mt-models-v1"
    private const val TAG_V2 = "mt-models-v2"
    private const val TAG_V3 = "mt-models-v3"

    private fun file(tag: String, prefix: String, name: String, bytes: Long, sha256: String) =
        ModelFile(name, bytes, sha256, ModelSource.url(tag, "$prefix-$name"))

    val JA_EN = TranslationDirection(
        id = "ja-en",
        source = "ja",
        target = "en",
        encoder = file(TAG_V1, "ja-en", "encoder.onnx", 50_705_822, "345262b16bcdda1468b0f3380c112b7ce79f731176b4b1d21f6edd5b2ae0d25c"),
        decoder = file(TAG_V1, "ja-en", "decoder.onnx", 57_631_042, "ec639efdbb8dd9a5c458ab3aeeaee34402b21200eb9c24a95a32a16f0bb22d66"),
        decoderWithPast = file(TAG_V1, "ja-en", "decoder_with_past.onnx", 54_359_578, "f03825137d2888d654777c9011ff043fe8cd213539c62d054054ae8c7fcee70c"),
        vocab = file(TAG_V1, "ja-en", "vocab.tsv", 1_779_027, "9fc128f7d540ebcd5d254cde3ba119f745c9e7af22c0e899e34afd0d07bb183e"),
        startToken = 60715L
    )

    /**
     * English to Hindi, built by the pair workflow. Both Hindi pairs now carry
     * the export's own joint vocabulary and their own decoder start id, which is
     * what the earlier attempts got wrong: a per-side vocabulary put every id on
     * the wrong piece, and a borrowed start id (60715, which belongs to ja->en)
     * started the decoder somewhere it does not begin.
     */
    val EN_HI = TranslationDirection(
        id = "en-hi",
        source = "en",
        target = "hi",
        encoder = file(TAG_V3, "en-hi", "encoder.onnx", 51_199_587, "d5f533ff44f4237856fac77ba24cd7c4db91b914e8f5c4bfaeca39c85618bd58"),
        decoder = file(TAG_V3, "en-hi", "decoder.onnx", 89_785_806, "ac453f70926d78832691283949c806f957f9590df03b27911b211c0d9a953ff3"),
        decoderWithPast = file(TAG_V3, "en-hi", "decoder_with_past.onnx", 86_535_688, "db52ab19bb0c8770d643db671448e6509f060b92c7e9549d11cf5633f13b2254"),
        vocab = file(TAG_V3, "en-hi", "vocab.tsv", 1_004_873, "b975dff0e9c21856926f62a5af25695419697cc6802bfd81b4bdc773a507c15c"),
        startToken = 61949L,
        tag = TAG_V3
    )

    val HI_EN = TranslationDirection(
        id = "hi-en",
        source = "hi",
        target = "en",
        encoder = file(TAG_V3, "hi-en", "encoder.onnx", 50_778_211, "34e3f933ee66232304b5a13f79849dc413f3db7f5693c0ff9a62281c4cad441e"),
        decoder = file(TAG_V3, "hi-en", "decoder.onnx", 88_939_762, "839bfd4cd02e03a8dddc410a9b863a29bf4dedfe3a6ac182dce9b31c311a043e"),
        decoderWithPast = file(TAG_V3, "hi-en", "decoder_with_past.onnx", 85_689_644, "ec7b5ee698e57de9f65f42702a82e1f083ecb9bf6f3ff2f6004a31d8cfeb57ad"),
        vocab = file(TAG_V3, "hi-en", "vocab.tsv", 987_518, "dde3dd53781117cae358a960e32b5d33f27c226f4e4cc921d1558dc1c9a9c017"),
        startToken = 61126L,
        tag = TAG_V3
    )

    val directions: List<TranslationDirection> = listOf(JA_EN, EN_HI, HI_EN)

    private fun find(source: String, target: String): TranslationDirection? =
        directions.firstOrNull { it.source == source && it.target == target }

    /**
     * The hops a translation takes. Everything goes through English, so ja -> hi
     * is ja -> en then en -> hi. Throws when a hop has no published model.
     */
    fun route(source: String, target: String): List<TranslationDirection> {
        if (source == target || target == CaptionLanguages.NONE) return emptyList()
        val hops = mutableListOf<TranslationDirection>()
        var current = source
        while (current != target) {
            val next = if (target == "en") "en" else if (current == "en") target else "en"
            val hop = find(current, next)
                ?: throw TranslationUnavailableException(
                    "There is no offline translation model for ${CaptionLanguages.label(current)} to " +
                        "${CaptionLanguages.label(next)} yet. The spoken line is still in the video."
                )
            hops += hop
            current = next
            if (hops.size > 2) break
        }
        return hops
    }

    /** Caption languages that can actually be produced today. */
    fun captionLanguages(): List<CaptionLanguage> {
        val targets = directions.filter { it.source == "en" }.map { it.target }.toSet()
        return CaptionLanguages.targets.filter { it.code == CaptionLanguages.NONE || it.code == "en" || it.code in targets }
    }

    fun totalBytesFor(source: String, target: String): Long =
        runCatching { route(source, target).sumOf { it.bytes } }.getOrDefault(0L)
}
