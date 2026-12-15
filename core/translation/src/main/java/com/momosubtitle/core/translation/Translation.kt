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
        CaptionLanguage("hinglish", "Hinglish"),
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
     * The engine for this phone.
     *
     * Google's on-device translator where Play services is present, OPUS-MT per
     * direction where it is not. M2M100 - one model straight between 97
     * languages, 1.15 GB of assets and about 1.4 GB resident - is not a phone
     * engine: a phone that swaps to run it feels broken whatever the output
     * says, so it is not on this path at all. Whatever runs, the app says which
     * one it got and why, because a phone quietly producing worse Hindi is worse
     * than saying so.
     */
    fun engine(context: Context, source: String? = null, target: String? = null): Translator =
        when (choice(context, source, target)) {
            Engine.MLKIT -> MlKitTranslator(context.applicationContext)
            Engine.OPUS -> MarianOnnxTranslator(context.applicationContext)
            Engine.NONE -> throw TranslationUnavailableException(NO_OPUS_MESSAGE)
        }

    enum class Engine { MLKIT, OPUS, NONE }

    /**
     * Which engine [engine] would pick, without loading anything.
     *
     * Google's on-device translator comes first: its models live in Play
     * services, it downloads only the pair it needs, and it runs a sentence in
     * milliseconds instead of the seconds the bundled model takes on a phone
     * CPU. Our own model is the fallback for a phone without Play services, or
     * for a pair Google does not translate.
     */
    fun choice(context: Context, source: String? = null, target: String? = null): Engine {
        val pairIsGoogles = source == null || target == null || MlKitSupport.supports(source, target)
        return when {
            PlayServices.isAvailable(context) && pairIsGoogles -> Engine.MLKIT
            OPUS_ENABLED -> Engine.OPUS
            else -> Engine.NONE
        }
    }

    /**
     * The OPUS-MT engine: ONNX Runtime, int8 Marian models fetched from our own
     * release. It crashed the native runtime once because the decode loop closed
     * tensors it went on using; that is fixed and it is proven on a phone with no
     * Play services.
     */
    const val OPUS_ENABLED = true

    const val NO_OPUS_MESSAGE =
        "This phone has no Google Play services, and the offline translator is not in this build yet. " +
            "Captions stay in the spoken language."

    /**
     * What picking this caption language would download on this phone, in bytes.
     *
     * Zero when the engine is Google's - its models are not ours to ship - and
     * the size of the one direction this phone would fetch when it is OPUS.
     * The import screen says this out loud before anything starts, because a
     * silent download on someone's data plan is how an app gets uninstalled.
     */
    fun downloadBytesFor(context: Context, target: String): Long {
        if (choice(context, null, target) != Engine.OPUS) return 0L
        if (target == CaptionLanguages.NONE || target.isBlank()) return 0L
        return TranslationModels.totalBytesFor("en", target)
    }

    /** For tests and diagnostics only. */
    fun engineName(context: Context): String = when (choice(context)) {
        Engine.MLKIT -> "mlkit"
        Engine.OPUS -> "opus-mt"
        Engine.NONE -> "none"
    }

    /** One plain sentence for the person using the app. */
    fun engineReason(context: Context): String = when (choice(context)) {
        Engine.MLKIT ->
            "This phone does not have the memory for the full model, so captions use Google's translator instead."
        Engine.OPUS ->
            "This phone has no Google Play services, so captions use the offline translator, which goes through English."
        Engine.NONE ->
            NO_OPUS_MESSAGE
    }

    /**
     * The caption languages this phone can produce, so the picker offers what
     * will actually work rather than failing after the video is transcribed.
     * What is offered is what this phone can actually produce: Google's list
     * where it is present, and only the directions OPUS has published where it
     * is not, so a language never appears in the picker and then fails after the
     * video is transcribed.
     */
    fun supportedTargets(context: Context): List<CaptionLanguage> = when (choice(context)) {
        Engine.MLKIT -> CaptionLanguages.targets
        Engine.OPUS -> TranslationModels.captionLanguages()
        Engine.NONE -> CaptionLanguages.targets.filter { it.code == CaptionLanguages.NONE }
    }

    /**
     * Why this phone cannot produce [target] captions for [source], or null when
     * it can.
     *
     * The engine alone is not the whole answer: a phone without Play services can
     * run the offline translator and still have no model for a particular pair,
     * which is the Korean case. Without this the picker offers a language that
     * works on someone else's phone, the video is transcribed for twenty minutes,
     * and the captions come out in the spoken language. [source] null means the
     * spoken language is not known yet (auto detect), so the probe takes the
     * English end of the route, which every direction has to reach.
     */
    fun unsupportedReason(context: Context, source: String?, target: String?): String? {
        if (target.isNullOrBlank() || target == CaptionLanguages.NONE) return null
        if (source != null && source == target) return null
        return when (choice(context, source, target)) {
            Engine.MLKIT -> null
            Engine.OPUS -> runCatching { TranslationModels.route(source ?: "en", target) }
                .exceptionOrNull()
                ?.let { it.message ?: "This phone cannot translate into ${CaptionLanguages.label(target)} yet." }
            Engine.NONE -> NO_OPUS_MESSAGE
        }
    }
}

/** How much memory the phone has, for the engine choice above. */
internal object MemoryBudget {
    fun totalRamBytes(context: Context): Long {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            ?: return 0L
        val info = android.app.ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return info.totalMem
    }
}
