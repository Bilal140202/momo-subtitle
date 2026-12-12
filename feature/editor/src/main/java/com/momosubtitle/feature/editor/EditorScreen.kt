package com.momosubtitle.feature.editor

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.ui.CaptionAmber
import com.momosubtitle.core.ui.IndigoPrimary
import com.momosubtitle.core.ui.Slate500
import com.momosubtitle.core.ui.EmptyStateView
import com.momosubtitle.core.ui.MonoSmall
import com.momosubtitle.core.ui.Motion
import com.momosubtitle.core.ui.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Subtitle Studio: the video plays with its captions drawn over it, so sync can
 * be checked instead of guessed, and any line can be corrected in place.
 *
 * The caption here uses the same look as the burn-in preset, so what is on
 * screen is what gets written onto the exported video.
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
    var isPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = exoPlayer.currentPosition
            if (current != positionMs) positionMs = current
            if (isPlaying != exoPlayer.isPlaying) isPlaying = exoPlayer.isPlaying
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text(
                    "Subtitle Studio",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (segments.size == 1) "1 caption, tap it to fix it"
                    else "${segments.size} captions, tap one to fix it",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = Slate500
                )
            }
        }

        if (project != null) {
            // ---- Player, with the caption drawn the way the export draws it ----
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .aspectRatio(16f / 9f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                val captionText = active?.let { cue ->
                    cue.englishText.ifBlank { cue.originalText.orEmpty() }
                }.orEmpty()

                Crossfade(
                    targetState = captionText,
                    animationSpec = tween(Motion.fast),
                    label = "caption",
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                ) { text ->
                    if (text.isNotBlank()) {
                        Text(
                            text,
                            modifier = Modifier
                                .background(
                                    Color.Black.copy(alpha = 0.55f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            // ---- Transport: one control that matters, plus the clock ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(onClick = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    }) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    val total = (exoPlayer.duration.takeIf { it > 0 } ?: 0L)
                    LinearProgressIndicator(
                        progress = {
                            if (total > 0) (positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
                        },
                        modifier = Modifier.fillMaxWidth().height(3.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row {
                        Text(
                            TimeFormat.clock(positionMs),
                            style = MonoSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "  /  " + TimeFormat.clock(total),
                            style = MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(Spacing.md))
                TextButton(onClick = { undo() }, enabled = history.isNotEmpty()) {
                    Text("Undo", style = MaterialTheme.typography.labelLarge)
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

        // ---- Cue list: time rail on the left, words on the right ----
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.xl,
                end = Spacing.xl,
                top = Spacing.sm,
                bottom = Spacing.huge
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            items(segments, key = { it.id }) { segment ->
                val isActive = active?.id == segment.id
                val background by animateColorAsState(
                    targetValue = if (isActive) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    animationSpec = tween(Motion.normal),
                    label = "cue-background"
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = background,
                    border = BorderStroke(
                        1.dp,
                        if (isActive) IndigoPrimary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cue-row")
                        .clickable {
                            exoPlayer.seekTo(segment.startMs)
                            editing = segment
                            draft = segment.englishText.ifBlank { segment.originalText.orEmpty() }
                        }
                ) {
                    Row(Modifier.fillMaxWidth().padding(Spacing.md)) {
                        // Time rail.
                        Column(Modifier.width(64.dp)) {
                            Text(
                                TimeFormat.clock(segment.startMs),
                                style = MonoSmall,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                TimeFormat.clock(segment.endMs),
                                style = MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                        Spacer(Modifier.width(Spacing.sm))
                        Column(Modifier.weight(1f)) {
                            Text(
                                segment.englishText.ifBlank { segment.originalText.orEmpty() },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val original = segment.originalText
                            if (segment.englishText.isNotBlank() && !original.isNullOrBlank() &&
                                original != segment.englishText
                            ) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    original,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { segment ->
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Column {
                    Text("Edit caption", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${TimeFormat.stamp(segment.startMs)} → ${TimeFormat.stamp(segment.endMs)}",
                        style = MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("Caption text") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                        // The dialog sits on Slate700 and the scheme's outline is
                        // Slate700 too, so the field had no visible edge at all.
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            focusedBorderColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Spacer(Modifier.height(Spacing.md))
                    Text(
                        "Nudge the timing",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { nudge(segment, -500, 0); editing = null }) {
                            Text("Start -0.5s")
                        }
                        TextButton(onClick = { nudge(segment, 500, 0); editing = null }) {
                            Text("Start +0.5s")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                Button(onClick = { saveText(segment, draft); editing = null }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { remove(segment); editing = null }) {
                        Text("Delete", color = CaptionAmber)
                    }
                    TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            }
        )
    }
}
