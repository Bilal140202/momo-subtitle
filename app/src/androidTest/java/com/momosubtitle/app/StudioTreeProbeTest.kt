package com.momosubtitle.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.runner.RunWith
import java.io.File

/**
 * Writes what the editor actually composes into a file the CI job pulls back.
 *
 * The editor's caption rows do not appear in the test's semantics tree even
 * though the screen composes, and a timeout says nothing about why. This probe
 * always passes and records the tree, so the next change is made against
 * evidence instead of a guess. Delete it once the rows are proved.
 */
@RunWith(AndroidJUnit4::class)
class StudioTreeProbeTest {

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun writesTheEditorTreeToAFile() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "probe-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }

        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = "probe-project-$stamp"
        val runId = "probe-run-$stamp"

        runBlocking {
            db.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "probe-clip.mp4",
                    mediaUri = android.net.Uri.fromFile(clip).toString(),
                    mediaName = "probe-clip.mp4",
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
                        runId = runId, seq = 0, startMs = 0, endMs = 1_400,
                        englishText = "First line in Hindi", originalText = "最初の行", sourceChunk = 0
                    ),
                    SegmentEntity(
                        runId = runId, seq = 1, startMs = 1_400, endMs = 3_400,
                        englishText = "Second line in Hindi", originalText = "二番目の行", sourceChunk = 0
                    )
                )
            )
        }

        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    EditorScreen(runId = runId, onBack = {})
                }
            }
        }

        // Give the Room flow and the player real time, not just Compose idleness.
        compose.waitForIdle()
        Thread.sleep(6_000)
        compose.waitForIdle()
        Thread.sleep(4_000)
        compose.waitForIdle()

        val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString() }
            .getOrElse { "could not read the tree: $it" }
        File(outDir, "studio-tree.txt").writeText(tree)

        // The same rows read directly, so the file says whether the data was
        // there at all and the screen simply did not show it.
        val direct = runBlocking { db.segmentDao().forRun(runId) }
        File(outDir, "studio-db.txt").writeText(
            "segments in the database: ${direct.size}\n" +
                "seq ids: ${direct.map { it.seq }}\n"
        )
        assertTrue("the probe wrote its files", File(outDir, "studio-tree.txt").length() > 0)
    }
}
