package com.momosubtitle.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Does this build find a downloaded model and use it?
 *
 * No whisper weights ship in the APK: the release APK carries the engines and
 * nothing else, and ModelRepository.isInstalled is a file-exists plus
 * exact-byte-length check on the downloaded file. So the promise the app makes
 * - "download the model once, then it transcribes" - is the thing to prove, and
 * it has to be proved on the build that ships, not on a debug one.
 *
 * This downloads the active model the way a person does, starts a real run on a
 * short clip through the same entry point the import screen uses, and waits for
 * captions. It writes down which build type it ran on, so a green run on debug
 * cannot be mistaken for a green run on release.
 */
@RunWith(AndroidJUnit4::class)
class ReleaseModelTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun aDownloadedModelTranscribesOnThisBuild() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val report = StringBuilder()
        val debuggable =
            (target.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        report.appendLine("build: ${if (debuggable) "debug" else "release"}")
        report.appendLine("package: ${target.packageName}")

        val clip = File(target.filesDir, "release-model-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { input ->
            clip.outputStream().use { input.copyTo(it) }
        }

        val spec = ModelCatalog.byId("base-q5_1") ?: ModelCatalog.all.first()
        val models = ModelRepository.shared(target, Graph.settings)
        val before = models.isInstalled(spec)
        val started = System.currentTimeMillis()
        if (!before) runBlocking { models.download(spec) }
        val modelMs = System.currentTimeMillis() - started
        report.appendLine("model ${spec.id}: alreadyInstalled=$before downloadMs=$modelMs")
        report.appendLine("model file: ${models.fileFor(spec).absolutePath} ${models.fileFor(spec).length()} bytes")
        assertTrue(
            "the model has to be installed for this to prove anything",
            models.isInstalled(spec)
        )

        val runId = runBlocking {
            Graph.jobController.createAndStartRun(
                ImportRequest(
                    mediaUri = Uri.fromFile(clip).toString(),
                    displayName = "release-model-clip.mp4",
                    modelId = spec.id,
                    mode = "transcribe",
                    language = "en",
                    chunkSeconds = 30,
                    targetLanguage = "none",
                    withOriginal = false
                )
            )
        }
        report.appendLine("run: $runId")

        // Software emulation makes whisper crawl; the point of this test is that
        // the release build finds and uses a downloaded model, not that the
        // runner is fast, so wait long enough to see the run finish.
        val deadline = System.currentTimeMillis() + 25 * 60_000
        var status = ""
        while (System.currentTimeMillis() < deadline) {
            status = runBlocking { Graph.database.runDao().get(runId)?.status }.orEmpty()
            if (status == "DONE" || status == "FAILED" || status == "PARTIAL") break
            Thread.sleep(1_000)
        }
        val captions = runBlocking { Graph.database.segmentDao().countForRun(runId) }
        val stage = runBlocking { Graph.database.runDao().get(runId)?.stage }.orEmpty()
        val firstLines = runBlocking {
            Graph.database.segmentDao().forRun(runId).take(3)
                .joinToString(" | ") { it.englishText }
        }
        report.appendLine("status: $status")
        report.appendLine("stage: $stage")
        report.appendLine("captions: $captions")
        report.appendLine("first lines: $firstLines")
        File(outDir, "release-model-report.txt").writeText(report.toString())
        // A release APK is not debuggable, so `run-as` cannot read the app's own
        // files back off the device. Write the same report where adb can reach it
        // without run-as, so a release run leaves its evidence behind too.
        runCatching {
            val shared = File(target.getExternalFilesDir(null) ?: return@runCatching, "burnin")
            shared.mkdirs()
            File(shared, "release-model-report.txt").writeText(report.toString())
        }

        assertEquals("the run has to finish, not stall", "DONE", status)
        assertTrue("a finished run must have captions, saw $captions", captions > 0)
    }
}
