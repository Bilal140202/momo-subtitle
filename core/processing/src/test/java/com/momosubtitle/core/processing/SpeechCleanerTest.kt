package com.momosubtitle.core.processing

import org.junit.Assert.assertEquals
import org.junit.Test

/** The annotations Whisper writes are dropped; real speech is left alone. */
class SpeechCleanerTest {

    @Test
    fun soundOnlyLinesDisappear() {
        assertEquals("", SpeechCleaner.clean("*beep*"))
        assertEquals("", SpeechCleaner.clean("*music*"))
        assertEquals("", SpeechCleaner.clean("[Music]"))
        assertEquals("", SpeechCleaner.clean("(applause)"))
        assertEquals("", SpeechCleaner.clean("♪ ♪"))
        assertEquals("", SpeechCleaner.clean("[BLANK_AUDIO]"))
        assertEquals("", SpeechCleaner.clean("Music"))
    }

    @Test
    fun markersAreStrippedAndWordsKept() {
        assertEquals("Very cool", SpeechCleaner.clean("*music* Very cool"))
        assertEquals("They sold out in like 45 seconds", SpeechCleaner.clean("They sold out in like 45 seconds *music*"))
        assertEquals("So the winter launch", SpeechCleaner.clean("[Music] So the winter launch"))
    }

    @Test
    fun ordinarySpeechSurvives() {
        assertEquals("He said (quietly) that it was fine", SpeechCleaner.clean("He said (quietly) that it was fine"))
        assertEquals("It cost 5 * 3 dollars", SpeechCleaner.clean("It cost 5 * 3 dollars"))
        assertEquals("Our team is hard at work", SpeechCleaner.clean("Our team is hard at work"))
    }
}
