package com.momosubtitle.core.render

import android.content.Context
import org.json.JSONObject

/**
 * The caption style for one project, kept where reopening the film finds it.
 *
 * SharedPreferences rather than a database column: the style belongs to a
 * project, changes only from this screen, and does not need a migration to add
 * a field to later.
 */
class CaptionStyleStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("caption-styles", Context.MODE_PRIVATE)

    fun load(projectId: String?): CaptionStyle {
        if (projectId.isNullOrBlank()) return CaptionStyle.CLEAN
        val raw = prefs.getString(projectId, null) ?: return CaptionStyle.CLEAN
        return runCatching { decode(raw) }.getOrElse { CaptionStyle.CLEAN }
    }

    fun save(projectId: String?, style: CaptionStyle) {
        if (projectId.isNullOrBlank()) return
        prefs.edit().putString(projectId, encode(style)).apply()
    }

    private fun encode(s: CaptionStyle): String = JSONObject().apply {
        put("size", s.fontSizeFraction.toDouble())
        put("font", s.font.name)
        put("bold", s.bold)
        put("text", s.textColor)
        put("outlineColor", s.outlineColor)
        put("outlineOn", s.outlineOn)
        put("outlineWidth", s.outlineWidthFraction.toDouble())
        put("shadowOn", s.shadowOn)
        put("shadowColor", s.shadowColor)
        put("boxOn", s.boxOn)
        put("boxAlpha", s.boxAlpha)
        put("boxColor", s.boxColor)
        put("boxCorner", s.boxCornerFraction.toDouble())
        put("position", s.position.name)
        put("offsetY", s.offsetYFraction.toDouble())
        put("align", s.align.name)
        put("letterSpacing", s.letterSpacing.toDouble())
        put("lineSpacing", s.lineSpacing.toDouble())
        put("uppercase", s.uppercase)
    }.toString()

    private fun decode(raw: String): CaptionStyle {
        val o = JSONObject(raw)
        val d = CaptionStyle.CLEAN
        return CaptionStyle(
            fontSizeFraction = o.optDouble("size", d.fontSizeFraction.toDouble()).toFloat(),
            font = CaptionFont.byId(o.optString("font", d.font.name)),
            bold = o.optBoolean("bold", d.bold),
            textColor = o.optInt("text", d.textColor),
            outlineColor = o.optInt("outlineColor", d.outlineColor),
            outlineOn = o.optBoolean("outlineOn", d.outlineOn),
            outlineWidthFraction = o.optDouble("outlineWidth", d.outlineWidthFraction.toDouble()).toFloat(),
            shadowOn = o.optBoolean("shadowOn", d.shadowOn),
            shadowColor = o.optInt("shadowColor", d.shadowColor),
            boxOn = o.optBoolean("boxOn", d.boxOn),
            boxAlpha = o.optInt("boxAlpha", d.boxAlpha),
            boxColor = o.optInt("boxColor", d.boxColor),
            boxCornerFraction = o.optDouble("boxCorner", d.boxCornerFraction.toDouble()).toFloat(),
            position = runCatching { CaptionPosition.valueOf(o.optString("position", d.position.name)) }
                .getOrDefault(d.position),
            offsetYFraction = o.optDouble("offsetY", d.offsetYFraction.toDouble()).toFloat(),
            align = runCatching { CaptionAlign.valueOf(o.optString("align", d.align.name)) }
                .getOrDefault(d.align),
            letterSpacing = o.optDouble("letterSpacing", d.letterSpacing.toDouble()).toFloat(),
            lineSpacing = o.optDouble("lineSpacing", d.lineSpacing.toDouble()).toFloat(),
            uppercase = o.optBoolean("uppercase", d.uppercase),
            label = "Custom"
        )
    }
}
