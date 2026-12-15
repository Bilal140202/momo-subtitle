package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.media.Thumbnailer
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.home.HomeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Home's poster tile has to be a frame out of the video the project was made
 * from, and it has to fall back to the play glyph when no frame can be had.
 *
 * The clip is real footage (Big Buck Bunny, 10 s, 640x360 H.264, CC-BY 3.0,
 * committed at app/src/androidTest/assets/real-clip.mp4), not a generated
 * placeholder, so a decoder that quietly returns nothing cannot pass.
 */
@RunWith(AndroidJUnit4::class)
class HomePosterTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun clipOnDisk(): File {
        val clip = File(target.filesDir, "real-clip.mp4")
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open("real-clip.mp4").use { source ->
                clip.outputStream().use { sink -> source.copyTo(sink) }
            }
        }
        return clip
    }

    private fun seedProject(id: String, mediaUri: String, name: String) = runBlocking {
        val stamp = System.currentTimeMillis()
        Graph.database.projectDao().insert(
            ProjectEntity(
                id = id,
                name = name,
                mediaUri = mediaUri,
                mediaName = name,
                durationSec = 10.0,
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

    @Test
    fun thePosterTileIsARealFrameFromTheVideo() {
        val clip = clipOnDisk()
        val projectId = "poster-real-${System.currentTimeMillis()}"
        Thumbnailer.posterFile(target, projectId).delete()
        seedProject(projectId, Uri.fromFile(clip).toString(), "big-buck-bunny.mp4")

        hideNavigationBars(compose.activity)
        compose.setContent {
            MomoSubtitleTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    // The app applies the window insets itself; a test that
                    // composes HomeScreen alone has to do the same or the header
                    // lands under the status bar on API 35.
                    modifier = Modifier.fillMaxSize().systemBarsPadding()
                ) {
                    HomeScreen(onStartProject = {}, onOpenRun = {})
                }
            }
        }

        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
            compose.onAllNodesWithContentDescription("Poster frame from the video")
                .fetchSemanticsNodes().isNotEmpty()
        }

        // The frame is written from a coroutine, so give the file itself the same
        // patience the semantics got: asserting it in the same breath made this
        // fail on the slower emulators once another test was added to the suite.
        val poster = Thumbnailer.posterFile(target, projectId)
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) { poster.length() > 5_000 }
        assertTrue("the poster file should exist at ${poster.absolutePath}", poster.length() > 5_000)
        capture("home-thumb.png")
    }

    @Test
    fun aProjectWithNoReadableVideoFallsBackToTheGlyph() {
        val projectId = "poster-none-${System.currentTimeMillis()}"
        Thumbnailer.posterFile(target, projectId).delete()
        seedProject(projectId, "", "missing-file.mp4")

        hideNavigationBars(compose.activity)
        compose.setContent {
            MomoSubtitleTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    // The app applies the window insets itself; a test that
                    // composes HomeScreen alone has to do the same or the header
                    // lands under the status bar on API 35.
                    modifier = Modifier.fillMaxSize().systemBarsPadding()
                ) {
                    HomeScreen(onStartProject = {}, onOpenRun = {})
                }
            }
        }

        // 60 s, not 30: on a plain AVD with no hardware acceleration the poster
        // extraction and the first composition can together take longer than
        // half a minute, and a timeout there reads as a missing fallback.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(60_000L)) {
            compose.onAllNodesWithContentDescription("No poster frame yet")
                .fetchSemanticsNodes().isNotEmpty()
        }
        capture("home-fallback.png")
    }

    private fun capture(name: String) {
        val dir = File(target.filesDir, "burnin").apply { mkdirs() }
        instrumentation.waitForIdleSync()
        Thread.sleep(700)
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
