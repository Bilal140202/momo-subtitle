package com.momosubtitle.app

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.service.notification.StatusBarNotification
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.app.service.NotificationIds
import com.momosubtitle.app.service.TranscriptionService
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What is left in the shade after a transcription finishes.
 *
 * The service used to stop with STOP_FOREGROUND_DETACH, which leaves the
 * progress notification in the shade, still flagged ongoing, at whatever
 * percentage the run reached. A person saw a full bar next to a finished
 * message and read the run as still going. The fix cancels the progress
 * notification and removes the foreground notification.
 *
 * The run is seeded already finished, so the service walks the same finish path
 * a real run takes without waiting on a model or an hour of audio: start,
 * observe, see DONE, post the finished notification, cancel the progress one,
 * stop. The assertion is about the shade, not about which call was made.
 */
@RunWith(AndroidJUnit4::class)
class TranscriptionNotificationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val manager by lazy { target.getSystemService(NotificationManager::class.java) }
    private val channel = NotificationIds.CHANNEL_TRANSCRIPTION

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                instrumentation.uiAutomation.grantRuntimePermission(
                    target.packageName,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            }
        }
    }

    private fun active() = manager.activeNotifications.orEmpty()
    private fun ongoing(n: Notification) = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0

    @Test
    fun aFinishedTranscriptionLeavesNoOngoingNotification() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        manager.cancelAll()
        Thread.sleep(300)

        val stamp = System.currentTimeMillis()
        val projectId = "notif-project-$stamp"
        val runId = "notif-run-$stamp"
        runBlocking {
            Graph.database.projectDao().insert(
                ProjectEntity(
                    id = projectId,
                    name = "notification-clip.mp4",
                    mediaUri = "file:///dev/null",
                    mediaName = "notification-clip.mp4",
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
                    stage = "Complete — 2 captions",
                    totalChunks = 1,
                    doneChunks = 1,
                    detectedLanguage = "ja",
                    errorMessage = null,
                    createdAt = stamp,
                    updatedAt = stamp,
                    withOriginal = true,
                    targetLanguage = "en"
                )
            )
        }

        TranscriptionService.start(target, runId)

        // Wait for the finished notification itself, not for a call to return.
        val deadline = System.currentTimeMillis() + 60_000
        var finished: StatusBarNotification? = null
        while (System.currentTimeMillis() < deadline) {
            finished = active().firstOrNull {
                it.id == NotificationIds.TRANSCRIPTION_DONE && it.notification.channelId == channel
            }
            if (finished != null) break
            Thread.sleep(300)
        }

        // Give the service the moment it needs to remove its own progress bar, so
        // a passing assertion is not just a race the test won.
        Thread.sleep(1_500)
        val after = active()
        val ours = after.filter { it.notification.channelId == channel }
        val leftOver = ours.filter { ongoing(it.notification) }
        val progressId = ours.filter { it.id == NotificationIds.TRANSCRIPTION_ONGOING }

        val report = File(outDir, "transcription-notification.txt")
        report.writeText(
            buildString {
                appendLine("finished notification present: ${finished != null}")
                appendLine("on the transcription channel after: ${ours.size}")
                ours.forEach {
                    appendLine(
                        "  id=${it.id} ongoing=${ongoing(it.notification)} " +
                            "title=\"${it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)}\""
                    )
                }
                appendLine("ongoing left on the transcription channel: ${leftOver.size}")
                appendLine("progress id still present: ${progressId.size}")
            }
        )

        assertTrue(
            "the finished notification has to be there for this to prove anything",
            finished != null
        )
        assertTrue(
            "a finished run must leave no ongoing notification on the transcription channel, saw " +
                leftOver.joinToString { "id=${it.id}" },
            leftOver.isEmpty()
        )
        assertTrue(
            "the progress notification must be gone, not detached, saw ${progressId.size}",
            progressId.isEmpty()
        )
    }
}
