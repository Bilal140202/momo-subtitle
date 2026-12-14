package com.momosubtitle.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.job.RunStatus
import com.momosubtitle.feature.imports.SubtitleImport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Bringing in subtitles a person already has.
 *
 * The timings have to survive the trip, not just the words: a subtitle file
 * without its timings is a text file. And a file that cannot be read has to say
 * so and leave nothing behind, because a half-imported file is worse than a
 * refused one.
 */
@RunWith(AndroidJUnit4::class)
class SubtitleImportTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private val goodFile = """
        1
        00:00:00,500 --> 00:00:02,000
        So the first thing I want to ask about

        2
        00:00:02,000 --> 00:00:04,250
        is the winter launch
    """.trimIndent()

    @Test
    fun theTimingsComeInWithTheWords() {
        val file = File(context.filesDir, "imported.srt")
        // A BOM and Windows line endings, because real files have them.
        file.writeBytes(("\uFEFF" + goodFile.replace("\n", "\r\n")).toByteArray())

        val cues = runBlocking { SubtitleImport.readCues(context, Uri.fromFile(file)) }.getOrThrow()
        assertEquals("both blocks are read", 2, cues.size)
        assertEquals("the first timing survives", 500L, cues[0].startMs)
        assertEquals("and its end", 2_000L, cues[0].endMs)
        assertEquals("the second timing survives", 2_000L, cues[1].startMs)
        assertEquals("and its end", 4_250L, cues[1].endMs)
        assertEquals(
            "the words survive",
            "So the first thing I want to ask about",
            cues[0].text
        )

        // And they land in the database as a finished project.
        runBlocking { Graph.database.clearAllTables() }
        val imported = runBlocking {
            SubtitleImport.import(
                projectName = "imported.mp4",
                mediaUri = "file:///tmp/imported.mp4",
                mediaName = "imported.mp4",
                cues = cues
            )
        }
        val run = runBlocking { Graph.database.runDao().get(imported.runId) }
        assertEquals("the run is finished, not waiting to transcribe", RunStatus.DONE.name, run?.status)
        val rows = runBlocking { Graph.database.segmentDao().forRun(imported.runId) }
        assertEquals("one caption per cue", 2, rows.size)
        assertEquals("with its timing", 500L, rows[0].startMs)
        assertEquals("and its words", "So the first thing I want to ask about", rows[0].englishText)
        assertEquals("in playing order", 2_000L, rows[1].startMs)
    }

    @Test
    fun aBrokenFileSaysWhichBlockAndImportsNothing() {
        runBlocking { Graph.database.clearAllTables() }
        val file = File(context.filesDir, "broken.srt")
        file.writeText(
            """
            1
            00:00:00,500 --> 00:00:02,000
            This block is fine

            2
            this is not a timing line
            and this block is not
            """.trimIndent()
        )

        val result = runBlocking { SubtitleImport.readCues(context, Uri.fromFile(file)) }
        assertTrue("the file is refused", result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("the message names the block: $message", message.contains("2"))
        assertEquals(
            "nothing was written",
            0,
            runBlocking { Graph.database.projectDao().observeAll().first() }.size
        )
    }
}
