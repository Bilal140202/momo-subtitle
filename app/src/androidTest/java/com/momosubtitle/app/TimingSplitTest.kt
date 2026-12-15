package com.momosubtitle.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Cutting a line in two where the video is.
 *
 * The playhead is the only place a person knows a break belongs, so the test
 * plays the video for a moment and pauses, which is what a person does, rather
 * than setting a number the screen never shows. Then it checks the split landed
 * there, that the words were shared out rather than copied, and that one Undo
 * puts the line back the way it was.
 */
@RunWith(AndroidJUnit4::class)
class TimingSplitTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    private val line = "So the first thing I want to ask about is the winter launch"

    @Test
    fun aLineIsCutWhereTheVideoIsAndUndoPutsItBack() {
        val clip = File(target.filesDir, "split-clip.mp4")
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open("sample.mp4").use { s ->
                clip.outputStream().use { s.copyTo(it) }
            }
        }
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "split-project-$stamp"
        val runId = "split-run-$stamp"
        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "split-clip.mp4",
                    mediaUri = Uri.fromFile(clip).toString(),
                    mediaName = "split-clip.mp4",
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
                        runId = runId, seq = 0, startMs = 0, endMs = 3_000,
                        englishText = line, originalText = null, sourceChunk = 0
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
                compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }

        // Play for a moment and pause: the playhead is now somewhere inside the
        // line, which is exactly how a person decides where the cut belongs.
        // Touch the line first. Tapping it seeks, which is what readies the
        // player; pressing play on a player that has never been positioned did
        // not move the playhead in this harness even after twenty seconds.
        compose.onAllNodesWithTag("cue-row")[0].performClick()
        Thread.sleep(700)

        // Play, and wait for the playhead to leave zero before waiting for the
        // split: a cold emulator needs a while to put the first frames up, and
        // pressing play again while it is still starting would pause it.
        compose.onNodeWithTag("play-pause").assertIsDisplayed()
        compose.onNodeWithTag("play-pause").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(60_000L)) { playheadSeconds() > 0 }
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
            runCatching {
                compose.onNodeWithTag("split-line").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        // The transport has to be on screen, not merely present: a clipped play
        // button swallows the touch and the failure then looks like a player
        // that will not start.
        compose.onNodeWithTag("play-pause").assertIsDisplayed()
        compose.onNodeWithTag("play-pause").performClick()
        Thread.sleep(400)
        capture("studio-split-before.png")

        compose.onNodeWithTag("split-line").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runBlocking { Graph.database.segmentDao().forRun(runId) }.size == 2
        }

        val after = runBlocking { Graph.database.segmentDao().forRun(runId) }
        val first = after[0]
        val second = after[1]
        assertTrue("the cut is not at the very start", first.endMs > first.startMs)
        assertEquals("the two halves meet", first.endMs, second.startMs)
        assertEquals("the second half ends where the line did", 3_000L, second.endMs)
        assertEquals("the words are shared out, not copied", line, "${first.englishText} ${second.englishText}")
        assertTrue("the first half has words", first.englishText.isNotBlank())
        assertTrue("the second half has words", second.englishText.isNotBlank())

        // The field has to follow the line, not the sentence the line used to
        // be. After a split the playhead sits at the new boundary, so the second
        // half is the line under it and the field must hold the second half -
        // and the parent sentence must be gone from the screen entirely, because
        // typing into a field still holding it would rewrite both halves.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runCatching {
                compose.onNodeWithTag("active-caption-field")
                    .assertTextContains(second.englishText, substring = true)
                true
            }.getOrDefault(false)
        }
        assertEquals(
            "the parent sentence is nowhere on the screen",
            0,
            compose.onAllNodesWithText(line, substring = true).fetchSemanticsNodes()
                .count { node -> node.config[SemanticsProperties.Text].any { it.text == line } }
        )

        // Selecting the first half shows the first half's own words, and the
        // selected row is scrolled into view rather than left behind the card.
        compose.onAllNodesWithTag("cue-row")[0].performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runCatching {
                compose.onNodeWithTag("active-caption-field")
                    .assertTextContains(first.englishText, substring = true)
                true
            }.getOrDefault(false)
        }
        // The row being edited has to be on screen, not just selected.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runCatching {
                compose.onAllNodesWithText(first.englishText, substring = true)
                    .fetchSemanticsNodes()
                    .any { node -> node.boundsInRoot.height > 0f }
                true
            }.getOrDefault(false)
        }
        compose.onAllNodesWithTag("cue-row")[0].assertIsDisplayed()
        Thread.sleep(400)

        Thread.sleep(600)
        capture("studio-split-after.png")

        compose.onNodeWithTag("undo").performClick()
        // Wait for the line to be whole again, not merely for the extra row to
        // be gone: undo applies its steps one at a time, so the row count drops
        // before the times and the words are put back, and reading at that
        // moment catches a half-undone line.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            val now = runBlocking { Graph.database.segmentDao().forRun(runId) }
            now.size == 1 && now.single().endMs == 3_000L && now.single().englishText == line
        }
        val restored = runBlocking { Graph.database.segmentDao().forRun(runId) }.single()
        assertEquals("the original words come back", line, restored.englishText)
        assertEquals("the original start comes back", 0L, restored.startMs)
        assertEquals("the original end comes back", 3_000L, restored.endMs)
    }


    /**
     * The break follows the words, not the clock.
     *
     * Same line length, same playhead position as the other test, but this line
     * has a comma a little before the playhead. A proportional cut would land
     * mid-phrase; the comma is where a person would have written the break, so
     * the first half has to end with it.
     */
    @Test
    fun theBreakPrefersTheCommaNearThePlayhead() {
        val clip = File(target.filesDir, "split-clip-2.mp4")
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open("sample.mp4").use { s ->
                clip.outputStream().use { s.copyTo(it) }
            }
        }
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "split-comma-project-$stamp"
        val runId = "split-comma-run-$stamp"
        val punctuated = "So the first thing, I want to ask about the winter launch"
        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "split-clip-2.mp4",
                    mediaUri = Uri.fromFile(clip).toString(),
                    mediaName = "split-clip-2.mp4",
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
                        runId = runId, seq = 0, startMs = 0, endMs = 3_000,
                        englishText = punctuated, originalText = null, sourceChunk = 0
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
                compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }

        // Same as the other test: tap the line so the player is positioned, then
        // stop at about one second in, which is where the comma sits, so the
        // punctuation rule is the one under test.
        compose.onAllNodesWithTag("cue-row")[0].performClick()
        Thread.sleep(700)
        // The transport has to be on screen, not merely present: a clipped play
        // button swallows the touch and the failure then looks like a player
        // that will not start.
        compose.onNodeWithTag("play-pause").assertIsDisplayed()
        compose.onNodeWithTag("play-pause").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(20_000L)) {
            runCatching {
                compose.onAllNodesWithText("0:01", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        // The transport has to be on screen, not merely present: a clipped play
        // button swallows the touch and the failure then looks like a player
        // that will not start.
        compose.onNodeWithTag("play-pause").assertIsDisplayed()
        compose.onNodeWithTag("play-pause").performClick()
        Thread.sleep(400)

        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runCatching {
                compose.onNodeWithTag("split-line").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        compose.onNodeWithTag("split-line").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runBlocking { Graph.database.segmentDao().forRun(runId) }.size == 2
        }

        val after = runBlocking { Graph.database.segmentDao().forRun(runId) }
        val first = after[0]
        val second = after[1]
        assertEquals("the two halves meet", first.endMs, second.startMs)
        assertEquals("the words are shared out", punctuated, "${first.englishText} ${second.englishText}")
        assertTrue(
            "the break lands after the comma, not mid-phrase: '${first.englishText}'",
            first.englishText.trimEnd().endsWith(",")
        )
        assertEquals("the second half starts with the words after the comma", "I", second.englishText.split(" ").first())
    }


    /** The playhead as whole seconds, read from its own on-screen text. */
    private fun playheadSeconds(): Int = runCatching {
        val text = compose.onNodeWithTag("playhead").fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString(" ") { it.text }
        text.substringAfter(':').trim().toIntOrNull() ?: 0
    }.getOrDefault(0)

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
