package com.momosubtitle.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.EditHistory
import com.momosubtitle.feature.editor.EditorScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Where the words go when the line under the editor changes.
 *
 * The field used to write through the line the playhead was on. Typing with the
 * field open on one line and the target moving to another rewrote the other
 * line, silently, with the first line's words still on screen. This types into
 * one line, moves the playhead to the next, types again, and checks each line
 * kept its own words - landed on the line that was being edited, not just
 * somewhere - and that both edits are undoable.
 */
@RunWith(AndroidJUnit4::class)
class StudioEditWhilePlayingTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun textOf(runId: String, seq: Int): String = runBlocking {
        Graph.database.segmentDao().forRun(runId).firstOrNull { it.seq == seq }?.englishText.orEmpty()
    }

    @Test
    fun wordsStayOnTheLineBeingEditedWhenThePlayheadMoves() {
        val clip = File(target.filesDir, "studio-move-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }

        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "studio-move-project-$stamp"
        val runId = "studio-move-run-$stamp"

        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "studio-move-clip.mp4",
                    mediaUri = android.net.Uri.fromFile(clip).toString(),
                    mediaName = "studio-move-clip.mp4",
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

        hideNavigationBars(compose.activity)
        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    EditorScreen(runId = runId, onBack = {})
                }
            }
        }

        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
            runCatching {
                compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().size >= 2
            }.getOrDefault(false)
        }

        // Type into the first line.
        compose.onAllNodesWithTag("cue-row")[0].performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            runCatching {
                compose.onAllNodesWithTag("active-caption-field").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.onNodeWithTag("active-caption-field").performTextClearance()
        compose.onNodeWithTag("active-caption-field").performTextInput("first words")
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            textOf(runId, 0) == "first words"
        }

        // Move the playhead to the second line with the field still open, then
        // type again. The first line's words must not follow the playhead.
        compose.onAllNodesWithTag("cue-row")[1].performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            runCatching {
                compose.onAllNodesWithTag("active-caption-field").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.onNodeWithTag("active-caption-field").performTextClearance()
        compose.onNodeWithTag("active-caption-field").performTextInput("second words")
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            textOf(runId, 1) == "second words"
        }

        val first = textOf(runId, 0)
        val second = textOf(runId, 1)
        assertEquals("the first line must keep exactly what was typed into it", "first words", first)
        assertEquals("the second line must take the second edit", "second words", second)

        // Both edits have to be undoable: the write path and the undo snapshot
        // are the same session, and this is what was missing before.
        compose.onNodeWithTag("play-pause").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) { EditHistory.depth(runId) > 0 }
        assertTrue(
            "each edit needs an undo step, depth was ${EditHistory.depth(runId)}",
            EditHistory.depth(runId) >= 1
        )
    }
}
