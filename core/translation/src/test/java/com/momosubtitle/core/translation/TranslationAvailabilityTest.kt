package com.momosubtitle.core.translation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * What the app is allowed to promise.
 *
 * The picker offers what the engine can produce, and a language it cannot
 * produce has to be refused with a sentence that names the language and says
 * what happens instead. Korean is the case that started this: no offline pair
 * was ever published, so a phone without Play services cannot make Korean
 * captions, and the honest answer is to say so before the video is transcribed
 * rather than to hand back the spoken lines under a translated label.
 */
class TranslationAvailabilityTest {

    @Test
    fun koreanIsNotOfferedAsACaptionLanguageOffline() {
        val codes = TranslationModels.captionLanguages().map { it.code }
        assertFalse("Korean has no offline pair, so it must not be offered: $codes", "ko" in codes)
        assertTrue("keeping the spoken language is always offered", CaptionLanguages.NONE in codes)
    }

    @Test
    fun askingForKoreanOfflineFailsWithASentenceThatNamesIt() {
        val message = try {
            TranslationModels.route("en", "ko")
            fail("en to ko has no published model and must not silently succeed")
            ""
        } catch (e: TranslationUnavailableException) {
            e.message.orEmpty()
        }
        assertTrue("the message has to name the language: $message", message.contains("Korean"))
        assertTrue(
            "the message has to say what the user gets instead: $message",
            message.contains("spoken line", ignoreCase = true)
        )
    }

    @Test
    fun theShippedPairStillRoutes() {
        val hops = TranslationModels.route("hi", "en")
        assertTrue("hi to en is the pair that ships and must route", hops.isNotEmpty())
        assertTrue(TranslationModels.totalBytesFor("hi", "en") > 0)
    }

    @Test
    fun everyOfferedTargetActuallyRoutesFromEnglish() {
        val missing = TranslationModels.captionLanguages()
            .map { it.code }
            .filter { it != CaptionLanguages.NONE && it != "en" }
            .filter { code -> runCatching { TranslationModels.route("en", code) }.isFailure }
        assertTrue("the picker must not offer a target with no route: $missing", missing.isEmpty())
    }
}
