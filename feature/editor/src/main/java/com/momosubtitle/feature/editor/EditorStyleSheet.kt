package com.momosubtitle.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.momosubtitle.core.render.CaptionAlign
import com.momosubtitle.core.render.CaptionFont
import com.momosubtitle.core.render.CaptionPosition
import com.momosubtitle.core.render.CaptionStyle
import kotlin.math.roundToInt

/**
 * Every caption control in one place. Each one changes the pixels: the preview
 * behind this dialog and the burned export both go through CaptionRenderer.
 *
 * Presets are starting points. Picking one fills the fields below and leaves
 * them free to change, rather than switching to a mode you cannot leave.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorStyleSheet(
    style: CaptionStyle,
    onChange: (CaptionStyle) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Caption style") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("style-sheet")
            ) {
                Text("Start from", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaptionStyle.PRESETS.forEach { preset ->
                        FilterChip(
                            selected = style.label == preset.label,
                            onClick = { onChange(preset.copy(label = preset.label)) },
                            label = { Text(preset.label) },
                            modifier = Modifier.testTag("preset-${preset.label.lowercase()}")
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Font", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaptionFont.entries.forEach { font ->
                        FilterChip(
                            selected = style.font == font,
                            onClick = { onChange(style.copy(font = font, label = "Custom")) },
                            label = { Text(font.label) },
                            modifier = Modifier.testTag("font-${font.name.lowercase()}")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                ToggleRow("Bold", style.bold, "toggle-bold") {
                    onChange(style.copy(bold = it, label = "Custom"))
                }
                ToggleRow("UPPERCASE", style.uppercase, "toggle-uppercase") {
                    onChange(style.copy(uppercase = it, label = "Custom"))
                }

                SliderRow(
                    label = "Size",
                    value = style.fontSizeFraction,
                    range = CaptionStyle.MIN_FONT_FRACTION..CaptionStyle.MAX_FONT_FRACTION,
                    readout = "${(style.fontSizeFraction * 100).roundToInt()}% of frame height",
                    tag = "slider-size"
                ) { onChange(style.copy(fontSizeFraction = it, label = "Custom")) }

                ColourRow("Text colour", "swatch-text", style.textColor) {
                    onChange(style.copy(textColor = it, label = "Custom"))
                }
                ColourRow("Outline colour", "swatch-outline", style.outlineColor) {
                    onChange(style.copy(outlineColor = it, label = "Custom"))
                }

                ToggleRow("Outline", style.outlineOn, "toggle-outline") {
                    onChange(style.copy(outlineOn = it, label = "Custom"))
                }
                if (style.outlineOn) {
                    SliderRow(
                        label = "Outline width",
                        value = style.outlineWidthFraction,
                        range = 0f..CaptionStyle.MAX_OUTLINE,
                        readout = "${(style.outlineWidthFraction * 100).roundToInt()}% of text size",
                        tag = "slider-outline"
                    ) { onChange(style.copy(outlineWidthFraction = it, label = "Custom")) }
                }

                ToggleRow("Shadow", style.shadowOn, "toggle-shadow") {
                    onChange(style.copy(shadowOn = it, label = "Custom"))
                }

                ToggleRow("Box behind the text", style.boxOn, "toggle-box") {
                    onChange(style.copy(boxOn = it, label = "Custom"))
                }
                if (style.boxOn) {
                    SliderRow(
                        label = "Box opacity",
                        value = style.boxAlpha / 255f,
                        range = 0f..1f,
                        readout = "${(style.boxAlpha / 255f * 100).roundToInt()}%",
                        tag = "slider-box-alpha"
                    ) { onChange(style.copy(boxAlpha = (it * 255).roundToInt(), label = "Custom")) }
                    SliderRow(
                        label = "Box corner",
                        value = style.boxCornerFraction,
                        range = 0f..1f,
                        readout = "${(style.boxCornerFraction * 100).roundToInt()}%",
                        tag = "slider-box-corner"
                    ) { onChange(style.copy(boxCornerFraction = it, label = "Custom")) }
                    ColourRow("Box colour", "swatch-box", style.boxColor) {
                        onChange(style.copy(boxColor = it, label = "Custom"))
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Position", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaptionPosition.entries.forEach { pos ->
                        FilterChip(
                            selected = style.position == pos,
                            onClick = { onChange(style.copy(position = pos, label = "Custom")) },
                            label = { Text(pos.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.testTag("position-${pos.name.lowercase()}")
                        )
                    }
                }
                SliderRow(
                    label = "Nudge up or down",
                    value = style.offsetYFraction,
                    range = -CaptionStyle.MAX_OFFSET..CaptionStyle.MAX_OFFSET,
                    readout = "${(style.offsetYFraction * 100).roundToInt()}% of frame",
                    tag = "slider-offset"
                ) { onChange(style.copy(offsetYFraction = it, label = "Custom")) }

                Spacer(Modifier.height(8.dp))
                Text("Alignment", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaptionAlign.entries.forEach { align ->
                        FilterChip(
                            selected = style.align == align,
                            onClick = { onChange(style.copy(align = align, label = "Custom")) },
                            label = { Text(align.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.testTag("align-${align.name.lowercase()}")
                        )
                    }
                }

                SliderRow(
                    label = "Letter spacing",
                    value = style.letterSpacing,
                    range = CaptionStyle.MIN_LETTER_SPACING..CaptionStyle.MAX_LETTER_SPACING,
                    readout = String.format("%.2f em", style.letterSpacing),
                    tag = "slider-letter"
                ) { onChange(style.copy(letterSpacing = it, label = "Custom")) }
                SliderRow(
                    label = "Line spacing",
                    value = style.lineSpacing,
                    range = CaptionStyle.MIN_LINE_SPACING..CaptionStyle.MAX_LINE_SPACING,
                    readout = String.format("%.2fx", style.lineSpacing),
                    tag = "slider-line"
                ) { onChange(style.copy(lineSpacing = it, label = "Custom")) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

private val PALETTE = listOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFD400.toInt(), 0xFFFF5A3C.toInt(),
    0xFF3DDC97.toInt(), 0xFF4C8DFF.toInt(), 0xFFB05CFF.toInt(), 0xFFFF8FC7.toInt()
)

@Composable
private fun ColourRow(label: String, tag: String, current: Int, onPick: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PALETTE.forEach { colour ->
                val selected = colour == current
                Box(
                    Modifier
                        .size(26.dp)
                        .background(Color(colour), CircleShape)
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                        .clickable { onPick(colour) }
                        .testTag("$tag-${Integer.toHexString(colour)}")
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    tag: String,
    onChange: (Float) -> Unit
) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(readout, style = MaterialTheme.typography.bodySmall)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.testTag(tag)
        )
    }
}
