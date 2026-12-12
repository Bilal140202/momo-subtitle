package com.momosubtitle.core.translation

import android.content.Context

/**
 * The caption language: what the viewer reads.
 *
 * [NONE] keeps whatever language was spoken and skips translation entirely.
 * The spoken line is always stored, so it can be shown as an optional second
 * line above the caption.
 */
data class CaptionLanguage(val code: String, val label: String)

object CaptionLanguages {

    const val NONE = "none"
    const val AUTO = "auto"

    /** "Keep the spoken language" first, then the languages people actually pick. */
    val targets: List<CaptionLanguage> = listOf(
        CaptionLanguage(NONE, "Keep the spoken language"),
        CaptionLanguage("en", "English"),
        CaptionLanguage("hi", "Hindi"),
        CaptionLanguage("bn", "Bengali"),
        CaptionLanguage("gu", "Gujarati"),
        CaptionLanguage("kn", "Kannada"),
        CaptionLanguage("ml", "Malayalam"),
        CaptionLanguage("mr", "Marathi"),
        CaptionLanguage("ta", "Tamil"),
        CaptionLanguage("te", "Telugu"),
        CaptionLanguage("ur", "Urdu"),
        CaptionLanguage("ja", "Japanese"),
        CaptionLanguage("zh", "Chinese"),
        CaptionLanguage("ko", "Korean"),
        CaptionLanguage("th", "Thai"),
        CaptionLanguage("vi", "Vietnamese"),
        CaptionLanguage("id", "Indonesian"),
        CaptionLanguage("ms", "Malay"),
        CaptionLanguage("tl", "Tagalog"),
        CaptionLanguage("es", "Spanish"),
        CaptionLanguage("fr", "French"),
        CaptionLanguage("de", "German"),
        CaptionLanguage("it", "Italian"),
        CaptionLanguage("pt", "Portuguese"),
        CaptionLanguage("nl", "Dutch"),
        CaptionLanguage("sv", "Swedish"),
        CaptionLanguage("no", "Norwegian"),
        CaptionLanguage("da", "Danish"),
        CaptionLanguage("fi", "Finnish"),
        CaptionLanguage("pl", "Polish"),
        CaptionLanguage("cs", "Czech"),
        CaptionLanguage("sk", "Slovak"),
        CaptionLanguage("hu", "Hungarian"),
        CaptionLanguage("ro", "Romanian"),
        CaptionLanguage("bg", "Bulgarian"),
        CaptionLanguage("hr", "Croatian"),
        CaptionLanguage("sl", "Slovenian"),
        CaptionLanguage("lt", "Lithuanian"),
        CaptionLanguage("lv", "Latvian"),
        CaptionLanguage("et", "Estonian"),
        CaptionLanguage("el", "Greek"),
        CaptionLanguage("ru", "Russian"),
        CaptionLanguage("uk", "Ukrainian"),
        CaptionLanguage("tr", "Turkish"),
        CaptionLanguage("ar", "Arabic"),
        CaptionLanguage("fa", "Persian"),
        CaptionLanguage("he", "Hebrew"),
        CaptionLanguage("sw", "Swahili"),
        CaptionLanguage("af", "Afrikaans"),
        CaptionLanguage("ca", "Catalan"),
        CaptionLanguage("is", "Icelandic"),
        CaptionLanguage("ga", "Irish"),
        CaptionLanguage("mt", "Maltese"),
        CaptionLanguage("mk", "Macedonian"),
        CaptionLanguage("sq", "Albanian"),
        CaptionLanguage("ka", "Georgian"),
        CaptionLanguage("kk", "Kazakh"),
        CaptionLanguage("be", "Belarusian"),
        CaptionLanguage("cy", "Welsh"),
        CaptionLanguage("gl", "Galician"),
        CaptionLanguage("eo", "Esperanto"),
        CaptionLanguage("ht", "Haitian Creole")
    )

