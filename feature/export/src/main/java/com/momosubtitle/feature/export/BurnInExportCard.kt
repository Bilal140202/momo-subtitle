package com.momosubtitle.feature.export

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.momosubtitle.core.render.CaptionBurner
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.render.TimedCaption
import com.momosubtitle.core.subtitles.Cue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Burn captions into the video": renders the captions onto the frames and
 * saves an MP4 the user can post anywhere, with no sidecar file.
 *
 * The export runs in :core:render on the main looper (Media3 requirement), so
 * this card only shows progress and copies the finished file to the
 * destination the user picked.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BurnInExportCard(
    mediaUri: String,
    cues: List<Cue>,
    projectName: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var style by remember { mutableStateOf(CaptionStyle.CLEAN) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    // Closed by default: the finished screen shows one line, and the
    // style choice opens under it when someone asks for it.
    var open by remember { mutableStateOf(false) }
    val burner = remember { CaptionBurner(context) }

    fun safeName(): String {
        val base = projectName.substringBeforeLast('.').ifBlank { "subtitles" }
        return "$base-captions.mp4"
    }

    val destination = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val cacheFile = File(context.cacheDir, "burn-in-${System.currentTimeMillis()}.mp4")
        busy = true
        progress = 0f
        error = null
        saved = null
        burner.start(
            inputUri = Uri.parse(mediaUri),
            outputFile = cacheFile,
            captions = cues.map { TimedCaption(it.startMs, it.endMs, it.lines) },
            style = style,
            callback = object : CaptionBurner.Callback {
                override fun onProgress(fraction: Float) {
                    progress = fraction
                }

                override fun onSuccess(result: CaptionBurner.Result) {
                    scope.launch {
                        val written = withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    result.outputFile.inputStream().use { it.copyTo(out) }
                                    out.flush()
                                } ?: error("Could not open the destination for writing")
                            }
                        }
                        result.outputFile.delete()
                        busy = false
                        written.fold(
                            onSuccess = { saved = safeName() },
                            onFailure = { error = it.message ?: "Could not save the video" }
                        )
                    }
                }

                override fun onError(message: String) {
                    cacheFile.delete()
                    busy = false
                    error = message
                }
            }
        )
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !busy && cues.isNotEmpty()) { open = !open }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Burn captions into the video",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (open) "Close" else "Style",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!open && !busy && saved == null && error == null) return@Column

            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CaptionStyle.PRESETS.forEach { preset ->
                    FilterChip(
                        selected = style.label == preset.label,
                        enabled = !busy,
                        onClick = { style = preset },
                        label = { Text(preset.label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            if (busy) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row {
                    Text(
                        "Rendering ${(progress * 100).toInt()}% — keep the app open",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        burner.cancel()
                        busy = false
                        error = null
                    }) { Text("Cancel") }
                }
            } else {
                Button(
                    enabled = cues.isNotEmpty(),
                    onClick = { destination.launch(safeName()) }
                ) { Text("Export MP4 with captions") }
            }

            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            saved?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Saved $it with the captions on the frames.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            }
        }
    }
}
