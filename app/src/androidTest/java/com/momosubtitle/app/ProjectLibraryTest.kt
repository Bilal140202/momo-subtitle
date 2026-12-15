package com.momosubtitle.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.home.HomeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The library's own two verbs: rename a project and delete one.
 *
 * Both go through the card menu, and both are checked twice - once on the
 * screen, once in the database - because a menu item that only closes the menu
 * looks identical in a screenshot to one that worked. The delete also proves
 * the cascade: the run row goes with the project, so the counts on Home and the
 * "finished" figure cannot drift away from what the library holds.
 */
@RunWith(AndroidJUnit4::class)
class ProjectLibraryTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    private fun clipOnDisk(): File {
        val clip = File(target.filesDir, "Library Phone.mp4")
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open("demo-scam-call.mp4").use { source ->
                clip.outputStream().use { sink -> source.copyTo(sink) }
            }
        }
        return clip
    }

    private fun seed(id: String, name: String, clip: File) = runBlocking {
        val stamp = System.currentTimeMillis()
        Graph.database.projectDao().insert(
            ProjectEntity(
                id = id,
                name = name,
                mediaUri = Uri.fromFile(clip).toString(),
                mediaName = name,
                durationSec = 30.0,
                createdAt = stamp
            )
        )
        Graph.database.runDao().insert(
            TranscriptionRunEntity(
                id = "$id-run",
                projectId = id,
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
    }

    private fun showHome() {
        hideNavigationBars(compose.activity)
        compose.setContent {
            MomoSubtitleTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize().systemBarsPadding()
                ) {
                    HomeScreen(onStartProject = {}, onOpenRun = {})
                }
            }
        }
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(60_000L)) {
            compose.onAllNodesWithContentDescription("Poster frame from the video")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * The two frames a person deciding whether to trust the button sees: the
     * menu, and the sentence that says what happens to their video.
     */
    @Test
    fun theMenuAndTheConfirmationReadClearly() {
        runBlocking { Graph.database.clearAllTables() }
        seed("library-frame", "Narrow Phone.mp4", clipOnDisk())
        showHome()

        compose.onNodeWithTag("project-menu").performClick()
        // Wait for the menu to be on screen before shooting. The first attempt
        // slept and photographed, and the frame came out with the menu still
        // closed - the animation had not started. Waiting on the node is the
        // difference between a picture of the thing and a picture of the
        // moment before it.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            compose.onAllNodesWithTag("rename-project").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(500)
        capture("library-menu.png")

        compose.onNodeWithTag("delete-project").performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            compose.onAllNodesWithText("Delete this project?").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(500)
        capture("library-delete-confirm.png")
    }

    /** The whole phone screen, at the size a person sees. */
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

    @Test
    fun aProjectCanBeRenamed() {
        runBlocking { Graph.database.clearAllTables() }
        seed("library-rename", "Narrow Phone.mp4", clipOnDisk())
        showHome()

        compose.onNodeWithTag("project-menu").performClick()
        compose.onNodeWithTag("rename-project").performClick()
        compose.onNodeWithTag("rename-field").performTextClearance()
        compose.onNodeWithTag("rename-field").performTextInput("Holiday cut")
        compose.onNodeWithTag("confirm-rename").performClick()

        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            compose.onAllNodesWithText("Holiday cut").fetchSemanticsNodes().isNotEmpty()
        }
        val stored = runBlocking { Graph.database.projectDao().get("library-rename") }
        assertEquals("the new name is written to the project", "Holiday cut", stored?.name)
        // The old name must be gone from the card, not stacked under the new one.
        assertEquals(
            "the old name no longer appears",
            0,
            compose.onAllNodesWithText("Narrow Phone.mp4").fetchSemanticsNodes().size
        )
    }

    @Test
    fun aProjectAndItsRunAreDeleted() {
        runBlocking { Graph.database.clearAllTables() }
        seed("library-delete", "Narrow Phone.mp4", clipOnDisk())
        showHome()

        compose.onNodeWithTag("project-menu").performClick()
        compose.onNodeWithTag("delete-project").performClick()
        compose.onNodeWithTag("confirm-delete").performClick()

        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            runBlocking { Graph.database.projectDao().get("library-delete") } == null
        }
        assertNull(
            "the run went with the project",
            runBlocking { Graph.database.runDao().get("library-delete-run") }
        )
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            compose.onAllNodesWithText("Narrow Phone.mp4").fetchSemanticsNodes().isEmpty()
        }
        // The empty state comes back: no project, and the button that starts one.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(10_000L)) {
            compose.onAllNodesWithText("Import a file").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
