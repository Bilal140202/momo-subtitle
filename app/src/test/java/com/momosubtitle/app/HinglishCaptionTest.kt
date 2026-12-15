package com.momosubtitle.app

import com.momosubtitle.core.models.ModelRouting
import com.momosubtitle.core.subtitles.CaptionLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a Hinglish run stores.
 *
 * The caption a person reads must be Roman script; the spoken line must stay as
 * whisper wrote it, because that is what a re-translation starts from. A Hindi
 * run keeps Devanagari captions, and an English run stores nothing here at all -
 * its caption comes from translation.
 */
class HinglishCaptionTest {

    private val whisperLine =
        "आज की विडियो में हम बात करेंगे about the new update और मैं आपको दिखाूंगा की ISC use कैसे करना है."

    @Test
    fun aHinglishRunStoresRomanCaptions() {
        assertEquals(
            "aaj ki vidiyo me hum baat karenge about the new update " +
                "aur main aapko dikhaaunga ki ISC use kaise karna hai.",
            CaptionLine.forRun(CaptionLine.HINGLISH, whisperLine)
        )
    }

    @Test
    fun aHindiRunKeepsItsDevanagari() {
        assertEquals("", CaptionLine.forRun("hi", whisperLine))
    }

    @Test
    fun anEnglishRunStoresNothingHere() {
        assertEquals("", CaptionLine.forRun("en", "this is what was said"))
    }

    @Test
    fun theTwoHinglishConstantsCannotDriftApart() {
        // ModelRouting cannot depend on core:subtitles, so the code lives twice.
        assertEquals(ModelRouting.HINGLISH, CaptionLine.HINGLISH)
    }
}
