package com.momosubtitle.core.processing

import kotlin.math.roundToInt

/**
 * Progress for a render, measured from the render itself.
 *
 * The app already shipped one progress bar drawn from a timer rather than from
 * the work, and it was called out. So this class holds nothing but numbers the
 * renderer reported: the fraction it is at, and when it got there. The time
 * left comes from the rate between two samples far enough apart to mean
 * something, and it stays null until that rate exists rather than showing a
 * number it cannot back.
 */
class ExportProgress {
    private var startedAt = 0L
    private var fromAt = 0L
    private var fromFraction = 0f
    private var lastAt = 0L
    private var lastFraction = 0f
    private var perSecond = 0f

    /** True once the render has reported anything. */
    val hasStarted: Boolean get() = startedAt > 0L

    fun start(nowMillis: Long) {
        startedAt = nowMillis
        fromAt = nowMillis
        fromFraction = 0f
        lastAt = nowMillis
        lastFraction = 0f
        perSecond = 0f
    }

    /** The renderer's own fraction, 0..1, and the clock when it reported it. */
    fun update(fraction: Float, nowMillis: Long) {
        if (!hasStarted) start(nowMillis)
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped < lastFraction) return
        lastFraction = clamped
        lastAt = nowMillis

        val seconds = (nowMillis - fromAt) / 1000f
        val moved = clamped - fromFraction
        if (seconds >= MIN_WINDOW_SECONDS && moved > 0f) {
            perSecond = moved / seconds
            fromAt = nowMillis
            fromFraction = clamped
        }
        if (seconds >= SAMPLE_RESET_SECONDS) {
            fromAt = nowMillis
            fromFraction = clamped
        }
    }

    /** 0..100, from the renderer's fraction and nothing else. */
    fun percent(): Int = (lastFraction * 100f).roundToInt()

    /** Seconds left, or null while the rate is unknown. */
    fun secondsLeft(): Int? {
        if (!hasStarted || perSecond <= 0f) return null
        val remaining = (1f - lastFraction).coerceAtLeast(0f) / perSecond
        return remaining.coerceAtMost(MAX_SECONDS).roundToInt()
    }

    /** "about 2 min left", or null when there is nothing honest to say yet. */
    fun timeLeftLabel(): String? {
        val seconds = secondsLeft() ?: return null
        return when {
            seconds < 5 -> "a few seconds left"
            seconds < 60 -> "about $seconds s left"
            else -> "about ${(seconds + 30) / 60} min left"
        }
    }

    /**
     * What to say before a rate exists: the time this render has actually
     * taken, which is measured, instead of a phrase about measuring.
     */
    fun elapsedLabel(nowMillis: Long): String? {
        if (!hasStarted) return null
        val seconds = ((nowMillis - startedAt) / 1000f).toInt().coerceAtLeast(0)
        return when {
            seconds < 1 -> "just started"
            seconds < 60 -> "$seconds s so far"
            else -> "${seconds / 60} min so far"
        }
    }

    companion object {
        const val MIN_WINDOW_SECONDS = 1.5f
        const val SAMPLE_RESET_SECONDS = 20f
        const val MAX_SECONDS = 3600f
    }
}
