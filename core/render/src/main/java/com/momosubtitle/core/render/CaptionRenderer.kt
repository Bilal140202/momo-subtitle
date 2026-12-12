package com.momosubtitle.core.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/**
 * Draws a caption the way the export draws it, at any frame size.
 *
 * This is the one place that decides what a burned-in caption looks like, so
 * the Studio preview and the exported video cannot drift apart: the Studio
 * renders a bitmap through here at the size of the player box, and the burn-in
 * renders through here at the size of the video frame.
 */
object CaptionRenderer {

    /** The text as it will be drawn, honouring the style's uppercase rule. */
    fun displayText(lines: List<String>, style: CaptionStyle): String {
        val text = lines.joinToString("\n")
        return if (style.uppercase) text.uppercase() else text
    }

    fun render(
        text: String,
        style: CaptionStyle,
        frameWidth: Int,
        frameHeight: Int
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(
            frameWidth.coerceAtLeast(2),
            frameHeight.coerceAtLeast(2),
            Bitmap.Config.ARGB_8888
        )
        if (text.isBlank()) return bitmap

        val px = (frameHeight * style.fontSizeFraction).coerceAtLeast(12f)

        val paint = TextPaint().apply {
            isAntiAlias = true
            textSize = px
            typeface = Typeface.create(
                Typeface.SANS_SERIF,
                if (style.bold) Typeface.BOLD else Typeface.NORMAL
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
        val top = when (style.position) {
            CaptionPosition.BOTTOM -> frameHeight - blockHeight - margin
            CaptionPosition.MIDDLE -> (frameHeight - blockHeight) / 2f
            CaptionPosition.TOP -> margin
        }

        val canvas = Canvas(bitmap)

        if (style.backgroundAlpha > 0) {
            val box = Paint().apply {
                isAntiAlias = true
                color = Color.argb(style.backgroundAlpha, 0, 0, 0)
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
        paint.color = style.outlineColor
        layout.draw(canvas)

        paint.style = Paint.Style.FILL
        paint.color = style.textColor
        layout.draw(canvas)

        canvas.restore()
        return bitmap
    }
}
