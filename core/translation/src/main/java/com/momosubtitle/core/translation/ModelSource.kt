package com.momosubtitle.core.translation

/**
 * Where the translation model files live.
 *
 * One constant, deliberately. The releases live on the reelsforge mirror, whose
 * files were copied byte for byte, so every SHA-256 pin in [TranslationModels]
 * and [M2m100Models] is unchanged and a bad or partial copy fails the download
 * check instead of loading the wrong weights.
 */
object ModelSource {

    /** The account and repository that publish the model releases. */
    const val RELEASES = "https://github.com/reelsforge/momo-subtitle/releases/download"

    fun url(tag: String, file: String): String = "$RELEASES/$tag/$file"
}
