package com.momosubtitle.core.translation

import java.io.File

/**
 * M2M100-418M (facebook, MIT) exported to int8 ONNX: one model that translates
 * any of its 97 languages straight into any other, with no English hop.
 *
 * The hop is what invented place names. "イナグラの田田は、長野県、上田市の北東部に位置する田田。"
 * through English came back as "इनगा की ेड फूनो में..." — a name that exists in
 * neither language. Direct, the same line keeps इनाग्रा का तडा, नागानो प्रांत and
 * ऊता शहर के उत्तर-पूर्व में स्थित.
 *
 * Downloaded at first use, never bundled: 1.14 GB is more than an APK should
 * ever be, and a user who wants English captions should not carry it.
 */
object M2m100Models {

    const val RELEASE_BASE =
        "https://github.com/Bilal140202/momo-subtitle/releases/download/m2m100-v1"

    /** 284 MB: reads the source sentence once per line. */
    val encoder = ModelFile(
        name = "encoder_model_int8.onnx",
        bytes = 284_068_198,
        sha256 = "b47e2d5f3fe1123a8916a30ac0cf648870faef00d33fbd06afa9a333d8a3c457",
        url = "$RELEASE_BASE/encoder_model_int8.onnx"
    )

    /**
     * 860 MB: the decoder without a key/value cache. Decoding recomputes the
     * whole prefix each step, which is the price of one file instead of three.
     * Caption lines are short, so this is seconds per line, not minutes.
     */
    val decoder = ModelFile(
        name = "decoder_model_int8.onnx",
        bytes = 859_747_382,
        sha256 = "e4cc03767eaac41e4316bc2ea47d127fc2313a33a4e0ab5a07604a6af2e00880",
        url = "$RELEASE_BASE/decoder_model_int8.onnx"
    )

    /**
     * The vocabulary in the model's own id order, taken from tokenizer.json.
     * The sentencepiece file of the same model does NOT share this order; ids
     * from that file decode as fluent garbage.
     */
    val vocab = ModelFile(
        name = "vocab_by_id.tsv",
        bytes = 1_945_593,
        sha256 = "36c8bcc72665cb209cc961a8d7ba1c53269b02cda6f30724cd4834b4819275e4",
        url = "$RELEASE_BASE/vocab_by_id.tsv"
    )

    /** BPE merges, ranked, in the order tokenizer.json lists them. */
    val merges = ModelFile(
        name = "merges.txt",
        bytes = 2_342_176,
        sha256 = "37aaae256287ae21515e0b764450ec4a8700db49d53ed4ca587b0246b16e08bc",
        url = "$RELEASE_BASE/merges.txt"
    )

    val files: List<ModelFile> = listOf(encoder, decoder, vocab, merges)
    val bytes: Long = files.sumOf { it.bytes }

    const val PAD = 1
    const val EOS = 2
    const val UNK = 3
    const val BOS = 0

    /** Language token ids, from the model's added tokens. */
    val languageIds: Map<String, Int> = mapOf(
        "af" to 128004, "am" to 128005, "ar" to 128006, "az" to 128008, "ba" to 128009,
        "be" to 128010, "bg" to 128011, "bn" to 128012, "br" to 128013, "bs" to 128014,
        "ca" to 128015, "cs" to 128017, "cy" to 128018, "da" to 128019, "de" to 128020,
        "el" to 128021, "en" to 128022, "es" to 128023, "et" to 128024, "fa" to 128025,
        "ff" to 128026, "fi" to 128027, "fr" to 128028, "fy" to 128029, "ga" to 128030,
        "gd" to 128031, "gl" to 128032, "gu" to 128033, "ha" to 128034, "he" to 128035,
        "hi" to 128036, "hr" to 128037, "ht" to 128038, "hu" to 128039, "hy" to 128040,
        "id" to 128041, "ig" to 128042, "is" to 128044, "it" to 128045, "ja" to 128046,
        "jv" to 128047, "ka" to 128048, "kk" to 128049, "km" to 128050, "kn" to 128051,
        "ko" to 128052, "lb" to 128053, "lg" to 128054, "ln" to 128055, "lo" to 128056,
        "lt" to 128057, "lv" to 128058, "mg" to 128059, "mk" to 128060, "ml" to 128061,
        "mn" to 128062, "mr" to 128063, "ms" to 128064, "my" to 128065, "ne" to 128066,
        "nl" to 128067, "no" to 128068, "ns" to 128069, "oc" to 128070, "or" to 128071,
        "pa" to 128072, "pl" to 128073, "ps" to 128074, "pt" to 128075, "ro" to 128076,
        "ru" to 128077, "sd" to 128078, "si" to 128079, "sk" to 128080, "sl" to 128081,
        "so" to 128082, "sq" to 128083, "sr" to 128084, "ss" to 128085, "su" to 128086,
        "sv" to 128087, "sw" to 128088, "ta" to 128089, "th" to 128090, "tl" to 128091,
        "tn" to 128092, "tr" to 128093, "uk" to 128094, "ur" to 128095, "uz" to 128096,
        "vi" to 128097, "wo" to 128098, "xh" to 128099, "yi" to 128100, "yo" to 128101,
        "zh" to 128102, "zu" to 128103,
    )

    fun languageId(code: String): Int? = languageIds[code]

    fun dir(context: android.content.Context): File =
        File(context.filesDir, "models/translation/m2m100")
}
