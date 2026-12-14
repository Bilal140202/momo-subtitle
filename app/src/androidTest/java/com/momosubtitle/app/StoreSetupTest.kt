package com.momosubtitle.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.translation.CaptionLanguages
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The state the store walk needs before it imports anything, and nothing else.
 *
 * The walk adds a video through the app's own share-import path, so the run it
 * starts is the run the screenshots show. What it cannot set from a shell is the
 * caption language: an import keeps the spoken language only when the setting
 * says so, and the store frames are English speech with English captions. This
 * test writes that setting and makes sure the model is on disk, so the import
 * starts by itself instead of offering a 57 MB download.
 */
@RunWith(AndroidJUnit4::class)
class StoreSetupTest {

    @Test
    fun theStoreImportKeepsTheSpokenLanguageAndTheModelIsOnDisk() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext

        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        if (!models.isInstalled(spec)) runBlocking { models.download(spec) }
        assertTrue("the Base model should be on disk before the walk imports", models.isInstalled(spec))

        runBlocking {
            Graph.settings.setCaptionLanguage(CaptionLanguages.NONE)
            Graph.settings.setDefaultMode("transcribe")
        }

        val settings = runBlocking { Graph.settings.current() }
        assertEquals("the import keeps the spoken language", CaptionLanguages.NONE, settings.captionLanguage)
        assertEquals("and starts in transcribe mode", "transcribe", settings.defaultMode)
    }
}
