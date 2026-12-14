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
     * The vocabulary the input is read with. Helsinki's pairs ship two - one per
     * side - because the two languages do not share pieces: hi->en reads Hindi
     * with a 1,057,690-byte vocabulary and writes English with an 813,128-byte
     * one. Segmenting one side against the other's pieces gives sentences that
     * look nearly right and are wrong, which is the worst kind of wrong.
     */
    val vocab: ModelFile,
    /** The vocabulary the output is written with, when the pair has its own. */
    val targetVocab: ModelFile? = null
) {
    val files: List<ModelFile>
        get() = listOfNotNull(encoder, decoder, decoderWithPast, vocab, targetVocab)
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

    private const val TAG = "mt-models-v1"

    private fun file(prefix: String, name: String, bytes: Long, sha256: String) =
        ModelFile(name, bytes, sha256, ModelSource.url(TAG, "$prefix-$name"))

    val JA_EN = TranslationDirection(
        id = "ja-en",
        source = "ja",
        target = "en",
        encoder = file("ja-en", "encoder.onnx", 50_705_822, "345262b16bcdda1468b0f3380c112b7ce79f731176b4b1d21f6edd5b2ae0d25c"),
        decoder = file("ja-en", "decoder.onnx", 57_631_042, "ec639efdbb8dd9a5c458ab3aeeaee34402b21200eb9c24a95a32a16f0bb22d66"),
        decoderWithPast = file("ja-en", "decoder_with_past.onnx", 54_359_578, "f03825137d2888d654777c9011ff043fe8cd213539c62d054054ae8c7fcee70c"),
        vocab = file("ja-en", "vocab.tsv", 1_779_027, "9fc128f7d540ebcd5d254cde3ba119f745c9e7af22c0e899e34afd0d07bb183e")
    )

    val EN_HI = TranslationDirection(
        id = "en-hi",
        source = "en",
        target = "hi",
        encoder = file("en-hi", "encoder.onnx", 51_337_630, "3045cd6eaf06db96cff853204d6f0ffeb0c5af238a4f5a87a19fcaa94f7493c4"),
        decoder = file("en-hi", "decoder.onnx", 58_267_786, "f563f658721046b17aa3f3ec33d12efdb1497c962876ff7d7a5ca513f6b49f4e"),
        decoderWithPast = file("en-hi", "decoder_with_past.onnx", 54_996_322, "9320a9511a4947be25b4a186ce13299fa39241b809e3b857f6c1d5b31135c53c"),
        vocab = file("en-hi", "vocab.tsv", 2_103_654, "96a18284740ce8476905d1a0b077cbe6605b55faad1a574747ef8f54c5524644")
    )

    /**
     * Hindi to English, exported and quantised by the pair workflow on a runner
     * (the workspace cannot hold the fp32 graph in memory to quantise it). This
     * pair is the first one built with both of its vocabularies, and the first
     * whose export produced the with-past decoder, so it decodes with the cache.
     */
    val HI_EN = TranslationDirection(
        id = "hi-en",
        source = "hi",
        target = "en",
        encoder = file("hi-en", "encoder.onnx", 50_778_211, "34e3f933ee66232304b5a13f79849dc413f3db7f5693c0ff9a62281c4cad441e"),
        decoder = file("hi-en", "decoder.onnx", 88_939_762, "839bfd4cd02e03a8dddc410a9b863a29bf4dedfe3a6ac182dce9b31c311a043e"),
        decoderWithPast = file("hi-en", "decoder_with_past.onnx", 85_689_644, "ec7b5ee698e57de9f65f42702a82e1f083ecb9bf6f3ff2f6004a31d8cfeb57ad"),
        vocab = file("hi-en", "source-vocab.tsv", 1_195_410, "0add0eea4a7dd23391b37c1e4bb5dbc6417319a94ed55a4fe1ae9faf635e34d0"),
        targetVocab = file("hi-en", "target-vocab.tsv", 950_653, "a6e1bd9d11dc52a274df44c14498ee1d1f6b8f5d78d38cd6dd00536a25d2b15d")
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
