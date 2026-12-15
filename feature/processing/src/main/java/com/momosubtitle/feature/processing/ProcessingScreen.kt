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
import androidx.compose.ui.platform.testTag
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
import com.momosubtitle.core.ui.TallyAmber
import com.momosubtitle.core.ui.Radius
import com.momosubtitle.core.ui.Slate500
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.ui.WarnAmber
import com.momosubtitle.feature.export.SubtitleFileExporter
import com.momosubtitle.feature.export.SubtitleFormat
import kotlinx.coroutines.launch

/**
 * Processing dashboard (blueprint section 7): hero progress with percent +
 * stage stepper, per-chunk counts, pause/resume/cancel via the foreground
 * service (works in background), failed chunk reasons, live caption preview.
 */
@Composable
fun ProcessingScreen(
    runId: String,
    onBack: () -> Unit,
    onOpenStudio: (String) -> Unit,
    onExport: (String) -> Unit,
    onOpenModels: () -> Unit = {}
) {
    val db = Graph.database
    val run by db.runDao().observe(runId).collectAsState(initial = null)
    val projects by db.projectDao().observeAll().collectAsState(initial = emptyList())
    val chunks by db.chunkDao().observeForRun(runId).collectAsState(initial = emptyList())
    val segments by db.segmentDao().observeForRun(runId).collectAsState(initial = emptyList())

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = remember { SubtitleFileExporter(context) }
    val project = projects.firstOrNull { it.id == run?.projectId }

    // One source of truth for "does this run carry the spoken line": the run
    // row. The list on screen and the exported file both read it, so the option
    // cannot be on for one and off for the other.
    val showSpoken = run?.withOriginal == true

    fun cues(): List<com.momosubtitle.core.subtitles.Cue> {
        val bilingual = showSpoken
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
            status == RunStatus.TRANSCRIBING || status == RunStatus.TRANSLATING ||
            status == RunStatus.BUILDING
        // Every number on this card comes from here: the percentage, the bar, the
        // chunk pill and the done/failed/pending line. They used to be computed in
        // two places and could disagree.
        val progress = RunProgress.of(
            status = status,
            total = r.totalChunks,
            done = r.doneChunks,
            failed = r.failedChunks,
            running = 0,
            extractFraction = r.progressFraction,
            linesDone = r.translatedSegments,
            linesTotal = r.totalSegments
        )
        val animated by animateFloatAsState(
            targetValue = progress.fraction,
            animationSpec = tween(com.momosubtitle.core.ui.Motion.normal),
            label = "progress"
        )

        // A measured rate for the stage in front of the user, so the time left is
        // what this device is actually doing rather than a guess. It says it is
        // still working it out until there is enough sample to mean anything.
        val rate = remember(runId) { StageRate() }
        rate.sample(progress.phase, progress.fraction, System.currentTimeMillis())
        val secondsLeft = rate.secondsLeft(progress.fraction)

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
                StageStepper(progress.phase, status)
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stageDetail(progress, r.stage, r.mode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Which model is producing these captions. The run picks its model
                // from the language it was given, and on Hindi it moves to the
                // accuracy model by itself, so the person can see what is running
                // and re-run with a different choice if they disagree.
                com.momosubtitle.core.models.ModelCatalog.byId(r.modelId)?.let { model ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Model: ${model.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("run-model")
                    )
                }
                if (activeStatus) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            progress.phase == RunProgress.Phase.FINISHING ->
                                "Almost done, putting the captions in order"
                            secondsLeft == null -> "Working out how long this will take"
                            secondsLeft <= 5 -> "A few seconds left"
                            secondsLeft < 60 -> "About ${secondsLeft} seconds left"
                            else -> "About ${(secondsLeft + 30) / 60} minutes left"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ---- What happened, in plain words, with the action that fixes it ----
        if (status == RunStatus.FAILED || status == RunStatus.PARTIAL || status == RunStatus.PAUSED) {
            val reason = failureReason(status, r.errorMessage, r.stage)
            val tone = if (status == RunStatus.PAUSED) WarnAmber else ErrRed
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = tone.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, tone.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        when (status) {
                            RunStatus.PAUSED -> "Paused"
                            RunStatus.PARTIAL -> "Finished, but not everything worked"
                            else -> "Stopped"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = tone
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(reason.text, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(Spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (reason.needsModel) {
                            Button(onClick = onOpenModels, shape = RoundedCornerShape(Radius.card)) {
                                Text("Open the models")
                            }
                        } else {
                            Button(
                                onClick = { Graph.transcription.resume(context, runId) },
                                shape = RoundedCornerShape(Radius.card)
                            ) {
                                Text(if (status == RunStatus.PAUSED) "Resume" else "Try the rest again")
                            }
                        }
                        TextButton(onClick = onBack) { Text("Leave it for now") }
                    }
                }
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
                // A stopped or paused run is handled by the panel above, which names
                // the reason and offers the action. Two sets of buttons for the same
                // thing read as two different choices.
                else -> Unit
            }

            if (status == RunStatus.DONE || status == RunStatus.PARTIAL) {
                Spacer(Modifier.height(Spacing.lg))
                // A finished run offers one thing: the studio. No repairs, no advice.
                Button(
                    onClick = { onOpenStudio(runId) },
                    shape = RoundedCornerShape(Radius.card),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) { Text("Open studio", style = MaterialTheme.typography.labelLarge) }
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

                if (project != null && project.mediaUri.isNotBlank()) {
                    Spacer(Modifier.height(Spacing.lg))
                    // One way to a video file: the export screen, which owns the
                    // quality choice and the measured progress.
                    OutlinedButton(
                        onClick = { onExport(runId) },
                        shape = RoundedCornerShape(Radius.card),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text("Export a video with captions", style = MaterialTheme.typography.labelLarge) }
                }
            }

            if (progress.hasChunks) {
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    "${progress.done} done · ${progress.failed} failed · ${progress.pending} to go",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                chunks.filter { it.status == ChunkStatus.FAILED.name }.take(3).forEach { c ->
                    Text(
                        "Part ${c.index + 1}: ${c.errorInfo ?: "error"}",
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
                        if (showSpoken && seg.englishText.isNotBlank() && !seg.originalText.isNullOrBlank()) {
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
private fun StageStepper(phase: RunProgress.Phase, status: RunStatus?) {
    val order = listOf(
        RunProgress.Phase.EXTRACTING to "Extract",
        RunProgress.Phase.CHUNKS to "Transcribe",
        RunProgress.Phase.TRANSLATING to "Translate",
        RunProgress.Phase.FINISHING to "Build"
    )
    val activeIndex = when (phase) {
        RunProgress.Phase.QUEUED, RunProgress.Phase.EXTRACTING -> 0
        RunProgress.Phase.CHUNKS -> 1
        RunProgress.Phase.TRANSLATING -> 2
        RunProgress.Phase.FINISHING -> 3
        RunProgress.Phase.FINISHED -> order.size
    }
    val stopped = status == RunStatus.FAILED
    Row(verticalAlignment = Alignment.CenterVertically) {
        order.forEachIndexed { i, (_, label) ->
            val done = i < activeIndex
            val active = i == activeIndex
            // Done is quiet ink, the stage that is running is the tally light,
            // and a failure is the only thing that gets a colour of its own.
            val colour = when {
                stopped && active -> ErrRed
                active -> TallyAmber
                done -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                Modifier
                    .size(if (active) 8.dp else 6.dp)
                    .background(colour, CircleShape)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = colour,
                maxLines = 1,
                softWrap = false
            )
            if (i != order.lastIndex) Spacer(Modifier.width(7.dp))
        }
    }
}

/**
 * What the work is counted in, in the units of the work itself.
 *
 * No model ids or mode strings here. "baseq5_t1" and "translate" are the
 * pipeline's words for what it is doing; the line says the same thing in a
 * person's words, and the identifiers stay in the logs.
 */
private fun stageDetail(progress: RunProgress, stage: String, mode: String): String =
    when {
        progress.phase == RunProgress.Phase.TRANSLATING && progress.linesTotal > 0 ->
            "Translating line ${progress.linesDone} of ${progress.linesTotal}"
        progress.phase == RunProgress.Phase.TRANSLATING -> stage
        // Finished comes before the chunk counter: a done run used to read
        // "Part 128 of 128 · translating" under a Complete chip, which says the
        // work is still going while the screen says it stopped.
        progress.phase == RunProgress.Phase.FINISHED -> "Done"
        progress.hasChunks -> "Part ${progress.done} of ${progress.total} · ${doingWord(mode)}"
        progress.phase == RunProgress.Phase.EXTRACTING -> "Pulling the audio out"
        progress.phase == RunProgress.Phase.FINISHING -> "Putting the captions in order"
        else -> "Getting ready"
    }

/** The run's mode, said the way a person would say it. */
private fun doingWord(mode: String): String = when (mode.lowercase()) {
    "translate" -> "translating"
    "transcribe" -> "writing the captions"
    else -> "working"
}

/** The plain reason a run stopped, and whether the fix is to get a model. */
private class Reason(val text: String, val needsModel: Boolean = false)

private fun failureReason(
    status: RunStatus?,
    error: String?,
    stage: String
): Reason {
    val e = (error ?: "").lowercase()
    val st = stage.lowercase()
    return when {
        e.contains("not installed") || st.contains("not installed") ->
            Reason(
                "The speech model is not on this phone yet. Download it once and this run can carry on.",
                needsModel = true
            )
        e.contains("out of memory") || e.contains("oom") ->
            Reason(
                "The phone ran out of memory on this model. A smaller model finishes on this device.",
                needsModel = true
            )
        e.contains("translat") || st.contains("translat") ->
            Reason(
                "Translation could not start: ${error ?: "the translator did not open"}. " +
                    "The captions are still here in the spoken language."
            )
        error.isNullOrBlank() && status == RunStatus.PARTIAL ->
            Reason("Some pieces did not finish. The captions from the rest are ready.")
        error.isNullOrBlank() -> Reason("The run stopped at: $stage")
        else -> Reason(error)
    }
}

/**
 * Measures how fast the current stage is actually going, on this device, and
 * turns that into a time left. Until there is a few seconds of sample it has no
 * answer, and the screen says it is working it out rather than showing a number
 * that jumps around.
 */
private class StageRate {
    private var phase: RunProgress.Phase? = null
    private var since = 0L
    private var from = 0f
    private var perSecond: Float? = null

    fun sample(current: RunProgress.Phase, fraction: Float, now: Long) {
        if (current != phase) {
            phase = current
            since = now
            from = fraction
            perSecond = null
            return
        }
        val seconds = (now - since) / 1000f
        val moved = fraction - from
        if (seconds >= 3f && moved > 0f) perSecond = moved / seconds
        if (seconds >= 20f) {
            since = now
            from = fraction
        }
    }

    fun secondsLeft(fraction: Float): Int? {
        val rate = perSecond ?: return null
        if (rate <= 0f) return null
        val remaining = (1f - fraction).coerceAtLeast(0f) / rate
        return remaining.coerceAtMost(6 * 3600f).toInt()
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
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val fill = if (active) TallyAmber else MaterialTheme.colorScheme.onSurface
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
        RunStatus.DONE -> "Complete" to MaterialTheme.colorScheme.onSurface
        RunStatus.PARTIAL -> "Partial" to WarnAmber
        RunStatus.FAILED -> "Failed" to ErrRed
        RunStatus.CANCELLED -> "Cancelled" to InfoBlue
        RunStatus.PAUSED -> "Paused" to WarnAmber
        else ->
            when {
                progress.hasLines -> "${progress.linesDone}/${progress.linesTotal} lines" to TallyAmber
                progress.hasChunks -> "${progress.done}/${progress.total}" to TallyAmber
                progress.phase == RunProgress.Phase.EXTRACTING -> "audio" to TallyAmber
                else -> "Queued" to MaterialTheme.colorScheme.onSurfaceVariant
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
