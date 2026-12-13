package com.momosubtitle.core.common.job

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The single counter behind the processing screen.
 *
 * The big percentage, the bar, the chunk pill and the done/failed/pending line
 * are all read from one of these, so they cannot disagree with each other the
 * way they used to: the first three came from the run row and the last came
 * from the chunk rows, and any moment when those two were written apart showed
 * a screen contradicting itself.
 *
 * [fraction] is the honest fraction of the work in front of the user. While the
 * audio is being extracted there are no chunks yet, so it is the extractor's own
 * fraction; once chunks exist it is finished chunks over total chunks. It never
 * goes backwards within a phase, and a chunk that finishes moves the number,
 * the bar, the pill and the line together.
 */
data class RunProgress(
    val phase: Phase,
    val total: Int,
    val done: Int,
    val failed: Int,
    val running: Int,
    val pending: Int,
    val fraction: Float,
    /** Caption lines translated, for the translate stage. */
    val linesDone: Int = 0,
    /** Caption lines in the run. */
    val linesTotal: Int = 0
) {
    enum class Phase { QUEUED, EXTRACTING, CHUNKS, TRANSLATING, FINISHING, FINISHED }

    /** 0..100, the same value the bar is drawn from. */
    val percent: Int get() = (fraction.coerceIn(0f, 1f) * 100f).roundToInt()

    /** True when there are chunk counts worth showing. */
    val hasChunks: Boolean get() = total > 0

    /** True when the translate stage has counts worth showing. */
    val hasLines: Boolean get() = phase == Phase.TRANSLATING && linesTotal > 0

    companion object {
        fun of(
            status: RunStatus?,
            total: Int,
            done: Int,
            failed: Int,
            running: Int,
            extractFraction: Float,
            linesDone: Int = 0,
            linesTotal: Int = 0
        ): RunProgress {
            val phase = when (status) {
                RunStatus.QUEUED -> Phase.QUEUED
                RunStatus.EXTRACTING -> Phase.EXTRACTING
                RunStatus.TRANSLATING -> Phase.TRANSLATING
                RunStatus.BUILDING -> Phase.FINISHING
                RunStatus.DONE -> Phase.FINISHED
                else -> if (total > 0) Phase.CHUNKS else Phase.EXTRACTING
            }
            val safeTotal = max(0, total)
            val safeDone = done.coerceIn(0, if (safeTotal > 0) safeTotal else 0)
            val safeFailed = failed.coerceIn(0, max(0, safeTotal - safeDone))
            val safeRunning = running.coerceIn(0, max(0, safeTotal - safeDone - safeFailed))
            val pending = max(0, safeTotal - safeDone - safeFailed - safeRunning)

            val fraction = when (phase) {
                Phase.FINISHED -> 1f
                Phase.QUEUED -> 0f
                Phase.EXTRACTING -> extractFraction.coerceIn(0f, 1f)
                Phase.FINISHING -> if (safeTotal > 0) 1f else 1f
                Phase.CHUNKS ->
                    if (safeTotal > 0) safeDone.toFloat() / safeTotal.toFloat()
                    else extractFraction.coerceIn(0f, 1f)
                Phase.TRANSLATING ->
                    if (linesTotal > 0) linesDone.toFloat() / linesTotal.toFloat() else 0f
            }
            return RunProgress(
                phase, safeTotal, safeDone, safeFailed, safeRunning, pending, fraction,
                linesDone.coerceIn(0, max(0, linesTotal)), max(0, linesTotal)
            )
        }
    }
}
