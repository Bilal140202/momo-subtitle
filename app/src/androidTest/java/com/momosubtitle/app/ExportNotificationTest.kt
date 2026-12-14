package com.momosubtitle.app

import android.Manifest
import android.app.Notification
import android.service.notification.StatusBarNotification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.app.service.ExportService
import com.momosubtitle.app.service.NotificationIds
import com.momosubtitle.core.common.export.ExportCue
import com.momosubtitle.core.common.export.ExportJob
import com.momosubtitle.core.common.export.ExportRequest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What is left in the shade after an export finishes.
 *
 * The question is not "was cancel called" - a cancel that succeeds proves nothing
 * if it cancels the wrong number. It is what a person sees: exactly one Momo
 * notification for the export, the finished one, and nothing of ours left
 * spinning beside it.
 *
 * A second notification is in the shade on purpose. The three services used to
 * share notification ids (the export and the download both used 42 for progress
 * and 43 for finished, and transcription used 42 for its finished one), so an
 * export finishing cancelled and overwrote another service's message. The
 * stand-in sits where a finished model download would be and has to survive.
 */
@RunWith(AndroidJUnit4::class)
class ExportNotificationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val manager by lazy { target.getSystemService(NotificationManager::class.java) }

    private val downloadsChannel = NotificationIds.CHANNEL_DOWNLOADS
    private val exportChannel = NotificationIds.CHANNEL_EXPORT
    private val standInTitle = "Model ready (stand-in)"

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

    @Test
    fun afterAnExportThereIsOneNotificationAndItIsTheFinishedOne() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val report = StringBuilder()

        // Start from a clean shade, or this measures whatever ran before it.
        manager.cancelAll()
        Thread.sleep(300)

        manager.createNotificationChannel(
            NotificationChannel(downloadsChannel, "Model downloads", NotificationManager.IMPORTANCE_LOW)
        )
        manager.notify(
            NotificationIds.MODEL_DONE,
            NotificationCompat.Builder(target, downloadsChannel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(standInTitle)
                .setContentText("This one belongs to the download service and must not move.")
                .setAutoCancel(true)
                .build()
        )
        Thread.sleep(300)

        val clip = File(target.filesDir, "notification-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { input ->
            clip.outputStream().use { input.copyTo(it) }
        }
        val destination = File(target.filesDir, "notification-result.mp4").apply { delete() }

        ExportService.start(
            target,
            ExportRequest(
                inputUri = Uri.fromFile(clip).toString(),
                outputUri = Uri.fromFile(destination).toString(),
                outputName = "notification-captions.mp4",
                cues = listOf(
                    ExportCue(0, 1_200, listOf("So the first thing I want to ask about")),
                    ExportCue(1_200, 2_600, listOf("is the winter launch, and how close it was.")),
                    ExportCue(2_600, 4_000, listOf("We moved it twice and the team still shipped."))
                )
            )
        )

        // Wait for the finished notification to appear, not for a call to return.
        val deadline = System.currentTimeMillis() + 4 * 60_000
        var done: StatusBarNotification? = null
        while (System.currentTimeMillis() < deadline) {
            // The channel matters as much as the id: with the ids collided, an
            // unrelated notification on another channel carried the same number
            // and this loop stopped on it while the export was still running.
            done = active().firstOrNull {
                it.id == NotificationIds.EXPORT_DONE && it.notification.channelId == exportChannel
            }
            if (done != null) break
            Thread.sleep(500)
        }
        // The shade settles a moment after the last update; give it that moment
        // rather than catching it mid-swap and calling that a bug. On API 35 the
        // system leaves a placeholder of its own on the export channel (id
        // 2147483647, empty title, not ongoing) while the service is still alive
        // after its notification was replaced, so settling means the channel
        // holds the finished one alone. How long that took is written down, so a
        // pass cannot hide a bar that sat there for ten seconds.
        val settleStart = System.currentTimeMillis()
        val beforeSettle = active().count { it.notification.channelId == exportChannel }
        val settleDeadline = settleStart + 15_000
        while (System.currentTimeMillis() < settleDeadline) {
            if (active().count { it.notification.channelId == exportChannel } <= 1) break
            Thread.sleep(250)
        }
        val settleMs = System.currentTimeMillis() - settleStart

        val after = active()
        report.appendLine("export-channel notifications before settling: $beforeSettle")
        report.appendLine("settle time ms: $settleMs")
        report.appendLine("finished notification present: ${done != null}")
        fun ongoing(n: Notification) = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0
        fun title(n: Notification) =
            n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        after.sortedBy { it.id }.forEach {
            report.appendLine(
                "  id=${it.id} channel=${it.notification.channelId} " +
                    "ongoing=${ongoing(it.notification)} title=\"${title(it.notification)}\""
            )
        }
        // The system posts a transient entry of its own on our channel while a
        // foreground service is alive after its notification was replaced: id
        // Integer.MAX_VALUE, no title, not ongoing. It is not the app's, it
        // carries no words a person could read, and it goes when the process
        // does. Everything the app posts has a title and one of our ids, so the
        // count excludes exactly that entry and nothing else - and how many of
        // them were there is written down rather than silently tolerated.
        fun systemPlaceholder(n: StatusBarNotification) =
            n.id == Int.MAX_VALUE && title(n.notification).isEmpty() && !ongoing(n.notification)
        val exportOnes = after.filter {
            it.notification.channelId == exportChannel && !systemPlaceholder(it)
        }
        val placeholders = after.count {
            it.notification.channelId == exportChannel && systemPlaceholder(it)
        }
        val leftOverProgress = after.filter {
            it.id == NotificationIds.EXPORT_ONGOING ||
                (ongoing(it.notification) && it.notification.channelId == exportChannel)
        }
        val standIn = after.firstOrNull {
            it.id == NotificationIds.MODEL_DONE && it.notification.channelId == downloadsChannel
        }
        val standInTitleNow = standIn?.let { title(it.notification) }

        report.appendLine("export notifications left: ${exportOnes.size}")
        report.appendLine("system placeholders on the export channel: $placeholders")
        report.appendLine("ongoing export notifications left: ${leftOverProgress.size}")
        report.appendLine("stand-in survived: ${standIn != null}, title now \"$standInTitleNow\"")
        File(outDir, "export-notification-report.txt").writeText(report.toString())

        val legs = listOf(
            ProofLegs.Leg("finished notification").also {
                if (done != null) it.passed("posted as id ${NotificationIds.EXPORT_DONE}")
                else it.failed("no finished notification within four minutes")
            },
            ProofLegs.Leg("nothing left spinning").also {
                if (leftOverProgress.isEmpty()) it.passed("no ongoing export notification remains")
                else it.failed("still in the shade: " + leftOverProgress.joinToString { "id=${it.id}" })
            },
            ProofLegs.Leg("one notification for one export").also {
                if (exportOnes.size == 1) it.passed("exactly one on the export channel")
                else it.failed("${exportOnes.size} on the export channel: " + exportOnes.joinToString { "id=${it.id}" })
            },
            ProofLegs.Leg("another service's notification").also {
                if (standIn != null && standInTitleNow == standInTitle) it.passed("the download's notification was not touched")
                else it.failed("the download's notification was cancelled or overwritten (title now \"$standInTitleNow\")")
            }
        )
        try {
            ProofLegs.require(legs, report)
        } finally {
            File(outDir, "export-notification-report.txt").writeText(report.toString())
        }
    }
}
