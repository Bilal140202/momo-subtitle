package com.momosubtitle.app

import android.Manifest
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.app.service.ExportService
import com.momosubtitle.core.common.export.ExportCue
import com.momosubtitle.core.common.export.ExportJob
import com.momosubtitle.core.common.export.ExportRequest
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The export with the app out of the way.
 *
 * This test is itself the proof of survival: the instrumentation runs inside the
 * app's process, so if leaving the app killed the process, the test would die
 * rather than fail. It starts a real burn, sends the app home, swipes the task
 * away, and then captures the notification shade while the render is still
 * running and again once the file is done. The percentages it prints come from
 * the same state object the screen and the notification read.
 */
@RunWith(AndroidJUnit4::class)
class ExportBackgroundTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(
                target.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    @Test
    fun theBurnKeepsRunningWithTheAppSwipedAway() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "background-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { input ->
            clip.outputStream().use { input.copyTo(it) }
        }
        val destination = File(target.filesDir, "background-result.mp4")
        destination.delete()

        val cues = listOf(
            ExportCue(0, 1_200, listOf("So the first thing I want to ask about")),
            ExportCue(1_200, 2_600, listOf("is the winter launch, and how close it was.")),
            ExportCue(2_600, 4_000, listOf("We moved it twice and the team still shipped."))
        )

        ExportService.start(
            target,
            ExportRequest(
                inputUri = Uri.fromFile(clip).toString(),
                outputUri = Uri.fromFile(destination).toString(),
                outputName = "background-clip-captions.mp4",
                cues = cues
            )
        )

        waitFor("the burn to start", 30_000) { ExportJob.state.value.running }
        val firstPercent = ExportJob.state.value.percent

        // Out of the app, the way a user leaves it.
        shell("input keyevent KEYCODE_HOME")
        Thread.sleep(1_500)
        capture(outDir, "background-home.png")

        // And the task swiped away. If this killed the process the test would
        // stop here instead of failing, which is the point.
        shell("input keyevent KEYCODE_APP_SWITCH")
        Thread.sleep(1_200)
        val (w, h) = screenSize()
        shell("input swipe ${w / 2} ${h * 3 / 4} ${w / 2} 40 180")
        Thread.sleep(1_200)
        capture(outDir, "background-swiped-away.png")

        val seen = LinkedHashSet<Int>()
        var sawTimeLeft = false
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline && !ExportJob.state.value.savedName.let { it != null }) {
            val state = ExportJob.state.value
            if (state.running) {
                seen += state.percent
                if (state.detail?.contains("left") == true) sawTimeLeft = true
            }
            Thread.sleep(200)
        }

        // The shade, opened from the shell, with the render still going if it can be.
        shell("cmd statusbar expand-notifications")
        Thread.sleep(1_000)
        capture(outDir, "notification-running.png")
        val runningShade = shell("dumpsys notification --noredact")
        shell("cmd statusbar collapse")
        Thread.sleep(500)

        waitFor("the export to finish", 180_000) { ExportJob.state.value.savedName != null }
        val finished = ExportJob.state.value

        shell("cmd statusbar expand-notifications")
        Thread.sleep(1_000)
        capture(outDir, "notification-done.png")
        val doneShade = shell("dumpsys notification --noredact")
        shell("cmd statusbar collapse")

        File(outDir, "background-result.txt").writeText(
            buildString {
                appendLine("percent at start: $firstPercent")
                appendLine("percentages seen after leaving the app: ${seen.joinToString(", ")}")
                appendLine("time left shown while away: $sawTimeLeft")
                appendLine("saved: ${finished.savedName}")
                appendLine("bytes: ${destination.length()}")
                appendLine("running notification mentioned percent: ${runningShade.contains("%")}")
                appendLine("done notification mentioned play: ${doneShade.contains("Play")}")
                appendLine("done notification lines:")
                doneShade.lines()
                    .filter { it.contains("export", true) || it.contains("Saved") || it.contains("Play") }
                    .take(20)
                    .forEach { appendLine("  $it") }
            }
        )

        assertTrue("the percentage should have been reported on screen, saw $seen", seen.isNotEmpty())
        assertTrue("the render should keep reporting with the app gone, saw $seen", seen.size >= 2)
        assertTrue("the file should exist at the destination", destination.exists() && destination.length() > 0)
        assertTrue("the finished notification should offer Play", doneShade.contains("Play"))
    }

    private fun waitFor(what: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(200)
        }
        throw AssertionError("timed out waiting for $what")
    }

    private fun screenSize(): Pair<Int, Int> {
        val out = shell("wm size")
        val match = Regex("(\\d+)x(\\d+)").find(out)
        return if (match != null) {
            match.groupValues[1].toInt() to match.groupValues[2].toInt()
        } else {
            1080 to 2400
        }
    }

    private fun shell(command: String): String {
        val fd: ParcelFileDescriptor =
            instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().readText()
    }

    private fun capture(dir: File, name: String) {
        instrumentation.waitForIdleSync()
        val bitmap: Bitmap? = instrumentation.uiAutomation.takeScreenshot()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
