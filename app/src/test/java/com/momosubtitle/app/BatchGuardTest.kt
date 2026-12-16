package com.momosubtitle.app

import com.momosubtitle.core.common.batch.BatchItem
import com.momosubtitle.core.common.batch.BatchJob
import com.momosubtitle.core.common.batch.BatchRequest
import com.momosubtitle.core.common.batch.BatchSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A second batch started while one is walking would replace the first one's list,
 * because the screen and the service share one state object. These are the cases
 * where it has to be refused instead.
 */
class BatchGuardTest {

    private fun request(name: String = "clip.mp4") = BatchRequest(
        sources = listOf("content://media/$name" to name),
        settings = BatchSettings(language = "auto", captionStyle = "default", wantVideo = false),
        modelId = "whisper-base",
        captionDir = "content://tree/captions"
    )

    @After
    fun clean() {
        BatchJob.pendingRequest = null
        BatchJob.end(emptyList(), null)
    }

    @Test
    fun aFirstBatchIsTaken() {
        assertNull(BatchJob.claim(request()))
        assertNotNull(BatchJob.pendingRequest)
    }

    @Test
    fun aSecondBatchWhileTheFirstIsStartingIsRefused() {
        assertNull(BatchJob.claim(request("first.mp4")))
        val reason = BatchJob.claim(request("second.mp4"))
        assertNotNull("the second batch has to be refused", reason)
        assertEquals("the first batch keeps its own request", "content://media/first.mp4", BatchJob.pendingRequest?.sources?.first()?.first)
    }

    @Test
    fun aSecondBatchWhileOneIsRunningIsRefusedWithAReason() {
        BatchJob.begin(listOf(BatchItem(id = "content://media/a.mp4", name = "a.mp4")))
        val reason = BatchJob.claim(request())
        assertNotNull("a running batch cannot be joined by a second one", reason)
        assertEquals(
            "A batch is already running. Let it finish, or stop it first.",
            reason
        )
        assertEquals("the reason is what the screen shows", reason, BatchJob.state.value.message)
        assertNull("nothing was queued behind the running batch", BatchJob.pendingRequest)
    }

    @Test
    fun afterTheRunEndsANewBatchIsTaken() {
        BatchJob.begin(listOf(BatchItem(id = "content://media/a.mp4", name = "a.mp4")))
        assertNotNull(BatchJob.claim(request()))
        BatchJob.end(emptyList(), "Done: 1 of 1 clips.")
        assertNull("a finished run does not block the next one", BatchJob.claim(request()))
    }
}
