package com.momosubtitle.app

import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.subtitles.SrtParser
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.EditorScreen
import com.momosubtitle.feature.export.SubtitleFileExporter
import com.momosubtitle.feature.export.SubtitleFormat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * An hour of video, all the way through, on the phone.
 *
 * Import, transcribe, edit, export - the four things a person actually does -
 * on a real hour-long recording rather than a thirty second clip. The point is
 * not that it passes: it is the numbers. How long each stage took, what the
 * phone was doing while it worked, what the captions look like after an hour,
 * and what broke.
 *
 * The clip is not committed: an hour of audio in the test APK would be there
 * forever for one measurement. The workflow pushes it into the app's files
 * before the run, and a missing clip is a failed leg, not a quiet skip.
 */
@RunWith(AndroidJUnit4::class)
class HourLongRunTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    private fun clock() = System.currentTimeMillis()

    private fun batteryC(): Float {
        val intent = target.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        return tenths / 10f
    }

    /** Thermal zones are not readable on every emulator; report what is there. */
    private fun thermalZones(): String {
        val zones = File("/sys/class/thermal").listFiles()?.filter { it.name.startsWith("thermal_zone") }.orEmpty()
        val readings = zones.mapNotNull { dir ->
            val temp = File(dir, "temp").let { if (it.canRead()) it.readText().trim() else null }
            val type = File(dir, "type").let { if (it.canRead()) it.readText().trim() else null }
            if (temp == null || type == null) null else "$type=$temp"
        }
        return if (readings.isEmpty()) "no thermal zone was readable from inside the app" else readings.joinToString(", ")
    }

    @Test
    fun anHourOfVideoGoesAllTheWayThrough() {
        val report = StringBuilder()
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val clip = File(target.filesDir, "hour-clip.mp4")
        val legs = mutableListOf<ProofLegs.Leg>()

        val transcribeLeg = ProofLegs.Leg("transcribe")
        val editLeg = ProofLegs.Leg("edit")
        val exportLeg = ProofLegs.Leg("export")
        legs += transcribeLeg
        legs += editLeg
        legs += exportLeg

        report.appendLine("clip: ${clip.name} exists=${clip.exists()} bytes=${clip.length()}")
        report.appendLine("device: ${android.os.Build.MODEL} / ${android.os.Build.VERSION.RELEASE} (${android.os.Build.SUPPORTED_ABIS.joinToString()})")
        report.appendLine("battery before: ${batteryC()} C")
        report.appendLine("thermal before: ${thermalZones()}")

        if (!clip.exists() || clip.length() < 20_000_000L) {
            val why = "the hour clip was not on the phone (${clip.length()} bytes at ${clip.path})"
            transcribeLeg.failed(why); editLeg.skipped(why); exportLeg.skipped(why)
            try {
                ProofLegs.require(legs, report)
            } finally {
                File(outDir, "hour-long-report.txt").writeText(report.toString())
            }
            return
        }

        // ---- the model, timed on its own so the transcription number is clean
        val models = ModelRepository.shared(target, Graph.settings)
        val spec = ModelCatalog.byId("base-q5_1")!!
        val modelStart = clock()
        val downloaded = !models.isInstalled(spec)
        if (downloaded) runBlocking { models.download(spec) }
        report.appendLine("model ${spec.id}: downloaded=$downloaded in ${(clock() - modelStart) / 1000} s")

        // ---- import + transcribe
        val transcribeStart = clock()
        val runId = runBlocking {
            Graph.jobController.createAndStartRun(
                ImportRequest(
                    mediaUri = Uri.fromFile(clip).toString(),
                    displayName = clip.name,
                    modelId = spec.id,
                    mode = "transcribe",
                    language = "en",
                    chunkSeconds = 30,
                    withOriginal = false
                )
            )
        }
        val stages = mutableListOf<Pair<String, Long>>()
        var lastStage = ""
        var lastDone = -1
        val transcribeBudget = transcribeStart + 75 * 60_000
        var run = runBlocking { Graph.database.runDao().get(runId) }
        var progressSamples = 0
        while (clock() < transcribeBudget) {
            run = runBlocking { Graph.database.runDao().get(runId) }
            val stage = run?.stage.orEmpty()
            if (stage != lastStage) {
                stages += stage to (clock() - transcribeStart) / 1000
                lastStage = stage
            }
            val done = run?.doneChunks ?: 0
            if (done != lastDone) { lastDone = done; progressSamples++ }
            val status = RunStatus.safe(run?.status)
            if (status == RunStatus.DONE || status == RunStatus.FAILED || status == RunStatus.PARTIAL) break
            Thread.sleep(2_000)
        }
        val transcribeMs = clock() - transcribeStart
        val segments = runBlocking { Graph.database.segmentDao().forRun(runId) }
        val status = RunStatus.safe(run?.status)
        val durationSec = run?.let { runBlocking { Graph.database.projectDao().get(it.projectId) } }?.durationSec ?: 0.0
        val ratio = if (durationSec > 0) transcribeMs / 1000.0 / durationSec else 0.0
        // A transcription run puts the words in originalText and leaves the
        // caption column empty; a translate run fills both. Read whichever one
        // this run actually wrote rather than assuming, which is what made the
        // first hour-long report look like 570 blank captions.
        fun words(s: com.momosubtitle.core.database.SegmentEntity) =
            s.englishText.ifBlank { s.originalText.orEmpty() }
        val emptyCues = segments.count { words(it).isBlank() }
        val longCues = segments.count { words(it).length > 84 }
        report.appendLine("status: $status at '${run?.stage}' after ${transcribeMs / 1000} s")
        report.appendLine("source duration: ${"%.1f".format(durationSec)} s, chunks ${run?.doneChunks}/${run?.totalChunks}, $progressSamples progress steps")
        report.appendLine("speed: ${"%.2f".format(ratio)} s of work per s of video")
        report.appendLine("stage timeline: " + stages.joinToString(" | ") { "${it.first}@${it.second}s" })
        report.appendLine("captions: ${segments.size}, blank $emptyCues, longer than 84 chars $longCues")
        segments.take(3).forEach { report.appendLine("  first: ${it.startMs}-${it.endMs} ${words(it)}") }
        segments.takeLast(3).forEach { report.appendLine("  last : ${it.startMs}-${it.endMs} ${words(it)}") }
        if (status == RunStatus.DONE && segments.isNotEmpty() && emptyCues == 0) {
            transcribeLeg.passed("${segments.size} captions in ${transcribeMs / 1000} s (${"%.2f".format(ratio)}x)")
        } else {
            transcribeLeg.failed("ended $status at '${run?.stage}' with ${segments.size} captions, $emptyCues blank, error ${run?.errorMessage}")
        }
        report.appendLine("battery after transcribe: ${batteryC()} C")
        report.appendLine("thermal after transcribe: ${thermalZones()}")

        // ---- edit, in the screen a person edits in
        val editStart = clock()
        val cues = segments.map { Cue(it.startMs, it.endMs, listOf(words(it))) }
        compose.setContent {
            MomoSubtitleTheme { Surface(color = MaterialTheme.colorScheme.background) {
                EditorScreen(runId = runId, onBack = {})
            } }
        }
        val firstCue = segments.firstOrNull()
        val nudged = runCatching {
            compose.waitForIdle()
            compose.onNodeWithTag("nudge-later").performClick()
            compose.waitForIdle()
            runBlocking { Graph.database.segmentDao().forRun(runId) }
                .first { it.id == firstCue?.id }
        }.getOrNull()
        val editMs = clock() - editStart
        val moved = nudged != null && firstCue != null && nudged.startMs > firstCue.startMs
        report.appendLine("edit: studio opened and one line nudged in $editMs ms, moved=$moved " +
            "(${firstCue?.startMs} -> ${nudged?.startMs})")
        if (moved) editLeg.passed("nudged the first line and the store kept it in ${editMs} ms")
        else editLeg.failed("the nudge did not reach the store (was ${firstCue?.startMs}, now ${nudged?.startMs})")
        runCatching { capture(outDir, "hour-long-studio.png") }

        // ---- export: the subtitle file, then the video
        val exportStart = clock()
        val srt = File(outDir, "hour-long.srt")
        val writeMs = runCatching {
            val started = clock()
            runBlocking { SubtitleFileExporter(target).write(Uri.fromFile(srt), SubtitleFormat.SRT, cues).getOrThrow() }
            clock() - started
        }
        val parsed = runCatching { SrtParser.parse(srt.readText()) }
        report.appendLine("srt: ${srt.length()} bytes in ${writeMs.getOrNull()} ms, " +
            "read back as ${parsed.getOrNull()?.size} cues from ${cues.size}")

        val burned = File(target.filesDir, "hour-long-burned.mp4")
        val done = CountDownLatch(1)
        val error = AtomicReference<String>()
        val progressMarks = java.util.Collections.synchronizedList(mutableListOf<Pair<Int, Long>>())
        val burnStart = clock()
        val burner = CaptionBurner(target)
        burner.start(
            Uri.fromFile(clip),
            burned,
            cues.map { TimedCaption(it.startMs, it.endMs, it.lines) },
            CaptionStyle(),
            object : CaptionBurner.Callback {
                override fun onProgress(fraction: Float) {
                    val pct = (fraction * 100).toInt()
                    if (progressMarks.isEmpty() || progressMarks.last().first < pct) {
                        progressMarks += pct to (clock() - burnStart) / 1000
                    }
                }
                override fun onSuccess(result: CaptionBurner.Result) { done.countDown() }
                override fun onError(message: String) { error.set(message); done.countDown() }
            }
        )
        val finished = done.await(60, TimeUnit.MINUTES)
        val burnMs = clock() - burnStart
        report.appendLine("burn-in: finished=$finished in ${burnMs / 1000} s, error=${error.get()}, " +
            "output ${burned.length()} bytes")
        report.appendLine("burn-in progress: " + progressMarks.take(12).joinToString(" ") { "${it.first}%@${it.second}s" } +
            if (progressMarks.size > 12) " ... ${progressMarks.last().first}%@${progressMarks.last().second}s" else "")
        report.appendLine("battery after export: ${batteryC()} C")
        report.appendLine("thermal after export: ${thermalZones()}")
        report.appendLine("total: ${(clock() - transcribeStart) / 1000} s from import to exported video")

        val exportOk = finished && error.get() == null && burned.length() > 1_000_000L &&
            (parsed.getOrNull()?.size == cues.size)
        if (exportOk) {
            exportLeg.passed("srt ${srt.length()} bytes, video ${burned.length()} bytes in ${burnMs / 1000} s")
        } else {
            exportLeg.failed("finished=$finished error=${error.get()} burned=${burned.length()} " +
                "cues in file ${parsed.getOrNull()?.size} of ${cues.size} (${exportMs(exportStart)})")
        }
        runCatching { capture(outDir, "hour-long-export.png") }

        try {
            ProofLegs.require(legs, report)
        } finally {
            File(outDir, "hour-long-report.txt").writeText(report.toString())
        }
    }

    private fun exportMs(start: Long) = "${(clock() - start) / 1000} s"

    private fun capture(dir: File, name: String) {
        instrumentation.waitForIdleSync()
        Thread.sleep(500)
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
