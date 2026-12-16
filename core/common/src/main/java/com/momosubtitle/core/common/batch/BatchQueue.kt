package com.momosubtitle.core.common.batch

/**
 * The batch queue: many videos, one set of choices, no supervision.
 *
 * This is the paid edition's difference. Everything else in the app does one
 * video at a time, which is fine until someone has fifty. Here the person picks
 * a folder, sets the language and the caption style once, and walks away; what
 * comes back is a caption file and a burned video per clip.
 *
 * The queue is deliberately a plain state machine with no Android in it: the
 * service that drives it can die and be restarted, so the run has to be
 * resumable from what was written down rather than from what is in memory. The
 * rules that matter are all here and all tested:
 *  - items keep the order they were given in, so the folder comes back in the
 *    order the person sees it;
 *  - one failure never stops the rest, because the whole point is walking away;
 *  - a finished item is never processed twice, however many times the service
 *    restarts;
 *  - output names never collide, even when two clips share a name.
 */
enum class BatchStatus {
    QUEUED,
    TRANSCRIBING,
    EXPORTING,
    DONE,
    FAILED
}

/** One clip on its way through the queue. */
data class BatchItem(
    val id: String,
    val name: String,
    val status: BatchStatus = BatchStatus.QUEUED,
    /** Where the caption file landed, once it has. */
    val captionFile: String? = null,
    /** Where the burned video landed, once it has. */
    val videoFile: String? = null,
    val error: String? = null
) {
    val finished: Boolean get() = status == BatchStatus.DONE || status == BatchStatus.FAILED
}

/** The choices made once, for every clip in the queue. */
data class BatchSettings(
    val language: String,
    val captionStyle: String,
    val wantCaptions: Boolean = true,
    val wantVideo: Boolean = true
) {
    init {
        require(wantCaptions || wantVideo) { "a queue that produces neither captions nor video produces nothing" }
    }
}

/**
 * The names a queue's outputs get.
 *
 * Two clips called "clip.mp4" from different folders would otherwise write over
 * each other, which on a fifty-clip batch means silently losing one. The index
 * makes the name unique and keeps the folder in the order it was picked.
 */
object BatchNames {

    fun baseName(source: String, index: Int): String {
        val file = source.substringAfterLast('/').substringAfterLast('\\')
        val stem = file.substringBeforeLast('.', file).ifBlank { "clip" }
        val safe = stem.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }
            .joinToString("")
            .replace(Regex("_+"), "_")
            .trim('_')
            .ifBlank { "clip" }
        return "${index.toString().padStart(2, '0')}-$safe"
    }

    fun captionFile(source: String, index: Int): String = baseName(source, index) + ".srt"

    fun videoFile(source: String, index: Int): String = baseName(source, index) + ".mp4"
}

/**
 * A run in progress. [next] is the one question the driver asks, and it always
 * answers with work that is genuinely outstanding.
 */
class BatchRun(
    val items: List<BatchItem>,
    val settings: BatchSettings
) {
    private val states = LinkedHashMap<String, BatchItem>()
    private val order = items.map { it.id }

    init {
        items.forEach { states[it.id] = it }
    }

    /** The next item to work on, or null when the run is over. */
    fun next(): BatchItem? = order.asSequence()
        .mapNotNull { states[it] }
        .firstOrNull { !it.finished }

    fun mark(id: String, status: BatchStatus, captionFile: String? = null, videoFile: String? = null, error: String? = null) {
        val current = states[id] ?: return
        states[id] = current.copy(
            status = status,
            captionFile = captionFile ?: current.captionFile,
            videoFile = videoFile ?: current.videoFile,
            error = error ?: current.error
        )
    }

    /** A clip that could not be done. The queue moves on; the person is told why. */
    fun fail(id: String, reason: String) = mark(id, BatchStatus.FAILED, error = reason)

    fun done(id: String, captionFile: String?, videoFile: String?) =
        mark(id, BatchStatus.DONE, captionFile = captionFile, videoFile = videoFile)

    fun item(id: String): BatchItem? = states[id]

    val snapshot: List<BatchItem> get() = order.mapNotNull { states[it] }

    val total: Int get() = items.size
    val finishedCount: Int get() = snapshot.count { it.finished }
    val failedCount: Int get() = snapshot.count { it.status == BatchStatus.FAILED }
    val isComplete: Boolean get() = finishedCount == total
    val progress: Float get() = if (total == 0) 1f else finishedCount.toFloat() / total
}

object BatchQueue {

    /**
     * Start a run. Items already DONE in [previous] - a service restart, a
     * second look at the same folder - are carried over rather than redone.
     */
    fun start(
        sources: List<Pair<String, String>>,
        settings: BatchSettings,
        previous: List<BatchItem> = emptyList()
    ): BatchRun {
        val finishedById = previous.filter { it.status == BatchStatus.DONE }.associateBy { it.id }
        val items = sources.mapIndexed { index, (id, name) ->
            finishedById[id] ?: BatchItem(id = id, name = name.ifBlank { BatchNames.baseName(id, index + 1) })
        }
        return BatchRun(items, settings)
    }
}
