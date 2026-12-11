package com.momosubtitle.app

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.render.CaptionBurner
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.render.TimedCaption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Proves the burn-in export on a real video file, on a real device/emulator.
 *
 * The input is a 4-second 640x360 H.264+AAC clip committed at
 * app/src/androidTest/assets/sample.mp4: a dark blue frame with a mid-blue band
 * at the top and no bright pixels anywhere, so anything near-white in the
 * exported frame can only be a caption.
 *
 * One caption is placed at 2.0-3.5 s. The test then decodes the exported MP4
 * itself and compares two frames: at 1.0 s there must be no bright pixels, at
 * 2.5 s the caption must be there. The failure message reports how many bright
 * pixels were found and which rows they were in, so a caption drawn in the wrong
 * place can be told apart from one that was never drawn.
 *
 * It also leaves burned.mp4, frame-early.png and frame-late.png in the app's
 * files directory so the CI run can publish them as artifacts for a human to
 * look at.
 */
@RunWith(AndroidJUnit4::class)
class BurnInTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun burnsOneCaptionIntoTheVideoAndLeavesTheRestAlone() {
        val target = instrumentation.targetContext
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val input = File(outDir, "sample.mp4")
        instrumentation.context.assets.open("sample.mp4").use { source ->
            input.outputStream().use { sink -> source.copyTo(sink) }
        }
        assertTrue("sample clip should be readable", input.length() > 10_000)

        val output = File(outDir, "burned.mp4")
        val captions = listOf(
            TimedCaption(startMs = 2_000, endMs = 3_500, lines = listOf("MOMO SUBTITLE", "burned in"))
        )

        val latch = CountDownLatch(1)
        var failure: String? = null
        var done = false
        var lastProgress = 0f

        instrumentation.runOnMainSync {
            CaptionBurner(target).start(
                inputUri = Uri.fromFile(input),
                outputFile = output,
                captions = captions,
                style = CaptionStyle.SOCIAL,
                callback = object : CaptionBurner.Callback {
                    override fun onProgress(fraction: Float) {
                        lastProgress = fraction
                    }

                    override fun onSuccess(result: CaptionBurner.Result) {
                        done = true
                        latch.countDown()
                    }

                    override fun onError(message: String) {
                        failure = message
                        latch.countDown()
                    }
                }
            )
        }

        assertTrue(
            "export did not finish within 4 minutes (progress ${(lastProgress * 100).toInt()}%, " +
                "error: ${failure ?: "none"})",
            latch.await(240, TimeUnit.SECONDS)
        )
        assertNull("export failed: $failure", failure)
        assertTrue("export reported success", done)
        assertTrue("exported file has bytes", output.length() > 10_000)

        // ---- The exported file itself ----
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.absolutePath)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val width = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val hasAudio = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"

            assertEquals("frame width is preserved", 640L, width.toLong())
            assertEquals("frame height is preserved", 360L, height.toLong())
            assertTrue("duration is preserved (got ${durationMs}ms)", durationMs in 3_400L..4_600L)
            assertTrue("the original audio survives the export", hasAudio)

            val early = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw AssertionError("could not decode a frame at 1.0s")
            val late = retriever.getFrameAtTime(2_500_000, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw AssertionError("could not decode a frame at 2.5s")

            File(outDir, "frame-early.png").outputStream().use {
                early.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            File(outDir, "frame-late.png").outputStream().use {
                late.compress(Bitmap.CompressFormat.PNG, 100, it)
            }

            val earlyBright = brightPixels(early, 0, early.height)
            val lateAll = brightPixels(late, 0, late.height)
            val lateBottom = brightPixels(late, (late.height * 0.60f).toInt(), late.height)
            val lateTop = brightPixels(late, 0, (late.height * 0.40f).toInt())

            assertTrue(
                "no caption should be drawn at 1.0s, found ${earlyBright.count} bright pixels",
                earlyBright.count < 10
            )
            assertTrue(
                "the caption should be drawn at 2.5s, found only ${lateAll.count} bright " +
                    "pixels (rows ${lateAll.firstRow}..${lateAll.lastRow} of ${late.height})",
                lateAll.count > 100
            )
            assertTrue(
                "the caption should sit in the lower third of the frame, found " +
                    "${lateBottom.count} bright pixels below 60% and ${lateTop.count} above 40%",
                lateBottom.count > 100 && lateTop.count == 0
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private data class Bright(val count: Int, val firstRow: Int, val lastRow: Int)

    /**
     * Counts near-white pixels over the whole frame and remembers which rows they
     * were in, so a caption drawn in the wrong place is distinguishable from one
     * that was never drawn.
     */
    private fun brightPixels(bitmap: Bitmap, fromRow: Int, toRow: Int): Bright {
        var count = 0
        var firstRow = -1
        var lastRow = -1
        for (y in fromRow until toRow step 2) {
            var rowHasBright = false
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                if (r > 200 && g > 200 && b > 200) {
                    count++
                    rowHasBright = true
                }
            }
            if (rowHasBright) {
                if (firstRow < 0) firstRow = y
                lastRow = y
            }
        }
        return Bright(count, firstRow, lastRow)
    }
}
