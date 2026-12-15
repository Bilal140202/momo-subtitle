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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.media.Thumbnailer
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.home.HomeScreen
import com.momosubtitle.feature.models.ModelsScreen
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The narrow phone: 320 dp wide.
 *
 * Every frame from the tall emulator looks fine, which is exactly why these
 * exist. A header whose trailing pill and title both want the same width, or a
 * badge that has no constraint, only breaks here: the title wraps a word at a
 * time, the pill turns into a column of syllables, or the badge draws over the
 * text above it. Run this on a 320x640 profile, not on the listing device.
 */
@RunWith(AndroidJUnit4::class)
class SmallScreenTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    private fun clipOnDisk(): File {
        val clip = File(target.filesDir, "Holiday cut final v3.mp4")
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open("demo-scam-call.mp4").use { source ->
                clip.outputStream().use { sink -> source.copyTo(sink) }
            }
        }
        return clip
    }

    private fun seed(id: String, clip: File) = runBlocking {
        val stamp = System.currentTimeMillis()
        Thumbnailer.posterFile(target, id).delete()
        Graph.database.projectDao().insert(
            ProjectEntity(
                id = id,
                name = "Holiday cut final v3.mp4",
                mediaUri = Uri.fromFile(clip).toString(),
                mediaName = "Holiday cut final v3.mp4",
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

    @Test
    fun theHomeHeaderHoldsUpOnANarrowPhone() {
        runBlocking { Graph.database.clearAllTables() }
        seed("narrow-home", clipOnDisk())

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
        Thread.sleep(1_000)
        capture("small-home.png")
    }

    @Test
    fun theModelsHeaderAndBadgesHoldUpOnANarrowPhone() {
        runBlocking { Graph.database.clearAllTables() }

        hideNavigationBars(compose.activity)
        compose.setContent {
            MomoSubtitleTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize().systemBarsPadding()
                ) {
                    ModelsScreen()
                }
            }
        }
        Thread.sleep(2_000)
        compose.waitForIdle()
        Thread.sleep(800)
        capture("small-models.png")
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
}
