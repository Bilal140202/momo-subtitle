package com.momosubtitle.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.momosubtitle.core.translation.Translation
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.processing.ProcessingScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * The captions have to arrive in the language that was chosen, while the job is
 * still running. This starts a real run on a real English-free clip with Hindi
 * chosen, puts the processing screen on the glass, and waits for Devanagari to
 * appear in the caption list before the run finishes. Then it keeps the frame.
 *
 * It also asserts that no Whisper sound annotation reached the list.
 */
class LiveTranslationScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun hasDevanagari(s: String) =
        s.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.DEVANAGARI }

    /** Copies the clip in, makes sure the whisper model is there, starts the run. */
    private fun startTheRun(): String {
        val clip = File(target.filesDir, "japanese-speech.mp4")
        instrumentation.context.assets.open("japanese-speech.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }
        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        if (!models.isInstalled(spec)) runBlocking { models.download(spec) }
        return runBlocking {
            Graph.jobController.createAndStartRun(
                ImportRequest(
                    mediaUri = Uri.fromFile(clip).toString(),
                    displayName = "japanese-speech.mp4",
                    modelId = spec.id,
                    mode = "translate",
                    language = "ja",
                    // Eight-second chunks on a twenty-second clip: three writes,
                    // so a per-chunk translation is observable while the run is
                    // still going. At thirty seconds the clip is one chunk and the
                    // write and the end of the run land in the same second.
                    chunkSeconds = 8,
                    targetLanguage = "hi",
                    withOriginal = true
                )
            )
        }
    }

    private fun showTheScreen(runId: String) {
        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ProcessingScreen(runId = runId, onBack = {}, onOpenStudio = {}, onExport = {})
                }
            }
        }
    }

    /**
     * Downloads the pair's model before a run, so a test can assert what the
     * screen does when the engine is ready. Without this the same code passes or
     * fails depending on whether the download had finished.
     */
    private fun warmThePair() {
        runBlocking {
            val warm = Translation.engine(target, "ja", "hi")
            try {
                warm.prepare("ja", "hi")
            } finally {
                warm.close()
            }
        }
    }

    @Test
    fun hindiCaptionsAppearWhileTheJobRuns() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        // A warm run: the pair's model is on the device before the job starts, so
        // this asserts what the screen does when nothing has to be downloaded. The
        // cold case is its own test below, because it promises something different.
        warmThePair()
        val runId = startTheRun()
        showTheScreen(runId)

        // Wait for the caption list itself to show Devanagari, not for the run to
        // end: the point is that it is there while the job is still going.
        val deadline = System.currentTimeMillis() + 12 * 60_000
        var seenHindiLive = false
        var captured = false
        while (System.currentTimeMillis() < deadline) {
            val status = RunStatus.safe(runBlocking { Graph.database.runDao().get(runId)?.status })
            val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
            val hindi = segments.filter { hasDevanagari(it.englishText) }
            if (hindi.isNotEmpty() && !captured) {
                val stillRunning = status != RunStatus.DONE && status != RunStatus.PARTIAL &&
                    status != RunStatus.FAILED
                seenHindiLive = stillRunning
                // Give the list a beat to draw the row before the screenshot.
                compose.waitForIdle()
                Thread.sleep(1_500)
                capture(outDir, "progress-hindi-live.png")
                File(outDir, "progress-hindi-live.txt").writeText(
                    "status at capture: $status\n" +
                        segments.joinToString("\n") {
                            "${it.sourceChunk} | CAPTION: ${it.englishText} | SPOKEN: ${it.originalText}"
                        }
                )
                captured = true
                if (stillRunning) break
            }
            if (status == RunStatus.DONE || status == RunStatus.FAILED || status == RunStatus.PARTIAL) break
            Thread.sleep(2_000)
        }

        assertTrue("the list never showed a Hindi caption", captured)
        assertTrue("Hindi appeared only after the run finished, not while it ran", seenHindiLive)

        val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
        assertTrue("some caption is Hindi", segments.any { hasDevanagari(it.englishText) })
        assertTrue(
            "a Whisper sound annotation reached the captions: " +
                segments.mapNotNull { it.originalText }.filter { it.contains("*") || it.contains("[") },
            segments.none { s ->
                val t = s.originalText.orEmpty()
                t.contains("*") || t.contains("[BLANK_AUDIO]") || t.equals("Music", true)
            }
        )
    }

    /**
     * The first run with a new language pair has to download its model, and that
     * takes as long as it takes. The promise for that case is not "captions are
     * live", it is "the screen is never silent": either it says the translator is
     * being prepared, or a caption has already arrived while the run is going.
     * Silence is the only failure, because silence is what makes a person decide
     * the app is broken.
     *
     * The pair is made genuinely cold first: the downloaded Hindi model is
     * deleted, so this is the first run a person actually has with a new language
     * and not a warm one pretending.
     */
    @Test
    fun aPairThatIsNotReadyNeverLeavesTheScreenSilent() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        // Cold on purpose: delete the downloaded target model, so the run has to
        // fetch it and the screen has something to say about it.
        runBlocking {
            runCatching {
                val hindi = TranslateRemoteModel.Builder(TranslateLanguage.HINDI).build()
                Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(hindi))
            }
        }
        val runId = startTheRun()
        showTheScreen(runId)

        var sawPreparing = false
        var sawHindiLive = false
        val deadline = System.currentTimeMillis() + 12 * 60_000
        while (System.currentTimeMillis() < deadline) {
            if (!sawPreparing) {
                sawPreparing = runCatching {
                    compose.onAllNodesWithText("Preparing the Hindi translator", substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }
            val status = RunStatus.safe(runBlocking { Graph.database.runDao().get(runId)?.status })
            val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
            if (segments.any { hasDevanagari(it.englishText) }) {
                sawHindiLive = status != RunStatus.DONE && status != RunStatus.PARTIAL &&
                    status != RunStatus.FAILED
            }
            if (sawPreparing || sawHindiLive) break
            if (status == RunStatus.DONE || status == RunStatus.PARTIAL || status == RunStatus.FAILED) break
            Thread.sleep(1_000)
        }
        capture(outDir, "progress-hindi-cold.png")
        File(outDir, "progress-hindi-cold.txt").writeText(
            "saw preparing: $sawPreparing\nsaw Hindi live: $sawHindiLive\n" +
                "status now: ${runBlocking { Graph.database.runDao().get(runId)?.status }}\n"
        )
        assertTrue(
            "the screen never said it was preparing the translator, and no caption arrived while the run was going",
            sawPreparing || sawHindiLive
        )
    }

    private fun capture(dir: File, name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(700)
        // A screenshot is evidence, not an assertion: if the harness cannot take
        // one it must not take the process down with it. Asking for uiAutomation
        // twice in a run has thrown "UiAutomationService ... already registered".
        val bitmap = runCatching {
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        }.getOrNull()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
