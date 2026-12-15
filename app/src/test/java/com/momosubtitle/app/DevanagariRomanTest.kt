package com.momosubtitle.app

import com.momosubtitle.core.subtitles.DevanagariRoman
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Devanagari-to-Roman step, on lines that were actually transcribed rather
 * than invented: the first is the small model's output on the Hinglish sample in
 * tools/whisper-host/, the second is a real FLEURS Hindi sentence.
 */
class DevanagariRomanTest {

    @Test
    fun aHinglishLineKeepsItsEnglishAndBecomesReadable() {
        val whisper = "आज की विडियो में हम बात करेंगे about the new update " +
            "और मैं आपको दिखाूंगा की ISC use कैसे करना है."
        assertEquals(
            "aaj ki vidiyo me hum baat karenge about the new update " +
                "aur main aapko dikhaaunga ki ISC use kaise karna hai.",
            DevanagariRoman.toRoman(whisper)
        )
    }

    @Test
    fun aRealHindiSentenceComesOutInLatin() {
        val fleurs = "मेजर किन खाना भूम दिय सागर में समान शेटरों की तरा रोटी सबजींगो और मास"
        assertEquals(
            // What the rules produce, word for word. "khaana"/"saagar" keep the long
            // aa because Hinglish writes it; "shetron" is where the rule-based
            // schwa deletion lands, and a hand-written caption might say
            // "shetaron". Words are recognisable, spelling is mechanical.
            "mejar kin khaana bhum diy saagar me samaan shetron ki tara roti sabajingo aur maas",
            DevanagariRoman.toRoman(fleurs)
        )
    }

    @Test
    fun latinAndNumbersAreLeftAlone() {
        assertEquals("download the 0.9.3 update", DevanagariRoman.toRoman("download the 0.9.3 update"))
    }

    @Test
    fun aMixedLineKeepsBothHalves() {
        assertEquals("ok hai na", DevanagariRoman.toRoman("ok है ना"))
    }
}
