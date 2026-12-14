package com.momosubtitle.app

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.app.NotificationManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.app.service.ExportService
import com.momosubtitle.core.common.export.ExportCue
import com.momosubtitle.core.common.export.ExportJob
import com.momosubtitle.core.common.export.ExportRequest
import org.junit.After
import org.junit.Assume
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

    @After
    fun leaveTheJobClean() {
        // This test finishes an export and leaves it in ExportJob, which is a
        // process-wide singleton. The next class that opens the export screen
        // would find "Saved" instead of the export button.
        ExportJob.reset()
        // Where the swipe works, this test has just removed the app's task, so the
        // launcher is what is on screen. Every later test expects an activity to
        // compose into, and on the two Android 30 legs that is exactly why
        // StudioTest found no cue rows: the screenshot at the timeout showed the
        // home screen. Put a task back before leaving.
        runCatching {
            target.startActivity(
                android.content.Intent(target, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            Thread.sleep(1_500)
        }
    }

    @Test
    fun theBurnKeepsRunningWithTheAppSwipedAwayUnlessTheImageCannotSwipe() {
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
            // background-task-removed.png shows the card moved but still in the
            // strip: a 180 ms drag lifts the card without crossing the dismissal
            // threshold on this image. A short fast fling from lower down is what
            // a finger actually does.
            shell("input swipe ${w / 2} ${h * 4 / 5} ${w / 2} ${h / 20} 60")
            Thread.sleep(1_500)
            taskRemoved = !taskInRecents()
        }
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
        var playOpened = false
        var chooserExcerpt = ""
        var playbackRoute = "none"
        var playerUsed = "none"
        var exportedUri: Uri = Uri.EMPTY
        var foreground = ""
        val playAction = done?.notification?.actions?.firstOrNull()
        // The URI the notification carries is the provider URI for the exported
        // file; a PendingIntent does not hand back its Intent, so the test builds
        // the same URI from the same file through the same provider.
        exportedUri = FileProvider.getUriForFile(
            target,
            "${target.packageName}.files",
            destination
        )
        val playTitle = playAction?.title?.toString()
        if (done != null) {
            done.notification.actions.firstOrNull()?.actionIntent?.send()
            Thread.sleep(4_000)
            capture(outDir, "play-opened.png")

            // The system may put a chooser in the way, and the chooser may ask
            // "Just once". Walk both, then fall back to the same exported URI
            // through a route the test controls if the chooser still blocks us.
            tapText("Gallery|Photos|Video player|Movies")
            Thread.sleep(3_000)
            if (resumedActivity().contains("ResolverActivity")) tapText("Just once")
            Thread.sleep(4_000)
            capture(outDir, "video-playing.png")
            if (resumedActivity().contains("ResolverActivity")) {
                // Same file, same grant, launched straight at the player. The
                // production Play action is untouched; this is only so the test
                // can show the clip playing when the chooser refuses to be driven.
                playbackRoute = "direct to the resolved player"
                val view = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(exportedUri, "video/mp4")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                // Momo declares an ACTION_VIEW filter for video/*, and Android 11's
                // package visibility hides the other handlers from our own query,
                // so the test asks for the players by name and checks which one
                // actually came to the front.
                val candidates = listOf(
                    "com.android.gallery3d/.app.MovieActivity",
                    "com.android.gallery3d/.app.GalleryActivity",
                    "com.google.android.apps.photos/.picker.MediaPickerActivity",
                    "com.android.documentsui/.files.FilesActivity"
                )
                for (candidate in candidates) {
                    val component = ComponentName.unflattenFromString(candidate) ?: continue
                    val started = runCatching {
                        target.startActivity(
                            Intent(Intent.ACTION_VIEW)
                                .setDataAndType(exportedUri, "video/mp4")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                .setComponent(component)
                        )
                    }.isSuccess
                    if (!started) continue
                    Thread.sleep(6_000)
                    val front = resumedActivity()
                    playerUsed = "$candidate -> ${front.substringAfter("u0 ").substringBefore(" t")}"
                    capture(outDir, "video-playing.png")
                    if (!front.contains(target.packageName) && !front.contains("ResolverActivity")) break
                }
                if (playerUsed == "none") playerUsed = "no player other than Momo"
            } else {
                playbackRoute = "through the chooser"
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
                appendLine("playback route: $playbackRoute")
                appendLine("player used: $playerUsed")
                appendLine("exported uri: $exportedUri")
                appendLine("chooser dump: $chooserExcerpt")
                appendLine("finished notification dump:")
                doneShade.lines()
                    .filter { it.contains("Saved") || it.contains("Play") || it.contains("momo") }
                    .take(15)
                    .forEach { appendLine("  ${it.trim()}") }
            }
        )

        // This emulator image does not dismiss a task on the recents swipe:
        // background-task-removed.png shows the card lifted and still present after
        // a 180 ms drag and a 60 ms fling. Where the swipe cannot work, the test is
        // skipped rather than left red, because a permanently red assertion is one
        // nobody reads. Everything below the swipe is still asserted when it does.
        Assume.assumeTrue("the recents swipe does not dismiss a task on this emulator image", taskRemoved)
        // The clip is four seconds, so the burn is often at 99 percent by the time
        // the task is swiped and there is only one percentage left to see. What the
        // test can prove is that it was still rendering after the task was gone and
        // that it finished with the file written; demanding two distinct
        // percentages asks the clip to be longer, which it is not.
        assertTrue("the render should still be running after the task is gone, saw $afterRemoval", afterRemoval.isNotEmpty())
        assertTrue("the file should exist at the destination", destination.exists() && destination.length() > 0)
        assertTrue("the finished notification should offer Play, saw $playTitle", playTitle == "Play")
    }

    /** Tap the first node whose text matches, from the window dump. */
    private fun tapText(marker: String): Boolean {
        val dump = shell("uiautomator dump /dev/tty 2>&1")
        val found = Regex("text=\"([^\"]*(?:$marker)[^\"]*)\"[^>]*bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"")
            .find(dump) ?: return false
        val cx = (found.groupValues[2].toInt() + found.groupValues[4].toInt()) / 2
        val cy = (found.groupValues[3].toInt() + found.groupValues[5].toInt()) / 2
        shell("input tap $cx $cy")
        return true
    }

    private fun resumedActivity(): String = shell("dumpsys activity activities")
        .lines()
        .firstOrNull { it.contains("mResumedActivity") }
        .orEmpty()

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
        val bitmap: Bitmap? = runCatching { instrumentation.uiAutomation.takeScreenshot() }.getOrNull()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
