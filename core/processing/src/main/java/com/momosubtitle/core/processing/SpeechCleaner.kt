package com.momosubtitle.core.processing

/**
 * Whisper writes sound events into the transcript: `*beep*`, `*music*`,
 * `[BLANK_AUDIO]`, `(applause)`. They are not speech, and a caption line that
 * says "*music*" is noise on screen and worse burned into a video whose viewer
 * can already hear the music.
 *
 * So they are dropped rather than marked: a segment made only of sound events
 * disappears, and one that mixes them with speech keeps the words. Marking them
 * as non-speech instead would still put them in the subtitle file and in the
 * burn, which is the thing being complained about.
 *
 * Only bracketed markers and a short list of known sound words are removed, so
 * ordinary parentheses and asterisks in speech survive.
 */
object SpeechCleaner {

    private val BRACKETED = Regex("""\[[^\]]*]""")
    private val STARRED = Regex("""\*[^*]*\*""")
    private val MUSICAL = Regex("""♪[^♪]*♪""")

    /** Sound words Whisper emits on their own, in parentheses or bare. */
    private val SOUND_WORDS = setOf(
        "music", "applause", "laughter", "laughs", "beep", "beeping", "silence",
        "noise", "inaudible", "blank_audio", "blank audio", "static", "sighs",
        "coughs", "clears throat", "sound effect", "sound effects", "chatter"
    )

    private val PARENTHESISED = Regex("""\(([^)]*)\)""")

    fun clean(raw: String?): String {
        var text = raw.orEmpty()
        if (text.isBlank()) return ""
        text = BRACKETED.replace(text, " ")
        text = STARRED.replace(text, " ")
        text = MUSICAL.replace(text, " ")
        text = PARENTHESISED.replace(text) { m ->
            if (isSoundWord(m.groupValues[1])) " " else m.value
        }
        // A bare sound word as the whole line, with nothing else in it.
        if (isSoundWord(text)) return ""
        return text.replace(Regex("""\s+"""), " ").trim()
    }

    private fun isSoundWord(value: String): Boolean {
        val v = value.trim().trim('.', '!', '?', ':', '-', '\u2014').lowercase()
        return v in SOUND_WORDS
    }
}
