package com.momosubtitle.core.models

/**
 * Which model should transcribe this run.
 *
 * Measured on the app's own whisper build, on real FLEURS Hindi speech: the
 * default base model cannot render Hindi. It wrote Perso-Arabic script on one
 * clip and Latin on another, and the words were wrong in both, while small-q5_1
 * transcribed the same clips in Devanagari. So for those languages the model is
 * not a preference, it is the difference between captions and noise.
 *
 * Two rules hold this together:
 *  - base stays the default, because most clips are one language and small costs
 *    roughly three times the decode;
 *  - every decision carries the reason it was made, so the screen can say which
 *    model is producing the captions and the upgrade is never silent.
 */
object ModelRouting {

    /**
     * The choice that means "Hindi with English words in it", which is not a
     * whisper language. It is transcribed as Hindi and written in Roman script.
     */
    const val HINGLISH = "hinglish"

    /** Languages the default model was measured to get wrong. */
    val NEEDS_CAPABLE_MODEL: Set<String> = setOf(
        "hi", "ur", "mr", "ne", "sa", "bn", "gu", "pa", "or", "as",
        "ta", "te", "kn", "ml", "si"
    )

    /** The most accurate model installed, or null when only the default is. */
    fun capableModel(installedModelIds: Set<String>): String? =
        listOf(ModelCatalog.SMALL_Q5_1.id).firstOrNull { it in installedModelIds }

    /**
     * @param requestedLanguage what the person chose: a language code, [HINGLISH],
     *   or "auto".
     * @param detectedLanguage whisper's own language id for the first chunk, when
     *   one has been transcribed.
     */
    fun decide(
        requestedLanguage: String,
        detectedLanguage: String?,
        currentModelId: String,
        installedModelIds: Set<String>
    ): Decision {
        val language = when {
            requestedLanguage == HINGLISH -> "hi"
            requestedLanguage.isNotBlank() -> requestedLanguage
            else -> "auto"
        }
        val needsCapable = language in NEEDS_CAPABLE_MODEL ||
            (language == "auto" && detectedLanguage != null && detectedLanguage in NEEDS_CAPABLE_MODEL)

        if (!needsCapable) {
            return Decision(
                modelId = currentModelId,
                reason = "the default model handles this language",
                upgraded = false
            )
        }
        val capable = capableModel(installedModelIds)
        if (capable == null) {
            return Decision(
                modelId = currentModelId,
                reason = "this language needs the accuracy model, which is not downloaded",
                upgraded = false
            )
        }
        return Decision(
            modelId = capable,
            reason = if (requestedLanguage == HINGLISH) {
                "Hinglish needs the accuracy model"
            } else {
                "this language needs the accuracy model"
            },
            upgraded = capable != currentModelId
        )
    }

    data class Decision(
        val modelId: String,
        val reason: String,
        val upgraded: Boolean
    )
}
