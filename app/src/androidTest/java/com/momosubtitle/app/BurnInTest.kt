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
import org.junit.Assert.assertNotNull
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
 * app/src/androidTest/assets/sample.mp4: dark blue background, a blue band and
 * white text at the TOP, nothing bright in the lower part of the frame.
 *
 * One caption is placed at 2.0-3.5 s. The test then decodes the exported MP4
 * itself and compares two frames: at 1.0 s the bottom band must hold no bright
 * pixels, at 2.5 s it must hold the caption. If the export silently dropped the
 * overlay, or drew it at the wrong time, this fails.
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
        if (!input.exists() || input.length() == 0L) {
            instrumentation.context.assets.open("sample.mp4").use { source ->
                input.outputStream().use { sink -> source.copyTo(sink) }
            }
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
        val durationMs: Long
        val width: Int
        val height: Int
        val hasAudio: Boolean
        try {
            retriever.setDataSource(output.absolutePath)
            durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            width = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            hasAudio = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"

            assertEquals("frame width is preserved", 640L, width.toLong())
            assertEquals("frame height is preserved", 360L, height.toLong())
            assertTrue("duration is preserved (got ${durationMs}ms)", durationMs in 3_400L..4_600L)
            assertTrue("the original audio survives the export", hasAudio)

            val early = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST)
            val late = retriever.getFrameAtTime(2_500_000, MediaMetadataRetriever.OPTION_CLOSEST)
            assertNotNull("could decode a frame at 1.0s", early)
            assertNotNull("could decode a frame at 2.5s", late)

            val earlyBright = brightPixelsInBottomBand(early!!)
            val lateBright = brightPixelsInBottomBand(late!!)

            File(outDir, "frame-early.png").outputStream().use {
                early.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            File(outDir, "frame-late.png").outputStream().use {
                late.compress(Bitmap.CompressFormat.PNG, 100, it)
            }

            assertTrue(
                "no caption should be drawn at 1.0s, found $earlyBright bright pixels",
                earlyBright < 10
            )
            assertTrue(
                "the caption should be drawn at 2.5s, found only $lateBright bright pixels",
                lateBright > 100
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Counts near-white pixels in the lower 45% of the frame, where captions sit. */
    private fun brightPixelsInBottomBand(bitmap: Bitmap): Int {
        val top = (bitmap.height * 0.55f).toInt()
        var count = 0
        for (y in top until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                if (r > 200 && g > 200 && b > 200) count++
            }
        }
        return count
    }
}
