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
 * The one place a caption becomes pixels. The Studio preview and the burn-in
 * export both call this, which is what makes "what you see is what you get"
 * true rather than a promise.
 *
 * Everything the style can change is applied here and nowhere else.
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
        frameHeight: Int,
        typeface: Typeface? = null
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(
            frameWidth.coerceAtLeast(2),
            frameHeight.coerceAtLeast(2),
            Bitmap.Config.ARGB_8888
        )
        // The style's own rules are applied here, not left to the caller: a
        // control that only works when someone remembers to call a helper is a
        // control that does nothing.
        val drawn = if (style.uppercase) text.uppercase() else text
        if (drawn.isBlank()) return bitmap

        val fraction = style.fontSizeFraction
            .coerceIn(CaptionStyle.MIN_FONT_FRACTION, CaptionStyle.MAX_FONT_FRACTION)
        val px = (frameHeight * fraction).coerceAtLeast(12f)

        val paint = TextPaint().apply {
            isAntiAlias = true
            textSize = px
            this.typeface = typeface ?: Typeface.create(
                Typeface.SANS_SERIF,
                if (style.bold) Typeface.BOLD else Typeface.NORMAL
            )
            letterSpacing = style.letterSpacing.coerceIn(
                CaptionStyle.MIN_LETTER_SPACING, CaptionStyle.MAX_LETTER_SPACING
            )
            // StaticLayout centres each line itself. Leaving the paint centred as
            // well draws every line centred on the layout's middle, so a long line
            // hangs off the left edge of the frame instead of sitting under it.
            textAlign = Paint.Align.LEFT
        }

        val maxWidth = (frameWidth * 0.92f).toInt().coerceAtLeast(16)
        val alignment = when (style.align) {
            CaptionAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            CaptionAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            CaptionAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val layout = StaticLayout.Builder
            .obtain(drawn, 0, drawn.length, paint, maxWidth)
            .setAlignment(alignment)
            .setIncludePad(false)
            .setLineSpacing(0f, style.lineSpacing.coerceIn(
                CaptionStyle.MIN_LINE_SPACING, CaptionStyle.MAX_LINE_SPACING
            ))
            .build()

        val padH = (px * 0.55f).toInt()
        val padV = (px * 0.30f).toInt()
        val blockWidth = (layout.width + padH * 2).toFloat()
        val blockHeight = (layout.height + padV * 2).toFloat()
        val margin = frameHeight * 0.08f

        val left = when (style.align) {
            CaptionAlign.LEFT -> margin
            CaptionAlign.CENTER -> (frameWidth - blockWidth) / 2f
            CaptionAlign.RIGHT -> frameWidth - blockWidth - margin
        }
        val anchorTop = when (style.position) {
            CaptionPosition.BOTTOM -> frameHeight - blockHeight - margin
            CaptionPosition.MIDDLE -> (frameHeight - blockHeight) / 2f
            CaptionPosition.TOP -> margin
        }
        // Dragged offset, then clamped so the block can never be dragged off the frame.
        val top = (anchorTop + style.offsetYFraction.coerceIn(
            -CaptionStyle.MAX_OFFSET, CaptionStyle.MAX_OFFSET
        ) * frameHeight).coerceIn(0f, (frameHeight - blockHeight).coerceAtLeast(0f))

        val canvas = Canvas(bitmap)

        if (style.boxOn && style.boxAlpha > 0) {
            val box = Paint().apply {
                isAntiAlias = true
                color = Color.argb(style.boxAlpha.coerceIn(0, 255), Color.red(style.boxColor), Color.green(style.boxColor), Color.blue(style.boxColor))
            }
            val radius = px * style.boxCornerFraction
            canvas.drawRoundRect(
                left, top, left + blockWidth, top + blockHeight, radius, radius, box
            )
        }

        canvas.save()
        canvas.translate(left + padH, top + padV)

        if (style.shadowOn) {
            paint.setShadowLayer(px * 0.12f, px * 0.04f, px * 0.05f, style.shadowColor)
        }

        // Outline first, then fill on top of it, so the edge stays crisp over any footage.
        if (style.outlineOn) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = px * style.outlineWidthFraction.coerceIn(0f, CaptionStyle.MAX_OUTLINE)
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = style.outlineColor
            layout.draw(canvas)
            paint.clearShadowLayer()
            if (style.shadowOn) {
                paint.setShadowLayer(px * 0.12f, px * 0.04f, px * 0.05f, style.shadowColor)
            }
        }

        paint.style = Paint.Style.FILL
        paint.color = style.textColor
        layout.draw(canvas)

        canvas.restore()
        return bitmap
    }
}

/**
 * Typefaces for the fonts that ship in the app, loaded once each.
 *
 * A face that cannot be loaded falls back to the system font rather than
 * throwing: a missing font must not cost someone their export.
 */
object CaptionTypefaces {

    private val cache = HashMap<String, Typeface>()

    fun forStyle(context: android.content.Context, style: CaptionStyle): Typeface {
        val asset = if (style.bold) style.font.bold else style.font.regular
        cache[asset]?.let { return it }
        val face = runCatching {
            Typeface.createFromAsset(context.assets, asset)
        }.getOrElse {
            Typeface.create(
                Typeface.SANS_SERIF,
                if (style.bold) Typeface.BOLD else Typeface.NORMAL
            )
        }
        cache[asset] = face
        return face
    }
}
