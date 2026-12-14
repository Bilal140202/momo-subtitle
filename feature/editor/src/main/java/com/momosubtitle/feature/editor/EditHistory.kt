package com.momosubtitle.feature.editor

import com.momosubtitle.core.database.SegmentDao
import com.momosubtitle.core.database.SegmentEntity

/**
 * Undo for the Studio, kept per run outside the screen so leaving the editor
 * and coming back does not lose the last few edits.
 *
 * Deliberately small: one step per completed edit (a typing session counts as
 * one), and it lives in memory for the life of the process. A process restart
 * starts with a clean stack; the captions themselves are already saved.
 */
object EditHistory {

    private sealed interface Op {
        data class Text(val id: Long, val before: String) : Op
        data class Times(val id: Long, val beforeStart: Long, val beforeEnd: Long) : Op
        data class Deleted(val segment: SegmentEntity) : Op
        data class Inserted(val id: Long) : Op

        /**
         * Several changes that a person made as one action, undone as one.
         * A split touches three things - a new row, the first half's times and
         * the first half's words - and undo has to put all three back or the
         * line comes back mangled.
         */
        data class Batch(val ops: List<Op>) : Op
    }

    private val stacks = HashMap<String, ArrayDeque<Op>>()
    private const val LIMIT = 50

    private fun stack(runId: String): ArrayDeque<Op> = stacks.getOrPut(runId) { ArrayDeque() }

    private fun push(runId: String, op: Op) {
        val s = stack(runId)
        s.addLast(op)
        while (s.size > LIMIT) s.removeFirst()
    }

    fun depth(runId: String): Int = stacks[runId]?.size ?: 0

    fun pushText(runId: String, id: Long, before: String) = push(runId, Op.Text(id, before))

    fun pushTimes(runId: String, id: Long, beforeStart: Long, beforeEnd: Long) =
        push(runId, Op.Times(id, beforeStart, beforeEnd))

    fun pushDelete(runId: String, segment: SegmentEntity) = push(runId, Op.Deleted(segment))

    fun pushInsert(runId: String, segment: SegmentEntity) = push(runId, Op.Inserted(segment.id))

    /**
     * A merge takes the next line away and stretches this one over its time, so
     * undo has to put the removed row back first, then the times, then the words.
     */
    fun pushMerge(runId: String, original: SegmentEntity, removed: SegmentEntity) = push(
        runId,
        Op.Batch(
            listOf(
                Op.Deleted(removed),
                Op.Times(original.id, original.startMs, original.endMs),
                Op.Text(original.id, original.englishText)
            )
        )
    )

    /** The original line, plus the id of the row the split added. */
    fun pushSplit(runId: String, original: SegmentEntity, insertedId: Long) = push(
        runId,
        Op.Batch(
            listOf(
                Op.Inserted(insertedId),
                Op.Times(original.id, original.startMs, original.endMs),
                Op.Text(original.id, original.englishText)
            )
        )
    )

    /** Puts the last edit back the way it was. Returns false when there is nothing to undo. */
    suspend fun undo(runId: String, dao: SegmentDao): Boolean {
        val op = stacks[runId]?.removeLastOrNull() ?: return false
        revert(op, dao)
        return true
    }

    private suspend fun revert(op: Op, dao: SegmentDao) {
        when (op) {
            is Op.Text -> dao.updateEnglish(op.id, op.before)
            is Op.Times -> dao.updateTimes(op.id, op.beforeStart, op.beforeEnd)
            is Op.Deleted -> dao.restore(op.segment)
            is Op.Inserted -> dao.deleteById(op.id)
            is Op.Batch -> op.ops.forEach { revert(it, dao) }
        }
    }
}
