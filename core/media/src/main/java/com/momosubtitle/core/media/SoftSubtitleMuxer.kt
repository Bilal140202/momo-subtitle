package com.momosubtitle.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Puts the captions into the video as a subtitle track, without re-encoding a
 * single frame.
 *
 * This is the export most people actually want from an editor: the picture is
 * untouched, the captions can be turned off, and the file is the same size as
 * the original. Burning them in is the other option and costs a full re-encode.
 *
 * The track is SubRip, which is what MP4 players on Android read.
 */
class SoftSubtitleMuxer(private val context: Context) {

    data class Result(val outputFile: File, val subtitleTrackIndex: Int)

    suspend fun mux(
        input: Uri,
        srt: String,
        output: File,
        language: String = "und"
    ): Result = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        val descriptor = context.contentResolver.openFileDescriptor(input, "r")
            ?: error("could not open the video")
        descriptor.use { extractor.setDataSource(it.fileDescriptor) }

        var muxer: MediaMuxer? = null
        try {
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackMap = LinkedHashMap<Int, Int>()
            var maxInputSize = 0
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                trackMap[i] = muxer.addTrack(format)
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxInputSize = maxOf(maxInputSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
            }
            require(trackMap.isNotEmpty()) { "the file has no video or audio track to keep" }

            val subtitleTrack = muxer.addTrack(
                MediaFormat.createSubtitleFormat(MediaFormat.MIMETYPE_TEXT_SUBRIP, language)
            )
            muxer.start()

            val buffer = ByteBuffer.allocateDirect(maxOf(maxInputSize, 1 shl 20))
            val info = MediaCodec.BufferInfo()
            for ((inputTrack, outputTrack) in trackMap) {
                extractor.selectTrack(inputTrack)
                extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (true) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = extractor.sampleTime
                    info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    muxer.writeSampleData(outputTrack, buffer, info)
                    if (!extractor.advance()) break
                }
                extractor.unselectTrack(inputTrack)
            }

            // SubRip goes in as one sample: players read the cues from its body,
            // and a per-cue split would have to re-time text that already carries
            // its own timestamps.
            val bytes = srt.toByteArray(Charsets.UTF_8)
            val subtitleBuffer = ByteBuffer.allocateDirect(bytes.size)
            subtitleBuffer.put(bytes)
            subtitleBuffer.position(0)
            val subtitleInfo = MediaCodec.BufferInfo().apply {
                offset = 0
                size = bytes.size
                presentationTimeUs = 0
                flags = MediaCodec.BUFFER_FLAG_KEY_FRAME
            }
            muxer.writeSampleData(subtitleTrack, subtitleBuffer, subtitleInfo)

            muxer.stop()
            Result(output, subtitleTrack)
        } finally {
            extractor.release()
            runCatching { muxer?.release() }
        }
    }
}
