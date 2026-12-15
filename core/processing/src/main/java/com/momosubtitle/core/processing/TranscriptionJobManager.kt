package com.momosubtitle.core.processing

import android.content.Context
import android.net.Uri
import com.momosubtitle.core.common.SettingsRepository
import com.momosubtitle.core.common.job.ChunkStatus
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.common.job.JobController
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.core.database.AppDatabase
import com.momosubtitle.core.database.ChunkEntity
import com.momosubtitle.core.database.ProjectEntity
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.database.TranscriptionRunEntity
import com.momosubtitle.core.media.AudioExtractor
import com.momosubtitle.core.media.WavFile
import com.momosubtitle.core.models.ModelCatalog
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.models.ModelRouting
import com.momosubtitle.core.speech.WhisperEngine
import com.momosubtitle.core.storage.MomoPaths
import com.momosubtitle.core.subtitles.CaptionLine
import com.momosubtitle.core.translation.CaptionLanguages
import com.momosubtitle.core.translation.Translation
import com.momosubtitle.core.translation.Translator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

/**
 * Pipeline orchestration (docs/PROCESSING_PIPELINE.md):
 *
 *   extract -> plan chunks -> load model -> per-chunk transcribe (checkpoint
 *   after every chunk) -> renumber segments -> DONE/PARTIAL/FAILED.
 *
 * Rules encoded here:
 *  - Never process a long interview as one giant audio operation.
 *  - Never silently discard unprocessed audio: failed chunks are recorded and
 *    the run ends PARTIAL, resumable.
 *  - Model is opened once per job, closed in a finally block.
 */
private const val PREPARE_TIMEOUT_MS = 120_000L

