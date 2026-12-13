package com.momosubtitle.app

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.media.SoftSubtitleMuxer
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.subtitles.SrtFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The soft-subtitle export, checked on a real file: the video survives, and the
 * captions arrive as a subtitle track a player can find and turn off.
 */
@RunWith(AndroidJUnit4::class)
class SoftSubtitleMuxerTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    @Test
    fun theCaptionsArriveAsASubtitleTrackWithoutTouchingTheVideo() {
        val clip = File(target.filesDir, "mux-clip.mp4")
        instrumentation.context.assets.open("sample.mp4").use { s ->
            clip.outputStream().use { s.copyTo(it) }
        }

        val cues = listOf(
            Cue(0, 1_400, listOf("First line")),
            Cue(1_400, 3_400, listOf("Second line"))
        )
        val out = File(target.filesDir, "muxed-${System.currentTimeMillis()}.mp4")

        val result = runBlocking {
            SoftSubtitleMuxer(target).mux(
                input = Uri.fromFile(clip),
                srt = SrtFormatter.format(cues),
                output = out
            )
        }

        assertTrue("the muxed file should exist", out.length() > 10_000)
        // The picture is copied, so the size should be in the same country as the
        // original. Not a byte-for-byte claim: the muxer drops what it does not
        // carry over, and the source file has its own overhead.
        assertTrue(
            "the muxed file should stay close to the original size, was ${out.length()} of ${clip.length()}",
            out.length() > clip.length() / 2
        )

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(out.absolutePath)
            val mimes = (0 until extractor.trackCount).mapNotNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
            }
            assertTrue("the video track must survive: $mimes", mimes.any { it.startsWith("video/") })
            assertTrue(
                "the captions must be a subtitle track: $mimes",
                mimes.any { it == MediaFormat.MIMETYPE_TEXT_SUBRIP }
            )
            assertEquals("one subtitle track", 1, mimes.count { it == MediaFormat.MIMETYPE_TEXT_SUBRIP })

            // The picture is copied, not re-encoded, so its duration is unchanged.
            val videoTrack = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/")
            }
            val durationUs = extractor.getTrackFormat(videoTrack).getLong(MediaFormat.KEY_DURATION)
            assertTrue("the video should still be about four seconds, was $durationUs us", durationUs in 3_500_000..4_500_000)
        } finally {
            extractor.release()
            out.delete()
        }
    }
}
