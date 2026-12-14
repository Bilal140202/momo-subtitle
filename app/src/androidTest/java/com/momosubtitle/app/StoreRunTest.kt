package com.momosubtitle.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The one project the store screenshots are photographed from: English speech
 * in, English captions out.
 *
 * The clip is 15 seconds of a person reading "Ballade of The Primitive Jest"
 * (LibriVox Short Poetry Collection 274, public domain) muxed under the same
 * 640x360 H.264 picture the other test clips use. The run goes through the app's
 * own pipeline with the mode set to transcribe, so the captions are Whisper's
 * own English transcript of English speech - the case a reviewer reads without
 * having to judge a proper noun in a language they do not speak.
 *
 * This exists next to [TranslationTest] rather than inside it: that test proves
 * a caption language other than the spoken one, and its project is the Japanese
 * clip. The store walk needs exactly one project in the library and it has to be
 * this one, so CI empties the database and runs only this test before capturing.
 */
@RunWith(AndroidJUnit4::class)
class StoreRunTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun englishSpeechBecomesEnglishCaptions() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "english-speech.mp4")
        instrumentation.context.assets.open("english-speech.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }

        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        if (!models.isInstalled(spec)) runBlocking { models.download(spec) }
        assertTrue("the Base model should be on disk after the app's own download", models.isInstalled(spec))

        val runId = runBlocking {
            Graph.jobController.createAndStartRun(
                ImportRequest(
                    mediaUri = Uri.fromFile(clip).toString(),
                    displayName = "poem-reading.mp4",
                    modelId = spec.id,
                    mode = "transcribe",
                    language = "en",
                    chunkSeconds = 30,
                    targetLanguage = "en",
                    withOriginal = false
                )
            )
        }

        val deadline = System.currentTimeMillis() + 16 * 60_000
        var run = runBlocking { Graph.database.runDao().get(runId) }
        while (System.currentTimeMillis() < deadline) {
            run = runBlocking { Graph.database.runDao().get(runId) }
            val status = RunStatus.safe(run?.status)
            if (status == RunStatus.DONE || status == RunStatus.FAILED || status == RunStatus.PARTIAL) break
            Thread.sleep(3_000)
        }
        assertEquals("run ended as ${run?.status}: ${run?.stage}", RunStatus.DONE.name, run?.status)

        val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
        File(outDir, "store-run-segments.txt").writeText(
            "run: $runId\n" + segments.joinToString("\n") {
                "${it.startMs}-${it.endMs} | ${it.englishText}"
            }
        )
        assertTrue("Whisper produced captions", segments.size >= 2)
        assertTrue(
            "the captions are English words, not an empty transcript",
            segments.all { it.englishText.isNotBlank() }
        )
        // The store frame shows this text, so it has to be readable English: a
        // mostly-ASCII transcript with real words in it.
        val captions = segments.joinToString(" ") { it.englishText }
        assertTrue("the captions are English: '${captions.take(80)}'", captions.count { it.isLetter() } >= 60)
    }
}
