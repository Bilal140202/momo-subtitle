package com.momosubtitle.feature.export

import android.Manifest
import java.io.File
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.app.NotificationManagerCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.export.ExportCue
import com.momosubtitle.core.common.export.ExportJob
import com.momosubtitle.core.common.export.ExportRequest
import com.momosubtitle.core.common.export.ExportStage
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.ui.Radius
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.ui.TallyAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** A video quality to write, with the bitrate it aims at. */
private data class Quality(val id: String, val label: String, val videoKbps: Int, val audioKbps: Int)

private val QUALITIES = listOf(
    Quality("source", "Same as source", 0, 0),
    Quality("high", "High", 8_000, 192),
    Quality("balanced", "Balanced", 4_000, 128),
    Quality("small", "Small", 2_000, 96)
)

/**
 * Exporting on its own screen, with progress measured from the render.
 *
 * The old way was a card in the processing screen and a dialog in the editor,
 * both of which could only say "rendering 42%". This screen says which of the
 * three stages is running, how much of the whole it has done, and how long is
 * left from the rate the renderer is actually achieving. The time left is blank
 * until that rate exists, because a made-up number is worse than no number.
 */
@Composable
fun ExportScreen(
    projectName: String,
    mediaUri: String,
    cues: List<Cue>,
    durationMs: Long?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Where the file goes. Tests pass a file in the app's own storage. */
    destinationOverride: Uri? = null
) {
    val context = LocalContext.current

    var quality by remember { mutableStateOf(QUALITIES[0]) }
    var captionStyle by remember { mutableStateOf("clean") }
    val scope = rememberCoroutineScope()

    // The last quality used, so the second export does not start from scratch.
    LaunchedEffect(Unit) {
        val current = runCatching { Graph.settings.current() }.getOrNull()
        QUALITIES.firstOrNull { it.id == current?.exportQuality }?.let { quality = it }
        current?.captionStyle?.let { captionStyle = it }
    }
    var notificationsOff by remember { mutableStateOf(false) }
    val job by ExportJob.state.collectAsState()

    // Asked once, when the first export starts. Without it the burn still runs
    // and still saves the file; the user just cannot watch it from the shade.
    val askNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsOff = !granted }

    fun outputName(): String {
        val base = projectName.substringBeforeLast('.').ifBlank { "subtitles" }
        return "$base-captions.mp4"
    }

    /**
     * The burn does not happen here. This hands the work to the export service
     * and watches the state it publishes, so swiping Momo away does not take the
     * render with it.
     */
    fun startExport(uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
            notificationsOff = !allowed
            if (!allowed) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Graph.export.start(
            context,
            ExportRequest(
                inputUri = mediaUri,
                outputUri = uri.toString(),
                outputName = outputName(),
                cues = cues.map { ExportCue(it.startMs, it.endMs, it.lines) },
                videoKbps = quality.videoKbps,
                captionStyle = captionStyle
            )
        )
    }

    val destination = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri -> if (uri != null) startExport(uri) }

    Column(modifier.fillMaxSize().padding(horizontal = Spacing.xl)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Spacer(Modifier.width(Spacing.sm))
            Text("Export", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        Text(
            projectName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(Spacing.xl))

        when {
            job.running -> RunningExport(
                stage = job.stage ?: ExportStage.PREPARE,
                percent = job.percent,
                detail = job.detail,
                notificationsOff = notificationsOff,
                onCancel = { Graph.export.cancel(context) }
            )

            // Only this project's own file counts as done here. The job state is
            // process-wide, so without this the screen for one project showed the
            // finished card for whatever was exported last - a screenshot caught
            // it saying "Saved notification-captions.mp4" at the top of
            // export-clip.mp4's screen.
            job.savedName != null && job.savedName == outputName() -> DoneExport(
                name = job.savedName!!,
                uri = job.savedUri?.let(Uri::parse),
                captions = cues.size,
                onAnother = { ExportJob.reset() }
            )

            else -> {
                Text("Quality", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(Spacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    QUALITIES.forEach { option ->
                        FilterChip(
                            selected = quality == option,
                            onClick = {
                                quality = option
                                scope.launch { Graph.settings.setExportQuality(option.id) }
                            },
                            shape = RoundedCornerShape(Radius.chip),
                            label = {
                                Row(Modifier.fillMaxWidth()) {
                                    Text(option.label, Modifier.weight(1f))
                                    Text(
                                        estimate(option, durationMs),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(Modifier.height(Spacing.xl))
                Button(
                    enabled = cues.isNotEmpty() && mediaUri.isNotBlank(),
                    onClick = {
                        val fixed = destinationOverride
                        if (fixed != null) startExport(fixed) else destination.launch(outputName())
                    },
                    shape = RoundedCornerShape(Radius.card),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) { Text("Export video with captions") }

                job.error?.let {
                    Spacer(Modifier.height(Spacing.md))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun RunningExport(
    stage: ExportStage,
    percent: Int,
    detail: String?,
    notificationsOff: Boolean,
    onCancel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(Radius.card),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(Spacing.xl)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$percent%", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    detail ?: "just started",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(Spacing.md))
            ExportBar(percent / 100f)
            Spacer(Modifier.height(Spacing.lg))
            ExportStage.entries.forEach { entry ->
                val active = entry == stage
                val done = entry.ordinal < stage.ordinal
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            active -> MaterialTheme.colorScheme.onSurface
                            done -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        }
                    )
                    if (active) {
                        Spacer(Modifier.width(Spacing.sm))
                        // The tally light: the only amber on this screen.
                        Surface(color = TallyAmber, shape = RoundedCornerShape(50)) {
                            Spacer(Modifier.width(6.dp).height(6.dp))
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
            }
            Spacer(Modifier.height(Spacing.md))
            // The one thing a user needs to know before they leave the screen:
            // the work keeps going, and the only way to lose it is to force stop.
            Text(
                if (notificationsOff) {
                    "You can leave Momo while this runs. Notifications are off, so the progress will not appear in the shade. Force-stopping Momo cancels the export."
                } else {
                    "You can leave Momo while this runs. The progress stays in the notification. Force-stopping Momo cancels the export."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.sm))
            OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(Radius.card)) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun DoneExport(name: String, uri: Uri?, captions: Int, onAnother: () -> Unit) {
    val context = LocalContext.current
    // The payoff of this screen is a file with captions burned into it, so the
    // screen shows the file: its own first frame, how big it is, how many
    // captions went in. A line of text saying "saved" does not show anybody
    // what they got.
    var poster by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var bytes by remember(uri) { mutableStateOf(0L) }
    LaunchedEffect(uri) {
        val media = uri ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            bytes = runCatching {
                if (media.scheme == null || media.scheme == "file") {
                    File(media.path.orEmpty()).length()
                } else {
                    context.contentResolver.openFileDescriptor(media, "r")?.use { it.statSize } ?: 0L
                }
            }.getOrDefault(0L)
            poster = firstFrame(context, media)
            android.util.Log.i("MomoExportDone", "uri=$media bytes=$bytes frame=${poster != null}")
        }
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(Radius.card),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(width = 64.dp, height = 96.dp)
            ) {
                poster?.let { frame ->
                    Image(
                        bitmap = remember(frame) { frame.asImageBitmap() },
                        contentDescription = "First frame of the exported file",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.width(Spacing.md))
            Column {
                Text("Saved $name", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        if (captions > 0) "$captions caption${if (captions == 1) "" else "s"}" else null,
                        if (bytes > 0) "%.1f MB".format(bytes / (1024.0 * 1024.0)) else null
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            "The captions are on the frames, so the file plays anywhere.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(Spacing.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Button(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "video/mp4")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                },
                shape = RoundedCornerShape(Radius.card),
                enabled = uri != null
            ) { Text("Play") }
            // The loop used to dead-end here: the file was written, the
            // notification could play it, and the only way to send it to anyone
            // was to go find it in the Files app. This is the same one tap the
            // person came for.
            OutlinedButton(
                onClick = { uri?.let { shareExport(context, it) } },
                shape = RoundedCornerShape(Radius.card),
                enabled = uri != null,
                modifier = Modifier.testTag("share-export")
            ) { Text("Share") }
        }
        Spacer(Modifier.height(Spacing.sm))
        TextButton(onClick = onAnother) { Text("Export another") }
    }
}

@Composable
private fun ExportBar(fraction: Float) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val h = size.height
        val r = h / 2f
        drawLine(track, Offset(r, r), Offset(size.width - r, r), strokeWidth = h, cap = StrokeCap.Round)
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            drawLine(
                TallyAmber,
                Offset(r, r),
                Offset((size.width - 2 * r) * f + r, r),
                strokeWidth = h,
                cap = StrokeCap.Round
            )
        }
    }
}

/** "about 42 MB", from the clip's own length and the preset's bitrate. */
private fun estimate(quality: Quality, durationMs: Long?): String {
    if (quality.videoKbps == 0) return "keeps the original"
    if (durationMs == null || durationMs <= 0) return "size unknown"
    val bytes = (quality.videoKbps + quality.audioKbps).toLong() * 1000 / 8 * (durationMs / 1000)
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1) "about ${mb.toInt()} MB" else "under 1 MB"
}

/** The first frame of the file that was just written, for the done screen. */
private fun firstFrame(context: Context, uri: Uri): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        if (uri.scheme == null || uri.scheme == "file") {
            retriever.setDataSource(uri.path ?: uri.toString())
        } else {
            retriever.setDataSource(context, uri)
        }
        retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    } catch (e: Exception) {
        android.util.Log.i("MomoExportDone", "frame failed: ${e.javaClass.simpleName} ${e.message}")
        null
    } finally {
        runCatching { retriever.release() }
    }
}
