package com.momosubtitle.feature.home

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.media.Thumbnailer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.momosubtitle.core.ui.ErrRed
import com.momosubtitle.core.ui.IndigoPrimary
import com.momosubtitle.core.ui.OkGreen
import com.momosubtitle.core.ui.Slate400
import com.momosubtitle.core.ui.Slate500
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.ui.WarnAmber

/**
 * Home on the MomoStack skeleton, adapted to what this app holds: a header row
 * with the app badge, the name, a one-line subtitle and a count pill, then the
 * projects as left-aligned cards with a poster frame, the source file, the
 * duration and a status tag. The primary action is the centre button in the
 * bottom bar, so there is no hero on the page itself.
 */
@Composable
fun HomeScreen(
    onStartProject: () -> Unit,
    onOpenRun: (String) -> Unit,
    onOpenStudio: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenBatch: () -> Unit = {},
    /** The free edition has no queue, so it has no button for one. */
    showBatch: Boolean = true
) {
    val db = Graph.database
    val runs by db.runDao().observeRecent(50).collectAsState(initial = emptyList())
    val projects by db.projectDao().observeAll().collectAsState(initial = emptyList())

    // Summed first, then written. A 30-second clip floored to "0 min", which
    // reads as a bug to anyone with a clip on screen, so anything under a
    // minute says so instead of rounding down to nothing.
    val totalSeconds = projects.sumOf { it.durationSec }
    val mediaLabel = when {
        totalSeconds >= 3600 -> "%.1f h".format(totalSeconds / 3600.0)
        totalSeconds > 0 && totalSeconds < 60 -> "<1 min"
        else -> "${(totalSeconds / 60).toInt()} min"
    }
    val done = runs.count { it.status == RunStatus.DONE.name }

    // Renaming and deleting a project. Both are things a person does to their
    // own library, so they live on the card's own menu rather than in Settings.
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf<ProjectEntity?>(null) }
    var deleting by remember { mutableStateOf<ProjectEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Spacing.huge)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // The title column takes what is left after the pill and the
                // settings button, and never more. On a 320 dp phone the pill
                // used to be squeezed to three lines while the title ran into it.
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = IndigoPrimary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "M",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = IndigoPrimary
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Momo Subtitle",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            "${projects.size} project${if (projects.size == 1) "" else "s"}",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    // The batch queue: many clips, one set of choices. It lives
                    // behind its own button because it is a different way of
                    // working, not a different way of starting one video.
                    if (showBatch) IconButton(
                        onClick = onOpenBatch,
                        modifier = Modifier.testTag("open-batch")
                    ) {
                        Icon(
                            Icons.Filled.List,
                            contentDescription = "Batch queue",
                            tint = Slate400
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = "Settings",
                            tint = Slate400
                        )
                    }
                }
            }
            // The store's first screenshot leans on this line: the promise has
            // to be on the screen a stranger meets, not tucked into a settings
            // card. It gets its own full-width line rather than sharing the row
            // with the project pill, which squeezed it onto two lines on a wide
            // phone and to nothing on a narrow one.
            Text(
                "No account, no upload. Everything runs on this phone.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = Slate500,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // A little air underneath, so the line does not sit on the
                // stats row below it.
                modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm)
            )
        }

        // The three figures, compact, under the header rather than as a slab.
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxl)
            ) {
                // The pill above already pluralises; the stat block did not,
                // and "1 projects" is the kind of thing a person notices in a
                // screenshot before they notice anything else.
                Figure(mediaLabel, "of media")
                Figure("${projects.size}", if (projects.size == 1) "project" else "projects")
                Figure("$done", "finished")
            }
        }

        // Always present, even when it draws nothing: a conditional item made the
        // list shrink from three items to two the moment the first project
        // arrived, and a lazy list asked for an index it no longer had
        // ("Index 2, size 2"). A stable item count cannot do that.
        item(key = "empty-state") {
            if (projects.isEmpty()) {
                // The truth, not decoration: what this does, what it needs first,
                // and the one action that starts it.
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(
                            "Subtitles run on this phone",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Pick a video or audio file. The first run needs the Base multilingual " +
                                "model, a 57 MB download that happens once.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onStartProject,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Import a file", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        items(runs, key = { it.id }) { run ->
            val project = projects.firstOrNull { it.id == run.projectId }
            ProjectCard(
                project = project,
                run = run,
                onClick = { onOpenRun(run.id) },
                onOpenStudio = { onOpenStudio(run.id) },
                onRename = { project?.let { renaming = it } },
                onDelete = { project?.let { deleting = it } }
            )
        }
    }

    val renameTarget = renaming
    if (renameTarget != null) {
        RenameProjectDialog(
            initial = renameTarget.name,
            onDismiss = { renaming = null },
            onConfirm = { name ->
                renaming = null
                scope.launch { db.projectDao().rename(renameTarget.id, name) }
            }
        )
    }

    val deleteTarget = deleting
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this project?") },
            text = {
                Text(
                    "\"${deleteTarget.name}\" and its subtitles come off this phone. " +
                        "Your original video is not touched."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        scope.launch { db.projectDao().deleteWithRuns(deleteTarget.id) }
                    },
                    modifier = Modifier.testTag("confirm-delete")
                ) {
                    Text("Delete", color = ErrRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Keep") }
            }
        )
    }
}

