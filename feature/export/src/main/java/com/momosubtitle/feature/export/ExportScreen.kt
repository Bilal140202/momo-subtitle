package com.momosubtitle.feature.export

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.momosubtitle.core.processing.ExportProgress
import com.momosubtitle.core.render.CaptionBurner
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.render.TimedCaption
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.ui.Radius
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.ui.TallyAmber
import kotlinx.coroutines.delay
import java.io.File

/** A video quality to write, with the bitrate it aims at. */
private data class Quality(val label: String, val videoKbps: Int, val audioKbps: Int)

private val QUALITIES = listOf(
    Quality("Same as source", 0, 0),
    Quality("High", 8_000, 192),
    Quality("Balanced", 4_000, 128),
    Quality("Small", 2_000, 96)
)

/** What the render is doing, in the order it does it. */
private enum class Stage(val label: String) {
    PREPARE("Preparing the video"),
    RENDER("Drawing the captions on every frame"),
    SAVE("Saving the file")
}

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
    var stage by remember { mutableStateOf<Stage?>(null) }
    var percent by remember { mutableStateOf(0) }
    var timeLeft by remember { mutableStateOf<String?>(null) }
    var savedName by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val progress = remember { ExportProgress() }
    val burner = remember { CaptionBurner(context) }
    val style = remember { CaptionStyle.CLEAN }

    // The clock the renderer reports against, ticked while a render is running,
    // so the time left moves even when a callback is slow to arrive.
    LaunchedEffect(stage) {
        while (stage == Stage.RENDER || stage == Stage.SAVE) {
            timeLeft = progress.timeLeftLabel() ?: progress.elapsedLabel(System.currentTimeMillis())
            percent = progress.percent()
            delay(500)
        }
    }

    fun outputName(): String {
        val base = projectName.substringBeforeLast('.').ifBlank { "subtitles" }
        return "$base-captions.mp4"
    }

    fun startExport(uri: Uri) {
        val cacheFile = File(context.cacheDir, "export-${System.currentTimeMillis()}.mp4")
        savedName = null
        savedUri = null
        error = null
        stage = Stage.PREPARE
        percent = 0
        timeLeft = null
        progress.start(System.currentTimeMillis())
        burner.start(
            inputUri = Uri.parse(mediaUri),
            outputFile = cacheFile,
            captions = cues.map { TimedCaption(it.startMs, it.endMs, it.lines) },
            style = style,
            callback = object : CaptionBurner.Callback {
                override fun onProgress(fraction: Float) {
                    stage = Stage.RENDER
                    progress.update(fraction, System.currentTimeMillis())
                }

                override fun onSuccess(result: CaptionBurner.Result) {
                    stage = Stage.SAVE
                    val written = runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            result.outputFile.inputStream().use { it.copyTo(out) }
                            out.flush()
                        } ?: error("Could not open the destination for writing")
                    }
                    result.outputFile.delete()
                    written.fold(
                        onSuccess = {
                            stage = null
                            percent = 100
                            timeLeft = null
                            savedName = outputName()
                            savedUri = uri
                        },
                        onFailure = {
                            stage = null
                            error = it.message ?: "Could not save the video"
                        }
                    )
                }

                override fun onError(message: String) {
                    cacheFile.delete()
                    stage = null
                    error = message
                }
            }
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
            stage != null -> RunningExport(
                stage = stage!!,
                percent = percent,
                timeLeft = timeLeft,
                onCancel = {
                    burner.cancel()
                    stage = null
                    error = null
                }
            )

            savedName != null -> DoneExport(
                name = savedName!!,
                uri = savedUri,
                onAnother = {
                    savedName = null
                    savedUri = null
                    percent = 0
                }
            )

            else -> {
                Text("Quality", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(Spacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    QUALITIES.forEach { option ->
                        FilterChip(
                            selected = quality == option,
                            onClick = { quality = option },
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

                error?.let {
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
private fun RunningExport(stage: Stage, percent: Int, timeLeft: String?, onCancel: () -> Unit) {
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
                    timeLeft ?: "just started",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(Spacing.md))
            ExportBar(percent / 100f)
            Spacer(Modifier.height(Spacing.lg))
            Stage.entries.forEach { entry ->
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
            Spacer(Modifier.height(Spacing.sm))
            OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(Radius.card)) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun DoneExport(name: String, uri: Uri?, onAnother: () -> Unit) {
    val context = LocalContext.current
    Column {
        Text("Saved $name", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(Spacing.sm))
        Text(
            "The captions are on the frames, so the file plays anywhere.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(Spacing.lg))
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
