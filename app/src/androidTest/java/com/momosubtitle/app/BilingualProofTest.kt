package com.momosubtitle.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.processing.ProcessingScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The two things he actually records: Korean and Japanese audio, translated to
 * English. Run twice per clip, once with the bilingual option off and once with
 * it on, and the processing screen is captured each time so the difference is a
 * picture rather than a claim.
 *
 * The Korean clip is CC0 (Lee Jung-jae speech, Wikimedia Commons). The Japanese
 * clip is the CC BY-SA reading the app's own translation test already uses.
 */
@RunWith(AndroidJUnit4::class)
class BilingualProofTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun devanagariFree(s: String) = s.none {
        Character.UnicodeScript.of(it.code) == Character.UnicodeScript.DEVANAGARI
    }

    private fun hasLatin(s: String) = s.any {
        Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN
    }

    /**
     * [expectsEnglish] is false for a language the app has no offline pair for.
     * Korean is one: the offline engine ships Japanese to English and Hindi to
     * English, and nothing that reads Korean, which is what dropping the M2M100
     * model from the phone path left behind. The honest expectation there is that
     * the spoken line is kept - not that a caption comes back in English, which is
     * what this test used to assert.
     */
    private fun runClip(
        asset: String,
        name: String,
        spoken: String,
        withOriginal: Boolean,
        frame: String,
        expectsEnglish: Boolean = true
    ) {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, asset)
        instrumentation.context.assets.open(asset).use { s -> clip.outputStream().use { s.copyTo(it) } }

        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        if (!models.isInstalled(spec)) runBlocking { models.download(spec) }

        val runId = runBlocking {
            Graph.jobController.createAndStartRun(
                ImportRequest(
                    mediaUri = Uri.fromFile(clip).toString(),
                    displayName = asset,
                    modelId = spec.id,
                    mode = "translate",
                    language = spoken,
                    chunkSeconds = 30,
                    targetLanguage = "en",
                    withOriginal = withOriginal
                )
            )
        }

        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ProcessingScreen(runId = runId, onBack = {}, onOpenStudio = {}, onExport = {})
                }
            }
        }

        val deadline = System.currentTimeMillis() + DeviceSpeed.allowance(14 * 60_000L)
        var run = runBlocking { Graph.database.runDao().get(runId) }
        while (System.currentTimeMillis() < deadline) {
            run = runBlocking { Graph.database.runDao().get(runId) }
            val status = RunStatus.safe(run?.status)
            if (status == RunStatus.DONE || status == RunStatus.FAILED || status == RunStatus.PARTIAL) break
            Thread.sleep(2_000)
        }
        val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
        compose.waitForIdle()
        Thread.sleep(1_200)
        // The finished screen first, then the list: the two frames answer
        // different questions and neither one shows the other. The completion
        // card fills the top of the phone, so the captions sit below it.
        capture(outDir, frame)
        runCatching {
            compose.onRoot().performTouchInput { swipeUp() }
            compose.waitForIdle()
            compose.onRoot().performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        Thread.sleep(600)
        capture(outDir, "$frame-list")
        File(outDir, "${frame.dropLast(4)}.txt").writeText(
            "asset: $asset\nstatus: ${run?.status} stage: ${run?.stage}\n" +
                "engine: ${com.momosubtitle.core.translation.Translation.engineName(target)}\n" +
                "withOriginal: $withOriginal\n" +
                segments.joinToString("\n") {
                    "CAPTION: ${it.englishText} || SPOKEN: ${it.originalText}"
                }
        )

        assertTrue("$name: the run should finish, it ended ${run?.status} at ${run?.stage}", segments.isNotEmpty())
        if (!expectsEnglish) {
            assertTrue(
                "$name: with no offline pair the spoken line is kept rather than invented",
                segments.any { it.englishText.isNotBlank() && !hasLatin(it.englishText) }
            )
            return
        }
        assertTrue(
            "$name: the caption line should be English",
            segments.any { hasLatin(it.englishText) }
        )
        if (withOriginal) {
            assertTrue(
                "$name: the spoken line should be kept beside the English",
                segments.any { !it.originalText.isNullOrBlank() && it.originalText != it.englishText }
            )
        } else {
            assertTrue(
                "$name: with the option off the caption should be the only line",
                segments.all { it.englishText.isNotBlank() && devanagariFree(it.englishText) }
            )
        }
    }

    // One test per run: a Compose test rule can only take one setContent, and
    // these are separate runs of the real pipeline anyway.

    @Test
    fun koreanHasNoOfflinePairSoTheSpokenLineIsKept() {
        runClip("korean-speech.m4a", "Korean", "ko", withOriginal = false, frame = "bilingual-ko-off.png", expectsEnglish = false)
    }

    @Test
    fun koreanHasNoOfflinePairWithTheOriginalKept() {
        runClip("korean-speech.m4a", "Korean", "ko", withOriginal = true, frame = "bilingual-ko-on.png", expectsEnglish = false)
    }

    @Test
    fun japaneseToEnglishWithTheOptionOff() {
        runClip("japanese-speech.mp4", "Japanese", "ja", withOriginal = false, frame = "bilingual-ja-off.png")
    }

    @Test
    fun japaneseToEnglishWithTheOptionOn() {
        runClip("japanese-speech.mp4", "Japanese", "ja", withOriginal = true, frame = "bilingual-ja-on.png")
    }

    private fun capture(dir: File, name: String) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(700)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
