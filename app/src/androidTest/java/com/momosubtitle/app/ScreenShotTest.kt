package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.imports.ImportScreen
import com.momosubtitle.feature.processing.ProcessingScreen
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Captures the two screens that have no interactive test of their own, so the
 * CI run publishes what they actually look like instead of a green tick.
 * Import is the empty state a stranger meets; Processing is a finished run.
 */
class ScreenShotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theImportScreenIsCaptured() {
        val outDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "burnin"
        ).apply { mkdirs() }

        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ImportScreen(onStarted = {}, onBack = {})
                }
            }
        }
        // Wait for the composition to attach before asserting: on a slow
        // emulator the first frame can arrive after waitForIdle returns, and
        // asserting into an empty hierarchy reports "no compose hierarchies"
        // instead of the thing being tested.
        compose.waitUntil(timeoutMillis = 20_000) {
            runCatching {
                compose.onAllNodesWithText("Choose audio or video")
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.onNodeWithText("Choose audio or video").assertIsDisplayed()
        capture(outDir, "import.png")
    }

    @Test
    fun theProcessingScreenIsCaptured() {
        val outDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "burnin"
        ).apply { mkdirs() }
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "processing-project-$stamp"
        val runId = "processing-run-$stamp"

        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "interview-2026-12-11.mp4",
                    mediaUri = "",
                    mediaName = "interview-2026-12-11.mp4",
                    durationSec = 3_842.0,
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
                    totalChunks = 128,
                    doneChunks = 128,
                    detectedLanguage = "ko",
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
                        endMs = 2_800,
                        englishText = "So the first thing I want to ask about is the winter launch.",
                        originalText = "겨울 출시에 대해 먼저 여쭤보고 싶습니다.",
                        sourceChunk = 0
                    ),
                    SegmentEntity(
                        runId = runId,
                        seq = 1,
                        startMs = 2_800,
                        endMs = 6_100,
                        englishText = "We moved it twice and the team still shipped on time.",
                        originalText = "두 번 미뤘는데도 팀은 제때 출시했습니다.",
                        sourceChunk = 0
                    ),
                    SegmentEntity(
                        runId = runId,
                        seq = 2,
                        startMs = 6_100,
                        endMs = 9_400,
                        englishText = "Nobody outside the room knew how close it was.",
                        originalText = "방 밖에서는 얼마나 아슬아슬했는지 아무도 몰랐습니다.",
                        sourceChunk = 0
                    )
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
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodesWithText("Open studio")
                .fetchSemanticsNodes().isNotEmpty()
        }
        capture(outDir, "processing.png")
    }

    private fun capture(dir: File, name: String) {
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
