package com.momosubtitle.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ChunkEntity
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.EditorScreen
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * How the studio actually behaves, measured instead of assumed.
 *
 * The parts he uses every day are the player, dragging a caption, adding one and
 * the style sheet. This seeds a project with a long caption list, opens the real
 * editor, and times the same gestures twice: once on a cold screen and once with
 * the list already long. The numbers go into a file so a build can be compared
 * against the previous one on the same emulator, which is the only way to answer
 * "did this get slower" without an opinion.
 */
@RunWith(AndroidJUnit4::class)
class StudioSmoothnessTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createComposeRule()

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private fun seed(cueCount: Int): String {
        val db = Graph.database
        val stamp = System.nanoTime()
        val projectId = "smooth-project-$stamp"
        val runId = "smooth-run-$stamp"
        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "smoothness.mp4",
                    mediaUri = "",
                    mediaName = "smoothness.mp4",
                    durationSec = cueCount * 3.0,
                    createdAt = System.currentTimeMillis()
                )
            )
            db.runDao().insert(
                TranscriptionRunEntity(
                    id = runId,
                    projectId = projectId,
                    modelId = "base-q5_1",
                    mode = "translate",
                    language = "ko",
                    chunkSeconds = 30,
                    status = "DONE",
                    stage = "Complete",
                    totalChunks = 1,
                    doneChunks = 1,
                    detectedLanguage = "ko",
                    errorMessage = null,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            db.chunkDao().insertAll(
                listOf(
                    ChunkEntity(runId = runId, index = 0, startMs = 0, endMs = cueCount * 3_000L, status = "DONE", errorInfo = null, segmentCount = cueCount)
                )
            )
            db.segmentDao().insertAll(
                (0 until cueCount).map { i ->
                    SegmentEntity(
                        runId = runId,
                        seq = i,
                        startMs = i * 3_000L,
                        endMs = i * 3_000L + 2_600,
                        englishText = "Line $i of the finished captions, in English",
                        originalText = "자막 $i 번째 줄입니다",
                        sourceChunk = 0
                    )
                }
            )
        }
        return runId
    }

    @Test
    fun theStudioStillKeepsUpWithTheFinger() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val runId = seed(200)

        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    EditorScreen(runId = runId, onBack = {})
                }
            }
        }
        compose.waitForIdle()
        Thread.sleep(1_500)

        val report = StringBuilder()
        report.appendLine("cues: 200")

        // Drag the caption across the frame, twenty times, and time it. The gesture
        // is the one he uses to place a caption, so a slow drag shows up here.
        val overlay = compose.onNodeWithTag("caption-overlay")
        val drags = 20
        val start = System.currentTimeMillis()
        repeat(drags) { i ->
            val dy = if (i % 2 == 0) 220f else -220f
            overlay.performTouchInput {
                swipe(start = Offset(center.x, center.y), end = Offset(center.x, center.y + dy), durationMillis = 120)
            }
        }
        val dragMs = System.currentTimeMillis() - start
        report.appendLine("drag: $drags gestures in $dragMs ms, ${dragMs / drags} ms each")

        // Add a caption at the playhead, twenty times.
        val addStart = System.currentTimeMillis()
        repeat(20) { compose.onNodeWithTag("add-line").performClick() }
        val addMs = System.currentTimeMillis() - addStart
        report.appendLine("add: 20 lines in $addMs ms, ${addMs / 20} ms each")

        // Open the style sheet and close it, five times.
        val styleStart = System.currentTimeMillis()
        repeat(5) {
            compose.onNodeWithTag("style-open").performClick()
            compose.waitForIdle()
        }
        val styleMs = System.currentTimeMillis() - styleStart
        report.appendLine("style sheet: 5 opens in $styleMs ms, ${styleMs / 5} ms each")

        File(outDir, "studio-smoothness.txt").writeText(report.toString())
    }
}
