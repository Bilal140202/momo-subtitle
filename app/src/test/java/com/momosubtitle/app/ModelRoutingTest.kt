package com.momosubtitle.app

import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which model a run gets, and why.
 *
 * The rule the whole thing hangs on: base stays the default, and only the
 * languages base was measured to get wrong are routed to the accuracy model -
 * and only when that model is installed. A wrong answer here means either a
 * Hindi clip comes out in the wrong script or every clip pays three times the
 * decode for nothing.
 */
class ModelRoutingTest {

    private val base = ModelCatalog.BASE_Q5_1.id
    private val small = ModelCatalog.SMALL_Q5_1.id
    private val bothInstalled = setOf(base, small)

    @Test
    fun englishStaysOnTheDefaultModel() {
        val d = ModelRouting.decide("en", detectedLanguage = "en", currentModelId = base, installedModelIds = bothInstalled)
        assertEquals(base, d.modelId)
        assertFalse("nothing may be upgraded silently", d.upgraded)
    }

    @Test
    fun autoOnEnglishStaysOnTheDefaultModel() {
        val d = ModelRouting.decide("auto", detectedLanguage = "en", currentModelId = base, installedModelIds = bothInstalled)
        assertEquals(base, d.modelId)
        assertFalse(d.upgraded)
    }

    @Test
    fun hindiIsRoutedToTheAccuracyModel() {
        val d = ModelRouting.decide("hi", detectedLanguage = null, currentModelId = base, installedModelIds = bothInstalled)
        assertEquals(small, d.modelId)
        assertTrue(d.upgraded)
    }

    @Test
    fun detectedHindiOnAutoIsRoutedToo() {
        val d = ModelRouting.decide("auto", detectedLanguage = "hi", currentModelId = base, installedModelIds = bothInstalled)
        assertEquals(small, d.modelId)
        assertTrue(d.upgraded)
    }

    @Test
    fun hinglishIsHindiForTheEngineAndTheAccuracyModelForTheRun() {
        val d = ModelRouting.decide(ModelRouting.HINGLISH, null, base, bothInstalled)
        assertEquals(small, d.modelId)
        assertTrue(d.reason.contains("Hinglish"))
    }

    @Test
    fun withoutTheAccuracyModelInstalledNothingIsPretended() {
        val d = ModelRouting.decide("hi", null, base, setOf(base))
        assertEquals("no upgrade may be invented when the model is absent", base, d.modelId)
        assertTrue("and the reason has to say so", d.reason.contains("not downloaded"))
    }

    @Test
    fun aRunAlreadyOnTheAccuracyModelIsLeftAlone() {
        val d = ModelRouting.decide("hi", null, small, bothInstalled)
        assertEquals(small, d.modelId)
        assertFalse(d.upgraded)
    }
}
