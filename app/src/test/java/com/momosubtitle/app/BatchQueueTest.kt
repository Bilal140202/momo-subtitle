package com.momosubtitle.app

import com.momosubtitle.core.common.batch.BatchNames
import com.momosubtitle.core.common.batch.BatchQueue
import com.momosubtitle.core.common.batch.BatchSettings
import com.momosubtitle.core.common.batch.BatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The queue's rules. A batch is fifty clips and a person who walked away, so a
 * mistake here is not a bad screen, it is an hour of work lost or a clip done
 * twice.
 */
class BatchQueueTest {

    private val settings = BatchSettings(language = "hinglish", captionStyle = "clean")

    private fun sources(vararg names: String) =
        names.mapIndexed { i, n -> ("content://videos/$i" to n) }

    @Test
    fun theQueueKeepsTheOrderItWasGiven() {
        val run = BatchQueue.start(sources("a.mp4", "b.mp4", "c.mp4"), settings)
        assertEquals(listOf("a.mp4", "b.mp4", "c.mp4"), run.snapshot.map { it.name })
        assertEquals("a.mp4", run.next()?.name)
    }

    @Test
    fun oneFailureDoesNotStopTheRest() {
        val run = BatchQueue.start(sources("a.mp4", "b.mp4", "c.mp4"), settings)
        val first = run.next()!!
        run.fail(first.id, "no audio track")
        assertEquals("b.mp4", run.next()?.name)
        run.done(run.next()!!.id, "b.srt", "b.mp4")
        assertEquals("c.mp4", run.next()?.name)
    }

    @Test
    fun aFinishedItemIsNeverHandedOutTwice() {
        val run = BatchQueue.start(sources("a.mp4", "b.mp4"), settings)
        val first = run.next()!!
        run.done(first.id, "a.srt", "a.mp4")
        assertEquals("b.mp4", run.next()?.name)
        run.done(run.next()!!.id, "b.srt", "b.mp4")
        assertNull("a complete run has no next item", run.next())
        assertTrue(run.isComplete)
    }

    @Test
    fun aRestartCarriesFinishedWorkOver() {
        val sources = sources("a.mp4", "b.mp4")
        val first = BatchQueue.start(sources, settings)
        first.done(first.next()!!.id, "a.srt", "a.mp4")

        val resumed = BatchQueue.start(sources, settings, previous = first.snapshot)
        assertEquals("b.mp4", resumed.next()?.name)
        assertEquals(1, resumed.finishedCount)
    }

    @Test
    fun progressCountsWhatIsActuallyFinished() {
        val run = BatchQueue.start(sources("a.mp4", "b.mp4", "c.mp4", "d.mp4"), settings)
        assertEquals(0f, run.progress, 0f)
        run.done(run.next()!!.id, "a.srt", "a.mp4")
        run.fail(run.next()!!.id, "unreadable file")
        assertEquals(0.5f, run.progress, 0f)
        assertEquals(1, run.failedCount)
        assertFalse(run.isComplete)
    }

    @Test
    fun twoClipsWithTheSameNameDoNotWriteOverEachOther() {
        val a = BatchNames.captionFile("content://one/clip.mp4", 1)
        val b = BatchNames.captionFile("content://two/clip.mp4", 2)
        assertEquals("01-clip.srt", a)
        assertEquals("02-clip.srt", b)
        assertTrue(a != b)
    }

    @Test
    fun namesSurviveAwkwardFileNames() {
        assertEquals("03-my_video_2.srt", BatchNames.captionFile("content://x/my video (2).mp4", 3))
        assertEquals("04-clip.mp4", BatchNames.videoFile("content://x/...", 4))
    }

    @Test
    fun aQueueThatProducesNothingIsRefused() {
        val failed = runCatching {
            BatchSettings(language = "hi", captionStyle = "clean", wantCaptions = false, wantVideo = false)
        }
        assertTrue("a queue with neither output must not be constructible", failed.isFailure)
    }

    @Test
    fun anEmptyFolderIsCompleteImmediately() {
        val run = BatchQueue.start(emptyList(), settings)
        assertTrue(run.isComplete)
        assertNull(run.next())
    }

    @Test
    fun statusMovesThroughTheStagesItActuallyPasses() {
        val run = BatchQueue.start(sources("a.mp4"), settings)
        val id = run.next()!!.id
        run.mark(id, BatchStatus.TRANSCRIBING)
        assertEquals(BatchStatus.TRANSCRIBING, run.item(id)?.status)
        run.mark(id, BatchStatus.EXPORTING)
        assertEquals(BatchStatus.EXPORTING, run.item(id)?.status)
        run.done(id, "a.srt", "a.mp4")
        assertEquals(BatchStatus.DONE, run.item(id)?.status)
        assertEquals("a.srt", run.item(id)?.captionFile)
        assertEquals("a.mp4", run.item(id)?.videoFile)
    }
}
