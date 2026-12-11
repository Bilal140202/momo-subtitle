package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import java.io.File

/**
 * The Studio has to do two things a person can see: show the caption over the
 * video while it plays, and open a line for editing. Both are checked here
 * against a real run in the real database, and the two screens are captured as
 * PNGs so the CI run publishes what it actually looked like instead of a tick.
 */
class StudioTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theStudioShowsTheCaptionOverTheVideoAndOpensTheEditor() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "studio-project-$stamp"
        val runId = "studio-run-$stamp"
        val caption = "Caption on the video"

        // A real clip, so the player has something to open.
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val media = File(outDir, "studio-demo.mp4")
        InstrumentationRegistry.getInstrumentation().context.assets.open("sample.mp4").use { source ->
            media.outputStream().use { sink -> source.copyTo(sink) }
        }

        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "studio-demo.mp4",
                    mediaUri = android.net.Uri.fromFile(media).toString(),
                    mediaName = "studio-demo.mp4",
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
                    language = "auto",
                    chunkSeconds = 30,
                    status = "DONE",
                    stage = "Complete",
                    totalChunks = 1,
                    doneChunks = 1,
                    detectedLanguage = null,
                    errorMessage = null,
                    createdAt = stamp,
                    updatedAt = stamp
                )
            )
            db.segmentDao().insertAll(
                listOf(
                    SegmentEntity(
                        runId = runId,
                        seq = 0,
                        startMs = 0,
                        endMs = 3_000,
                        englishText = caption,
                        originalText = null,
                        sourceChunk = 0
                    )
                )
            )
        }

        compose.setContent {
            MomoSubtitleTheme {
                EditorScreen(runId = runId, onBack = {})
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Subtitle Studio").assertIsDisplayed()

        // The captions arrive from a Room flow on another thread, so wait for
        // them instead of assuming the first idle moment already has them.
        // Once over the video, once in the caption list.
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodesWithText(caption).fetchSemanticsNodes().size >= 2
        }
        val shown = compose.onAllNodesWithText(caption).fetchSemanticsNodes().size
        assertTrue("caption should appear over the video and in the list, found $shown", shown >= 2)

        capture(outDir, "studio.png")

        compose.onAllNodesWithTag("cue-row")[0].performClick()
        compose.onNodeWithText("Edit caption").assertIsDisplayed()
        compose.onNodeWithText("Start +0.5s").assertIsDisplayed()
        compose.onNodeWithText("Delete").assertIsDisplayed()

        capture(outDir, "studio-edit.png")
    }

    /**
     * Saves the current screen so the emulator job can publish it as evidence.
     * A real device screenshot, not a Compose node capture: the player is a
     * SurfaceView, which Compose cannot draw into a bitmap.
     */
    private fun capture(dir: File, name: String) {
        // Let the window settle: a screenshot taken the instant an assertion
        // passes can still show the previous frame (it caught the empty state
        // once, after the caption had already been asserted).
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
