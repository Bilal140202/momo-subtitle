package com.momosubtitle.core.subtitles

/**
 * Editorial defaults from the blueprint (section 4). These are configurable
 * product defaults, not universal subtitle standards.
 */
data class SubtitleRules(
    val maxCharsPerLine: Int = 42,
    val maxLines: Int = 2,
    val maxDurationMs: Long = 7000,
    val minDurationMs: Long = 800,
    val targetCpsMin: Int = 17,
    val targetCpsMax: Int = 20
)

data class SubtitleSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val originalText: String? = null,
    val sourceChunk: Int = -1
)

data class Cue(
    val startMs: Long,
    val endMs: Long,
    val lines: List<String>,
    val originalText: String? = null
) {
    val text: String get() = lines.joinToString("\n")
    fun durationMs(): Long = (endMs - startMs).coerceAtLeast(0)
}

/**
 * Turns raw Whisper segments into display-ready captions: 1-2 lines, <= 42
 * chars per line, no overlapping timestamps, minimum reading time, and
 * micro-caption merging.
 */
object CueBuilder {

    fun build(segments: List<SubtitleSegment>, rules: SubtitleRules = SubtitleRules()): List<Cue> {
        val clean = segments
            .filter { it.text.isNotBlank() }
            .sortedBy { it.startMs }

        val out = ArrayList<Cue>(clean.size)
        for (i in clean.indices) {
            val s = clean[i]
            var start = s.startMs.coerceAtLeast(0)
            var end = maxOf(start + rules.minDurationMs, s.endMs)

            // Never overlap the next caption.
            if (i + 1 < clean.size) {
                val nextStart = clean[i + 1].startMs
                if (end > nextStart) {
                    end = maxOf(start + 200, nextStart - 1)
                    if (end <= start) continue
                }
            }
            if (end - start > rules.maxDurationMs) end = start + rules.maxDurationMs

            val pieces = wrapText(s.text.trim(), rules).chunked(rules.maxLines)
            if (pieces.isEmpty() || pieces.first().isEmpty()) continue
            if (pieces.size == 1) {
                out += Cue(start, end, pieces.first(), s.originalText)
            } else {
                // A sentence too long for two lines becomes two cues rather than a
                // truncated one. The time is shared by how much there is to read,
                // each piece gets at least the minimum, and the last piece ends
                // where the segment did.
                val totalChars = pieces.sumOf { piece -> piece.sumOf { it.length } }.coerceAtLeast(1)
                var cursor = start
                pieces.forEachIndexed { index, piece ->
                    val chars = piece.sumOf { it.length }
                    val span = if (index == pieces.lastIndex) {
                        end - cursor
                    } else {
                        ((end - start) * chars / totalChars).coerceAtLeast(rules.minDurationMs)
                    }
                    val pieceEnd = (cursor + span).coerceIn(cursor + 1, end)
                    out += Cue(cursor, pieceEnd, piece, s.originalText)
                    cursor = pieceEnd
                }
            }
        }

        // Merge tiny captions into their neighbour when the result still fits the rules.
        val merged = ArrayList<Cue>(out.size)
        for (cue in out) {
            val prev = merged.lastOrNull()
            val isMicro = cue.durationMs() < 1000 && cue.text.length < 20
            if (
                prev != null && isMicro &&
                prev.lines.size + cue.lines.size <= rules.maxLines &&
                (cue.endMs - prev.startMs) <= rules.maxDurationMs &&
                prev.endMs >= cue.startMs - 100
            ) {
                val joined = wrapText(
                    (prev.lines + cue.lines).joinToString(" "),
                    rules
                )
                merged[merged.size - 1] = prev.copy(
                    lines = joined,
                    endMs = maxOf(prev.endMs, cue.endMs),
                    originalText = listOfNotNull(prev.originalText, cue.originalText)
                        .joinToString(" ").ifBlank { null }
                )
            } else {
                merged += cue
            }
        }
        return merged
    }

    fun wrapText(text: String, rules: SubtitleRules): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val joined = words.joinToString(" ")
        if (joined.length <= rules.maxCharsPerLine) return listOf(joined)

        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else current.toString() + " " + word
            if (candidate.length <= rules.maxCharsPerLine) {
                current.clear().append(candidate)
            } else {
                if (current.isNotEmpty()) lines += current.toString()
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines += current.toString()

        // Every line is returned. A segment too long for the frame is split into
        // several cues by build(), because cutting the words off - which is what
        // this used to do - loses half a sentence and slices the last word in two.
        return lines
    }
}

/**
 * Bilingual output: the original-language line goes above the English lines.
 * A cue whose original is missing, or is identical to the English, is left as
 * it was, so a run without the original pass exports exactly as before.
 */
