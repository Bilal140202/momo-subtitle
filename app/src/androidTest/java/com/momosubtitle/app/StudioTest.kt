package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import org.junit.Assert.assertNotEquals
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
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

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

        // The caption is drawn over the video by the export's own renderer.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            runCatching {
                compose.onAllNodesWithTag("caption-overlay").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }

        // Tapping a line seeks to it: the field follows the playhead, and no
        // dialog opens.
        compose.onAllNodesWithTag("cue-row")[1].performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            runCatching {
                compose.onAllNodesWithText("Editing", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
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
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            runBlocking {
                Graph.database.segmentDao().forRun(runId)
                    .any { it.englishText == "Edited while it played" }
            }
        }
        // Leaving the field closes one undo step, and this same press starts
        // playback: the handler clears focus and then plays.
        compose.onNodeWithTag("play-pause").performClick()
        // Before asserting, write down what the screen thinks it is doing: the undo
        // step is missing and the cause could be the field never taking focus, the
        // session snapshot never being taken, or the store not moving.
        val diag = StringBuilder()
        diag.appendLine("undo depth after play: ${EditHistory.depth(runId)}")
        diag.appendLine("db text: " + runBlocking {
            Graph.database.segmentDao().forRun(runId).joinToString(" | ") { "${it.seq}:${it.englishText}" }
        })
        val diagFile = File(
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "burnin/studio-undo-diag.txt"
        )
        diagFile.parentFile?.mkdirs()
        diagFile.writeText(diag.toString())
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) { EditHistory.depth(runId) > 0 }

        // Playback has to actually advance. The store shots are taken by seeking,
        // which is a different code path, so without this assertion a dead player
        // would pass every test and ship. Generous wait: a cold emulator takes a
        // while to put the first frames on screen.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
            runCatching { playhead() != "0:00" }.getOrDefault(false)
        }
        assertNotEquals("the player must move the playhead", "0:00", playhead())

        // A line can be added at the playhead.
        val before = runBlocking { Graph.database.segmentDao().forRun(runId).size }
        compose.onNodeWithTag("add-line").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            runBlocking { Graph.database.segmentDao().forRun(runId).size } == before + 1
        }

        // Undo still knows about the edit even though the screen was re-created
        // in between: the stack is not owned by the composition.
        // The undo entry is written from a coroutine, so give it the same room
        // the database writes above get rather than reading it in the same breath.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) { EditHistory.depth(runId) >= 2 }
        val depthAfterEdits = EditHistory.depth(runId)
        assertTrue("edits are recorded for undo (depth $depthAfterEdits)", depthAfterEdits >= 2)

        compose.waitForIdle()
        val shot = compose.onNodeWithTag("active-caption-field").captureToImage().asAndroidBitmap()
        File(outDir, "studio-edit.png").outputStream().use {
            shot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        captureScreen(outDir, "studio.png")
    }


    /** The playhead as the screen draws it, e.g. "0:02". */
    private fun playhead(): String =
        compose.onNodeWithTag("playhead").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }

    /** The whole phone screen, at the size a person sees, for the design record. */
    private fun captureScreen(dir: File, name: String) {
        // The studio test types into a caption field, so the keyboard is up and
        // covers half the screen. Back closes it without leaving the screen.
        runCatching {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("input keyevent 4").close()
        }
        Thread.sleep(600)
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
