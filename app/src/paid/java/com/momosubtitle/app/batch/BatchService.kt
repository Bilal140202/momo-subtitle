package com.momosubtitle.app.batch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.momosubtitle.core.common.AppServicesBridge
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.batch.BatchItem
import com.momosubtitle.core.common.batch.BatchJob
import com.momosubtitle.core.common.batch.BatchNames
import com.momosubtitle.core.common.batch.BatchQueue
import com.momosubtitle.core.common.batch.BatchRequest
import com.momosubtitle.core.common.batch.BatchStatus
import com.momosubtitle.core.common.export.ExportJob
import com.momosubtitle.core.common.export.ExportRequest
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.storage.MomoPaths
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.subtitles.CueBuilder
import com.momosubtitle.core.subtitles.SrtFormatter
import com.momosubtitle.core.subtitles.SubtitleSegment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Walks the batch queue while the phone is in a pocket.
 *
 * Each clip goes through the same pipeline a single video does - the transcription
 * service, then the caption builder, then the burner - but nobody is watching, so
 * the rules are the ones [BatchQueue] enforces: the queue moves on from a failure,
 * a finished clip is never redone, and the run survives the screen going away.
 *
 * What it does not survive is a force-stop, which kills the process and everything
 * in it. That is said on the screen before a run starts, the same as the export.
 */
class BatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Batch runs", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress of a batch run"
                setShowBadge(false)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            stopEverything("Cancelled")
            return START_NOT_STICKY
        }
        val request = BatchJob.pendingRequest
        if (request == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        BatchJob.pendingRequest = null
        startInForeground("Starting the batch")
        holdCpuAwake()
        scope.launch { runBatch(request) }
        return START_NOT_STICKY
    }

    private suspend fun runBatch(request: BatchRequest) {
        val run = BatchQueue.start(request.sources, request.settings)
        BatchJob.begin(run.snapshot)
        var message: String? = null
        try {
            while (true) {
                val item = run.next() ?: break
                BatchJob.show(run.snapshot, item.name)
                notify("Batch: ${run.finishedCount + 1} of ${run.total}", item.name)
                try {
                    val index = run.snapshot.indexOfFirst { it.id == item.id } + 1
                    val prepared = transcribeAndWriteCaptions(request, item, index)
                    var videoUri: String? = null
                    if (request.settings.wantVideo) {
                        run.mark(item.id, BatchStatus.EXPORTING, captionFile = prepared.captionFile)
                        BatchJob.show(run.snapshot, item.name)
                        videoUri = burn(request, item, index, prepared.cues)
                    }
                    run.done(item.id, prepared.captionFile, videoUri)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    run.fail(item.id, t.message ?: t.javaClass.simpleName)
                }
                BatchJob.show(run.snapshot, null)
            }
            message = when {
                run.total == 0 -> "There were no videos in that folder."
                run.failedCount == 0 -> "Done: ${run.finishedCount} of ${run.total} clips."
                else -> "Done: ${run.finishedCount - run.failedCount} of ${run.total} clips, ${run.failedCount} could not be finished."
            }
        } catch (ce: CancellationException) {
            message = "Stopped."
            throw ce
        } catch (t: Throwable) {
            message = "The batch stopped: ${t.message ?: t.javaClass.simpleName}"
        } finally {
            BatchJob.end(run.snapshot, message)
            stopEverything(message)
        }
    }

    /** Transcribe one clip and write its caption file. Returns the caption's URI. */
    private class Prepared(val captionFile: String?, val cues: List<Cue>)

    private suspend fun transcribeAndWriteCaptions(
        request: BatchRequest,
        item: BatchItem,
        index: Int
    ): Prepared {
        val db = Graph.database
        val now = System.currentTimeMillis()
        val projectId = MomoPaths.newId()
        val runId = MomoPaths.newId()

        db.projectDao().insert(
            ProjectEntity(
                id = projectId,
                name = item.name,
                mediaUri = item.id,
                mediaName = item.name,
                durationSec = 0.0,
                createdAt = now
            )
        )
        db.runDao().insert(
            TranscriptionRunEntity(
                id = runId,
                projectId = projectId,
                modelId = request.modelId,
                mode = "transcribe",
                language = request.settings.language,
                chunkSeconds = 30,
                status = RunStatus.QUEUED.name,
                stage = "Queued",
                totalChunks = 0,
                doneChunks = 0,
                detectedLanguage = null,
                errorMessage = null,
                createdAt = now,
                updatedAt = now,
                withOriginal = false,
                targetLanguage = "none"
            )
        )

        val transcription = checkNotNull(AppServicesBridge.transcription) {
            "the transcription runner is not installed"
        }
        transcription.start(this, runId)

        val deadline = System.currentTimeMillis() + PER_CLIP_MILLIS
        var status = ""
        while (true) {
            val current = db.runDao().get(runId)
            status = current?.status.orEmpty()
            if (status == RunStatus.DONE.name || status == RunStatus.PARTIAL.name) break
            if (status == RunStatus.FAILED.name || status == RunStatus.CANCELLED.name) {
                throw IllegalStateException(current?.errorMessage ?: "the transcription $status")
            }
            if (System.currentTimeMillis() > deadline) {
                throw IllegalStateException("the transcription took longer than ${PER_CLIP_MILLIS / 60000} minutes")
            }
            delay(POLL_MILLIS)
        }

        val segments = db.segmentDao().forRun(runId).map {
            SubtitleSegment(
                startMs = it.startMs,
                endMs = it.endMs,
                text = it.englishText.ifBlank { it.originalText.orEmpty() },
                originalText = it.originalText,
                sourceChunk = it.sourceChunk
            )
        }
        val cues = CueBuilder.build(segments)
        if (cues.isEmpty()) throw IllegalStateException("no captions came out of that clip")
        if (!request.settings.wantCaptions) return Prepared(null, cues)

        val name = BatchNames.captionFile(item.id, index)
        val dir = File(request.captionDir).apply { mkdirs() }
        val file = File(dir, name)
        file.writeText(SrtFormatter.format(cues))
        return Prepared(file.absolutePath, cues)
    }

    /** Burn one clip and put the video where the gallery can see it. */
    private suspend fun burn(
        request: BatchRequest,
        item: BatchItem,
        index: Int,
        cues: List<Cue>
    ): String? {
        val name = BatchNames.videoFile(item.id, index)

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Momo Subtitle")
            }
        }
        val outputUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("could not create the video file")

        ExportJob.pendingRequest = ExportRequest(
            inputUri = item.id,
            outputUri = outputUri.toString(),
            outputName = name,
            cues = cues.map { com.momosubtitle.core.common.export.ExportCue(it.startMs, it.endMs, it.lines) },
            captionStyle = request.settings.captionStyle
        )
        val export = checkNotNull(AppServicesBridge.export) { "the export runner is not installed" }
        export.start(this, ExportJob.pendingRequest!!)

        val deadline = System.currentTimeMillis() + PER_CLIP_MILLIS
        while (true) {
            val state = ExportJob.state.value
            if (!state.running && state.savedUri != null) return outputUri.toString()
            if (!state.running && state.error != null) throw IllegalStateException(state.error)
            if (System.currentTimeMillis() > deadline) throw IllegalStateException("the burn took longer than the limit")
            delay(POLL_MILLIS)
        }
    }

    private fun startInForeground(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Momo Subtitle batch")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun notify(title: String, text: String) {
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        )
    }

    private fun holdCpuAwake() {
        val power = getSystemService(PowerManager::class.java)
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "momo:batch").apply {
            setReferenceCounted(false)
            acquire(MAX_RUN_MILLIS)
        }
    }

    private fun stopEverything(message: String?) {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        if (message != null) {
            getSystemService(NotificationManager::class.java).notify(
                NOTIFICATION_DONE,
                NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentTitle("Batch finished")
                    .setContentText(message)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setAutoCancel(true)
                    .build()
            )
        }
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "batch"
        private const val NOTIFICATION_ID = 47
        private const val NOTIFICATION_DONE = 48
        private const val POLL_MILLIS = 2_000L
        private const val PER_CLIP_MILLIS = 60L * 60L * 1000L
        private const val MAX_RUN_MILLIS = 6L * 60L * 60L * 1000L
        const val ACTION_CANCEL = "com.momosubtitle.app.action.CANCEL_BATCH"

        /**
         * Starts a run, or refuses one. Returns false when a batch is already
         * running; [BatchJob.claim] has then put the reason in the state the
         * screen shows, and nothing is started.
         */
        fun start(context: Context, request: BatchRequest): Boolean {
            if (BatchJob.claim(request) != null) return false
            val intent = Intent(context, BatchService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            return true
        }

        fun cancel(context: Context) {
            context.startService(Intent(context, BatchService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
