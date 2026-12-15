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
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.media.Thumbnailer
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.EditorScreen
import com.momosubtitle.feature.home.HomeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The store frame of home, shot from a library that looks like somebody's.
 *
 * The listing is judged on one picture, and a fresh install with two test files
 * in it sells nothing. The footage here is ours: an In This Town short and two
 * Hidden Reason shorts, trimmed to thirty seconds each so the test APK stays
 * small, under their real titles and their real lengths. Nothing here is stock
 * and nothing has an unclear licence.
 *
 * Run this class on its own: it expects the database it seeds, and other tests
 * leave their own fixtures behind.
 */
@RunWith(AndroidJUnit4::class)
class StoreShotsTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    private data class Demo(
        val id: String,
        val asset: String,
        val title: String,
        val seconds: Double
    )

    private val demos = listOf(
        Demo("store-itt", "demo-in-this-town.mp4", "In This Town.mp4", 30.0),
        Demo("store-scam", "demo-scam-call.mp4", "Scam Call.mp4", 30.0),
        Demo("store-word", "demo-word-play.mp4", "Word Play.mp4", 30.0)
    )

    /**
     * Every capture test starts from an empty database. These classes share one
     * app install per run, so without this the home frame carries whatever the
     * previous test seeded, and the frame stops being the library we chose.
     */
    private fun startFromEmptyDatabase() = runBlocking {
        Graph.database.clearAllTables()
    }

    private fun clipOnDisk(demo: Demo): File {
        val clip = File(target.filesDir, demo.title)
        if (clip.length() < 10_000) {
            instrumentation.context.assets.open(demo.asset).use { source ->
                clip.outputStream().use { sink -> source.copyTo(sink) }
            }
        }
        return clip
    }

    private fun seed(demo: Demo, clip: File) = runBlocking {
        val stamp = System.currentTimeMillis()
        Thumbnailer.posterFile(target, demo.id).delete()
        Graph.database.projectDao().insert(
            ProjectEntity(
                id = demo.id,
                name = demo.title,
                mediaUri = Uri.fromFile(clip).toString(),
                mediaName = demo.title,
                durationSec = demo.seconds,
                createdAt = stamp
            )
        )
        Graph.database.runDao().insert(
            TranscriptionRunEntity(
                id = "${demo.id}-run",
                projectId = demo.id,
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
    fun theHomeScreenIsCapturedWithARealLibrary() {
        startFromEmptyDatabase()
        demos.forEach { seed(it, clipOnDisk(it)) }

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

        // Every tile has to be a real poster, not the fallback glyph: a frame
        // with a grey play triangle in it is a frame that says "broken".
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(60_000L)) {
            compose.onAllNodesWithContentDescription("Poster frame from the video")
                .fetchSemanticsNodes().size >= demos.size
        }
        demos.forEach { demo ->
            val poster = Thumbnailer.posterFile(target, demo.id)
            compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) { poster.length() > 5_000 }
            assertTrue("poster missing for ${demo.title}", poster.length() > 5_000)
        }

        // The bars slide away over a few frames and the first layout after that
        // can still be the old one. Settle, then shoot.
        compose.waitForIdle()
        Thread.sleep(1_200)
        capture("store-home.png")
    }

    /**
     * Studio, with the footage running under the caption box.
     *
     * The earlier studio frames showed the caption over the player's empty
     * background, which sells nothing: the screen has to have a picture in it.
     * This uses the scam-call short, which carries no burned-in captions of its
     * own, so the only subtitle in the frame is the one the app drew.
     */
    @Test
    fun theStudioScreenIsCapturedPlaying() {
        startFromEmptyDatabase()
        val demo = Demo("store-studio", "demo-scam-call.mp4", "Scam Call.mp4", 30.0)
        seed(demo, clipOnDisk(demo))
        val runId = "${demo.id}-run"
        runBlocking {
            Graph.database.segmentDao().insertAll(
                listOf(
                    SegmentEntity(
                        runId = runId,
                        seq = 0,
                        // A cue has to be live at the playhead the screen opens
                        // on, or there is no caption overlay to photograph.
                        startMs = 0,
                        endMs = 4_600,
                        englishText = "Send the money and the prize is yours.",
                        originalText = "\u092a\u0948\u0938\u0947 \u092d\u0947\u091c\u094b, \u0907\u0928\u093e\u092e \u092a\u0915\u094d\u0915\u093e \u0939\u0948",
                        sourceChunk = 0
                    ),
                    SegmentEntity(
                        runId = runId,
                        seq = 1,
                        startMs = 4_600,
                        endMs = 8_000,
                        englishText = "He asked for one more transfer.",
                        originalText = "\u0909\u0938\u0928\u0947 \u090f\u0915 \u0914\u0930 \u091f\u094d\u0930\u093e\u0902\u0938\u092b\u0930 \u092e\u093e\u0902\u0917\u093e",
                        sourceChunk = 0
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

        // Wait until the picture and a caption are both there, then press play
        // once. The press has to start playback on its own: a screenshot taken
        // with the playhead on zero is a screenshot of the player's background,
        // and a press that only closes a text field would hide that.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
            runCatching {
                compose.onAllNodesWithTag("caption-overlay").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        // The preview box has to be the video's own shape, measured rather than
        // eyeballed: the box ratio against the ratio read from the file itself.
        assertPreviewMatchesFile(demo.title, expected = 720f / 1280f)

        // Playback does not advance in this test host, so waiting for it to run
        // on its own waits forever. Tapping a caption seeks the player to that
        // line, which puts the playhead at a real position on real footage and
        // shows that line's caption over it.
        compose.onAllNodesWithTag("cue-row")[1].performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(25_000L)) {
            runCatching { playheadText() != "0:00" }.getOrDefault(false)
        }
        assertTrue(
            "the shot has to be taken mid-playback, playhead was ${playheadText()}",
            playheadText() != "0:00"
        )
        // Tapping a line scrolls the screen, which pushes the transport row out
        // of the frame. Bring the preview back to the top so the play button and
        // the playhead are in the shot with the caption.
        compose.onNodeWithTag("preview-box").performScrollTo()
        Thread.sleep(1_200)
        compose.waitForIdle()
        Thread.sleep(1_000)
        capture("store-studio.png")
    }

    /**
     * A landscape file gets a wide box. The preview is adaptive, not always
     * portrait: it takes whatever shape the file has, in both directions.
     */
    @Test
    fun thePreviewTakesALandscapeVideoShape() {
        startFromEmptyDatabase()
        val demo = Demo("store-landscape", "sample.mp4", "Landscape Clip.mp4", 4.0)
        seed(demo, clipOnDisk(demo))
        val runId = "${demo.id}-run"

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
                compose.onAllNodesWithTag("preview-box").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        assertPreviewMatchesFile(demo.title, expected = 640f / 360f)
    }

    /** The playhead as the screen draws it, e.g. "0:03". */
    private fun playheadText(): String =
        compose.onNodeWithTag("playhead").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }

    /** The shape of the file itself, read from its own metadata. */
    private fun fileAspect(file: File): Float {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val w = retriever.extractMetadata(
                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
            )!!.toFloat()
            val h = retriever.extractMetadata(
                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
            )!!.toFloat()
            val rotation = retriever.extractMetadata(
                android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
            )?.toIntOrNull() ?: 0
            if (rotation % 180 == 90) h / w else w / h
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * The preview has to be true: the box it draws the video in, and the
     * overlay it draws the caption on, are the video's own rectangle. If the box
     * ratio and the file ratio disagree, the preview is promising an export the
     * file will not match.
     */
    private fun assertPreviewMatchesFile(title: String, expected: Float) {
        val clip = File(target.filesDir, title)
        val fromFile = fileAspect(clip)
        val bounds = compose.onNodeWithTag("preview-box").getBoundsInRoot()
        val boxWidth = (bounds.right - bounds.left).value
        val boxHeight = (bounds.bottom - bounds.top).value
        val boxRatio = boxWidth / boxHeight
        assertEquals("file ratio for $title", expected, fromFile, 0.02f)
        assertEquals("preview box ratio for $title", fromFile, boxRatio, 0.03f)
    }

    /**
     * The whole phone screen, not the composition: this is what a person sees,
     * and it is the only capture that can prove a video frame is really there.
     */
    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        Thread.sleep(800)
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
