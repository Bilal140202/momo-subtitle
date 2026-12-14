package com.momosubtitle.core.subtitles

/**
 * Reading a subtitle file a person already has.
 *
 * Tolerant on purpose: a real .srt from anywhere carries a BOM, Windows line
 * endings, a missing blank line between blocks, or timestamps with a dot
 * instead of a comma. None of that should stop the import. What it will not do
 * is guess: a block whose timing line cannot be read stops the import with the
 * block number, because a file that half-loads is worse than one that refuses.
 */
object SrtParser {

    /** Thrown with the block number, so the screen can say which one is wrong. */
    class ParseException(val block: Int, message: String) : IllegalArgumentException(message)

    fun parse(raw: String): List<Cue> {
        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val blocks = text.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (blocks.isEmpty()) throw ParseException(1, "The file has no subtitle blocks in it")

        val cues = ArrayList<Cue>(blocks.size)
        blocks.forEachIndexed { index, block ->
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return@forEachIndexed
            // The optional counter line is a number on its own.
            val timingIndex = lines.indexOfFirst { it.contains("-->") }
            if (timingIndex < 0) {
                throw ParseException(index + 1, "Block ${index + 1} has no \"-->\" timing line")
            }
            val (start, end) = parseTiming(lines[timingIndex], index + 1)
            val body = lines.drop(timingIndex + 1).filter { it.isNotBlank() }
            if (body.isEmpty()) {
                throw ParseException(index + 1, "Block ${index + 1} has a timing but no words")
            }
            if (end <= start) {
                throw ParseException(index + 1, "Block ${index + 1} ends before it starts")
            }
            cues.add(Cue(startMs = start, endMs = end, lines = body))
        }
        if (cues.isEmpty()) throw ParseException(1, "The file has no subtitles in it")
        return cues.sortedBy { it.startMs }
    }

    /** "00:00:01,000 --> 00:00:04,000", with the usual variations. */
    private fun parseTiming(line: String, block: Int): Pair<Long, Long> {
        val parts = line.split("-->")
        if (parts.size != 2) throw ParseException(block, "Block $block has an unreadable timing line")
        val start = parseStamp(parts[0], block)
        // Some files append position hints after the end time ("X1:40 X2:600").
        val endText = parts[1].trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        val end = parseStamp(endText, block)
        return start to end
    }

    private fun parseStamp(value: String, block: Int): Long {
        val clean = value.trim().replace(',', '.')
        val pieces = clean.split(':')
        if (pieces.size < 2) throw ParseException(block, "Block $block has a timestamp that is not hh:mm:ss")
        val secondsPart = pieces.last()
        val minutesPart = pieces[pieces.size - 2]
        val hoursPart = if (pieces.size >= 3) pieces[pieces.size - 3] else "0"
        val seconds = secondsPart.toDoubleOrNull()
            ?: throw ParseException(block, "Block $block has a timestamp that is not a number")
        val minutes = minutesPart.toIntOrNull()
            ?: throw ParseException(block, "Block $block has a timestamp that is not a number")
        val hours = hoursPart.toIntOrNull()
            ?: throw ParseException(block, "Block $block has a timestamp that is not a number")
        return ((hours * 3600 + minutes * 60) * 1000 + (seconds * 1000).toLong()).coerceAtLeast(0)
    }
}