class TranscriptionJobManager(
    private val appContext: Context,
    private val database: AppDatabase,
    private val settings: SettingsRepository
) : JobController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val paths by lazy { MomoPaths(appContext) }
    private val modelRepository by lazy { ModelRepository(appContext, settings) }
    private val audioExtractor by lazy { AudioExtractor(appContext) }

    override suspend fun createAndStartRun(request: ImportRequest): String {
        val projectId = MomoPaths.newId()
        val runId = MomoPaths.newId()
        val now = System.currentTimeMillis()
        database.projectDao().insert(
            ProjectEntity(
                id = projectId,
                name = request.displayName,
                mediaUri = request.mediaUri,
                mediaName = request.displayName,
                durationSec = 0.0,
                createdAt = now
            )
        )
        database.runDao().insert(
            TranscriptionRunEntity(
                id = runId,
                projectId = projectId,
                modelId = request.modelId,
                mode = request.mode,
                language = request.language,
                chunkSeconds = request.chunkSeconds,
                status = RunStatus.QUEUED.name,
                stage = "Queued",
                totalChunks = 0,
                doneChunks = 0,
                detectedLanguage = null,
                errorMessage = null,
                createdAt = now,
                updatedAt = now,
                withOriginal = request.withOriginal,
                targetLanguage = request.targetLanguage
            )
        )
        start(runId)
        return runId
    }

    override fun start(runId: String) {
        check(!jobs.containsKey(runId)) { "Run $runId is already active" }
        jobs[runId] = scope.launch { runPipeline(runId) }
    }

    override fun pause(runId: String) {
        jobs.remove(runId)?.cancel()
        scope.launch {
            setStatus(runId, RunStatus.PAUSED, "Paused — will resume from the last finished piece")
        }
    }

    override fun cancel(runId: String) {
        jobs.remove(runId)?.cancel()
        scope.launch {
            setStatus(runId, RunStatus.CANCELLED, "Cancelled by user")
        }
    }

    override fun resume(runId: String) {
        start(runId)
    }

    private suspend fun setStatus(runId: String, status: RunStatus, stage: String) {
        val run = database.runDao().get(runId) ?: return
        database.runDao().update(
            run.copy(status = status.name, stage = stage, updatedAt = System.currentTimeMillis())
        )
    }

    private suspend fun bumpProgress(
        runId: String,
        done: Int,
        total: Int,
        failed: Int = 0,
        stage: String,
        extractFraction: Float? = null
    ) {
        val run = database.runDao().get(runId) ?: return
        database.runDao().update(
            run.copy(
                doneChunks = done,
                totalChunks = maxOf(run.totalChunks, total),
                failedChunks = failed,
                progressFraction = extractFraction ?: run.progressFraction,
                stage = stage,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /** One write for the translate stage: the label, the count and the fraction. */
    private suspend fun publishTranslation(runId: String, done: Int, total: Int, stage: String) {
        val run = database.runDao().get(runId) ?: return
        database.runDao().update(
            run.copy(
                status = RunStatus.TRANSLATING.name,
                stage = stage,
                translatedSegments = done,
                totalSegments = total,
                progressFraction = if (total > 0) done.toFloat() / total.toFloat() else 0f,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private suspend fun runPipeline(runId: String) {
        try {
            val run0 = database.runDao().get(runId) ?: return
            val project = database.projectDao().get(run0.projectId) ?: return

            // ---- Stage 1: audio extraction (skipped when resuming) ----
            val wav = paths.extractedWav(project.id)
            if (!wav.exists() || wav.length() < WavFile.BYTES_PER_SAMPLE) {
                setStatus(runId, RunStatus.EXTRACTING, "Extracting 16 kHz mono audio")
                var lastReported = -1
                val result = audioExtractor.extractToWavMono16k(
                    Uri.parse(project.mediaUri),
                    wav
                ) { fraction ->
                    val pct = (fraction * 100).toInt()
                    if (pct / 5 != lastReported / 5) {
                        lastReported = pct
                        // Fire-and-forget; DB writes are cheap and idempotent.
                        scope.launch {
                            val run = database.runDao().get(runId) ?: return@launch
                            database.runDao().update(
                                run.copy(
                                    status = RunStatus.EXTRACTING.name,
                                    stage = "Extracting audio — $pct%",
                                    progressFraction = fraction.coerceIn(0f, 1f),
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
                database.projectDao().updateDuration(project.id, result.durationMs / 1000.0)
                database.runDao().get(runId)?.let {
                    database.runDao().update(it.copy(progressFraction = 1f))
                }
            }

            val run = database.runDao().get(runId) ?: return
            val totalMs = (database.projectDao().get(project.id)?.durationSec ?: 0.0).toLong() * 1000
            val effectiveTotalMs = if (totalMs > 0) totalMs else WavFile.parse(wav).dataBytes / 2 * 1000 / WavFile.SAMPLE_RATE

            // ---- Stage 2: chunk planning (idempotent on resume) ----
            val existing = database.chunkDao().forRun(runId)
            // Cut on quiet audio instead of the clock: a hard 30 s cut slices words.
            val ranges = SilenceSnapper.plan(wav, effectiveTotalMs, run.chunkSeconds)
            if (existing.isEmpty()) {
                database.chunkDao().insertAll(
                    ranges.map {
                        ChunkEntity(
                            runId = runId,
                            index = it.index,
                            startMs = it.startMs,
                            endMs = it.endMs,
                            status = ChunkStatus.PENDING.name,
                            errorInfo = null,
                            segmentCount = 0
                        )
                    }
                )
            }

            // Publish the chunk count the moment it is known, so the pill and the
            // percentage are not stuck at 0/0 while the model is loading.
            bumpProgress(runId, 0, database.chunkDao().forRun(runId).size, 0, "Preparing chunks")

            // ---- Stage 3: model + engine ----
            val requested = ModelCatalog.byId(run.modelId) ?: ModelCatalog.BASE_Q5_1
            val installedIds = ModelCatalog.all
                .filter { modelRepository.isInstalled(it) }
                .map { it.id }
                .toSet()
            // The language decides the model where the default one cannot do the
            // job: on real Hindi speech base wrote the transcript in the wrong
            // script, while the accuracy model kept Devanagari. Base stays the
            // default; only the languages it was measured to get wrong move, and
            // the reason travels with the decision so the screen can say it.
            val initial = ModelRouting.decide(
                requestedLanguage = run.language,
                detectedLanguage = null,
                currentModelId = requested.id,
                installedModelIds = installedIds
            )
            val spec = ModelCatalog.byId(initial.modelId) ?: requested
            val modelFile = modelRepository.fileFor(spec)
            require(modelRepository.isInstalled(spec)) {
                "Model ${spec.displayName} is not installed — download it in the Models tab first"
            }
            if (spec.id != requested.id) {
                // Written down on the run, so the library shows the model that
                // actually produced these captions and a re-run is repeatable.
                database.runDao().update(run.copy(modelId = spec.id))
            }

            setStatus(runId, RunStatus.TRANSCRIBING, "Loading ${spec.displayName}")
            // Built inside the try: a phone whose ABI has no whisper library must
            // end as a failed run with a message, not escape as a dead job.
            var engine: WhisperEngine? = null
            var liveTranslator: Translator? = null
            try {
                val whisper = WhisperEngine()
                engine = whisper
                whisper.open(modelFile.absolutePath)
                val config = settings.current()
                val threads = config.transcribeThreads
                // Whisper only ever translates into English, so it is used as a
                // transcriber here and the caption language is produced by the
                // translation stage below. That is what makes the caption
                // language a choice instead of a side effect.
                val translate = false
                // Hinglish is Hindi to the engine; the Roman script is a later
                // step, not a different language.
                val engineLanguage =
                    if (run.language == ModelRouting.HINGLISH) "hi" else run.language

                // ---- Stage 4: chunked inference with per-chunk checkpoints ----
                val chunks = database.chunkDao().forRun(runId)
                var done = chunks.count { it.status == ChunkStatus.DONE.name }
                var failed = chunks.count { it.status == ChunkStatus.FAILED.name }
                val total = chunks.size
                bumpProgress(runId, done, total, failed, "Whisper $done/$total chunks")

                // Translation used to run once, after the last chunk, so the list
                // the user watches showed the spoken language for the whole job and
                // only turned into the language he picked at the end. It now runs
                // per chunk, as the chunk finishes, so the captions he reads are the
                // captions he is going to get.
                val targetLanguage = run.targetLanguage
                val wantsTranslation = CaptionLanguages.needsTranslation(targetLanguage)
                var liveSource: String? = null
                var liveTranslationError: String? = null

                suspend fun translateChunkCaptions(chunkIndex: Int, detected: String?) {
                    if (!wantsTranslation || liveTranslationError != null) return
                    val source = when {
                        // Hinglish is Hindi to the translator; "hinglish" is not a
                        // language any engine knows.
                        run.language == CaptionLine.HINGLISH -> "hi"
                        run.language.isNotBlank() && run.language != CaptionLanguages.AUTO -> run.language
                        !detected.isNullOrBlank() && detected != "unknown" -> detected
                        else -> database.runDao().get(runId)?.detectedLanguage
                    }
                    if (source.isNullOrBlank() || source == CaptionLanguages.AUTO) return
                    if (source == targetLanguage) return
                    try {
                        val translator = liveTranslator ?: withTimeout(PREPARE_TIMEOUT_MS) {
                            val fresh = Translation.engine(appContext, source, targetLanguage)
                            setStatus(
                                runId,
                                RunStatus.TRANSCRIBING,
                                "Preparing the ${CaptionLanguages.label(targetLanguage)} translator"
                            )
                            fresh.prepare(source, targetLanguage)
                            fresh
                        }.also {
                            liveTranslator = it
                            liveSource = source
                        }
                        // A different source mid-run would need a new engine; leave
                        // those lines to the catch-up pass instead of thrashing.
                        if (liveSource != source) return
                        val rows = database.segmentDao().forRun(runId).filter {
                            it.sourceChunk == chunkIndex && it.englishText.isBlank() &&
                                !it.originalText.isNullOrBlank()
                        }
                        for (row in rows) {
                            currentCoroutineContext().ensureActive()
                            val translated = translator.translate(
                                row.originalText.orEmpty(), source, targetLanguage
                            )
                            if (translated.isNotBlank()) {
                                database.segmentDao().updateEnglish(row.id, translated)
                            }
                            database.runDao().get(runId)?.let { current ->
                                database.runDao().update(
                                    current.copy(
                                        translatedSegments = database.segmentDao().translatedCount(runId),
                                        totalSegments = database.segmentDao().countForRun(runId)
                                    )
                                )
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        liveTranslationError = t.message ?: t.javaClass.simpleName
                    }
                }

                // One probe chunk decides the model for the rest of the run.
                // Whisper's language detection was right on every clip that was
                // measured, including the ones where the default model wrote the
                // words in the wrong script, so this costs one chunk of decode and
                // never a second full pass.
                if (run.language == CaptionLanguages.AUTO && spec.id == ModelCatalog.BASE_Q5_1.id) {
                    val firstPending = chunks.firstOrNull { it.status != ChunkStatus.DONE.name }
                    if (firstPending != null) {
                        val probeWav = paths.chunkWav(project.id, firstPending.index)
                        val probeMs = WavFile.sliceMono16k(
                            wav, probeWav, firstPending.startMs, firstPending.endMs
                        )
                        if (probeMs > 0) {
                            val probe = runCatching {
                                whisper.transcribe(
                                    probeWav.absolutePath, threads, translate, engineLanguage
                                )
                            }.getOrNull()
                            val decided = ModelRouting.decide(
                                requestedLanguage = run.language,
                                detectedLanguage = probe?.language,
                                currentModelId = spec.id,
                                installedModelIds = installedIds
                            )
                            val better = ModelCatalog.byId(decided.modelId)
                            if (decided.upgraded && better != null && modelRepository.isInstalled(better)) {
                                whisper.close()
                                whisper.open(modelRepository.fileFor(better).absolutePath)
                                setStatus(
                                    runId,
                                    RunStatus.TRANSCRIBING,
                                    "Using ${better.displayName}: ${decided.reason}"
                                )
                                database.runDao().get(runId)?.let { current ->
                                    database.runDao().update(current.copy(modelId = better.id))
                                }
                            }
                        }
                    }
                }

                for (chunk in chunks) {
                    currentCoroutineContext().ensureActive() // checkpoint between chunks
                    if (chunk.status == ChunkStatus.DONE.name) continue

                    database.chunkDao().updateStatus(
                        runId, chunk.index, ChunkStatus.RUNNING.name, null, 0
                    )
                    val chunkWav = paths.chunkWav(project.id, chunk.index)
                    try {
                        val sliceMs = WavFile.sliceMono16k(wav, chunkWav, chunk.startMs, chunk.endMs)
                        require(sliceMs > 0) { "Empty chunk ${chunk.index}" }

                        val result = whisper.transcribe(
                            chunkWav.absolutePath,
                            threads,
                            translate,
                            engineLanguage
                        )
                        // Whisper writes sound events (*beep*, *music*) into the
                        // transcript. They are dropped here, before anything is
                        // stored, so they never reach the list, the subtitle files
                        // or a burn.
                        val segments = result.segments.mapIndexedNotNull { i, s ->
                            val spoken = SpeechCleaner.clean(s.text)
                            if (spoken.isBlank()) null else SegmentEntity(
                                runId = runId,
                                seq = chunk.index * 1_000_000 + i,
                                startMs = chunk.startMs + s.startMs,
                                endMs = chunk.startMs + s.endMs,
                                // Hinglish: the caption is the Roman line, the
                                // spoken line keeps what whisper wrote, so a
                                // re-translation still starts from the original.
                                englishText = CaptionLine.forRun(run.language, spoken),
                                originalText = spoken,
                                sourceChunk = chunk.index
                            )
                        }
                        if (segments.isNotEmpty()) {
                            database.segmentDao().insertAll(segments)
                        }
                        if (run.detectedLanguage.isNullOrBlank() && result.language.isNotBlank() &&
                            result.language != "unknown"
                        ) {
                            database.runDao().update(run.copy(detectedLanguage = result.language))
                        }
                        database.chunkDao().updateStatus(
                            runId, chunk.index, ChunkStatus.DONE.name, null, segments.size
                        )
                        translateChunkCaptions(chunk.index, result.language)
                        done++
                        bumpProgress(runId, done, total, failed, "Whisper $done/$total chunks")
                    } catch (ce: CancellationException) {
                        database.chunkDao().updateStatus(
                            runId, chunk.index, ChunkStatus.PENDING.name, null, 0
                        )
                        throw ce
                    } catch (t: Throwable) {
                        database.chunkDao().updateStatus(
                            runId, chunk.index, ChunkStatus.FAILED.name, t.message ?: t.javaClass.simpleName, 0
                        )
                        failed++
                        bumpProgress(runId, done, total, failed, "Whisper $done/$total chunks")
                    } finally {
                        // Chunk WAVs are re-sliced on resume, so they never pile up.
                        chunkWav.delete()
                    }
                }

                // ---- Stage 5: rebuild ----
                setStatus(runId, RunStatus.BUILDING, "Rebuilding subtitle order")
                renumberSegments(runId)

                // ---- Stage 6: caption language ----
                val translationError = liveTranslationError ?: try {
                    translateCaptions(runId)
                    null
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    t.message ?: "Translation stopped"
                }

                val failedTotal = database.chunkDao().forRun(runId).count {
                    it.status == ChunkStatus.FAILED.name
                }
                val captionTotal = database.segmentDao().countForRun(runId)
                val translated = database.segmentDao().translatedCount(runId)
                val hasSegments = captionTotal > 0
                val finalStatus = when {
                    failedTotal == 0 && translationError == null -> RunStatus.DONE
                    hasSegments -> RunStatus.PARTIAL
                    else -> RunStatus.FAILED
                }
                val stageText = when {
                    failedTotal > 0 -> "$failedTotal chunk(s) failed — resume to retry them"
                    translationError != null -> "$translated of $captionTotal captions translated — $translationError"
                    else -> "Complete — $captionTotal captions"
                }
                bumpProgress(
                    runId,
                    done = database.chunkDao().forRun(runId).count { it.status == ChunkStatus.DONE.name },
                    total = database.chunkDao().forRun(runId).size,
                    failed = failedTotal,
                    stage = stageText
                )
                setStatus(runId, finalStatus, stageText)
            } finally {
                engine?.close()
                liveTranslator?.close()
            }
        } catch (ce: CancellationException) {
            // pause() or cancel(): only PAUSED if cancel() hasn't already recorded CANCELLED.
            val current = database.runDao().get(runId)
            if (current != null && current.status != RunStatus.CANCELLED.name &&
                current.status != RunStatus.FAILED.name
            ) {
                setStatus(runId, RunStatus.PAUSED, "Paused — will resume from the last finished piece")
            }
        } catch (t: Throwable) {
            setStatus(runId, RunStatus.FAILED, t.message ?: "Unexpected pipeline error")
        } finally {
            jobs.remove(runId)
        }
    }

    /**
     * Fills the caption line for every segment that does not have one yet, in
     * the language the run asked for. Safe to re-run: finished lines are kept.
     */
    private suspend fun translateCaptions(runId: String) {
        val run = database.runDao().get(runId) ?: return
        val target = run.targetLanguage
        if (!CaptionLanguages.needsTranslation(target)) return
        val source = if (run.language == CaptionLine.HINGLISH) {
            // Hinglish is Hindi to the translator.
            "hi"
        } else if (run.language.isNotBlank() && run.language != CaptionLanguages.AUTO) {
            run.language
        } else {
            run.detectedLanguage ?: CaptionLanguages.AUTO
        }
        if (source == target) return
        if (source == CaptionLanguages.AUTO) {
            throw IllegalStateException(
                "The spoken language was not detected, so there is nothing to translate from"
            )
        }
        val pending = database.segmentDao().forRun(runId).filter {
            it.englishText.isBlank() && !it.originalText.isNullOrBlank()
        }
        if (pending.isEmpty()) return
        // Only reachable for lines the per-chunk pass could not do.

        val label = CaptionLanguages.label(target)
        val totalLines = database.segmentDao().countForRun(runId)
        var done = totalLines - pending.size
        publishTranslation(runId, done, totalLines, "Translating to $label - $done of $totalLines")
        // A dead engine must not look like a working one: opening and preparing it
        // is bounded, so the run ends PARTIAL with a reason instead of sitting on
        // a label forever.
        val translator = withTimeout(PREPARE_TIMEOUT_MS) {
            val fresh = Translation.engine(appContext, source, target)
            fresh.prepare(source, target)
            fresh
        }
        try {
            for (segment in pending) {
                currentCoroutineContext().ensureActive()
                val translated = translator.translate(
                    segment.originalText.orEmpty(),
                    source,
                    target
                )
                database.segmentDao().updateEnglish(segment.id, translated)
                done++
                if (done % 5 == 0 || done == totalLines) {
                    publishTranslation(
                        runId, done, totalLines,
                        "Translating to $label - $done of $totalLines"
                    )
                }
            }
        } finally {
            translator.close()
        }
    }

    private suspend fun renumberSegments(runId: String) {
        val segments = database.segmentDao().forRun(runId)
        segments
            .sortedBy { it.startMs }
            .forEachIndexed { i, s -> database.segmentDao().updateSeq(s.id, i) }
    }
}
