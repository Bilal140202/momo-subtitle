package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.EditorScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Exporting from the editor: the sheet opens, offers the three subtitle files
 * and the two videos, and the picture of it is kept as evidence.
 *
 * The file pickers themselves are the system's, so the test stops at the point
 * where a person would choose a destination.
 */
@RunWith(AndroidJUnit4::class)
class EditorExportTest {

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun theExportSheetOffersEveryWayOutOfTheEditor() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "export-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }

        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "export-project-$stamp"
        val runId = "export-run-$stamp"

        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "export-clip.mp4",
                    mediaUri = android.net.Uri.fromFile(clip).toString(),
                    mediaName = "export-clip.mp4",
                    durationSec = 4.0,
                    createdAt = stamp
                )
            )
            db.runDao().insert(
                TranscriptionRunEntity(
                    id = runId,
                    projectId = projectId,
                    modelId = "base-q5_1",
                    mode = "translate",
                    language = "ja",
                    chunkSeconds = 30,
                    status = "DONE",
                    stage = "Complete",
                    totalChunks = 1,
                    doneChunks = 1,
                    detectedLanguage = "ja",
                    errorMessage = null,
                    createdAt = stamp,
                    updatedAt = stamp,
                    withOriginal = true,
                    targetLanguage = "hi"
                )
            )
            db.segmentDao().insertAll(
                listOf(
                    SegmentEntity(
                        runId = runId, seq = 0, startMs = 0, endMs = 1_400,
                        englishText = "First line in Hindi", originalText = "最初の行", sourceChunk = 0
                    )
                )
            )
        }

        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    EditorScreen(runId = runId, onBack = {})
                }
            }
        }

        compose.waitUntil(timeoutMillis = 30_000) {
            runCatching {
                compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }

        compose.onNodeWithTag("export-open").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            runCatching {
                compose.onAllNodesWithTag("export-sheet").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }

        for (tag in listOf("export-srt", "export-vtt", "export-txt", "export-soft", "export-burn")) {
            assertTrue(
                "the export sheet should offer $tag",
                compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
            )
        }

        val shot = compose.onNodeWithTag("export-sheet").captureToImage().asAndroidBitmap()
        File(outDir, "editor-export.png").outputStream().use {
            shot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        captureScreen(outDir, "studio-export.png")
    }

    /** The whole phone screen, at the size a person sees, for the design record. */
    private fun captureScreen(dir: File, name: String) {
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
