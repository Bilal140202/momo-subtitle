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
    private val frameHeight: Int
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

    private fun render(text: String): Bitmap {
        val px = (frameHeight * captionStyle.fontSizeFraction).coerceAtLeast(12f)

        val paint = TextPaint().apply {
            isAntiAlias = true
            textSize = px
            typeface = Typeface.create(
                Typeface.SANS_SERIF,
                if (captionStyle.bold) Typeface.BOLD else Typeface.NORMAL
            )
            // StaticLayout centres each line itself. Leaving the paint centred as
            // well draws every line centred on the layout's middle, so a long line
            // hangs off the left edge of the frame instead of sitting under it.
            textAlign = Paint.Align.LEFT
        }

        val maxWidth = (frameWidth * 0.92f).toInt().coerceAtLeast(16)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.06f)
            .build()

        val padH = (px * 0.55f).toInt()
        val padV = (px * 0.30f).toInt()
        val blockWidth = (layout.width + padH * 2).toFloat()
        val blockHeight = (layout.height + padV * 2).toFloat()
        val margin = frameHeight * 0.08f

        val left = (frameWidth - blockWidth) / 2f
        val top = when (captionStyle.position) {
            CaptionPosition.BOTTOM -> frameHeight - blockHeight - margin
            CaptionPosition.MIDDLE -> (frameHeight - blockHeight) / 2f
            CaptionPosition.TOP -> margin
        }

        val bitmap = Bitmap.createBitmap(frameWidth, frameHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (captionStyle.backgroundAlpha > 0) {
            val box = Paint().apply {
                isAntiAlias = true
                color = Color.argb(captionStyle.backgroundAlpha, 0, 0, 0)
            }
            val radius = px * 0.22f
            canvas.drawRoundRect(
                left, top, left + blockWidth, top + blockHeight, radius, radius, box
            )
        }

        canvas.save()
        canvas.translate(left + padH, top + padV)

        // Outline first, then fill on top of it, so the edge stays crisp over any footage.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = px * 0.10f
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = captionStyle.outlineColor
        layout.draw(canvas)

        paint.style = Paint.Style.FILL
        paint.color = captionStyle.textColor
        layout.draw(canvas)

        canvas.restore()
        return bitmap
    }
}
