package com.momosubtitle.core.translation

import com.google.mlkit.nl.translate.TranslateLanguage

/**
 * Which language pairs Google's on-device translator can do here.
 *
 * The app offers more languages than Google does, so the engine is chosen per
 * pair rather than per phone: a pair Google knows runs on Play services, and a
 * pair it does not keeps working through our own model instead of vanishing
 * from the picker.
 */
object MlKitSupport {

    fun supports(source: String, target: String): Boolean =
        codeFor(source) != null && codeFor(target) != null

    fun codeFor(tag: String): String? = runCatching { TranslateLanguage.fromLanguageTag(tag) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }

    /** Every language tag Google's translator covers, for the coverage report. */
    fun supportedTags(): List<String> = TranslateLanguage.getAllLanguages()
}
