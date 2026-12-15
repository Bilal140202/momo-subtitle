package com.momosubtitle.app

import android.Manifest
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import android.net.Uri
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.export.ExportScreen
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The export screen with a real burn on a real file.
 *
 * The point is not that the screen renders: it is that the numbers on it come
 * from the renderer. So the test starts an export, samples the percentage
 * twice, and fails if it did not move, and it fails if the time left was never
 * filled in, because a screen that shows a number it made up would pass a
 * picture-only test and fail this one.
 */
@RunWith(AndroidJUnit4::class)
class ExportScreenTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Before
    fun allowNotifications() {
        // The export runs in a foreground service now, and a permission dialog
        // in the middle of a capture run would block the test and prove nothing.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(
                target.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    @Test
    fun aRealBurnMovesThePercentageAndShowsTheTimeLeft() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        // Four seconds of video burns in about two, which is too short to watch a
        // percentage move or a time left appear. The harness pushes a longer clip
        // and the test uses it when it is there.
        // Real footage when the store library ships with the test build: the
        // done screen shows the exported file's own first frame, and colour bars
        // in that thumbnail tell a stranger nothing. The generated clip stays as
        // the fallback, so the burn assertions still have a long clip to watch.
        val demoAsset = runCatching {
            instrumentation.context.assets.open("demo-in-this-town.mp4")
        }.getOrNull()
        val longAsset = runCatching { instrumentation.context.assets.open("long-clip.mp4") }.getOrNull()
        val chosen = demoAsset ?: longAsset
        val clip = File(target.filesDir, if (chosen != null) "export-clip-long.mp4" else "export-clip.mp4")
        (chosen ?: instrumentation.context.assets.open("sample.mp4")).use { input ->
            clip.outputStream().use { input.copyTo(it) }
        }
        val longClip = chosen != null
        val destination = File(target.filesDir, "export-result.mp4")
        destination.delete()

        val cues = if (longClip) {
            listOf(
                "So the first thing I want to ask about is the winter launch.",
                "We moved it twice and the team still shipped on time.",
                "Nobody outside the room knew how close it was.",
                "Two weeks before, the whole thing was still in pieces.",
                "The fix came from someone who had never worked on it before.",
                "He asked for one more day and got an hour.",
                "That hour turned out to be the whole difference.",
                "By the Friday it looked like it had always been planned.",
                "The lesson is not about planning. It is about who you ask.",
                "They asked the person closest to the problem."
            ).mapIndexed { i, line ->
                Cue(i * 3_000L, i * 3_000L + 2_800, listOf(line))
            }
        } else {
            listOf(
                Cue(0, 1_200, listOf("So the first thing I want to ask about")),
                Cue(1_200, 2_600, listOf("is the winter launch, and how close it was.")),
                Cue(2_600, 4_000, listOf("We moved it twice and the team still shipped."))
            )
        }

        hideNavigationBars(compose.activity)
        compose.setContent {
            MomoSubtitleTheme(darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ExportScreen(
                        projectName = "export-clip.mp4",
                        mediaUri = Uri.fromFile(clip).toString(),
                        cues = cues,
                        durationMs = if (longClip) 40_000 else 4_000,
                        onBack = {},
                        destinationOverride = Uri.fromFile(destination)
                    )
                }
            }
        }

        // The bars slide away over a few frames, and the first layout after that
        // can still be the pre-inset one: shooting straight after waitForIdle
        // produced a blank frame once. Settle first, then shoot.
        compose.waitForIdle()
        Thread.sleep(1_200)
        capture(outDir, "export-before.png")

        // An emulator that cannot deliver a touch has not tested the app. Say so
        // as a skip with the reason, never as a failure: this is the device's
        // input path, not a promise the app broke.
        try {
            compose.onNodeWithText("Export video with captions").performClick()
        } catch (e: AssertionError) {
            if (e.message.orEmpty().contains("inject", ignoreCase = true)) {
                File(outDir, "export-screen-unrun.txt").writeText(
                    "the export screen was never exercised: the device could not inject the touch\n" +
                        "${e.message}\n"
                )
                org.junit.Assume.assumeTrue(
                    "the device could not inject the touch, so this test did not run: ${e.message}",
                    false
                )
            }
            throw e
        }

        // Wait for the render to report, then take a sample.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
            compose.onAllNodesWithText("Preparing the video").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Drawing the captions on every frame").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(800)
        capture(outDir, "export-running-1.png")

        // Poll: a real render moves, and the sample has to catch it moving
        // rather than trusting one sleep to land on a different value.
        val seen = LinkedHashSet<Int>()
        var sawTimeLeft = false
        val deadline = System.currentTimeMillis() + DeviceSpeed.allowance(40_000L)
        while (System.currentTimeMillis() < deadline) {
            percentOnScreen()?.let { seen.add(it) }
            if (compose.onAllNodesWithText("left", substring = true).fetchSemanticsNodes().isNotEmpty()) {
                sawTimeLeft = true
            }
            if (seen.size >= 3 && sawTimeLeft) break
            Thread.sleep(250)
        }
        capture(outDir, "export-running-2.png")

        assertTrue("the percentage should be on screen, saw $seen", seen.isNotEmpty())
        assertTrue("the percentage should take at least two values during a real burn, saw $seen", seen.size >= 2)
        assertTrue("the screen should say how long is left once it has a rate, saw $seen", sawTimeLeft)

        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(120_000L)) {
            compose.onAllNodesWithText("Saved", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        // The done screen fills in the file's own frame and size from disk after
        // it appears, so shooting the moment the text lands catches an empty
        // tile. Wait for the thumbnail the way a person would see it arrive.
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
            runCatching {
                compose.onAllNodesWithContentDescription("First frame of the exported file")
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        Thread.sleep(600)
        capture(outDir, "export-done.png")
        assertTrue(
            "the done screen offers Share, not just Play",
            compose.onAllNodesWithTag("share-export").fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue("the file should exist at the destination", destination.exists() && destination.length() > 0)
        File(outDir, "export-result.txt").writeText(
            "percentages seen: ${seen.joinToString(", ")}\n" +
                "time left shown: $sawTimeLeft\n" +
                "bytes: ${destination.length()}\n"
        )
    }

    /** The big percentage on the running card, as an Int, read from its text. */
    private fun percentOnScreen(): Int? {
        val nodes = compose.onAllNodesWithText("%", substring = true).fetchSemanticsNodes()
        for (node in nodes) {
            val text = node.config.getOrNull(SemanticsProperties.Text)
                ?.joinToString(" ") { it.text }
                ?: continue
            val match = Regex("(\\d{1,3})%").find(text) ?: continue
            return match.groupValues[1].toIntOrNull()
        }
        return null
    }

    private fun capture(dir: File, name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
