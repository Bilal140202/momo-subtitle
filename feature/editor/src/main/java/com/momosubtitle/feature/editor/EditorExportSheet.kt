package com.momosubtitle.feature.editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.momosubtitle.core.media.SoftSubtitleMuxer
import com.momosubtitle.core.render.CaptionBurner
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.render.TimedCaption
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.subtitles.SrtFormatter
import com.momosubtitle.core.subtitles.TxtFormatter
import com.momosubtitle.core.subtitles.VttFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Exporting from the editor, where the lines were just written.
 *
 * Three subtitle files (the same cues the screen shows), and two videos: one
 * with the captions as a track the player can turn off, one with them burned
 * into the picture. The soft track is the default because it costs nothing and
 * keeps the original quality; burning is there for the places that cannot read
 * a subtitle track.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorExportSheet(
    mediaUri: String,
    projectName: String,
    cues: List<Cue>,
    style: CaptionStyle,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }

    val base = projectName.substringBeforeLast('.').ifBlank { "captions" }

    // The text launcher cannot be started from inside the dialog callback on all
    // API levels, so the body is parked in state and launched from an effect.
    var pendingText by remember { mutableStateOf<String?>(null) }
    var pendingFormat by remember { mutableStateOf("srt") }

    fun saveText(format: String) {
        pendingFormat = format
        pendingText = when (format) {
            "vtt" -> VttFormatter.format(cues)
            "txt" -> TxtFormatter.format(cues)
            else -> SrtFormatter.format(cues)
        }
    }

    // SAF destinations: the app never writes outside its own folders without the
    // person choosing the place.
    val textDestination = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val text = pendingText ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = "Writing $base.$pendingFormat"
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("could not open the destination")
                }
            }
            busy = null
            message = result.fold(
                onSuccess = { "Saved $base.$pendingFormat" },
                onFailure = { it.message ?: "Could not save the file" }
            )
            pendingText = null
        }
    }

    val softDestination = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = null
            busy = "Adding the subtitle track"
            progress = 0f
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val temp = File(context.cacheDir, "soft-${System.currentTimeMillis()}.mp4")
                    SoftSubtitleMuxer(context).mux(
                        input = Uri.parse(mediaUri),
                        srt = SrtFormatter.format(cues),
                        output = temp
                    )
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        temp.inputStream().use { it.copyTo(out) }
                        out.flush()
                    } ?: error("could not open the destination")
                    temp.delete()
                }
            }
            busy = null
            message = result.fold(
                onSuccess = { "Saved the video with a subtitle track" },
                onFailure = { it.message ?: "Could not add the subtitle track" }
            )
        }
    }

    val burnDestination = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = null
        busy = "Burning the captions in"
        progress = 0f
        val temp = File(context.cacheDir, "burn-${System.currentTimeMillis()}.mp4")
        CaptionBurner(context).start(
            inputUri = Uri.parse(mediaUri),
            outputFile = temp,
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
                                } ?: error("could not open the destination")
                            }
                        }
                        result.outputFile.delete()
                        busy = null
                        message = written.fold(
                            onSuccess = { "Saved the video with the captions burned in" },
                            onFailure = { it.message ?: "Could not save the video" }
                        )
                    }
                }

                override fun onError(text: String) {
                    busy = null
                    message = text
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = { if (busy == null) onDismiss() },
        title = { Text("Export") },
        text = {
            Column(Modifier.fillMaxWidth().testTag("export-sheet")) {
                Text(
                    if (cues.size == 1) "1 caption, ready to take away"
                    else "${cues.size} captions, ready to take away",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(12.dp))
                // FlowRow, not Row: three buttons in a fixed row ran off the
                // right edge of a 320 dp screen and the third one was cut in half.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { saveText("srt") },
                        enabled = busy == null,
                        modifier = Modifier.testTag("export-srt")
                    ) { Text("SRT") }
                    OutlinedButton(
                        onClick = { saveText("vtt") },
                        enabled = busy == null,
                        modifier = Modifier.testTag("export-vtt")
                    ) { Text("VTT") }
                    OutlinedButton(
                        onClick = { saveText("txt") },
                        enabled = busy == null,
                        modifier = Modifier.testTag("export-txt")
                    ) { Text("Text") }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { softDestination.launch("$base-captions.mp4") },
                    enabled = busy == null,
                    modifier = Modifier.fillMaxWidth().testTag("export-soft")
                ) { Text("Video with a subtitle track") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { burnDestination.launch("$base-burned.mp4") },
                    enabled = busy == null,
                    modifier = Modifier.fillMaxWidth().testTag("export-burn")
                ) { Text("Video with captions burned in") }
                Spacer(Modifier.height(12.dp))
                if (busy != null) {
                    Text(busy!!, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = busy == null) { Text("Done") }
        }
    )

    pendingText?.let {
        androidx.compose.runtime.LaunchedEffect(it, pendingFormat) {
            textDestination.launch("$base.$pendingFormat")
        }
    }
}
