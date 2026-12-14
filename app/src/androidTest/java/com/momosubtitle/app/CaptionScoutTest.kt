package com.momosubtitle.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Transcribes candidate windows and writes what came out, so the store frame can
 * be shot on a window whose captions are actually right.
 *
 * A store screenshot is the app's good output on real audio; it must not be a
 * screenshot of the app getting it wrong. The only transcriber available here is
 * the app's own, so this runs it over each candidate and leaves the text in
 * files/burnin/scout-<name>.txt for a human to read and pick from.
 *
 * Not part of the gate: it is a diagnosis, run with `-e class` when a window has
 * to be chosen.
 */
@RunWith(AndroidJUnit4::class)
class CaptionScoutTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun transcribeEachCandidateWindow() {
        // Off unless a diagnosis run asks for it: it transcribes three clips, and
        // the gate run has no time for that.
        assumeTrue(
            "run with -e scout 1",
            InstrumentationRegistry.getArguments().getString("scout") == "1"
        )
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        if (!models.isInstalled(spec)) runBlocking { models.download(spec) }
        assertTrue("the Base model should be on disk", models.isInstalled(spec))

        val names = listOf("a", "b", "c")
        val report = StringBuilder()
        for (name in names) {
            val asset = "scout-$name.mp4"
            val clip = File(target.filesDir, asset)
            instrumentation.context.assets.open(asset).use { input ->
                clip.outputStream().use { input.copyTo(it) }
            }
            val runId = runBlocking {
                Graph.jobController.createAndStartRun(
                    ImportRequest(
                        mediaUri = Uri.fromFile(clip).toString(),
                        displayName = "scout-$name.mp4",
                        modelId = spec.id,
                        mode = "transcribe",
                        language = "en",
                        chunkSeconds = 30,
                        targetLanguage = "en",
                        withOriginal = false
                    )
                )
            }
            val deadline = System.currentTimeMillis() + 8 * 60_000
            var status = ""
            while (System.currentTimeMillis() < deadline) {
                val run = runBlocking { Graph.database.runDao().get(runId) }
                status = RunStatus.safe(run?.status).name
                if (status == RunStatus.DONE.name || status == RunStatus.FAILED.name ||
                    status == RunStatus.PARTIAL.name
                ) break
                Thread.sleep(2_000)
            }
            val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
            val text = segments.joinToString("\n") { it.englishText }
            report.append("== $asset ($status)\n$text\n\n")
        }
        File(outDir, "scout.txt").writeText(report.toString())
    }
}
