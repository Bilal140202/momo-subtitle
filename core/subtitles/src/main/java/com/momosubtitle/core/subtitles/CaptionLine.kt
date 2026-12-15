package com.momosubtitle.core.subtitles

/**
 * The line a person reads, as opposed to the line that was said.
 *
 * For most runs the caption comes from translation and there is nothing to do
 * here. A Hinglish run is the exception: whisper writes it in Devanagari and the
 * people who publish Hinglish write it in Latin script, so the caption is the
 * transliteration and the spoken line stays exactly as whisper produced it.
 *
 * The code is repeated in ModelRouting, which cannot depend on this module. A
 * test holds the two together.
 */
object CaptionLine {

    const val HINGLISH = "hinglish"

    /** The caption to store, or "" when the caption will come from translation. */
    fun forRun(language: String, spoken: String): String =
        if (language == HINGLISH) DevanagariRoman.toRoman(spoken) else ""
}
