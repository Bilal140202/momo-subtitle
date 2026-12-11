package com.momosubtitle.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/**
 * The Studio has to do two things a person can see: show the caption over the
 * video while it plays, and open a line for editing. Both are checked here
 * against a real run in the real database.
 */
class StudioTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theStudioShowsTheCaptionOverTheVideoAndOpensTheEditor() {
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "studio-project-$stamp"
        val runId = "studio-run-$stamp"
        val caption = "Caption on the video"

        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "demo.mp4",
                    mediaUri = "file:///sdcard/nothing-here.mp4",
                    mediaName = "demo.mp4",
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

        // Once over the video, once in the caption list.
        val shown = compose.onAllNodesWithText(caption).fetchSemanticsNodes().size
        assertTrue("caption should appear over the video and in the list, found $shown", shown >= 2)

        compose.onAllNodesWithTag("cue-row")[0].performClick()
        compose.onNodeWithText("Edit caption").assertIsDisplayed()
        compose.onNodeWithText("Start +0.5s").assertIsDisplayed()
        compose.onNodeWithText("Delete").assertIsDisplayed()
    }
}
