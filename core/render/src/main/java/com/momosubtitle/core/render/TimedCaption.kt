package com.momosubtitle.core.render

/**
 * One caption as it will be drawn onto the video: a time range and the lines
 * to show. Deliberately the smallest thing the renderer needs, so the burn-in
 * engine has no dependency on the database or on the cue-building rules.
 */
data class TimedCaption(
    val startMs: Long,
    val endMs: Long,
    val lines: List<String>
) {
    val text: String get() = lines.joinToString("\n")

    fun covers(timeMs: Long): Boolean = timeMs >= startMs && timeMs < endMs
}
