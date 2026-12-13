package com.momosubtitle.core.render

/** Where the caption block sits on the frame, before any drag offset. */
enum class CaptionPosition { BOTTOM, MIDDLE, TOP }

/** How the lines line up with each other and with the frame. */
enum class CaptionAlign { LEFT, CENTER, RIGHT }

/**
 * The fonts that ship inside the app, so a caption looks the same on every phone
 * instead of inheriting whatever the device calls sans-serif.
 *
 * Poppins and Bebas Neue are Latin; Mukta covers Devanagari as well, which is
 * what Hindi, Marathi and Nepali captions need. Android falls back to the system
 * font for a glyph a face does not have, so picking Poppins for Hindi text still
 * draws Hindi rather than empty boxes.
 */
enum class CaptionFont(val label: String, val regular: String, val bold: String) {
    POPPINS("Poppins", "fonts/Poppins-Regular.ttf", "fonts/Poppins-Bold.ttf"),
    MUKTA("Mukta", "fonts/Mukta-Regular.ttf", "fonts/Mukta-Bold.ttf"),
    BEBAS("Bebas Neue", "fonts/BebasNeue-Regular.ttf", "fonts/BebasNeue-Regular.ttf");

    companion object {
        fun byId(id: String): CaptionFont = entries.firstOrNull { it.name == id } ?: POPPINS
    }
}

/**
 * How a burned-in caption looks, and the same object the Studio preview draws
 * with, so what someone styles is what comes out of the export.
 *
 * Sizes are fractions of the video's own frame height, so one style looks
 * identical on a 360p clip and a 1080p one. Colours are ARGB ints.
 */
data class CaptionStyle(
    /** Text height as a fraction of frame height. 0.055 of 1080 = ~59 px per line. */
    val fontSizeFraction: Float = 0.055f,
    val font: CaptionFont = CaptionFont.POPPINS,
    val bold: Boolean = true,
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val outlineColor: Int = 0xFF000000.toInt(),
    /** Stroke around every glyph, drawn under the fill so edges stay crisp. */
    val outlineOn: Boolean = true,
    /** Stroke width as a fraction of the text size. */
    val outlineWidthFraction: Float = 0.10f,
    val shadowOn: Boolean = false,
    val shadowColor: Int = 0xCC000000.toInt(),
    /** Box behind the text: off means no box at all. */
    val boxOn: Boolean = true,
    /** 0 = transparent, 255 = solid. */
    val boxAlpha: Int = 0x8C,
    val boxColor: Int = 0xFF000000.toInt(),
    /** Corner radius as a fraction of the text size. */
    val boxCornerFraction: Float = 0.22f,
    val position: CaptionPosition = CaptionPosition.BOTTOM,
    /** Dragged offset from the anchor, as a fraction of frame height. Positive moves down. */
    val offsetYFraction: Float = 0f,
    val align: CaptionAlign = CaptionAlign.CENTER,
    /** Letter spacing in ems; 0 is the font's own spacing. */
    val letterSpacing: Float = 0f,
    /** Line spacing multiplier: 1.0 is the font's own line height. */
    val lineSpacing: Float = 1.06f,
    val uppercase: Boolean = false,
    val label: String = "Clean"
) {
    companion object {
        /** Readable default: white text, soft black box, bottom third. */
        val CLEAN = CaptionStyle()

        /** Big, bold, no box, the look social clips use. */
        val SOCIAL = CaptionStyle(
            fontSizeFraction = 0.078f,
            boxOn = false,
            uppercase = true,
            label = "Social"
        )

        /** Smaller text inside a solid box, for busy footage. */
        val BOXED = CaptionStyle(
            fontSizeFraction = 0.048f,
            boxAlpha = 0xB4,
            label = "Boxed"
        )

        /** A starting point, not the ceiling: the editor lets every field move from here. */
        val PRESETS: List<CaptionStyle> = listOf(CLEAN, SOCIAL, BOXED)

        /** The id a setting stores, and the style it names. */
        fun byId(id: String): CaptionStyle = when (id.lowercase()) {
            "social" -> SOCIAL
            "boxed" -> BOXED
            else -> CLEAN
        }

        /** The id for a preset, for writing back to settings. */
        fun idOf(style: CaptionStyle): String = when (style.label.lowercase()) {
            "social" -> "social"
            "boxed" -> "boxed"
            else -> "clean"
        }

        /** Bounds the UI uses, and the renderer clamps to, so no style can draw nothing. */
        const val MIN_FONT_FRACTION = 0.02f
        const val MAX_FONT_FRACTION = 0.16f
        const val MIN_LINE_SPACING = 0.8f
        const val MAX_LINE_SPACING = 2.0f
        const val MIN_LETTER_SPACING = -0.05f
        const val MAX_LETTER_SPACING = 0.4f
        const val MAX_OUTLINE = 0.25f
        const val MAX_OFFSET = 0.45f
    }
}
