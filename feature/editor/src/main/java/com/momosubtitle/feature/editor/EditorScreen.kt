package com.momosubtitle.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.ui.EmptyStateView
import com.momosubtitle.core.ui.MomoBackHeader
import com.momosubtitle.core.ui.MonoSmall
import com.momosubtitle.core.ui.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Subtitle Studio: the video plays with its captions drawn over it, so sync can
 * be checked instead of guessed, and any line can be corrected in place.
 *
 * The caption overlay here uses the same look as the burn-in preset, so what is
 * on screen is what gets written onto the exported video.
 */
@Composable
fun EditorScreen(runId: String, onBack: () -> Unit) {
    val db = Graph.database
    val segments by db.segmentDao().observeForRun(runId).collectAsState(initial = emptyList())
    val projects by db.projectDao().observeAll().collectAsState(initial = emptyList())
    val run by db.runDao().observe(runId).collectAsState(initial = null)
    val project = projects.firstOrNull { it.id == run?.projectId }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

    val mediaUri = project?.mediaUri
    LaunchedEffect(mediaUri) {
        if (!mediaUri.isNullOrBlank()) {
            exoPlayer.setMediaItem(MediaItem.fromUri(mediaUri))
            exoPlayer.prepare()
        }
    }
    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    // Only assign when the position actually moved, so a paused player does not
    // recompose twice a second for nothing.
    var positionMs by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = exoPlayer.currentPosition
            if (current != positionMs) positionMs = current
            delay(120)
        }
    }

    val active = segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs }
    val history = remember { mutableStateListOf<SegmentEntity>() }

    var editing by remember { mutableStateOf<SegmentEntity?>(null) }
    var draft by remember { mutableStateOf("") }

    fun saveText(segment: SegmentEntity, text: String) {
        history.add(segment)
        scope.launch { db.segmentDao().updateEnglish(segment.id, text) }
    }

    fun nudge(segment: SegmentEntity, startDelta: Long, endDelta: Long) {
        history.add(segment)
        val start = (segment.startMs + startDelta).coerceAtLeast(0)
        val end = (segment.endMs + endDelta).coerceAtLeast(start + 200)
        scope.launch { db.segmentDao().updateTimes(segment.id, start, end) }
    }

    fun remove(segment: SegmentEntity) {
        history.add(segment)
        scope.launch { db.segmentDao().deleteById(segment.id) }
    }

    fun undo() {
        val previous = history.removeLastOrNull() ?: return
        scope.launch { db.segmentDao().restore(previous) }
    }

    Column(Modifier.fillMaxSize()) {
        MomoBackHeader(
            title = "Subtitle Studio",
            onBack = onBack,
            subtitle = if (segments.size == 1) {
                "1 caption · tap it to fix it"
            } else {
                "${segments.size} captions · tap one to fix it"
            }
        )

        if (project != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg)
                    .aspectRatio(16f / 9f)
                    .background(Color.Black, RoundedCornerShape(12.dp))
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                active?.let { cue ->
                    val text = cue.englishText.ifBlank { cue.originalText.orEmpty() }
                    if (text.isNotBlank()) {
                        Text(
                            text,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 30.dp, start = 12.dp, end = 12.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = { undo() }, enabled = history.isNotEmpty()) {
                    Text("Undo last change")
                }
            }
        }

        if (segments.isEmpty()) {
            EmptyStateView(
                icon = Icons.Filled.Edit,
                title = "No captions yet",
                subtitle = "Run the transcription first — every generated caption will appear here.",
                actionLabel = null,
                onAction = null
            )
            return@Column
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = Spacing.xl, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            items(segments, key = { it.id }) { segment ->
                val isActive = active?.id == segment.id
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cue-row")
                        .clickable {
                            exoPlayer.seekTo(segment.startMs)
                            editing = segment
                            draft = segment.englishText.ifBlank { segment.originalText.orEmpty() }
                        }
                ) {
                    Column(Modifier.fillMaxWidth().padding(Spacing.md)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            Text(
                                TimeFormat.stamp(segment.startMs),
                                style = MonoSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text("→", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                TimeFormat.stamp(segment.endMs),
                                style = MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            segment.englishText.ifBlank { segment.originalText.orEmpty() },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        val original = segment.originalText
                        if (segment.englishText.isNotBlank() && !original.isNullOrBlank() &&
                            original != segment.englishText
                        ) {
                            Text(
                                original,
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

    editing?.let { segment ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit caption") },
            text = {
                Column {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("Caption text") },
                        minLines = 2
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        "${TimeFormat.stamp(segment.startMs)} → ${TimeFormat.stamp(segment.endMs)}",
                        style = MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { nudge(segment, -500, 0); editing = null }) {
                            Text("Start -0.5s")
                        }
                        TextButton(onClick = { nudge(segment, 500, 0); editing = null }) {
                            Text("Start +0.5s")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { nudge(segment, 0, -500); editing = null }) {
                            Text("End -0.5s")
                        }
                        TextButton(onClick = { nudge(segment, 0, 500); editing = null }) {
                            Text("End +0.5s")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { saveText(segment, draft); editing = null }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { remove(segment); editing = null }) { Text("Delete") }
                    TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            }
        )
    }
}
