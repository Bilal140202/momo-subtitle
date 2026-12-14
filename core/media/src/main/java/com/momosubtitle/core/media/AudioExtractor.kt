package com.momosubtitle.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToLong

/**
 * Milestone 0.1 media preparation: decode any platform-supported container/codec
 * (MP4, MKV, MOV, WebM audio tracks; MP3, WAV, M4A, AAC, Opus, FLAC) into a
 * 16 kHz mono 16-bit PCM WAV, preserving the original duration mapping.
 *
 * FFmpeg replaces this in Phase 1 for exotic codecs and multi-track selection
 * (docs/PROCESSING_PIPELINE.md) — the pipeline API stays identical.
 */
class AudioExtractor(private val context: Context) {

    data class ExtractResult(
        val wavFile: File,
        val durationMs: Long,
        /** Time spent waiting for the decoder, and how many times it was asked. */
        val waitedMs: Long = 0,
        val waits: Int = 0,
        val frames: Int = 0
    )

    fun probeDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
        } catch (t: Throwable) {
            -1L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Streams decoded PCM straight to disk; RAM use stays bounded regardless of length. */
    fun extractToWavMono16k(
        uri: Uri,
        outFile: File,
        onProgress: (Float) -> Unit
    ): ExtractResult {
        val totalDurationMs = probeDurationMs(uri)
        val extractor = MediaExtractor()
        outFile.parentFile?.mkdirs()
        if (outFile.exists()) outFile.delete()

        var writtenSamples = 0L
        var waitedMs = 0L
        var waits = 0
        var frames = 0
        val ex = extractor
        try {
            ex.setDataSource(context, uri, null)

            var audioTrack = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    trackFormat = f
                    break
                }
            }
            val format = trackFormat
            require(audioTrack >= 0 && format != null) { "No audio track found in $uri" }
            ex.selectTrack(audioTrack)

            val srcMime = format!!.getString(MediaFormat.KEY_MIME)!!
            var srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            val out = BufferedOutputStream(FileOutputStream(outFile), 1 shl 20)
            WavFile.writeHeader(out, WavFile.SAMPLE_RATE, 1, 0)

            var lastProgress = -1

            fun emit(channelSamples: ShortArray, channelCount: Int, resampler: Resampler) {
                // 1. Downmix to mono (average channels).
                val mono: ShortArray = if (channelCount == 1) {
                    channelSamples
                } else {
                    val frames = channelSamples.size / channelCount
                    ShortArray(frames).also { dst ->
                        for (frame in 0 until frames) {
                            var acc = 0
                            for (c in 0 until channelCount) acc += channelSamples[frame * channelCount + c]
                            dst[frame] = (acc.toDouble() / channelCount).roundToLong()
                                .coerceIn(Short.MIN_VALUE.toLong(), Short.MAX_VALUE.toLong()).toShort()
                        }
                    }
                }
                // 2. Linear-resample to 16 kHz and write little-endian s16le.
                writtenSamples += resampler.process(mono, out)
            }

            if (srcMime == "audio/raw") {
                // Uncompressed source (PCM WAV): no decoder required.
                val resampler = Resampler(srcRate)
                val byteBuffer = ByteBuffer.allocate(64 * 1024).order(ByteOrder.nativeOrder())
                while (true) {
                    val size = ex.readSampleData(byteBuffer, 0)
                    if (size < 0) break
                    val shorts = ShortArray(size / 2)
                    byteBuffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(shorts, 0, shorts.size)
                    emit(shorts, srcChannels, resampler)
                    ex.advance()
                    if (totalDurationMs > 0) {
                        val pct = (ex.sampleTime * 100 / totalDurationMs).toInt()
                        if (pct != lastProgress) {
                            lastProgress = pct
                            onProgress((pct / 100.0f))
                        }
                    }
                }
            } else {
                val codec = MediaCodec.createDecoderByType(srcMime)
                val resampler = Resampler(srcRate)
                try {
                    codec.configure(format, null, null, 0)
                    codec.start()
                    val info = MediaCodec.BufferInfo()
                    var inputDone = false
                    var outputDone = false
                    // Poll both directions with a zero timeout and only sleep when
                    // neither has anything, instead of waiting 10 ms on the output
                    // for every frame. An AAC frame is about 23 ms of audio, so an
                    // hour is about 159,000 frames: one 10 ms stall per frame is
                    // 1,590 seconds, which is exactly what this stage used to cost.
                    while (!outputDone) {
                        var progressed = false
                        if (!inputDone) {
                            val inIdx = codec.dequeueInputBuffer(0)
                            if (inIdx >= 0) {
                                val ib = codec.getInputBuffer(inIdx)!!
                                val size = ex.readSampleData(ib, 0)
                                if (size < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, size, ex.sampleTime, 0)
                                    ex.advance()
                                }
                                progressed = true
                            }
                        }
                        val outIdx = codec.dequeueOutputBuffer(info, 0)
                        when {
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                val of = codec.outputFormat
                                srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                srcChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                resampler.reset(srcRate)
                                progressed = true
                            }
                            outIdx >= 0 -> {
                                val ob = codec.getOutputBuffer(outIdx)!!
                                if (info.size > 0) {
                                    val shorts = ShortArray(info.size / 2)
                                    ob.order(ByteOrder.nativeOrder()).asShortBuffer().get(shorts, 0, shorts.size)
                                    emit(shorts, srcChannels, resampler)
                                    frames++
                                }
                                codec.releaseOutputBuffer(outIdx, false)
                                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                                if (totalDurationMs > 0 && info.presentationTimeUs > 0) {
                                    val pct = (info.presentationTimeUs / 1000 * 100 / totalDurationMs).toInt()
                                    if (pct != lastProgress && pct in 0..100) {
                                        lastProgress = pct
                                        onProgress(pct / 100.0f)
                                    }
                                }
                                progressed = true
                            }
                        }
                        if (!progressed && !outputDone) {
                            // The decoder has nothing for us yet. Wait a short beat
                            // rather than spinning, and count it so the cost of
                            // waiting is visible instead of inferred.
                            val before = SystemClock.elapsedRealtime()
                            codec.dequeueOutputBuffer(info, 2)
                            waitedMs += SystemClock.elapsedRealtime() - before
                            waits++
                        }
                    }
                } finally {
                    runCatching { codec.stop() }
                    runCatching { codec.release() }
                }
            }
            out.flush()
            out.close()
        } finally {
            runCatching { ex.release() }
        }

        WavFile.patchDataSize(outFile, writtenSamples * WavFile.BYTES_PER_SAMPLE)
        val durationMs = writtenSamples * 1000 / WavFile.SAMPLE_RATE
        return ExtractResult(
            wavFile = outFile,
            durationMs = durationMs,
            waitedMs = waitedMs,
            waits = waits,
            frames = frames
        )
    }

    /**
     * Streaming linear resampler with sub-sample carry across buffer boundaries.
     *
     * It writes whole buffers, not samples. Writing one byte at a time through a
     * BufferedOutputStream cost two synchronized calls per sample, and an hour of
     * audio is 58 million samples: 116 million synchronized writes took twenty-five
     * minutes on the emulator, which was the largest single cost in the pipeline and
     * larger than the transcription itself.
     */
    private class Resampler(private var srcRate: Int) {
        private var position = 0.0

        fun reset(rate: Int) {
            srcRate = rate
            position = 0.0
        }

        fun process(input: ShortArray, out: java.io.OutputStream): Long {
            if (input.isEmpty()) return 0
            if (srcRate == WavFile.SAMPLE_RATE) {
                val bytes = ByteArray(input.size * 2)
                var j = 0
                for (s in input) {
                    val v = s.toInt()
                    bytes[j++] = (v and 0xFF).toByte()
                    bytes[j++] = ((v shr 8) and 0xFF).toByte()
                }
                out.write(bytes, 0, j)
                return input.size.toLong()
            }
            val ratio = srcRate.toDouble() / WavFile.SAMPLE_RATE
            val capacity = (((input.size / ratio).toInt() + 8).coerceAtLeast(16)) * 2
            val bytes = ByteArray(capacity)
            var j = 0
            var written = 0L
            while (position + 1 < input.size) {
                val i0 = position.toInt()
                val frac = position - i0
                val value = (input[i0] * (1.0 - frac) + input[i0 + 1] * frac).roundToLong()
                    .coerceIn(Short.MIN_VALUE.toLong(), Short.MAX_VALUE.toLong()).toInt()
                if (j + 1 >= bytes.size) {
                    out.write(bytes, 0, j)
                    j = 0
                }
                bytes[j++] = (value and 0xFF).toByte()
                bytes[j++] = ((value shr 8) and 0xFF).toByte()
                position += ratio
                written++
            }
            if (j > 0) out.write(bytes, 0, j)
            position -= input.size
            if (position < 0) position = 0.0
            return written
        }
    }
}
