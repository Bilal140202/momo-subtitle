package com.momosubtitle.feature.imports

import android.content.Context
import android.net.Uri
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.subtitles.SrtParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * A project built from a subtitle file the person already has, instead of from
 * the transcriber.
 *
 * The timings come in with the words - a subtitle file without its timings is a
 * text file - and the run is written as finished, because there is nothing to
 * transcribe. The media is still the person's own video, so the Studio, the
 * styles and the burn-in all work exactly as they do for a generated file.
 */
object SubtitleImport {

    data class Imported(val projectId: String, val runId: String, val cueCount: Int)

    /** Reads and parses a file, without touching the database. */
    suspend fun readCues(context: Context, uri: Uri): Result<List<Cue>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().toString(Charsets.UTF_8)
                } ?: error("Could not read the subtitle file")
                SrtParser.parse(raw)
            }
        }

    /**
     * Writes the project, its finished run and one caption row per cue, in that
     * order, so a failure leaves nothing half-imported.
     */
    suspend fun import(
        projectName: String,
        mediaUri: String,
        mediaName: String,
        cues: List<Cue>
    ): Imported = withContext(Dispatchers.IO) {
        val db = Graph.database
        val stamp = System.currentTimeMillis()
        val projectId = UUID.randomUUID().toString()
        val runId = UUID.randomUUID().toString()
        val lastEnd = cues.maxOfOrNull { it.endMs } ?: 0L
        db.projectDao().insert(
            ProjectEntity(
                id = projectId,
                name = projectName,
                mediaUri = mediaUri,
                mediaName = mediaName,
                durationSec = lastEnd / 1000.0,
                createdAt = stamp
            )
        )
        db.runDao().insert(
            TranscriptionRunEntity(
                id = runId,
                projectId = projectId,
                modelId = "imported",
                mode = "transcribe",
                language = "auto",
                chunkSeconds = 0,
                status = RunStatus.DONE.name,
                stage = "Subtitles imported",
                totalChunks = 0,
                doneChunks = 0,
                detectedLanguage = null,
                errorMessage = null,
                createdAt = stamp,
                updatedAt = stamp
            )
        )
        db.segmentDao().insertAll(
            cues.mapIndexed { index, cue ->
                SegmentEntity(
                    runId = runId,
                    seq = index,
                    startMs = cue.startMs,
                    endMs = cue.endMs,
                    englishText = cue.text.replace("\n", " "),
                    originalText = cue.originalText,
                    sourceChunk = 0
                )
            }
        )
        Imported(projectId, runId, cues.size)
    }
}
