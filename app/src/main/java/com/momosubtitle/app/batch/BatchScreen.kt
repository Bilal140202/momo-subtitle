package com.momosubtitle.app.batch

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import android.provider.DocumentsContract
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.batch.BatchItem
import com.momosubtitle.core.common.batch.BatchJob
import com.momosubtitle.core.common.batch.BatchRequest
import com.momosubtitle.core.common.batch.BatchSettings
import com.momosubtitle.core.common.batch.BatchStatus
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.translation.CaptionLanguages
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.core.ui.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The batch queue's screen: pick a folder, set the language and the style once,
 * start, and walk away.
 *
 * The list under the buttons is the queue itself, item by item, because the whole
 * value of this screen is knowing - an hour later, from across the room - which
 * clips are done and which one failed and why.
 */
@Composable
fun BatchScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by BatchJob.state.collectAsState()

    var folderName by remember { mutableStateOf<String?>(null) }
    var folderUri by remember { mutableStateOf<Uri?>(null) }
    var clips by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var language by remember { mutableStateOf(CaptionLanguages.AUTO) }
    var style by remember { mutableStateOf(CaptionStyle.idOf(CaptionStyle.CLEAN)) }
    var notice by remember { mutableStateOf<String?>(null) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        folderUri = uri
        scope.launch {
            val (name, found) = withContext(Dispatchers.IO) { readFolder(context, uri) }
            folderName = name
            clips = found
            notice = if (found.isEmpty()) "No videos in that folder." else null
        }
    }

    MomoSubtitleTheme {
        Column(Modifier.fillMaxWidth().padding(Spacing.lg)) {
            Text("Batch", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Pick a folder, set the language and the caption style once, and every clip in it " +
                    "comes back with a caption file and a burned video.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.md))
            Button(
                onClick = { pickFolder.launch(null) },
                modifier = Modifier.testTag("batch-pick-folder")
            ) {
                Text(if (folderName == null) "Choose a folder" else "Change folder")
            }
            folderName?.let {
                Spacer(Modifier.height(Spacing.sm))
                Text("$it - ${clips.size} clips", style = MaterialTheme.typography.bodyMedium)
            }
            notice?.let {
                Spacer(Modifier.height(Spacing.sm))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(Spacing.md))
            Text("Spoken language", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(CaptionLanguages.AUTO, "hinglish", "en", "hi").forEach { code ->
                    val label = CaptionLanguages.spoken.firstOrNull { it.code == code }?.label ?: code
                    FilterChip(
                        selected = language == code,
                        onClick = { language = code },
                        label = { Text(label) },
                        modifier = Modifier.testTag("batch-language-$code")
                    )
                }
            }

            Spacer(Modifier.height(Spacing.md))
            Text("Caption style", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                CaptionStyle.PRESETS.forEach { preset ->
                    val id = CaptionStyle.idOf(preset)
                    FilterChip(
                        selected = style == id,
                        onClick = { style = id },
                        label = { Text(preset.label) },
                        modifier = Modifier.testTag("batch-style-$id")
                    )
                }
            }

            Spacer(Modifier.height(Spacing.md))
            Button(
                enabled = clips.isNotEmpty() && !state.running,
                onClick = {
                    if (folderUri == null) return@Button
                    val dir = File(context.filesDir, "batch").apply { mkdirs() }
                    scope.launch {
                        val modelId = Graph.settings.current().activeModelId
                        BatchServiceStarter.start(
                            context,
                            BatchRequest(
                                sources = clips,
                                settings = BatchSettings(language = language, captionStyle = style),
                                modelId = modelId,
                                captionDir = dir.absolutePath
                            )
                        )
                        notice = "Started. You can leave the app; a notification will tell you when it is done."
                    }
                },
                modifier = Modifier.testTag("batch-start")
            ) {
                Text(if (state.running) "Running" else "Start the batch")
            }

            state.message?.let {
                Spacer(Modifier.height(Spacing.sm))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(Spacing.md))
            if (state.items.isNotEmpty()) {
                Text(
                    "${state.finished} of ${state.total} done" + if (state.failed > 0) ", ${state.failed} failed" else "",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.testTag("batch-progress")
                )
                Spacer(Modifier.height(Spacing.sm))
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(state.items, key = { it.id }) { item ->
                        BatchRow(item)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchRow(item: BatchItem) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            when (item.status) {
                BatchStatus.QUEUED -> "waiting"
                BatchStatus.TRANSCRIBING -> "transcribing"
                BatchStatus.EXPORTING -> "burning"
                BatchStatus.DONE -> "done"
                BatchStatus.FAILED -> "failed"
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (item.status == BatchStatus.FAILED) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = Spacing.sm)
        )
        Text(
            item.error ?: item.name,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1
        )
    }
}

/**
 * Reads the videos out of a picked folder, in the order the folder shows them.
 *
 * DocumentsContract rather than DocumentFile: the framework class is already on
 * the phone, and pulling in a support library for one listing is not worth a
 * dependency in a build file that someone else owns.
 */
private fun readFolder(context: android.content.Context, uri: Uri): Pair<String, List<Pair<String, String>>> {
    val treeId = DocumentsContract.getTreeDocumentId(uri)
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, treeId)
    val clips = ArrayList<Pair<String, String>>()
    var folderName = "folder"
    context.contentResolver.query(
        children,
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        ),
        null, null, null
    )?.use { cursor ->
        val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val typeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        while (cursor.moveToNext()) {
            val name = cursor.getString(nameIndex) ?: continue
            val type = cursor.getString(typeIndex).orEmpty()
            if (!type.startsWith("video/") && !name.endsWith(".mp4", ignoreCase = true)) continue
            val docUri = DocumentsContract.buildDocumentUriUsingTree(uri, cursor.getString(idIndex))
            clips += docUri.toString() to name
        }
    }
    context.contentResolver.query(
        DocumentsContract.buildDocumentUriUsingTree(uri, treeId),
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null, null, null
    )?.use { cursor -> if (cursor.moveToFirst()) folderName = cursor.getString(0) ?: "folder" }
    return folderName to clips.sortedBy { it.second.lowercase() }
}

/** One place that starts the service, so the screen does not import a Service. */
private object BatchServiceStarter {
    fun start(context: android.content.Context, request: BatchRequest) =
        com.momosubtitle.app.service.BatchService.start(context, request)
}
