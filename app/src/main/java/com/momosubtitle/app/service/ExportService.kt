package com.momosubtitle.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.momosubtitle.app.MainActivity
import com.momosubtitle.app.R
import com.momosubtitle.core.common.export.ExportJob
import com.momosubtitle.core.common.export.ExportRequest
import com.momosubtitle.core.common.export.ExportStage
import com.momosubtitle.core.processing.ExportProgress
import com.momosubtitle.core.render.CaptionBurner
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.render.TimedCaption
import java.io.File

/**
 * Exports a video with the captions burned in, from a foreground service, so the
 * burn survives the app being swiped away.
 *
 * The old export lived in the screen: leaving the app killed the burn and the
 * user lost the work. Here the burn runs on its own thread with the process held
 * up by a `mediaProcessing` foreground service, the notification carries the same
 * measured percentage the screen shows, and the finished file gets a notification
 * with a Play action.
 *
 * Force-stopping Momo cancels the export. A force-stop kills the process and
 * nothing in the app survives that, so the screen says so before it starts.
 */
class ExportService : Service() {

    private var thread: HandlerThread? = null
    private var burner: CaptionBurner? = null
    private var cacheFile: File? = null
    private val progress = ExportProgress()
    private var request: ExportRequest? = null
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Video export",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progress of an export running in the background"
                setShowBadge(false)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelBurn()
            return START_NOT_STICKY
        }
        val req = ExportJob.pendingRequest
        if (req == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        ExportJob.pendingRequest = null
        request = req
        finished = false
        progress.start(SystemClock.elapsedRealtime())
        ExportJob.begin()
        promote(0, ExportStage.PREPARE, null)
        startBurn(req)
        return START_NOT_STICKY
    }

    private fun startBurn(req: ExportRequest) {
        val worker = HandlerThread("momo-export").also { it.start() }
        thread = worker
        val handler = Handler(worker.looper)
        val file = File(cacheDir, "export-${System.currentTimeMillis()}.mp4")
        cacheFile = file

        // A mediaProcessing service gets six hours from the platform before it is
        // stopped for us, and Android 14 and below never call onTimeout at all, so
        // a stuck burn is ours to end rather than the system's to reap.
        handler.postDelayed(
            { timeout("The export took too long and was stopped.") },
            MAX_BURN_MILLIS
        )

        handler.post {
            val b = CaptionBurner(this, worker.looper)
            burner = b
            b.start(
                inputUri = Uri.parse(req.inputUri),
                outputFile = file,
                captions = req.cues.map { TimedCaption(it.startMs, it.endMs, it.lines) },
                style = CaptionStyle.byId(req.captionStyle),
                videoKbps = req.videoKbps,
                callback = object : CaptionBurner.Callback {
                    override fun onProgress(fraction: Float) {
                        val now = SystemClock.elapsedRealtime()
                        progress.update(fraction, now)
                        val detail = progress.timeLeftLabel() ?: progress.elapsedLabel(now)
                        promote(progress.percent(), ExportStage.RENDER, detail)
                    }

                    override fun onSuccess(result: CaptionBurner.Result) {
                        promote(100, ExportStage.SAVE, null)
                        val written = runCatching {
                            contentResolver.openOutputStream(Uri.parse(req.outputUri))?.use { out ->
                                result.outputFile.inputStream().use { it.copyTo(out) }
                                out.flush()
                            } ?: error("Could not open the destination for writing")
                        }
                        result.outputFile.delete()
                        written.fold(
                            onSuccess = { complete(req) },
                            onFailure = { fail(it.message ?: "Could not save the video") }
                        )
                    }

                    override fun onError(message: String) {
                        fail(message)
                    }
                }
            )
        }
    }

    private fun complete(req: ExportRequest) {
        if (finished) return
        finished = true
        ExportJob.finished(req.outputName, req.outputUri)
        getSystemService(NotificationManager::class.java).apply {
            cancel(NOTIFICATION_ONGOING)
            notify(NOTIFICATION_DONE, doneNotification(req.outputName, Uri.parse(req.outputUri)))
        }
        shutdown()
    }

    private fun fail(message: String) {
        if (finished) return
        finished = true
        ExportJob.failed(message)
        cacheFile?.delete()
        getSystemService(NotificationManager::class.java).apply {
            cancel(NOTIFICATION_ONGOING)
            notify(NOTIFICATION_DONE, failedNotification(message))
        }
        shutdown()
    }

    private fun timeout(message: String) {
        burner?.cancel()
        fail(message)
    }

    private fun cancelBurn() {
        if (finished) {
            stopSelf()
            return
        }
        finished = true
        burner?.cancel()
        cacheFile?.delete()
        ExportJob.cancelled()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ONGOING)
        shutdown()
    }

    /** Android 15 calls this when the six-hour budget for the service runs out. */
    override fun onTimeout(startId: Int) {
        timeout("The export took too long and was stopped.")
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        timeout("The export took too long and was stopped.")
    }

    private fun shutdown() {
        thread?.quitSafely()
        thread = null
        burner = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        thread?.quitSafely()
        thread = null
        super.onDestroy()
    }

    /**
     * The screen and the notification show the same numbers: one state object,
     * one source, and the notification is only a renderer of it.
     */
    private fun promote(percent: Int, stage: ExportStage, detail: String?) {
        ExportJob.progress(stage, percent, detail)
        // One short line, two facts: the number and the time left. The stage stays
        // on the screen, because a subtext collapses the notification into a single
        // row and the number then gets cut off by the file name next to it.
        val text = listOfNotNull("$percent%", detail).joinToString(" · ")
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            // With a progress bar the shade puts the title and the text on one
            // row, so a long file name leaves the text nothing. The number and the
            // time left take the title; the file name is on the finished one.
            .setContentTitle("Exporting $percent%")
            .setContentText(detail ?: stage.label)
            .setContentIntent(openApp())
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setProgress(100, percent, false)
            .addAction(0, "Cancel", cancelIntent())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ONGOING,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            )
        } else {
            startForeground(NOTIFICATION_ONGOING, notification)
        }
    }

    private fun doneNotification(name: String, uri: Uri): Notification {
        // A file:// path cannot leave the process in an Intent, and building a
        // PendingIntent from one throws. Anything in our own storage goes out
        // through the provider instead; a document the user picked is already a
        // content:// URI and is handed on as it is.
        val shareable = shareableUri(uri)
        val play = PendingIntent.getActivity(
            this,
            REQUEST_PLAY,
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(shareable, "video/mp4")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Saved $name")
            .setContentText("Your video with captions is ready to play.")
            .setContentIntent(play)
            .setAutoCancel(true)
            .addAction(0, "Play", play)
            .build()
    }

    private fun shareableUri(uri: Uri): Uri = if (uri.scheme == "file") {
        val path = uri.path
        if (path == null) uri else runCatching {
            FileProvider.getUriForFile(this, "$packageName.files", File(path))
        }.getOrDefault(uri)
    } else {
        uri
    }

    private fun failedNotification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Export stopped")
            .setContentText(message)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        REQUEST_OPEN,
        Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun cancelIntent(): PendingIntent = PendingIntent.getService(
        this,
        REQUEST_CANCEL,
        Intent(this, ExportService::class.java).setAction(ACTION_CANCEL),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    companion object {
        private const val CHANNEL_ID = NotificationIds.CHANNEL_EXPORT
        private const val NOTIFICATION_ONGOING = NotificationIds.EXPORT_ONGOING
        private const val NOTIFICATION_DONE = NotificationIds.EXPORT_DONE
        private const val REQUEST_OPEN = NotificationIds.REQUEST_EXPORT_OPEN
        private const val REQUEST_CANCEL = NotificationIds.REQUEST_EXPORT_CANCEL
        private const val REQUEST_PLAY = NotificationIds.REQUEST_EXPORT_PLAY
        private const val ACTION_CANCEL = "com.momosubtitle.action.CANCEL_EXPORT"
        private const val MAX_BURN_MILLIS = 6L * 60L * 60L * 1000L

        fun start(context: Context, request: ExportRequest) {
            ExportJob.pendingRequest = request
            context.startForegroundService(Intent(context, ExportService::class.java))
        }

        fun cancel(context: Context) {
            context.startService(
                Intent(context, ExportService::class.java).setAction(ACTION_CANCEL)
            )
        }
    }
}
