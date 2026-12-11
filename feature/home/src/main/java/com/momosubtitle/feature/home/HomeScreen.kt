package com.momosubtitle.feature.home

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.ui.Aqua
import com.momosubtitle.core.ui.EmptyStateView
import com.momosubtitle.core.ui.ErrRed
import com.momosubtitle.core.ui.InfoBlue
import com.momosubtitle.core.ui.MonoLabel
import com.momosubtitle.core.ui.MonoSmall
import com.momosubtitle.core.ui.OkGreen
import com.momosubtitle.core.ui.Radius
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.ui.WarnAmber

/**
 * Home is the workspace: one number that matters (how much media you have
 * subtitled), one action, and the runs you can pick up again.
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
            start = Spacing.xl,
            end = Spacing.xl,
            top = Spacing.lg,
            bottom = Spacing.huge + Spacing.xxl
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        item {
            Column {
                Text(
                    "Momo Subtitle",
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(Modifier.height(2.dp))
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

        // One grouped surface instead of three loose tiles: reads as a single
        // fact about the workspace rather than three competing cards.
        item {
            Surface(
                shape = RoundedCornerShape(Radius.card),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Stat(mediaLabel, "of media", Modifier.weight(1f))
                    Divider()
                    Stat("${projects.size}", "projects", Modifier.weight(1f))
                    Divider()
                    Stat("$done", "finished", Modifier.weight(1f))
                }
            }
        }

        item {
            Button(
                onClick = onStartProject,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(Radius.card),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text("New subtitle project", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (runs.isNotEmpty()) {
            item {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    "RECENT",
                    style = MonoLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (runs.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Filled.PlayArrow,
                    title = "Nothing here yet",
                    subtitle = "Import a full-length interview and turn it into synchronized " +
                        "English subtitles — completely offline after model installation.",
                    actionLabel = "Import media",
                    onAction = onStartProject
                )
            }
        }

        items(runs, key = { it.id }) { run ->
            val project = projects.firstOrNull { it.id == run.projectId }
            RunCard(
                title = project?.name ?: "Untitled project",
                subtitle = TimeFormat.duration(project?.durationSec ?: 0.0),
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
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MonoLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .width(1.dp)
            .height(28.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun RunCard(
    title: String,
    subtitle: String,
    run: com.momosubtitle.core.database.TranscriptionRunEntity,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(Radius.card),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                        subtitle,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** Status is always paired with a label — never colour alone. */
@Composable
fun StatusChip(status: RunStatus?, doneChunks: Int, totalChunks: Int) {
    val (label, color) = when (status) {
        RunStatus.DONE -> "Complete" to OkGreen
        RunStatus.PARTIAL -> "Partial" to WarnAmber
        RunStatus.FAILED -> "Failed" to ErrRed
        RunStatus.CANCELLED -> "Cancelled" to InfoBlue
        RunStatus.PAUSED -> "Paused" to WarnAmber
        else ->
            if (totalChunks > 0) "$doneChunks/$totalChunks" to Aqua
            else "Queued" to InfoBlue
    }
    Surface(
        shape = RoundedCornerShape(Radius.pill),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = color,
            style = MonoLabel
        )
    }
}
