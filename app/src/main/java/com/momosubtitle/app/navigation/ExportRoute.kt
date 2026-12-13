package com.momosubtitle.app.navigation

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.subtitles.Bilingual
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.subtitles.CueBuilder
import com.momosubtitle.core.subtitles.SubtitleSegment
import com.momosubtitle.feature.export.ExportScreen

/**
 * Reads what the export needs and hands it to the screen.
 *
 * The screen takes plain data so it stays a screen; the reading lives here, in
 * the module that already knows about the database. The cues go through the
 * same two steps the subtitle files do, so a bilingual run exports the spoken
 * line in the video exactly as it appears in the SRT.
 */
@Composable
fun ExportRoute(runId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val db = Graph.database

    var projectName by remember { mutableStateOf("") }
    var mediaUri by remember { mutableStateOf("") }
    var cues by remember { mutableStateOf(emptyList<Cue>()) }
    var durationMs by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(runId) {
        val run = db.runDao().get(runId)
        val project = run?.projectId?.let { db.projectDao().get(it) }
        val segments = db.segmentDao().forRun(runId)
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
        projectName = project?.name ?: "Export"
        mediaUri = project?.mediaUri.orEmpty()
        cues = if (bilingual) Bilingual.withOriginalLine(built) else built
        durationMs = mediaUri.takeIf { it.isNotBlank() }?.let { uri ->
            runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, Uri.parse(uri))
                val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                retriever.release()
                ms
            }.getOrNull()
        }
    }

    ExportScreen(
        projectName = projectName,
        mediaUri = mediaUri,
        cues = cues,
        durationMs = durationMs,
        onBack = onBack
    )
}