@Composable
private fun RenameProjectDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename project") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Name") },
                modifier = Modifier.fillMaxWidth().testTag("rename-field")
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("confirm-rename")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun Figure(value: String, label: String) {
    Column {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = Slate500
        )
    }
}

/** The MomoStack card: 16 dp radius, surface fill, hairline border, poster on the left. */
@Composable
private fun ProjectCard(
    project: ProjectEntity?,
    run: TranscriptionRunEntity,
    onClick: () -> Unit,
    onOpenStudio: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val title = project?.name ?: "Untitled project"
    val duration = TimeFormat.duration(project?.durationSec ?: 0.0)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            // The card is the way in. It used to carry a pencil that went to the
            // Studio as well, which spent a control slot on the same destination
            // the card already goes to - and on a 320 dp phone that slot came
            // out of the project's name.
            .clickable {
                if (run.status == RunStatus.DONE.name || run.status == RunStatus.PARTIAL.name) {
                    onOpenStudio()
                } else {
                    onClick()
                }
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PosterFrame(
                projectId = project?.id,
                mediaUri = project?.mediaUri.orEmpty(),
                durationSec = project?.durationSec ?: 0.0
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    duration,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = Slate400
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    // Without this the name is cut at the card's edge with no
                    // ellipsis, so "Narrow Phone.mp4" reads "Narrow" and two
                    // files that start the same become indistinguishable.
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                StatusTag(run)
            }
            if (project != null) {
                // Rename and delete live here. Until now a project could only
                // be opened: a library of ten videos had no way to lose one.
                var menu by remember(project.id) { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { menu = true },
                        modifier = Modifier.testTag("project-menu")
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "Project actions",
                            tint = Slate400
                        )
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = { menu = false; onRename() },
                            modifier = Modifier.testTag("rename-project")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            onClick = { menu = false; onDelete() },
                            modifier = Modifier.testTag("delete-project")
                        )
                    }
                }
            }
        }
    }
}

/**
 * The tile image: one real frame out of the source video, pulled once and kept
 * in the app's own storage. When no frame can be had — a missing file, a codec
 * the phone cannot decode, a project that predates the extraction — the tile
 * falls back to the play glyph instead of showing an empty box.
 */
@Composable
private fun PosterFrame(projectId: String?, mediaUri: String, durationSec: Double) {
    val context = LocalContext.current
    var frame by remember(projectId, mediaUri) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(projectId, mediaUri) {
        if (projectId == null) return@LaunchedEffect
        val poster = Thumbnailer(context).poster(projectId, mediaUri, durationSec)
        frame = poster?.let { file ->
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            }
        }
    }

    Box(
        Modifier
            .size(width = 80.dp, height = 60.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val bitmap = frame
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Poster frame from the video",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "No poster frame yet",
                tint = Slate400,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/** Draft / Subtitled / Exported, always as a word, never as colour alone. */
@Composable
private fun StatusTag(run: TranscriptionRunEntity) {
    val (label, color) = when (RunStatus.safe(run.status)) {
        RunStatus.DONE -> "Subtitled" to OkGreen
        RunStatus.PARTIAL -> "Draft" to WarnAmber
        RunStatus.FAILED -> "Failed" to ErrRed
        RunStatus.CANCELLED -> "Cancelled" to ErrRed
        RunStatus.PAUSED -> "Paused" to WarnAmber
        else -> run.stage.ifBlank { "In progress" } to IndigoPrimary
    }
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}
