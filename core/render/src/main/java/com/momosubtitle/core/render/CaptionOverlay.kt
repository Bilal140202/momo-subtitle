package com.momosubtitle.core.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings

/**
 * Draws one caption at a time onto the video frames, timed by the caption's own
 * start/end, using the same [CaptionStyle] the Studio preview uses.
 *
 * The overlay bitmap is the size of the video frame and mostly transparent, with
 * the caption drawn where it belongs. That is deliberate: Media3 positions an
 * overlay with an anchor that is applied in scaled texture space, and on the
 * emulator a "lower third" anchor put the caption in the middle of the frame.
 * Drawing at full-frame size and anchoring at the centre makes the position
 * exact and independent of how Media3 composes those matrices.
 *
 * The bitmap is cached per caption text, so a two-second cue is drawn once, not
 * sixty times.
 */
internal class CaptionOverlay(
    private val captions: List<TimedCaption>,
    private val captionStyle: CaptionStyle,
    private val frameWidth: Int,
    private val frameHeight: Int,
    private val typeface: android.graphics.Typeface? = null
) : BitmapOverlay() {

    /** 1x1 would break Media3's texture sizing; 2x2 transparent is the "nothing to show" frame. */
    private val blank: Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)

    private var cachedKey: String? = null
    private var cachedBitmap: Bitmap = blank

    private val settingsVisible = OverlaySettings.Builder()
        .setAlphaScale(1f)
        .setOverlayFrameAnchor(0f, 0f)
        .setScale(1f, 1f)
        .build()

    private val settingsHidden = OverlaySettings.Builder()
        .setAlphaScale(0f)
        .setOverlayFrameAnchor(0f, 0f)
        .setScale(1f, 1f)
        .build()

    private fun captionAt(presentationTimeUs: Long): TimedCaption? {
        val timeMs = presentationTimeUs / 1000
        return captions.firstOrNull { it.covers(timeMs) }
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val caption = captionAt(presentationTimeUs) ?: return blank
        val text = if (captionStyle.uppercase) caption.text.uppercase() else caption.text
        if (text == cachedKey) return cachedBitmap
        val rendered = render(text)
        cachedKey = text
        cachedBitmap = rendered
        return rendered
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        if (captionAt(presentationTimeUs) == null) settingsHidden else settingsVisible

    private fun render(text: String): Bitmap =
        CaptionRenderer.render(text, captionStyle, frameWidth, frameHeight, typeface)
}
