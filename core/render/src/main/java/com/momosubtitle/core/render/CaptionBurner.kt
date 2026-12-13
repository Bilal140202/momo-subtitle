package com.momosubtitle.core.render

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File

/**
 * Burns captions into the video itself, so the exported MP4 shows them in any
 * player, gallery or social app with no sidecar file.
 *
 * Built on AndroidX Media3's Transformer: the source is decoded, each frame
 * goes through [CaptionOverlay] on the GPU, and the result is re-encoded to
 * H.264/AAC MP4. Everything stays on the device.
 *
 * All Transformer work runs on the main looper (the API requires a thread with
 * a Looper), so callers may call [start] from any thread.
 */
class CaptionBurner(
    private val context: Context,
    /** The thread Transformer runs on. It must have a Looper and it must live
     *  as long as the burn, which is why the export service passes its own. */
    looper: Looper = Looper.getMainLooper()
) {

    data class Result(
        val outputFile: File,
        val width: Int,
        val height: Int,
        val durationMs: Long
    )

    interface Callback {
        fun onProgress(fraction: Float)
        fun onSuccess(result: Result)
        fun onError(message: String)
    }

    private val main = Handler(looper)
    private var transformer: Transformer? = null
    private var poller: Runnable? = null

    /**
     * Starts the export. [outputFile] must be an app-writable path; copy it to
     * the user's chosen destination when [Callback.onSuccess] fires.
     */
    fun start(
        inputUri: Uri,
        outputFile: File,
        captions: List<TimedCaption>,
        style: CaptionStyle,
        callback: Callback,
        /** Target video bitrate in kbps, or 0 to keep the source's own rate. */
        videoKbps: Int = 0
    ) {
        main.post {
            if (captions.isEmpty()) {
                callback.onError("There are no captions to burn in yet.")
                return@post
            }
            val size = videoSize(inputUri)
            if (size == null) {
                callback.onError(
                    "This file has no video track, so there is nothing to draw captions on. " +
                        "Export the subtitles as an SRT or VTT file instead."
                )
                return@post
            }

            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val overlay = CaptionOverlay(
                captions, style, size.first, size.second,
                CaptionTypefaces.forStyle(context, style)
            )
            val item = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
                .setEffects(Effects(emptyList<AudioProcessor>(), listOf(OverlayEffect(listOf(overlay)))))
                .build()

            val progressHolder = ProgressHolder()
            val encoderFactory = if (videoKbps > 0) {
                DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(videoKbps * 1000).build()
                    )
                    .build()
            } else {
                null
            }
            val builder = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        stopPolling()
                        callback.onProgress(1f)
                        callback.onSuccess(
                            Result(
                                outputFile = outputFile,
                                width = size.first,
                                height = size.second,
                                durationMs = durationMs(inputUri)
                            )
                        )
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        stopPolling()
                        callback.onError(
                            exportException.message ?: "The video could not be exported."
                        )
                    }
                })
            if (encoderFactory != null) builder.setEncoderFactory(encoderFactory)
            val built = builder.build()

            transformer = built
            try {
                built.start(item, outputFile.absolutePath)
            } catch (t: Throwable) {
                stopPolling()
                transformer = null
                callback.onError(t.message ?: "The export could not be started.")
                return@post
            }
            startPolling(built, progressHolder, callback)
        }
    }

    /** Stops an export in progress. Safe to call when nothing is running. */
    fun cancel() {
        main.post {
            stopPolling()
            transformer?.cancel()
            transformer = null
        }
    }

    private fun startPolling(
        running: Transformer,
        holder: ProgressHolder,
        callback: Callback
    ) {
        val runnable = object : Runnable {
            override fun run() {
                if (transformer !== running) return
                val state = running.getProgress(holder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    callback.onProgress((holder.progress / 100f).coerceIn(0f, 1f))
                }
                main.postDelayed(this, POLL_MS)
            }
        }
        poller = runnable
        main.postDelayed(runnable, POLL_MS)
    }

    private fun stopPolling() {
        poller?.let { main.removeCallbacks(it) }
        poller = null
    }

    /** Width and height of the first video track, honouring rotation metadata. */
    private fun videoSize(uri: Uri): Pair<Int, Int>? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val width = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: return null
            val height = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: return null
            val rotation = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (width <= 0 || height <= 0) return null
            if (rotation == 90 || rotation == 270) height to width else width to height
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun durationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (t: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private companion object {
        const val POLL_MS = 400L
    }
}
