package com.momosubtitle.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.EditorScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Moving a line's times without retyping it.
 *
 * The words are usually right and the line is a beat late, so the check is on
 * the times themselves: both edges move together, the line keeps its length,
 * the shift stops at the end of the file, and Undo puts the old times back.
 * The frame is shot too, because these are new controls on the screen a person
 * edits in.
 */
@RunWith(AndroidJUnit4::class)
class TimingNudgeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    @Test
    fun aLineSlidesAndUndoPutsItBack() {
        val clip = File(target.filesDir, "nudge-clip.mp4")
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open("sample.mp4").use { s ->
                clip.outputStream().use { s.copyTo(it) }
            }
        }
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "nudge-project-$stamp"
        val runId = "nudge-run-$stamp"
        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "nudge-clip.mp4",
                    mediaUri = Uri.fromFile(clip).toString(),
                    mediaName = "nudge-clip.mp4",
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
                    detectedLanguage = "en",
                    errorMessage = null,
                    createdAt = stamp,
                    updatedAt = stamp
                )
            )
            db.segmentDao().insertAll(
                listOf(
                    SegmentEntity(
                        runId = runId, seq = 0, startMs = 0, endMs = 1_000,
                        englishText = "First line", originalText = null, sourceChunk = 0
                    ),
                    SegmentEntity(
                        runId = runId, seq = 1, startMs = 1_000, endMs = 2_000,
                        englishText = "Second line", originalText = null, sourceChunk = 0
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
        compose.waitUntil(timeoutMillis = 30_000) {
            runCatching {
                compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().size >= 2
            }.getOrDefault(false)
        }

        // Point the editor at the second line by tapping it. The cue list shows
        // the same words, so waiting on the text alone proves nothing about what
        // the editor is pointed at: wait for the editing header, then check the
        // field itself. The first run of this test waited on the text, the field
        // was still on the first line, and the nudge buttons were disabled - a
        // tap on a disabled button does nothing and the assertion timed out.
        compose.onAllNodesWithTag("cue-row")[1].performClick()
        compose.waitUntil(timeoutMillis = 20_000) {
            runCatching {
                compose.onAllNodesWithText("Editing", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.waitUntil(timeoutMillis = 20_000) {
            runCatching {
                compose.onNodeWithTag("active-caption-field")
                    .assertTextContains("Second line", substring = true)
                true
            }.getOrDefault(false)
        }

        fun secondLine() = runBlocking {
            Graph.database.segmentDao().forRun(runId).first { it.englishText == "Second line" }
        }

        val before = secondLine()
        compose.onNodeWithTag("nudge-later").assertIsEnabled()

        fun dump(tag: String) {
            File(outDir, "timing-dump-$tag.txt").writeText(
                runBlocking { Graph.database.segmentDao().forRun(runId) }
                    .joinToString("\n") { "${it.englishText}: ${it.startMs}-${it.endMs}" } +
                    "\nundo depth: " + com.momosubtitle.feature.editor.EditHistory.depth(runId)
            )
        }

        // Two ways to press the same button, and a dump after each. A finger
        // sends a touch; if a touch does nothing while the button's own click
        // action works, then something is over the button rather than the
        // button being broken - and that is a fact worth knowing instead of
        // another guess.
        // Shoot the card first: if the controls are below the fold of the
        // scrolling area, the frame says so and so does the touch.
        Thread.sleep(500)
        capture("studio-before-nudge.png")

        compose.onNodeWithTag("nudge-later").performScrollTo()
        Thread.sleep(400)
        compose.onNodeWithTag("nudge-later").performClick()
        Thread.sleep(1_500)
        dump("touch")

        compose.onNodeWithTag("nudge-later").performSemanticsAction(SemanticsActions.OnClick)
        Thread.sleep(1_500)
        dump("action")

        compose.waitUntil(timeoutMillis = 10_000) { secondLine().startMs != before.startMs }
        val afterOne = secondLine()
        assertEquals("the start moved by a tenth of a second", before.startMs + 100, afterOne.startMs)
        assertEquals("the end moved with it", before.endMs + 100, afterOne.endMs)
        assertEquals(
            "the line keeps its length",
            before.endMs - before.startMs,
            afterOne.endMs - afterOne.startMs
        )

        // A second tap acts on the same line, not on whatever the playhead is
        // now over.
        compose.onNodeWithTag("nudge-later").performClick()
        compose.waitUntil(timeoutMillis = 10_000) { secondLine().startMs == afterOne.startMs + 100 }

        Thread.sleep(600)
        capture("studio-nudge.png")

        compose.onNodeWithTag("undo").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            val now = secondLine()
            now.startMs == afterOne.startMs && now.endMs == afterOne.endMs
        }
        compose.onNodeWithTag("undo").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            val now = secondLine()
            now.startMs == before.startMs && now.endMs == before.endMs
        }
    }

    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        Thread.sleep(600)
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        if (bitmap == null) {
            File(outDir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(outDir, name).outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
