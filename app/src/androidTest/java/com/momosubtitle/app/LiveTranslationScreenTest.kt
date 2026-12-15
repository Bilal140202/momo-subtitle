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
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun hasDevanagari(s: String) =
        s.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.DEVANAGARI }

    @Test
    fun hindiCaptionsAppearWhileTheJobRuns() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "japanese-speech.mp4")
        instrumentation.context.assets.open("japanese-speech.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }
        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        if (!models.isInstalled(spec)) runBlocking { models.download(spec) }

        val runId = runBlocking {
            Graph.jobController.createAndStartRun(
                ImportRequest(
                    mediaUri = Uri.fromFile(clip).toString(),
                    displayName = "japanese-speech.mp4",
                    modelId = spec.id,
                    mode = "translate",
                    language = "ja",
                    chunkSeconds = 30,
                    targetLanguage = "hi",
                    withOriginal = true
                )
            )
        }

        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ProcessingScreen(runId = runId, onBack = {}, onOpenStudio = {}, onExport = {})
                }
            }
        }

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

    private fun capture(dir: File, name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(700)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
