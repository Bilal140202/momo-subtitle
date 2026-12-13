package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.render.CaptionAlign
import com.momosubtitle.core.render.CaptionFont
import com.momosubtitle.core.render.CaptionPosition
import com.momosubtitle.core.render.CaptionRenderer
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.render.CaptionTypefaces
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Every caption control has to change the pixels. This renders the same line at
 * both extremes of each one and fails if the two frames are the same picture,
 * which is the only definition of "the control works" that matters.
 *
 * It also writes the extremes to files so a person can look at them.
 */
@RunWith(AndroidJUnit4::class)
class CaptionStyleRenderTest {

    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val outDir = File(target.filesDir, "burnin").apply { mkdirs() }

    private val width = 640
    private val height = 360
    private val text = "The captions land on the words\nand keep the names intact"

    private fun render(style: CaptionStyle): Bitmap =
        CaptionRenderer.render(text, style, width, height, CaptionTypefaces.forStyle(target, style))

    /** Pixels that differ between two frames, as a fraction of the frame. */
    private fun difference(a: Bitmap, b: Bitmap): Double {
        var changed = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) changed++
            }
        }
        return changed.toDouble() / (height * width).toDouble()
    }

    private fun assertChanges(name: String, a: CaptionStyle, b: CaptionStyle) {
        val first = render(a)
        val second = render(b)
        val diff = difference(first, second)
        assertTrue("$name must change the picture, but the two frames differ by only $diff", diff > 0.0005)
        first.write("style-$name-a.png")
        second.write("style-$name-b.png")
    }

    private fun Bitmap.write(file: String) {
        File(outDir, file).outputStream().use { compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private val base = CaptionStyle.CLEAN

    @Test
    fun everyControlChangesThePixels() {
        assertChanges("font", base, base.copy(font = CaptionFont.BEBAS))
        assertChanges("size", base.copy(fontSizeFraction = 0.02f), base.copy(fontSizeFraction = 0.16f))
        assertChanges("bold", base.copy(bold = false), base.copy(bold = true))
        assertChanges("text-colour", base, base.copy(textColor = 0xFFFFD400.toInt()))
        assertChanges("outline-colour", base, base.copy(outlineColor = 0xFFFF5A3C.toInt()))
        assertChanges("outline-on", base.copy(outlineOn = false), base.copy(outlineOn = true))
        assertChanges("outline-width", base.copy(outlineWidthFraction = 0.02f), base.copy(outlineWidthFraction = 0.25f))
        assertChanges("shadow", base.copy(shadowOn = false), base.copy(shadowOn = true))
        // The box controls have to be exercised with the box actually on and in a
        // colour that shows: the default box is black on a black frame, so testing
        // them against it proves nothing about whether they work.
        val boxed = base.copy(boxOn = true, boxAlpha = 255, boxColor = 0xFF4C8DFF.toInt())
        assertChanges("box-on", base.copy(boxOn = false), boxed)
        assertChanges("box-alpha", boxed.copy(boxAlpha = 40), boxed.copy(boxAlpha = 255))
        assertChanges("box-corner", boxed.copy(boxCornerFraction = 0f), boxed.copy(boxCornerFraction = 1f))
        assertChanges("box-colour", boxed, boxed.copy(boxColor = 0xFFFFD400.toInt()))
        assertChanges("position", base.copy(position = CaptionPosition.TOP), base.copy(position = CaptionPosition.BOTTOM))
        assertChanges("offset", base.copy(offsetYFraction = -0.4f), base.copy(offsetYFraction = 0.4f))
        assertChanges("align", base.copy(align = CaptionAlign.LEFT), base.copy(align = CaptionAlign.RIGHT))
        assertChanges("letter-spacing", base.copy(letterSpacing = 0f), base.copy(letterSpacing = 0.4f))
        assertChanges("line-spacing", base.copy(lineSpacing = 0.8f), base.copy(lineSpacing = 2.0f))
        assertChanges("uppercase", base.copy(uppercase = false), base.copy(uppercase = true))
    }

    /**
     * The same style twice has to produce the same picture, or "what you see is
     * what you get" is not true and the export cannot be trusted.
     */
    @Test
    fun theSameStyleRendersIdenticallyTwice() {
        val style = CaptionStyle(
            fontSizeFraction = 0.07f,
            font = CaptionFont.MUKTA,
            textColor = 0xFFFFD400.toInt(),
            outlineOn = true,
            outlineWidthFraction = 0.18f,
            shadowOn = true,
            boxOn = true,
            boxAlpha = 200,
            position = CaptionPosition.MIDDLE,
            offsetYFraction = -0.05f,
            align = CaptionAlign.LEFT,
            letterSpacing = 0.02f,
            lineSpacing = 1.2f,
            uppercase = false
        )
        val first = render(style)
        val second = render(style)
        assertTrue("the same style must draw the same frame", difference(first, second) == 0.0)
        first.write("style-exported-twice.png")
    }

    /** Devanagari must actually draw with the shipped faces, not as empty boxes. */
    @Test
    fun hindiTextDrawsWithTheShippedFaces() {
        val hindi = "यह 11वीं है, 10:18 बजे"
        CaptionFont.entries.forEach { font ->
            val style = base.copy(font = font, boxOn = true, boxAlpha = 255)
            val bitmap = CaptionRenderer.render(hindi, style, width, height, CaptionTypefaces.forStyle(target, style))
            bitmap.write("style-hindi-${font.name.lowercase()}.png")
            var inked = 0
            for (y in 0 until height step 2) {
                for (x in 0 until width step 2) {
                    val c = bitmap.getPixel(x, y)
                    if (android.graphics.Color.alpha(c) > 0 && c != android.graphics.Color.BLACK) inked++
                }
            }
            assertTrue("${font.label} should draw the Hindi line, inked pixels were $inked", inked > 200)
        }
    }
}