object Bilingual {
    /**
     * Japanese, Chinese and Korean have no spaces, so one "word" can be a whole
     * sentence and the burn-in layout has nothing to break on. Lines are broken
     * here instead, counting a wide character as two columns.
     */
    fun wrapOriginal(text: String, maxColumns: Int): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        if (maxColumns <= 0) return listOf(clean)
        val out = ArrayList<String>()
        val current = StringBuilder()
        var width = 0
        for (ch in clean) {
            val w = displayWidth(ch)
            if (width + w > maxColumns && current.isNotEmpty()) {
                out += current.toString().trim()
                current.setLength(0)
                width = 0
            }
            current.append(ch)
            width += w
        }
        if (current.isNotEmpty()) out += current.toString().trim()
        return out.filter { it.isNotEmpty() }
    }

    fun displayWidth(ch: Char): Int = when (Character.UnicodeScript.of(ch.code)) {
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HANGUL -> 2
        else -> if (ch.code in 0x3000..0x303F || ch.code in 0xFF01..0xFF60) 2 else 1
    }

    fun withOriginalLine(
        cues: List<Cue>,
        rules: SubtitleRules = SubtitleRules()
    ): List<Cue> = cues.map { cue ->
        val original = cue.originalText?.trim()
        if (original.isNullOrBlank() || original == cue.lines.joinToString(" ").trim()) cue
        else cue.copy(lines = wrapOriginal(original, rules.maxCharsPerLine) + cue.lines)
    }
}

/**
 * Pairs the English segments of a translate pass with the original-language
 * segments of a transcribe pass over the same audio. The two passes do not cut
 * at the same instants, so each original segment goes to the English segment
 * that contains its midpoint, or to the nearest one when it falls in a gap.
 * Nothing is dropped: if a chunk has no English at all, the original segments
 * are kept with an empty English line.
 */
object SegmentPairing {
    fun pair(english: List<SubtitleSegment>, original: List<SubtitleSegment>): List<SubtitleSegment> {
        val cleanOriginal = original.filter { it.text.isNotBlank() }
        val cleanEnglish = english.filter { it.text.isNotBlank() }
        if (cleanOriginal.isEmpty()) return english
        if (cleanEnglish.isEmpty()) {
            return cleanOriginal.map {
                SubtitleSegment(it.startMs, it.endMs, "", it.text.trim(), it.sourceChunk)
            }
        }
        // The coarser pass is the skeleton: every one of its segments is then
        // likely to receive a line from the finer pass, instead of the reverse
        // leaving captions with only one language.
        val originalIsSkeleton = cleanOriginal.size < cleanEnglish.size
        val skeleton = if (originalIsSkeleton) cleanOriginal else cleanEnglish
        val other = if (originalIsSkeleton) cleanEnglish else cleanOriginal

        val buckets = List(skeleton.size) { mutableListOf<SubtitleSegment>() }
        for (o in other) {
            val mid = (o.startMs + o.endMs) / 2
            var idx = skeleton.indexOfFirst { mid >= it.startMs && mid < it.endMs }
            if (idx < 0) idx = skeleton.indices.minByOrNull { distance(mid, skeleton[it]) } ?: 0
            buckets[idx] += o
        }
        return skeleton.mapIndexed { i, seg ->
            val joined = buckets[i].sortedBy { it.startMs }.joinToString(" ") { it.text.trim() }
            if (originalIsSkeleton) {
                SubtitleSegment(seg.startMs, seg.endMs, joined, seg.text.trim(), seg.sourceChunk)
            } else {
                seg.copy(text = seg.text.trim(), originalText = joined.ifBlank { null })
            }
        }
    }

    private fun distance(mid: Long, s: SubtitleSegment): Long = when {
        mid < s.startMs -> s.startMs - mid
        mid >= s.endMs -> mid - s.endMs + 1
        else -> 0
    }
}

object SrtFormatter {
    fun format(cues: List<Cue>): String = buildString {
        cues.forEachIndexed { index, cue ->
            append(index + 1).append('\n')
            append(timestamp(cue.startMs)).append(" --> ").append(timestamp(cue.endMs)).append('\n')
            append(cue.text).append("\n\n")
        }
    }

    fun timestamp(ms: Long, separator: Char = ','): String {
        val h = ms / 3_600_000
        val m = (ms / 60_000) % 60
        val s = (ms / 1000) % 60
        val mil = ms % 1000
        return "%02d:%02d:%02d%c%03d".format(h, m, s, separator, mil)
    }
}

object VttFormatter {
    fun format(cues: List<Cue>): String = buildString {
        append("WEBVTT\n\n")
        cues.forEachIndexed { index, cue ->
            append(index + 1).append('\n')
            append(SrtFormatter.timestamp(cue.startMs, '.'))
            append(" --> ")
            append(SrtFormatter.timestamp(cue.endMs, '.'))
            append('\n')
            append(cue.text).append("\n\n")
        }
    }
}

object TxtFormatter {
    fun format(cues: List<Cue>): String =
        cues.joinToString("\n") { it.lines.joinToString(" ") } + "\n"
}
