package com.momosubtitle.app

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.render.CaptionBurner
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.render.TimedCaption
import com.momosubtitle.core.subtitles.Bilingual
import com.momosubtitle.core.subtitles.CueBuilder
import com.momosubtitle.core.subtitles.SrtFormatter
import com.momosubtitle.core.subtitles.SubtitleSegment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The bilingual option on real speech, end to end, with nothing seeded.
 *
 * The clip is 20 seconds of a person reading a Japanese Wikipedia article
 * (Wikimedia Commons, CC BY-SA 4.0, by Mugichatei Shigechi), muxed under a
 * 640x360 H.264 picture. The test downloads the real Base model with the app's
 * own downloader, runs the app's own pipeline with the original-language switch
 * on, and then checks what came out: English text on one side, Japanese text on
 * the other, paired by time, exported as bilingual SRT, and burned into the video.
 */
@RunWith(AndroidJUnit4::class)
class BilingualTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun hasJapanese(s: String) = s.any {
        Character.UnicodeScript.of(it.code) in setOf(
            Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HAN
        )
    }

    @Test
    fun spokenJapaneseComesOutAsEnglishWithTheOriginalLineAbove() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "japanese-speech.mp4")
        instrumentation.context.assets.open("japanese-speech.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }

        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        if (!models.isInstalled(spec)) runBlocking { models.download(spec) }
        assertTrue("the Base model should be on disk after the app's own download", models.isInstalled(spec))

        val runId = runBlocking {
            Graph.jobController.createAndStartRun(
                ImportRequest(
                    mediaUri = Uri.fromFile(clip).toString(),
                    displayName = "japanese-speech.mp4",
                    modelId = spec.id,
                    mode = "translate",
                    language = "ja",
                    chunkSeconds = 30,
                    withOriginal = true
                )
            )
        }

        val deadline = System.currentTimeMillis() + 14 * 60_000
        var run = runBlocking { Graph.database.runDao().get(runId) }
        while (System.currentTimeMillis() < deadline) {
            run = runBlocking { Graph.database.runDao().get(runId) }
            val status = RunStatus.safe(run?.status)
            if (status == RunStatus.DONE || status == RunStatus.FAILED || status == RunStatus.PARTIAL) break
            Thread.sleep(3_000)
        }
        assertEquals("run ended as ${run?.status}: ${run?.stage} ${run?.errorMessage}", RunStatus.DONE.name, run?.status)
        assertTrue("the run records that the original pass ran", run!!.withOriginal)

        val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
        assertTrue("Whisper produced captions", segments.size >= 2)
        File(outDir, "bilingual-segments.txt").writeText(
            segments.joinToString("\n") { "${it.startMs}-${it.endMs} | EN: ${it.englishText} | ORIG: ${it.originalText}" }
        )

        val withBoth = segments.filter {
            it.englishText.isNotBlank() && !it.originalText.isNullOrBlank()
        }
        // Whisper's translate pass can hear nothing over a span where the spoken-language
        // pass hears speech, so a caption may end up with only the original line. What has
        // to hold is that no caption is empty and that most of them carry both lines.
        assertTrue(
            "every caption has at least one line",
            segments.all { it.englishText.isNotBlank() || !it.originalText.isNullOrBlank() }
        )
        assertTrue(
            "most captions carry both lines (${withBoth.size} of ${segments.size})",
            withBoth.size * 2 >= segments.size
        )
        assertTrue("the original line is Japanese", withBoth.any { hasJapanese(it.originalText!!) })
        assertTrue("the English line is English, not Japanese", withBoth.all { !hasJapanese(it.englishText) })
        assertTrue("the two lines are not the same text", withBoth.all { it.englishText != it.originalText })

        // The export path: same code the Processing screen uses.
        val cues = Bilingual.withOriginalLine(
            CueBuilder.build(
                segments.map {
                    SubtitleSegment(it.startMs, it.endMs, it.englishText.ifBlank { it.originalText.orEmpty() }, it.originalText)
                }
            )
        )
        val srt = SrtFormatter.format(cues)
        File(outDir, "bilingual.srt").writeText(srt)
        assertTrue("the SRT has Japanese lines", hasJapanese(srt))
        assertTrue("a cue starts with the original line and ends with English", cues.any { hasJapanese(it.lines.first()) && !hasJapanese(it.lines.last()) })

        // Burn it in, then decode a frame out of the exported file.
        val output = File(outDir, "bilingual-burned.mp4")
        val latch = CountDownLatch(1)
        var failure: String? = null
        instrumentation.runOnMainSync {
            CaptionBurner(target).start(
                inputUri = Uri.fromFile(clip),
                outputFile = output,
                captions = cues.map { TimedCaption(it.startMs, it.endMs, it.lines) },
                style = CaptionStyle.BOXED,
                callback = object : CaptionBurner.Callback {
                    override fun onProgress(fraction: Float) {}
                    override fun onSuccess(result: CaptionBurner.Result) { latch.countDown() }
                    override fun onError(message: String) { failure = message; latch.countDown() }
                }
            )
        }
        assertTrue("burn-in did not finish within 6 minutes", latch.await(360, TimeUnit.SECONDS))
        assertNull("burn-in failed: $failure", failure)
        assertTrue("exported video has bytes", output.length() > 50_000)

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.absolutePath)
            val at = cues.first { it.lines.size >= 2 }.let { (it.startMs + it.endMs) / 2 }
            val frame = retriever.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw AssertionError("could not decode a frame at ${at}ms")
            File(outDir, "bilingual-frame.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            runCatching { retriever.release() }
        }
    }
}
