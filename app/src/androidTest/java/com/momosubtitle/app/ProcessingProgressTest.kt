package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ChunkEntity
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.processing.ProcessingScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * The processing card used to compute its four numbers in two places: the
 * percentage, the bar and the chunk pill came from the run row, and the
 * done/failed/pending line came from the chunk rows. This renders every stage
 * transition, asserts the four agree, and keeps the frame so a person can look
 * at what the number and the bar actually did.
 */
class ProcessingProgressTest {

    @get:Rule
    val compose = createComposeRule()

    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    private fun seed(
        status: String,
        total: Int,
        done: Int,
        failed: Int,
        extractFraction: Float,
        stage: String,
        linesDone: Int = 0,
        linesTotal: Int = 0,
        error: String? = null
    ): String {
        val db = Graph.database
        val stamp = System.nanoTime()
        val projectId = "progress-project-$stamp"
        val runId = "progress-run-$stamp"
        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "VID-20261212-WA0004.mp4",
                    mediaUri = "",
                    mediaName = "VID-20261212-WA0004.mp4",
                    durationSec = 300.0,
                    createdAt = System.currentTimeMillis()
                )
            )
            db.runDao().insert(
                TranscriptionRunEntity(
                    id = runId,
                    projectId = projectId,
                    modelId = "small-q5_1",
                    mode = "translate",
                    language = "auto",
                    chunkSeconds = 30,
                    status = status,
                    stage = stage,
                    totalChunks = total,
                    doneChunks = done,
                    detectedLanguage = "ja",
                    errorMessage = error,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                    failedChunks = failed,
                    progressFraction = extractFraction,
                    translatedSegments = linesDone,
                    totalSegments = linesTotal
                )
            )
            if (total > 0) {
                db.chunkDao().insertAll(
                    (0 until total).map { i ->
                        ChunkEntity(
                            runId = runId,
                            index = i,
                            startMs = i * 30_000L,
                            endMs = (i + 1) * 30_000L,
                            status = when {
                                i < done -> "DONE"
                                i < done + failed -> "FAILED"
                                else -> "PENDING"
                            },
                            errorInfo = if (i in done until done + failed) "decoder timed out" else null,
                            segmentCount = if (i < done) 4 else 0
                        )
                    }
                )
            }
        }
        return runId
    }

    private fun render(runId: String, frame: String, expect: List<String>) {
        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ProcessingScreen(runId = runId, onBack = {}, onOpenStudio = {}, onExport = {})
                }
            }
        }
        compose.waitUntil(timeoutMillis = 20_000) {
            runCatching {
                compose.onAllNodesWithText(expect.first()).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        // Substring, and "at least one": a short label like "3/5" can legitimately
        // appear more than once on the card, and the assertion is that the screen
        // shows it, not that it shows it exactly once.
        expect.forEach { wanted ->
            val found = compose.onAllNodesWithText(wanted, substring = true).fetchSemanticsNodes()
            assertTrue("\"$wanted\" should be on the progress card", found.isNotEmpty())
        }
        capture(frame)
    }

    @Test
    fun extractingShowsTheExtractorsOwnProgress() {
        val runId = seed("EXTRACTING", 0, 0, 0, 0.4f, "Extracting audio - 40%")
        render(runId, "progress-extract.png", listOf("40%", "audio"))
    }

    @Test
    fun zeroChunksDrawsAnEmptyTrackAndNoDot() {
        // The exact state in his screenshot: five chunks, none finished yet.
        val runId = seed("TRANSCRIBING", 5, 0, 0, 1f, "Whisper 0/5 chunks")
        render(
            runId,
            "progress-zero.png",
            listOf("0%", "0/5", "0 done \u00b7 0 failed \u00b7 5 to go")
        )
    }

    @Test
    fun firstChunkMovesAllFour() {
        val runId = seed("TRANSCRIBING", 5, 1, 0, 1f, "Whisper 1/5 chunks")
        render(
            runId,
            "progress-first-chunk.png",
            listOf("20%", "1/5", "Part 1 of 5", "1 done \u00b7 0 failed \u00b7 4 to go")
        )
    }

    @Test
    fun midTranscribeAgreesAcrossAllFour() {
        val runId = seed("TRANSCRIBING", 5, 3, 0, 1f, "Whisper 3/5 chunks")
        render(
            runId,
            "progress-mid.png",
            listOf("60%", "3/5", "Part 3 of 5", "3 done \u00b7 0 failed \u00b7 2 to go")
        )
    }

    @Test
    fun aFailedChunkIsCountedOnceAndThePercentStaysHonest() {
        val runId = seed("TRANSCRIBING", 5, 3, 1, 1f, "Whisper 3/5 chunks")
        render(
            runId,
            "progress-failed-chunk.png",
            listOf("60%", "3/5", "3 done \u00b7 1 failed \u00b7 1 to go")
        )
    }

    @Test
    fun buildStageShowsAFullBar() {
        val runId = seed("BUILDING", 5, 5, 0, 1f, "Rebuilding subtitle order")
        render(runId, "progress-build.png", listOf("100%", "5/5", "5 done \u00b7 0 failed \u00b7 0 to go"))
    }

    @Test
    fun theTranslateStageCountsLinesNotChunks() {
        val runId = seed("TRANSLATING", 5, 5, 0, 1f, "Translating to Hindi - 24 of 49", 24, 49)
        render(
            runId,
            "progress-translate.png",
            listOf("49%", "24/49 lines", "Translating line 24 of 49")
        )
    }

    @Test
    fun aFinishedRunSaysWhatToDoNext() {
        val runId = seed("DONE", 5, 5, 0, 1f, "Complete - 49 captions", 49, 49)
        render(
            runId,
            "progress-done.png",
            listOf("100%", "Open studio")
        )
    }

    @Test
    fun aStoppedRunNamesTheReasonAndTheFix() {
        val runId = seed(
            "FAILED", 5, 0, 0, 0f, "Loading small-q5_1",
            0, 0,
            error = "Model small-q5_1 is not installed - download it in the Models tab first"
        )
        render(
            runId,
            "progress-failed.png",
            listOf(
                "Stopped",
                "The speech model is not on this phone yet. Download it once and this run can carry on.",
                "Open the models"
            )
        )
    }

    private fun capture(name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(700)
        // A screenshot is evidence, not an assertion: if the harness cannot take
        // one it must not take the process down with it. Asking for uiAutomation
        // twice in a run has thrown "UiAutomationService ... already registered".
        val bitmap = runCatching {
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        }.getOrNull()
        if (bitmap == null) {
            File(outDir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(outDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