    /** The languages Whisper can be told to listen for. "auto" lets it decide per chunk. */
    val spoken: List<CaptionLanguage> = listOf(
        CaptionLanguage(AUTO, "Auto detect"),
        CaptionLanguage("en", "English"),
        CaptionLanguage("hi", "Hindi"),
        CaptionLanguage("bn", "Bengali"),
        CaptionLanguage("ta", "Tamil"),
        CaptionLanguage("te", "Telugu"),
        CaptionLanguage("mr", "Marathi"),
        CaptionLanguage("ur", "Urdu"),
        CaptionLanguage("ja", "Japanese"),
        CaptionLanguage("zh", "Chinese"),
        CaptionLanguage("ko", "Korean"),
        CaptionLanguage("th", "Thai"),
        CaptionLanguage("vi", "Vietnamese"),
        CaptionLanguage("id", "Indonesian"),
        CaptionLanguage("es", "Spanish"),
        CaptionLanguage("fr", "French"),
        CaptionLanguage("de", "German"),
        CaptionLanguage("it", "Italian"),
        CaptionLanguage("pt", "Portuguese"),
        CaptionLanguage("nl", "Dutch"),
        CaptionLanguage("pl", "Polish"),
        CaptionLanguage("ru", "Russian"),
        CaptionLanguage("uk", "Ukrainian"),
        CaptionLanguage("tr", "Turkish"),
        CaptionLanguage("ar", "Arabic"),
        CaptionLanguage("fa", "Persian"),
        CaptionLanguage("he", "Hebrew")
    )

    fun label(code: String): String =
        (targets.firstOrNull { it.code == code } ?: spoken.firstOrNull { it.code == code })?.label
            ?: code

    fun needsTranslation(target: String): Boolean = target.isNotBlank() && target != NONE
}

/**
 * A translation engine. Everything in the app talks to this and nothing else,
 * so a different engine (a bundled offline model, for instance) can be dropped
 * in by changing [Translation.engine] alone.
 */
interface Translator {

    /**
     * Gets the engine ready for a language pair: downloads what it needs,
     * loads the model. Safe to call more than once.
     */
    suspend fun prepare(source: String, target: String)

    /** One line in, one line out. Blank lines come back blank. */
    suspend fun translate(text: String, source: String, target: String): String

    fun close()
}

/** The engine cannot run here at all (no Play services, language not supported). */
class TranslationUnavailableException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * The single entry point. The pipeline, the editor and the exporter never name
 * an engine; they ask for one here.
 */
object Translation {

    /**
     * One engine, chosen once: ML Kit where Google Play services is present
     * (small downloads, better quality), OPUS-MT where it is not (self-contained,
     * fetched from our own release). Both implement the same contract, so the
     * pipeline, the editor and the exporter never learn which one ran.
     */
    fun engine(context: Context): Translator = when {
        PlayServices.isAvailable(context) -> MlKitTranslator(context.applicationContext)
        OPUS_ENABLED -> MarianOnnxTranslator(context.applicationContext)
        else -> throw TranslationUnavailableException(NO_OPUS_MESSAGE)
    }

    /**
     * The OPUS-MT engine is written and wired, but its ONNX path crashes the
     * native runtime on the emulator, so it is not shipped in this build. On a
     * phone without Play services the app says so plainly instead of crashing:
     * the picker offers only "keep the spoken language".
     */
    const val OPUS_ENABLED = false

    const val NO_OPUS_MESSAGE =
        "This phone has no Google Play services, and the offline translator is not in this build yet. " +
            "Captions stay in the spoken language."

    /** For tests and diagnostics only. */
    fun engineName(context: Context): String =
        if (PlayServices.isAvailable(context)) "mlkit" else "opus-mt"

    /**
     * The caption languages this phone can produce. ML Kit covers about sixty;
     * the OPUS-MT fallback only ships the pairs published on our release, so the
     * picker offers what will actually work rather than failing later.
     */
    fun supportedTargets(context: Context): List<CaptionLanguage> = when {
        PlayServices.isAvailable(context) -> CaptionLanguages.targets
        OPUS_ENABLED -> TranslationModels.captionLanguages()
        else -> CaptionLanguages.targets.filter { it.code == CaptionLanguages.NONE }
    }
}
