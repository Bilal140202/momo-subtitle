package com.momosubtitle.core.common.job

/** One import request, as created by the import screen. */
data class ImportRequest(
    val mediaUri: String,
    val displayName: String,
    val modelId: String,
    /** "translate" = transcribe then translate to [targetLanguage]; "transcribe" = spoken language only. */
    val mode: String,
    /** ISO code ("ko", "zh", "th", "ja", "en") or "auto". */
    val language: String,
    val chunkSeconds: Int,
    /** Language the captions are written in: "en", "hi", ... or "none" to keep the spoken one. */
    val targetLanguage: String = "en",
    /** Also show the spoken line above the caption. Free: the transcript is the first pass. */
    val withOriginal: Boolean = false
)

enum class RunStatus {
    QUEUED, EXTRACTING, TRANSCRIBING, TRANSLATING, BUILDING,
    DONE, PARTIAL, FAILED, CANCELLED, PAUSED;

    companion object {
        fun safe(value: String?): RunStatus? = runCatching { valueOf(value ?: return null) }.getOrNull()
    }
}

enum class ChunkStatus { PENDING, RUNNING, DONE, FAILED }

/** Implemented by :core:processing; installed by the app module. */
interface JobController {
    suspend fun createAndStartRun(request: ImportRequest): String
    fun start(runId: String)
    fun pause(runId: String)
    fun cancel(runId: String)
    fun resume(runId: String)
}
