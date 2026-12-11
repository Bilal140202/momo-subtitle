package com.momosubtitle.core.render

/** Where the caption block sits on the frame. */
enum class CaptionPosition { BOTTOM, MIDDLE, TOP }

/**
 * How a burned-in caption looks. Sizes are fractions of the video's own frame
 * height, so the same style looks identical on a 360p clip and a 1080p one.
 *
 * These are product presets, not a full subtitle styling language: enough to
 * make captions readable on a phone without asking anyone to pick fonts.
 */
data class CaptionStyle(
    /** Text height as a fraction of frame height. 0.055 of 1080 = ~59 px per line. */
    val fontSizeFraction: Float = 0.055f,
    val position: CaptionPosition = CaptionPosition.BOTTOM,
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val outlineColor: Int = 0xFF000000.toInt(),
    /** 0 = no box behind the text; 255 = solid black. */
    val backgroundAlpha: Int = 0x8C,
    val bold: Boolean = true,
    val uppercase: Boolean = false,
    val label: String = "Clean"
) {
    companion object {
        /** Readable default: white text, soft black box, bottom third. */
        val CLEAN = CaptionStyle()

        /** Big, bold, no box — the look social clips use. */
        val SOCIAL = CaptionStyle(
            fontSizeFraction = 0.078f,
            backgroundAlpha = 0,
            uppercase = true,
            label = "Social"
        )

        /** Smaller text inside a solid box, for busy footage. */
        val BOXED = CaptionStyle(
            fontSizeFraction = 0.048f,
            backgroundAlpha = 0xB4,
            label = "Boxed"
        )

        val PRESETS: List<CaptionStyle> = listOf(CLEAN, SOCIAL, BOXED)
    }
}
