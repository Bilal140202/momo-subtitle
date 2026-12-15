package com.momosubtitle.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
 * Joining two lines back together.
 *
 * The cleanup after a split, and the fix for a line that was cut in two when it
 * should not have been. The merged line keeps the first line's start and takes
 * the second line's end, so nothing shifts on the timeline, and one Undo puts
 * both lines back with their own words and times.
 */
@RunWith(AndroidJUnit4::class)
class TimingMergeTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    private val first = "So the first thing I"
    private val second = "want to ask about is the winter launch"

    @Test
    fun twoLinesJoinAndUndoPutsThemBack() {
        val clip = File(target.filesDir, "merge-clip.mp4")
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open("sample.mp4").use { s ->
                clip.outputStream().use { s.copyTo(it) }
            }
        }
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "merge-project-$stamp"
        val runId = "merge-run-$stamp"
        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "merge-clip.mp4",
                    mediaUri = Uri.fromFile(clip).toString(),
                    mediaName = "merge-clip.mp4",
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
                        englishText = first, originalText = null, sourceChunk = 0
                    ),
                    SegmentEntity(
                        runId = runId, seq = 1, startMs = 1_000, endMs = 3_000,
                        englishText = second, originalText = null, sourceChunk = 0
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

        // Point the editor at the first line by tapping it, then merge.
        compose.onAllNodesWithTag("cue-row")[0].performClick()
        Thread.sleep(600)
        compose.onNodeWithTag("merge-next").assertIsEnabled()
        Thread.sleep(400)
        capture("studio-merge-before.png")

        compose.onNodeWithTag("merge-next").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runBlocking { Graph.database.segmentDao().forRun(runId) }.size == 1
        }

        val merged = runBlocking { Graph.database.segmentDao().forRun(runId) }.single()
        assertEquals("the words join with one space", "$first $second", merged.englishText)
        assertEquals("the merged line keeps the first start", 0L, merged.startMs)
        assertEquals("and takes the second line's end", 3_000L, merged.endMs)

        // The screen has to show one row before the frame is shot. The first
        // run of this test passed on the database and photographed a screen
        // that still had two rows in it, which is exactly the gap between a
        // feature that works and a screen that shows it working.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runCatching {
                compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().size == 1
            }.getOrDefault(false)
        }
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runCatching {
                compose.onAllNodesWithText(second, substring = true).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        Thread.sleep(600)
        capture("studio-merge-after.png")

        compose.onNodeWithTag("undo").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            val now = runBlocking { Graph.database.segmentDao().forRun(runId) }
            now.size == 2 &&
                now.any { it.englishText == first && it.startMs == 0L && it.endMs == 1_000L } &&
                now.any { it.englishText == second && it.startMs == 1_000L && it.endMs == 3_000L }
        }
        val back = runBlocking { Graph.database.segmentDao().forRun(runId) }
        assertTrue("both lines come back with their own times", back.size == 2)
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
