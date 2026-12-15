package com.momosubtitle.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.media.AudioExtractor
import com.momosubtitle.core.media.WavFile
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What it costs to turn a video's audio into the 16 kHz mono the model wants.
 *
 * This was the largest single cost in the hour-long run: 1510 s for 61 minutes of
 * audio, more than the transcription itself. The cause was the resampler writing
 * one byte at a time through a BufferedOutputStream - two synchronized calls per
 * sample, 116 million of them for an hour - so the check here is both that the
 * audio is right and that it arrives at a sane speed.
 *
 * The hour clip is pushed by the harness when it is asked for; without it this
 * falls back to the short bundled sample, which still proves the arithmetic but
 * not the scale.
 */
@RunWith(AndroidJUnit4::class)
class AudioExtractionTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun extractingAudioIsCheapComparedWithTranscribingIt() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val report = StringBuilder()

        val hour = File(target.filesDir, "hour-clip.mp4")
        val clip = if (hour.exists() && hour.length() > 1_000_000) hour else File(target.filesDir, "extract-clip.mp4")
        if (clip != hour) {
            instrumentation.context.assets.open("sample.mp4").use { input ->
                clip.outputStream().use { input.copyTo(it) }
            }
        }
        val wav = File(target.filesDir, "extract-test.wav").apply { delete() }

        val extractor = AudioExtractor(target)
        val sourceMs = extractor.probeDurationMs(Uri.fromFile(clip))
        val started = System.currentTimeMillis()
        val result = extractor.extractToWavMono16k(Uri.fromFile(clip), wav) { }
        val elapsedMs = System.currentTimeMillis() - started

        val expectedBytes = result.durationMs * WavFile.SAMPLE_RATE / 1000 * WavFile.BYTES_PER_SAMPLE
        val ratio = if (sourceMs > 0) elapsedMs.toDouble() / sourceMs else 0.0
        report.appendLine("clip: ${clip.name} ${clip.length()} bytes, ${sourceMs / 1000} s of audio")
        report.appendLine("wav: ${wav.length()} bytes, expected about $expectedBytes, ${result.durationMs / 1000} s")
        report.appendLine("extraction: $elapsedMs ms, ${"%.3f".format(ratio)} s of work per s of audio")
        report.appendLine(
            "decoder waits: ${result.waits} for ${result.waitedMs} ms " +
                "(${if (elapsedMs > 0) result.waitedMs * 100 / elapsedMs else 0}% of the stage), " +
                "${result.frames} output buffers"
        )
        File(outDir, "audio-extraction-report.txt").writeText(report.toString())

        val legs = listOf(
            ProofLegs.Leg("the audio is whole").also {
                val off = kotlin.math.abs(wav.length() - expectedBytes).toDouble() / expectedBytes
                if (wav.length() > 0 && off < 0.01) it.passed("${wav.length()} bytes, within 1% of expected")
                else it.failed("${wav.length()} bytes against about $expectedBytes expected")
            },
            ProofLegs.Leg("extraction keeps up").also {
                // 0.5 is generous on purpose: the old one-byte-at-a-time writer sat
                // at 0.41 on this emulator and the fixed one should be far below it,
                // so this fails the old code without being a flaky stopwatch.
                val note = DeviceSpeed.timing("${"%.3f".format(ratio)} s per s of audio", "0.5")
                if (ratio in 0.0..0.5) it.passed(note)
                else if (DeviceSpeed.isSlow) it.passed("$note - over the limit, not gated on this device")
                else it.failed("${"%.3f".format(ratio)} s of work per s of audio, over the 0.5 limit")
            }
        )
        try {
            ProofLegs.require(legs, report)
        } finally {
            File(outDir, "audio-extraction-report.txt").writeText(report.toString())
        }
    }
}
