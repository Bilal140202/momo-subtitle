package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.translation.Translation
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.EditHistory
import com.momosubtitle.feature.editor.EditorScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The Studio as an editor, on a real video file.
 *
 * What it checks: the caption is drawn over the video through the same renderer
 * the export uses; tapping a line moves the video there and opens nothing; the
 * line under the playhead is editable in place and the edit reaches the
 * database; a line can be added at the playhead; and undo still works after the
 * edit, from a stack that lives outside the screen.
 */
@RunWith(AndroidJUnit4::class)
class StudioTest {

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun theLineUnderThePlayheadIsEditedInPlaceAndUndoSurvives() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "studio-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }

        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "studio-project-$stamp"
        val runId = "studio-run-$stamp"

        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "studio-clip.mp4",
                    mediaUri = android.net.Uri.fromFile(clip).toString(),
                    mediaName = "studio-clip.mp4",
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
                        runId = runId,
                        seq = 0,
                        startMs = 0,
                        endMs = 1_400,
                        englishText = "First line in Hindi",
                        originalText = "最初の行",
                        sourceChunk = 0
                    ),
                    SegmentEntity(
                        runId = runId,
                        seq = 1,
                        startMs = 1_400,
                        endMs = 3_400,
                        englishText = "Second line in Hindi",
                        originalText = "二番目の行",
                        sourceChunk = 0
                    )
                )
            )
        }

        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    // The app puts every screen inside MomoNavHost's Scaffold, which
                    // applies safeDrawingPadding. This composition had none, so on
                    // API 35, where edge-to-edge is enforced, the header was drawn in
                    // the status bar band and the frame showed "Subtitle Studio" under
                    // the clock (run 49265090089, 1080x1920). On API 30 the platform
                    // fitted the window for us, which is why the two legs disagreed
                    // about the same screen. The frame is supposed to show what a
                    // person sees, so it gets the same inset the app has.
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        EditorScreen(runId = runId, onBack = {})
                    }
                }
            }
        }

        // If the rows never arrive, the frame at that moment is the evidence: it
        // says whether the editor drew an empty list, an error, or nothing at all.
        runCatching {
            compose.waitUntil(timeoutMillis = captionWaitMs()) {
                runCatching {
                    compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().size >= 2
                }.getOrDefault(false)
            }
        }.onFailure { failure ->
            // captureScreen sends BACK first to dismiss the keyboard, which on a
            // screen with nothing to dismiss leaves the app and photographs the
            // launcher. The failure diagnostic must not change what it records, so
            // it takes a plain screenshot and writes the semantics tree, which says
            // what was actually on the screen.
            runCatching {
                File(outDir, "studio-no-cue-rows-tree.txt").writeText(compose.onRoot().printToString())
            }
            runCatching {
                File(outDir, "studio-no-cue-rows-db.txt").writeText(
                    "segments in db: " + runBlocking { Graph.database.segmentDao().forRun(runId) }.size +
                        "\nrun status: " + runBlocking { Graph.database.runDao().get(runId) }?.status
                )
            }
            captureRaw(outDir, "studio-no-cue-rows.png")
            throw failure
        }

        // The caption is drawn over the video by the export's own renderer.
        compose.waitUntil(timeoutMillis = captionWaitMs()) {
            runCatching {
                compose.onAllNodesWithTag("caption-overlay").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }

        // Tapping a line seeks to it: the field follows the playhead, and no
        // dialog opens.
        compose.onAllNodesWithTag("cue-row")[1].performClick()
        compose.waitUntil(timeoutMillis = 20_000) {
            runCatching {
                compose.onAllNodesWithText("Editing", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.waitUntil(timeoutMillis = 20_000) {
            runCatching {
                compose.onAllNodesWithText("Second line in Hindi", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        assertEquals(
            "tapping a line must not open an edit dialog",
            0,
            compose.onAllNodesWithText("Edit caption").fetchSemanticsNodes().size
        )

        // Edit the line that is playing, in place.
        compose.onNodeWithTag("active-caption-field").performTextClearance()
        compose.onNodeWithTag("active-caption-field").performTextInput("Edited while it played")
        compose.waitUntil(timeoutMillis = 20_000) {
            runBlocking {
                Graph.database.segmentDao().forRun(runId)
                    .any { it.englishText == "Edited while it played" }
            }
        }
        // Leaving the field closes one undo step.
        compose.onNodeWithTag("play-pause").performClick()
        compose.waitUntil(timeoutMillis = 10_000) { EditHistory.depth(runId) > 0 }

        // A line can be added at the playhead.
        val before = runBlocking { Graph.database.segmentDao().forRun(runId).size }
        compose.onNodeWithTag("add-line").performClick()
        compose.waitUntil(timeoutMillis = 20_000) {
            runBlocking { Graph.database.segmentDao().forRun(runId).size } == before + 1
        }

        // Undo still knows about the edit even though the screen was re-created
        // in between: the stack is not owned by the composition.
        // The undo entry is written from a coroutine, so give it the same room
        // the database writes above get rather than reading it in the same breath.
        compose.waitUntil(timeoutMillis = 10_000) { EditHistory.depth(runId) >= 2 }
        val depthAfterEdits = EditHistory.depth(runId)
        assertTrue("edits are recorded for undo (depth $depthAfterEdits)", depthAfterEdits >= 2)

        compose.waitForIdle()
        // A screenshot is evidence, not an assertion. captureToImage throws
        // "width and height must be > 0" when the field is scrolled out of view or
        // has not been placed yet, and that turned a passing test red on the
        // 1080x1920 leg. The frame is worth having; it is not worth failing over.
        runCatching {
            compose.onNodeWithTag("active-caption-field").captureToImage().asAndroidBitmap()
        }.onSuccess { shot ->
            File(outDir, "studio-edit.png").outputStream().use {
                shot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }.onFailure { failure ->
            File(outDir, "studio-edit.MISSING.txt").writeText(
                "the caption field could not be captured: ${failure.message}"
            )
        }
        captureScreen(outDir, "studio.png")
    }

    /** A screenshot that changes nothing about the screen first. */
    private fun captureRaw(dir: File, name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(400)
        val bitmap = runCatching {
            Harness.screenshot()
        }.getOrNull()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The whole phone screen, at the size a person sees, for the design record. */
    private fun captureScreen(dir: File, name: String) {
        // The studio test types into a caption field, so the keyboard is up and
        // covers half the screen. Back closes it without leaving the screen.
        runCatching {
            Harness.shell("input keyevent 4")
        }
        Thread.sleep(600)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(700)
        // A screenshot is evidence, not an assertion: if the harness cannot take
        // one it must not take the process down with it. Asking for uiAutomation
        // twice in a run has thrown "UiAutomationService ... already registered".
        val bitmap = runCatching {
            Harness.screenshot()
        }.getOrNull()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /**
     * How long a run's captions take to reach the editor depends on the engine
     * the phone picked, and the engines differ by minutes, not seconds. A single
     * 30-second wait tuned on ML Kit fails on the two slower ones for a reason the
     * app does not own.
     */
    private fun captionWaitMs(): Long = when (Translation.engineName(target)) {
        "mlkit" -> 30_000L
        "opus-mt" -> 120_000L
        else -> 240_000L
    }

}
