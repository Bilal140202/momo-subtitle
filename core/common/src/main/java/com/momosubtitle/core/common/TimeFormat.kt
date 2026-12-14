package com.momosubtitle.core.common

/** Time helpers shared by UI and exporters. */
object TimeFormat {

    /** 42:18 for short media, 1:12:35 for long-form. */
    fun duration(totalSeconds: Double): String {
        val s = totalSeconds.toLong().coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    /** Player clock: 0:04, 2:31, 1:04:09. */
    fun clock(ms: Long): String {
        val total = (ms.coerceAtLeast(0)) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /**
     * The cue list's own clock: 0:01.1, 1:04:09.3.
     *
     * The card above the list shows milliseconds because that is where someone
     * nudges by a tenth; the rows used to drop them entirely, so the same line
     * read 00:00:01,100 in one place and 0:01 in the other. Tenths keep the two
     * agreeing without making every row a wall of digits.
     */
    fun tenths(ms: Long): String {
        val safe = ms.coerceAtLeast(0)
        val total = safe / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        val tenth = (safe % 1000) / 100
        return if (h > 0) "%d:%02d:%02d.%d".format(h, m, s, tenth) else "%d:%02d.%d".format(m, s, tenth)
    }

    /** SRT-style stamp: 00:00:02,100 */
    fun stamp(ms: Long): String {
        val h = ms / 3_600_000
        val m = (ms / 60_000) % 60
        val s = (ms / 1000) % 60
        val mil = ms % 1000
        return "%02d:%02d:%02d,%03d".format(h, m, s, mil)
    }

    fun humanBytes(bytes: Long): String = when {
        bytes >= 1 shl 30 -> "%.1f GB".format(bytes.toDouble() / (1 shl 30))
        bytes >= 1 shl 20 -> "%.1f MB".format(bytes.toDouble() / (1 shl 20))
        bytes >= 1 shl 10 -> "%.1f KB".format(bytes.toDouble() / (1 shl 10))
        else -> "$bytes B"
    }
}
