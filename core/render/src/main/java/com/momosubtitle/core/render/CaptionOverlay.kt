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
 * start/end, using the same [CaptionStyle] the preview uses.
 *
 * Media3's TextOverlay renders text with a default paint (no outline, no box),
 * which is unreadable over video, so this draws the bitmap itself: outline,
 * fill, and an optional box, at the video's real pixel size. The bitmap is
 * cached per caption text so a 4-second cue is drawn once, not 120 times.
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

    private val settingsVisible = buildSettings(1f)
    private val settingsHidden = buildSettings(0f)

    private fun buildSettings(alpha: Float): OverlaySettings {
        // Media3 translates the overlay quad by minus the frame anchor, so a
        // positive y here moves the caption DOWN the frame. A negative value put
        // it near the top, which the emulator run caught.
        val anchorY = when (captionStyle.position) {
            CaptionPosition.BOTTOM -> 0.62f
            CaptionPosition.MIDDLE -> 0f
            CaptionPosition.TOP -> -0.62f
        }
        return OverlaySettings.Builder()
            .setAlphaScale(alpha)
            .setOverlayFrameAnchor(0f, anchorY)
            // The bitmap is already drawn at the frame's own pixel size, so 1:1.
            .setScale(1f, 1f)
            .build()
    }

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
            textAlign = Paint.Align.CENTER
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
        val width = (layout.width + padH * 2).coerceAtLeast(2)
        val height = (layout.height + padV * 2).coerceAtLeast(2)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (captionStyle.backgroundAlpha > 0) {
            val box = Paint().apply {
                isAntiAlias = true
                color = Color.argb(captionStyle.backgroundAlpha, 0, 0, 0)
            }
            val radius = px * 0.22f
            canvas.drawRoundRect(
                0f, 0f, width.toFloat(), height.toFloat(), radius, radius, box
            )
        }

        canvas.translate(padH.toFloat(), padV.toFloat())

        // Outline first, then fill on top of it, so the edge stays crisp over any footage.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = px * 0.10f
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = captionStyle.outlineColor
        layout.draw(canvas)

        paint.style = Paint.Style.FILL
        paint.color = captionStyle.textColor
        layout.draw(canvas)

        return bitmap
    }
}
