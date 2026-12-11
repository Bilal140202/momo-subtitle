package com.momosubtitle.core.processing

import com.momosubtitle.core.media.WavFile
import java.io.File
import java.io.RandomAccessFile

/**
 * Plans chunks that end in quiet audio instead of at an arbitrary clock time.
 *
 * A hard cut at 30 s can slice a word in half, and Whisper then invents text at
 * the edge of both chunks. For each nominal boundary this looks for the quietest
 * 40 ms window within ±1.5 s and cuts there, which keeps words whole and costs
 * one read of a 3-second slice of the WAV per boundary.
 *
 * Falls back to the plain plan whenever the WAV cannot be read or a boundary
 * cannot be placed safely, so a run never fails because of this.
 */
object SilenceSnapper {

    private const val WINDOW_MS = 40L
    private const val SEARCH_MS = 1_500L
    private const val MIN_CHUNK_MS = 5_000L

    fun plan(wav: File, totalMs: Long, chunkSeconds: Int): List<ChunkRange> {
        val nominal = ChunkPlanner.plan(totalMs, chunkSeconds)
        if (nominal.size <= 1) return nominal

        val end = nominal.last().endMs
        val snapped = ArrayList<ChunkRange>(nominal.size)
        var start = 0L
        for (index in 0 until nominal.size - 1) {
            val target = nominal[index].endMs
            val lower = maxOf(start + MIN_CHUNK_MS, target - SEARCH_MS)
            val upper = minOf(end - MIN_CHUNK_MS, target + SEARCH_MS)
            val cut = if (upper > lower) quietestCutMs(wav, lower, upper) ?: target else target
            snapped += ChunkRange(snapped.size, start, cut)
            start = cut
        }
        snapped += ChunkRange(snapped.size, start, end)
        return snapped
    }

    /** Playable duration of a 16 kHz mono WAV, or null when it is not one. */
    fun durationMs(wav: File): Long? {
        if (!wav.exists() || wav.length() < 44) return null
        val info = runCatching { WavFile.parse(wav) }.getOrNull() ?: return null
        if (info.sampleRate != WavFile.SAMPLE_RATE || info.channels != 1) return null
        return info.dataBytes / WavFile.BYTES_PER_SAMPLE * 1000 / WavFile.SAMPLE_RATE
    }

    /**
     * Returns the time (ms) of the quietest 40 ms window centre between
     * [lowerMs] and [upperMs], or null when the range cannot be read.
     */
    fun quietestCutMs(wav: File, lowerMs: Long, upperMs: Long): Long? {
        val info = runCatching { WavFile.parse(wav) }.getOrNull() ?: return null
        if (info.sampleRate != WavFile.SAMPLE_RATE || info.channels != 1) return null

        val firstSample = lowerMs * WavFile.SAMPLE_RATE / 1000
        val lastSample = upperMs * WavFile.SAMPLE_RATE / 1000
        val samples = (lastSample - firstSample).toInt()
        if (samples <= 0) return null

        val bytes = ByteArray(samples * WavFile.BYTES_PER_SAMPLE)
        RandomAccessFile(wav, "r").use { file ->
            file.seek(info.dataOffset + firstSample * WavFile.BYTES_PER_SAMPLE)
            var read = 0
            while (read < bytes.size) {
                val n = file.read(bytes, read, bytes.size - read)
                if (n <= 0) break
                read += n
            }
            if (read < bytes.size) return null
        }

        val window = (WINDOW_MS * WavFile.SAMPLE_RATE / 1000).toInt()
        val hop = (window / 2).coerceAtLeast(1)
        var bestStart = -1
        var bestEnergy = Double.MAX_VALUE
        var offset = 0
        while (offset + window <= samples) {
            var sum = 0.0
            for (i in 0 until window) {
                val byteIndex = (offset + i) * WavFile.BYTES_PER_SAMPLE
                val sample = ((bytes[byteIndex].toInt() and 0xFF) or
                    (bytes[byteIndex + 1].toInt() shl 8)).toShort().toInt()
                sum += sample.toDouble() * sample
            }
            val energy = sum / window
            if (energy < bestEnergy) {
                bestEnergy = energy
                bestStart = offset
            }
            offset += hop
        }
        if (bestStart < 0) return null

        val cutSample = firstSample + bestStart + window / 2
        return cutSample * 1000 / WavFile.SAMPLE_RATE
    }
}
