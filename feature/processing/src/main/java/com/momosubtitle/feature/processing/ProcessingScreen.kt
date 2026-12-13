package com.momosubtitle.feature.processing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.common.job.ChunkStatus
import com.momosubtitle.core.common.job.RunProgress
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.subtitles.CueBuilder
import com.momosubtitle.core.subtitles.SubtitleSegment
import com.momosubtitle.core.ui.Aqua
import com.momosubtitle.core.ui.ErrRed
import com.momosubtitle.core.ui.InfoBlue
import com.momosubtitle.core.ui.MonoBody
import com.momosubtitle.core.ui.MonoSmall
import com.momosubtitle.core.ui.OkGreen
import com.momosubtitle.core.ui.Radius
import com.momosubtitle.core.ui.Slate500
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.ui.WarnAmber
import com.momosubtitle.feature.export.BurnInExportCard
import com.momosubtitle.feature.export.SubtitleFileExporter
import com.momosubtitle.feature.export.SubtitleFormat
import kotlinx.coroutines.launch

/**
 * Processing dashboard (blueprint section 7): hero progress with percent +
 * stage stepper, per-chunk counts, pause/resume/cancel via the foreground
 * service (works in background), failed chunk reasons, live caption preview.
 */
@Composable
fun ProcessingScreen(runId: String, onBack: () -> Unit, onOpenStudio: (String) -> Unit) {
    val db = Graph.database
    val run by db.runDao().observe(runId).collectAsState(initial = null)
    val projects by db.projectDao().observeAll().collectAsState(initial = emptyList())
    val chunks by db.chunkDao().observeForRun(runId).collectAsState(initial = emptyList())
    val segments by db.segmentDao().observeForRun(runId).collectAsState(initial = emptyList())

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = remember { SubtitleFileExporter(context) }
    val project = projects.firstOrNull { it.id == run?.projectId }

    fun cues(): List<com.momosubtitle.core.subtitles.Cue> {
        val bilingual = run?.withOriginal == true
        val built = CueBuilder.build(
            segments.map {
                SubtitleSegment(
                    it.startMs,
                    it.endMs,
                    it.englishText.ifBlank { it.originalText.orEmpty() },
                    if (bilingual) it.originalText else null
                )
            }
        )
        return if (bilingual) com.momosubtitle.core.subtitles.Bilingual.withOriginalLine(built) else built
    }

    val srtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri -> uri?.let { u -> scope.launch { exporter.write(u, SubtitleFormat.SRT, cues()) } } }
    val vttLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/vtt")
    ) { uri -> uri?.let { u -> scope.launch { exporter.write(u, SubtitleFormat.VTT, cues()) } } }
    val txtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> uri?.let { u -> scope.launch { exporter.write(u, SubtitleFormat.TXT, cues()) } } }

    val r = run
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text(
                    project?.name ?: "Processing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (r != null && r.status != RunStatus.DONE.name) r.stage else "Finished",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = Slate500
                )
            }
        }

        if (r == null) {
            Text("Run not found.", Modifier.padding(Spacing.xl))
            return
        }
        val status = RunStatus.safe(r.status)
        val activeStatus = status == RunStatus.QUEUED || status == RunStatus.EXTRACTING ||
            status == RunStatus.TRANSCRIBING || status == RunStatus.BUILDING
        // Every number on this card comes from here: the percentage, the bar, the
        // chunk pill and the done/failed/pending line. They used to be computed in
        // two places and could disagree.
        val progress = RunProgress.of(
            status = status,
            total = r.totalChunks,
            done = r.doneChunks,
            failed = r.failedChunks,
            running = 0,
            extractFraction = r.progressFraction
        )
        val animated by animateFloatAsState(
            targetValue = progress.fraction,
            animationSpec = tween(com.momosubtitle.core.ui.Motion.normal),
            label = "progress"
        )

        // ---- Hero progress block ----
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
        ) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${progress.percent}%",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (activeStatus) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.weight(1f))
                    StatusChip(status, progress)
                }
                Spacer(Modifier.height(Spacing.md))
                MomoProgressBar(
                    fraction = animated,
                    active = activeStatus,
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
                Spacer(Modifier.height(Spacing.md))
                StageStepper(r.stage)
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    if (progress.hasChunks) {
                        "${progress.done} of ${progress.total} chunks · ${r.modelId} · ${r.mode}"
                    } else {
                        "Preparing audio · ${r.modelId} · ${r.mode}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---- Controls (routed through the foreground service) ----
        Column(Modifier.padding(horizontal = Spacing.xl)) {
            when {
                activeStatus -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    OutlinedButton(
                        onClick = { Graph.transcription.pause(context, runId) },
                        shape = RoundedCornerShape(Radius.card),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Pause") }
                    TextButton(
                        onClick = { Graph.transcription.cancel(context, runId) },
                        modifier = Modifier.height(48.dp)
                    ) { Text("Cancel") }
                }
                status == RunStatus.PAUSED || status == RunStatus.PARTIAL || status == RunStatus.FAILED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Button(onClick = { Graph.transcription.resume(context, runId) }) {
                            Text(if (status == RunStatus.PAUSED) "Resume" else "Retry failed chunks")
                        }
                        TextButton(onClick = { Graph.transcription.cancel(context, runId) }) {
                            Text("Cancel")
                        }
                    }
                }
                else -> Unit
            }

            if (status == RunStatus.DONE || status == RunStatus.PARTIAL) {
                Spacer(Modifier.height(Spacing.lg))
                Button(
                    onClick = { onOpenStudio(runId) },
                    shape = RoundedCornerShape(Radius.card),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) { Text("Open Studio and fix any line", style = MaterialTheme.typography.labelLarge) }
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    "Export subtitles",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Button(
                        onClick = { srtLauncher.launch("${project?.name ?: "subtitles"}-en.srt") },
                        shape = RoundedCornerShape(Radius.card),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("SRT") }
                    OutlinedButton(
                        onClick = { vttLauncher.launch("${project?.name ?: "subtitles"}-en.vtt") },
                        shape = RoundedCornerShape(Radius.card),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("VTT") }
                    OutlinedButton(
                        onClick = { txtLauncher.launch("${project?.name ?: "subtitles"}-en.txt") },
                        shape = RoundedCornerShape(Radius.card),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("TXT") }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Subtitles export independently of the source video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (project != null && project.mediaUri.isNotBlank()) {
                    Spacer(Modifier.height(Spacing.lg))
                    BurnInExportCard(
                        mediaUri = project.mediaUri,
                        cues = cues(),
                        projectName = project.name
                    )
                }
            }

            if (progress.hasChunks) {
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    "${progress.done} done · ${progress.failed} failed · ${progress.pending} pending",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                chunks.filter { it.status == ChunkStatus.FAILED.name }.take(3).forEach { c ->
                    Text(
                        "Chunk ${c.index}: ${c.errorInfo ?: "error"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (segments.isNotEmpty()) {
                Text(
                    "Captions (${segments.size})",
                    Modifier.padding(top = Spacing.lg),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            items(segments, key = { it.id }) { seg ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(Modifier.fillMaxWidth().padding(Spacing.md)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            Text(
                                TimeFormat.stamp(seg.startMs),
                                style = MonoSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text("→", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                TimeFormat.stamp(seg.endMs),
                                style = MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            seg.englishText.ifBlank { seg.originalText ?: "" },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (seg.englishText.isNotBlank() && !seg.originalText.isNullOrBlank()) {
                            Text(
                                seg.originalText!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Spacing.huge)) }
        }
    }
}

/** Extract → Transcribe → Build stepper; highlighted from the live stage text. */
@Composable
private fun StageStepper(stage: String) {
    val s = stage.lowercase()
    val steps = listOf(
        "Extract" to (s.contains("extract")),
        "Transcribe" to (s.contains("whisper") || s.contains("transcrib") || s.contains("loading")),
        "Build" to (s.contains("rebuild") || s.contains("complete"))
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { i, (label, active) ->
            Box(
                Modifier
                    .size(8.dp)
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline,
                        CircleShape
                    )
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (i != steps.lastIndex) {
                Spacer(Modifier.width(10.dp))
            }
        }
    }
}

/** Status is always paired with a label — never color-only (docs/DESIGN_SYSTEM.md). */
/**
 * The progress bar, drawn here rather than taken from the Material component,
 * because at zero that one puts a round cap at the end of the track as a dot.
 * At 0% the user saw a dot sitting at the far right, which reads as finished or
 * as a wedged job. This draws a track and a fill and nothing else: at zero the
 * track is empty, and the fill grows from the left.
 */
@Composable
private fun MomoProgressBar(fraction: Float, active: Boolean, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val fill = if (active) MaterialTheme.colorScheme.primary else OkGreen
    Canvas(modifier) {
        val h = size.height
        val r = h / 2f
        drawLine(
            color = track,
            start = Offset(r, r),
            end = Offset(size.width - r, r),
            strokeWidth = h,
            cap = StrokeCap.Round
        )
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            val end = (size.width - 2 * r) * f + r
            drawLine(
                color = fill,
                start = Offset(r, r),
                end = Offset(end, r),
                strokeWidth = h,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun StatusChip(status: RunStatus?, progress: RunProgress) {
    val (label, color) = when (status) {
        RunStatus.DONE -> "Complete" to OkGreen
        RunStatus.PARTIAL -> "Partial" to WarnAmber
        RunStatus.FAILED -> "Failed" to ErrRed
        RunStatus.CANCELLED -> "Cancelled" to InfoBlue
        RunStatus.PAUSED -> "Paused" to WarnAmber
        else ->
            when {
                progress.hasChunks -> "${progress.done}/${progress.total}" to Aqua
                progress.phase == RunProgress.Phase.EXTRACTING -> "audio" to Aqua
                else -> "Queued" to InfoBlue
            }
    }
    Surface(shape = RoundedCornerShape(Radius.pill), color = color.copy(alpha = 0.16f)) {
        Text(
            label,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = color,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
