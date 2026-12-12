package com.momosubtitle.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.subtitles.Bilingual
import com.momosubtitle.core.subtitles.CueBuilder
import com.momosubtitle.core.subtitles.SrtFormatter
import com.momosubtitle.core.subtitles.SubtitleSegment
import com.momosubtitle.core.translation.CaptionLanguages
import com.momosubtitle.core.translation.Translation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The caption language is a choice, proved on real speech with nothing seeded.
 *
 * The clip is 20 seconds of a person reading a Japanese Wikipedia article
 * (Wikimedia Commons, CC BY-SA 4.0, by Mugichatei Shigechi), muxed under a
 * 640x360 H.264 picture. The test runs the app's own pipeline with the caption
 * language set to Hindi and the spoken line kept, then checks what came out:
 * Hindi captions, the Japanese line beside them, and a readable SRT.
 *
 * The engine is picked from the device: Google's on-device translator where
 * Play services is present, OPUS-MT on ONNX Runtime where it is not. CI runs one
 * leg of each and asserts that the leg got the engine it should have.
 */
@RunWith(AndroidJUnit4::class)
class TranslationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun hasScript(s: String, vararg scripts: Character.UnicodeScript) =
        s.any { Character.UnicodeScript.of(it.code) in scripts }

    private fun hasJapanese(s: String) = hasScript(
        s,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HAN
    )

    private fun hasDevanagari(s: String) = hasScript(s, Character.UnicodeScript.DEVANAGARI)

    @Test
    fun spokenJapaneseBecomesHindiCaptionsWithTheJapaneseLineKept() {
        // The engine is chosen from the device, not from the test: on a phone
        // with Play services that is ML Kit, without it that is OPUS-MT. CI runs
        // one leg of each and tells the test which one to expect.
        val expected = InstrumentationRegistry.getArguments().getString("engine")
        val actual = Translation.engineName(target)
        if (expected != null) {
            assertEquals("this leg should run the $expected engine", expected, actual)
        }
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
                    targetLanguage = "hi",
                    withOriginal = true
                )
            )
        }

        val deadline = System.currentTimeMillis() + 16 * 60_000
        var run = runBlocking { Graph.database.runDao().get(runId) }
        while (System.currentTimeMillis() < deadline) {
            run = runBlocking { Graph.database.runDao().get(runId) }
            val status = RunStatus.safe(run?.status)
            if (status == RunStatus.DONE || status == RunStatus.FAILED || status == RunStatus.PARTIAL) break
            Thread.sleep(3_000)
        }
        assertEquals("run ended as ${run?.status}: ${run?.stage}", RunStatus.DONE.name, run?.status)
        assertEquals("the run remembers the caption language", "hi", run!!.targetLanguage)

        val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
        assertTrue("Whisper produced captions", segments.size >= 2)
        File(outDir, "translation-segments.txt").writeText(
            "engine: $actual\n" + segments.joinToString("\n") {
                "${it.startMs}-${it.endMs} | CAPTION: ${it.englishText} | SPOKEN: ${it.originalText}"
            }
        )

        assertTrue(
            "every caption has a translated line (${segments.count { it.englishText.isNotBlank() }} of ${segments.size})",
            segments.all { it.englishText.isNotBlank() }
        )
        assertTrue(
            "the spoken line is kept in Japanese",
            segments.all { hasJapanese(it.originalText.orEmpty()) }
        )
        assertTrue(
            "the caption line is Hindi, not a copy of the Japanese",
            segments.all { hasDevanagari(it.englishText) && !hasJapanese(it.englishText) }
        )
        assertTrue(
            "the two lines differ",
            segments.all { it.englishText != it.originalText }
        )

        // The same engine, the same interface, a second language: English.
        val english = runBlocking {
            val translator = Translation.engine(target)
            try {
                translator.prepare("ja", "en")
                translator.translate(segments.first().originalText.orEmpty(), "ja", "en")
            } finally {
                translator.close()
            }
        }
        File(outDir, "translation-english-sample.txt").writeText(english)
        assertTrue("English is reachable from the same entry point: '$english'", english.isNotBlank())

        // What the Processing screen and the exporter build from those rows.
        val cues = Bilingual.withOriginalLine(
            CueBuilder.build(
                segments.map {
                    SubtitleSegment(
                        it.startMs,
                        it.endMs,
                        it.englishText.ifBlank { it.originalText.orEmpty() },
                        it.originalText
                    )
                }
            )
        )
        val srt = SrtFormatter.format(cues)
        File(outDir, "translation.srt").writeText(srt)
        assertTrue("the SRT carries Hindi", hasDevanagari(srt))
        assertTrue(
            "a cue puts the Japanese line above the Hindi one",
            cues.any { hasJapanese(it.lines.first()) && hasDevanagari(it.lines.last()) }
        )
        assertEquals(
            "the caption language catalog offers the languages people pick",
            "Hindi",
            CaptionLanguages.label("hi")
        )
    }
}
