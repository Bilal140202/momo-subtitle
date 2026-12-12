package com.momosubtitle.core.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The poster frame Home shows on a project tile: one real frame out of the
 * video, not a glyph standing in for it.
 *
 * Extraction is best effort by design. A URI the app can no longer read, a
 * codec the phone cannot decode, a clip with no decodable frame: all of those
 * return null and the tile falls back to the play glyph. Nothing here throws
 * into the UI.
 */
class Thumbnailer(private val context: Context) {

    companion object {
        /** Wide enough for the 80 dp tile on a 3x screen, small enough to decode whole. */
        private const val MAX_WIDTH = 480
        private const val JPEG_QUALITY = 88

        /** Where the poster for one project lives. One file per project, reused. */
        fun posterFile(context: Context, projectId: String): File =
            File(File(context.filesDir, "posters").apply { mkdirs() }, "$projectId.jpg")
    }

    /**
     * Returns the poster file for [mediaUri], extracting it once and reusing it
     * afterwards, or null when no frame could be had.
     */
    suspend fun poster(projectId: String, mediaUri: String, durationSec: Double = 0.0): File? =
        withContext(Dispatchers.IO) {
            val target = posterFile(context, projectId)
            if (target.length() > 0) return@withContext target
            if (mediaUri.isBlank()) return@withContext null

            val frame = runCatching { grabFrame(mediaUri, durationSec) }.getOrNull()
                ?: return@withContext null

            val scaled = if (frame.width > MAX_WIDTH) {
                Bitmap.createScaledBitmap(
                    frame,
                    MAX_WIDTH,
                    (frame.height.toLong() * MAX_WIDTH / frame.width).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                frame
            }
            val temp = File(target.parentFile, target.name + ".part")
            val written = runCatching {
                temp.outputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
            }.getOrDefault(false)
            if (scaled !== frame) scaled.recycle()
            frame.recycle()

            if (!written || temp.length() == 0L) {
                temp.delete()
                return@withContext null
            }
            // Rename last, so a half-written poster is never shown as a frame.
            if (!temp.renameTo(target)) {
                temp.delete()
                return@withContext null
            }
            target
        }

    private fun grabFrame(mediaUri: String, durationSec: Double): Bitmap? {
        val uri = Uri.parse(mediaUri)
        val retriever = MediaMetadataRetriever()
        try {
            val fromResolver = runCatching { retriever.setDataSource(context, uri) }.isSuccess
            val fromPath = !fromResolver && uri.scheme == "file" && uri.path != null &&
                runCatching { retriever.setDataSource(uri.path!!) }.isSuccess
            if (!fromResolver && !fromPath) return null

            // A tenth of the way in, so an opening black frame is not the poster.
            val positionMs = if (durationSec > 2.0) (durationSec * 1000 * 0.1).toLong() else 0L
            return retriever.getFrameAtTime(
                positionMs * 1000,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } finally {
            runCatching { retriever.release() }
        }
    }
}
