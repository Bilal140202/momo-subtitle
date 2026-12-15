package com.momosubtitle.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The Studio's dispose path, on the JVM.
 *
 * This answers one question: when the editor screen goes away, does anything of
 * ours still hold the player and write state into the composition that is being
 * disposed? That is the bug that crashed the device suite at teardown - a
 * slot-table ArrayIndexOutOfBoundsException with no frame of ours in the stack,
 * because the listener was still attached when Compose walked the composition
 * apart. The fix removes the listener in a finally, and this test disposes the
 * screen and watches for the crash.
 *
 * What it does not prove, and must never be read as proving: that the studio
 * renders, that a frame reaches the screen, or that video decodes. There is no
 * device here and no decoder, and the player never advances. Those come from the
 * device run, and only from the device run.
 *
 * And measured, not assumed: this test passes with the fix reverted as well. On
 * the JVM the player never changes state, so the listener that caused the crash
 * is never called and the crash cannot happen either way. Green here means the
 * screen composes and disposes without throwing; it does not mean the teardown
 * bug is fixed. A version that can tell the two apart needs a player that
 * reports a state change when it is released, which means the editor taking its
 * player as a parameter - started, not finished.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StudioDisposeJvmTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun seed(): String {
        val stamp = System.currentTimeMillis()
        val projectId = "jvm-project-$stamp"
        val runId = "jvm-run-$stamp"
        val clip = File(Graph.appContext.filesDir, "jvm-clip.mp4")
        runBlocking {
            Graph.database.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "jvm-clip.mp4",
                    mediaUri = android.net.Uri.fromFile(clip).toString(),
                    mediaName = "jvm-clip.mp4",
                    durationSec = 4.0,
                    createdAt = stamp
                )
            )
            Graph.database.runDao().insert(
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
            Graph.database.segmentDao().insertAll(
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
        return runId
    }

    /** Composes the editor and takes it away again; the dispose is the test. */
    private fun composeThenDispose(runId: String, interact: Boolean) {
        var showing by mutableStateOf(true)
        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    if (showing) {
                        EditorScreen(runId = runId, onBack = {})
                    }
                }
            }
        }

        compose.waitUntil(timeoutMillis = 30_000L) {
            runCatching {
                compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().size >= 2
            }.getOrDefault(false)
        }

        if (interact) {
            // The same two gestures the device test makes before it leaves: pick a
            // line, then type into the field that follows the playhead.
            compose.onAllNodesWithTag("cue-row")[1].performClick()
            compose.waitForIdle()
            runCatching {
                compose.onNodeWithTag("active-caption-field").performTextInput("typed on the jvm")
            }
            compose.waitForIdle()
        }

        // Take the screen away while the composition is live. Anything still
        // listening to the player writes into a dying composition here.
        compose.runOnIdle { showing = false }
        compose.waitForIdle()

        val left = runCatching {
            compose.onAllNodesWithTag("cue-row").fetchSemanticsNodes().size
        }.getOrDefault(0)
        assertTrue("the editor is gone once the composition is disposed (rows left: $left)", left == 0)
    }

    @Test
    fun theEditorComposesAndDisposesWithoutCrashing() {
        composeThenDispose(seed(), interact = false)
    }

    @Test
    fun theEditorDisposesCleanlyAfterAnEdit() {
        composeThenDispose(seed(), interact = true)
    }
}
