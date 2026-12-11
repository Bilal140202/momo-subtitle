package com.momosubtitle.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.ui.ErrRed
import com.momosubtitle.core.ui.InfoBlue
import com.momosubtitle.core.ui.MonoSmall
import com.momosubtitle.core.ui.OkGreen
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.ui.WarnAmber

/**
 * Home in the Momo family pattern, as Momo-Voice builds it: a plain screen
 * title, one large circular action for the thing you came to do, and a short
 * list underneath. Nothing here is decorated for its own sake.
 */
@Composable
fun HomeScreen(
    onStartProject: () -> Unit,
    onOpenRun: (String) -> Unit
) {
    val db = Graph.database
    val runs by db.runDao().observeRecent(20).collectAsState(initial = emptyList())
    val projects by db.projectDao().observeAll().collectAsState(initial = emptyList())

    val totalSeconds = projects.sumOf { it.durationSec }
    val mediaLabel = if (totalSeconds >= 3600) {
        "%.1f h".format(totalSeconds / 3600.0)
    } else {
        "${(totalSeconds / 60).toInt()} min"
    }
    val done = runs.count { it.status == RunStatus.DONE.name }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.xxl,
            end = Spacing.xxl,
            top = Spacing.lg,
            bottom = Spacing.huge + Spacing.xxl
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        item {
            Column {
                Text("Momo Subtitle", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    if (projects.isEmpty()) {
                        "Nothing subtitled yet"
                    } else {
                        "$done finished · ${projects.size} project${if (projects.size == 1) "" else "s"}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Stat(mediaLabel, "of media", Modifier.weight(1f))
                    Stat("${projects.size}", "projects", Modifier.weight(1f))
                    Stat("$done", "finished", Modifier.weight(1f))
                }
            }
        }

        // The family's primary action: one large circle, label underneath.
        item {
            Column(
                Modifier.fillMaxWidth().padding(top = Spacing.lg, bottom = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                FilledTonalButton(
                    onClick = onStartProject,
                    modifier = Modifier.size(120.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "New subtitle project",
                        modifier = Modifier.size(48.dp)
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                Text("New subtitle project", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Video or audio, subtitled on this phone",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (runs.isNotEmpty()) {
            item {
                Text(
                    "Recent",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = Spacing.sm)
                )
            }
        }

        if (runs.isEmpty()) {
            item {
                Text(
                    "Import a full-length interview and it comes back as synchronized " +
                        "English subtitles. Everything runs on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md)
                )
            }
        }

        items(runs, key = { it.id }) { run ->
            val project = projects.firstOrNull { it.id == run.projectId }
            RunCard(
                title = project?.name ?: "Untitled project",
                duration = TimeFormat.duration(project?.durationSec ?: 0.0),
                run = run,
                onClick = { onOpenRun(run.id) }
            )
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun RunCard(
    title: String,
    duration: String,
    run: TranscriptionRunEntity,
    onClick: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(Spacing.lg)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        duration,
                        style = MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
                StatusChip(RunStatus.safe(run.status), run.doneChunks, run.totalChunks)
            }
            if (run.status != RunStatus.DONE.name) {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    run.stage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** Status is always paired with a label, never colour alone. */
@Composable
fun StatusChip(status: RunStatus?, doneChunks: Int, totalChunks: Int) {
    val (label, color) = when (status) {
        RunStatus.DONE -> "Complete" to OkGreen
        RunStatus.PARTIAL -> "Partial" to WarnAmber
        RunStatus.FAILED -> "Failed" to ErrRed
        RunStatus.CANCELLED -> "Cancelled" to InfoBlue
        RunStatus.PAUSED -> "Paused" to WarnAmber
        else ->
            if (totalChunks > 0) "$doneChunks/$totalChunks" to InfoBlue
            else "Queued" to InfoBlue
    }
    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = color.copy(alpha = 0.16f)
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = color,
            style = MaterialTheme.typography.labelMedium
        )
    }
}
