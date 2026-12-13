package com.momosubtitle.app

import android.Manifest
import android.app.NotificationManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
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
 * app's process, so if swiping the task away killed the process, the test would
 * die rather than fail. It starts a real burn, sends the app home, swipes the
 * task out of recents, checks from the system's own recents dump that the task
 * is really gone, then samples the percentage after that and captures the
 * notification shade while the render is still going. When it finishes it reads
 * the finished notification, fires its Play action, and captures what opened.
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
        // The bundled sample is four seconds long, which burns in about two: too
        // short to show a percentage moving or a time left appearing. The harness
        // pushes a forty second clip, and the test uses it when it is there.
        // The long clip ships in the test APK when the harness has ffmpeg. It is
        // copied into the app's own storage because that is where the export
        // service reads its input from.
        val longAsset = runCatching { instrumentation.context.assets.open("long-clip.mp4") }.getOrNull()
        val clip = File(target.filesDir, if (longAsset != null) "long-clip.mp4" else "background-clip.mp4")
        (longAsset ?: instrumentation.context.assets.open("sample.mp4")).use { input ->
            clip.outputStream().use { input.copyTo(it) }
        }
        val destination = File(target.filesDir, "background-result.mp4")
        destination.delete()

        val cues = if (longAsset != null) {
            (0 until 13).map { i ->
                ExportCue(
                    i * 3_000L,
                    i * 3_000L + 2_600,
                    listOf("Line ${i + 1}: the winter launch moved twice and the team still shipped.")
                )
            }
        } else {
            listOf(
                ExportCue(0, 1_200, listOf("So the first thing I want to ask about")),
                ExportCue(1_200, 2_600, listOf("is the winter launch, and how close it was.")),
                ExportCue(2_600, 4_000, listOf("We moved it twice and the team still shipped."))
            )
        }

        // A real task in recents, so "swiped away" means something. Without it
        // the recents dump has nothing to remove and the proof is vacuous.
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2_000)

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
        val percentAtStart = ExportJob.state.value.percent
        val taskBefore = taskInRecents()

        shell("input keyevent KEYCODE_HOME")
        Thread.sleep(1_500)
        capture(outDir, "background-home.png")

        // Swipe the task out of recents, then ask the system whether it is gone.
        shell("input keyevent KEYCODE_APP_SWITCH")
        Thread.sleep(1_500)
        val (w, h) = screenSize()
        shell("input swipe ${w / 2} ${h * 3 / 4} ${w / 2} 40 180")
        Thread.sleep(1_500)
        var taskRemoved = !taskInRecents()
        if (!taskRemoved) {
            // A different card position on some builds: try the other way up.
            shell("input swipe ${w / 2} ${h / 2} ${w / 2} ${h} 200")
            Thread.sleep(1_500)
            taskRemoved = !taskInRecents()
        }
        capture(outDir, "background-task-removed.png")
        runCatching { scenario.close() }

        // Every sample from here on is taken with the task gone.
        val afterRemoval = LinkedHashSet<Int>()
        var sawTimeLeft = false
        val sampleUntil = System.currentTimeMillis() + 25_000
        while (System.currentTimeMillis() < sampleUntil && ExportJob.state.value.savedName == null) {
            val state = ExportJob.state.value
            if (state.running) {
                afterRemoval += state.percent
                if (state.detail?.contains("left") == true) sawTimeLeft = true
                if (afterRemoval.size >= 4 && sawTimeLeft) break
            }
            Thread.sleep(200)
        }

        shell("cmd statusbar expand-notifications")
        Thread.sleep(1_200)
        capture(outDir, "notification-running.png")
        val runningShade = shadeDump()
        shell("cmd statusbar collapse")
        Thread.sleep(500)

        waitFor("the export to finish", 180_000) { ExportJob.state.value.savedName != null }
        val finished = ExportJob.state.value

        shell("cmd statusbar expand-notifications")
        Thread.sleep(1_200)
        capture(outDir, "notification-done.png")
        val doneShade = shadeDump()
        shell("cmd statusbar collapse")
        Thread.sleep(500)

        // Fire the Play action the finished notification actually carries.
        val done = notificationManager().activeNotifications
            .firstOrNull { it.id == 43 }
        val playTitle = done?.notification?.actions?.firstOrNull()?.title?.toString()
        var playOpened = false
        var chooserExcerpt = ""
        var foreground = ""
        if (done != null) {
            done.notification.actions.firstOrNull()?.actionIntent?.send()
            Thread.sleep(4_000)
            capture(outDir, "play-opened.png")

            // The system may put a chooser in the way. Pick the video player out
            // of it, so the last frame is the video rather than a list of apps.
            val chooser = shell("uiautomator dump /sdcard/window.xml 2>&1; cat /sdcard/window.xml 2>/dev/null")
            chooserExcerpt = chooser.take(600)
            val player = Regex("text=\"([^\"]*(?:Gallery|Photos|Video player|Movies)[^\"]*)\"[^>]*bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"")
                .find(chooser)
            if (player != null) {
                val cx = (player.groupValues[2].toInt() + player.groupValues[4].toInt()) / 2
                val cy = (player.groupValues[3].toInt() + player.groupValues[5].toInt()) / 2
                shell("input tap $cx $cy")
                Thread.sleep(5_000)
                capture(outDir, "video-playing.png")
            }
            foreground = shell("dumpsys activity activities")
                .lines()
                .firstOrNull { it.contains("mResumedActivity") }
                .orEmpty()
                .trim()
            playOpened = foreground.isNotEmpty() && !foreground.contains("com.momosubtitle")
        }

        File(outDir, "background-result.txt").writeText(
            buildString {
                appendLine("task in recents before: $taskBefore")
                appendLine("task removed by the swipe: $taskRemoved")
                appendLine("percent at start: $percentAtStart")
                appendLine("percentages after removal: ${afterRemoval.joinToString(", ")}")
                appendLine("time left shown after removal: $sawTimeLeft")
                appendLine("saved: ${finished.savedName}")
                appendLine("bytes: ${destination.length()}")
                appendLine("running notification mentioned a percent: ${runningShade.contains("%")}")
                appendLine("finished notification action: $playTitle")
                appendLine("foreground after Play: $foreground")
                appendLine("play opened something other than Momo: $playOpened")
                appendLine("chooser dump: $chooserExcerpt")
                appendLine("finished notification dump:")
                doneShade.lines()
                    .filter { it.contains("Saved") || it.contains("Play") || it.contains("momo") }
                    .take(15)
                    .forEach { appendLine("  ${it.trim()}") }
            }
        )

        assertTrue("the task should be out of recents for this to prove anything", taskRemoved)
        assertTrue("the render should keep reporting after the task is gone, saw $afterRemoval", afterRemoval.size >= 2)
        assertTrue("the file should exist at the destination", destination.exists() && destination.length() > 0)
        assertTrue("the finished notification should offer Play, saw $playTitle", playTitle == "Play")
    }

    private fun notificationManager(): NotificationManager =
        target.getSystemService(NotificationManager::class.java)

    private fun taskInRecents(): Boolean =
        shell("dumpsys activity recents").contains(target.packageName)

    private fun shadeDump(): String = shell("dumpsys notification --noredact")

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
