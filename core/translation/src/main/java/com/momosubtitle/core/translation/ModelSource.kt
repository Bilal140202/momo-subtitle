package com.momosubtitle.core.translation

/**
 * Where the translation model files live.
 *
 * One constant, deliberately: the releases move from this account to the mirror
 * as a single change here, and every SHA-256 pin in [TranslationModels] and
 * [M2m100Models] keeps pointing at the same bytes.
 */
object ModelSource {

    /** The account and repository that publish the model releases. */
    const val RELEASES = "https://github.com/Bilal140202/momo-subtitle/releases/download"

    fun url(tag: String, file: String): String = "$RELEASES/$tag/$file"
}
