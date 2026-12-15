package com.momosubtitle.feature.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.momosubtitle.core.ui.MonoSmall

/** The speeds the studio offers. Half speed is where the hard lines get caught. */
val PLAYBACK_SPEEDS = listOf(0.5f, 1f, 1.5f, 2f)

/** "1×", "0.5×", "1.5×" - the way a speed is written, not the way a float prints. */
fun speedLabel(speed: Float): String {
    val text = if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()
    return "$text×"
}

/**
 * The studio's playback speed.
 *
 * Separate from [EditorScreen] so it can be driven without a player or a surface:
 * it shows the speed and reports the one chosen, and the screen applies it to the
 * player. Slowing playback down is how a line that goes by too fast gets edited
 * at all.
 */
@Composable
fun PlaybackSpeedControl(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(
            onClick = { open = true },
            modifier = Modifier.testTag("playback-speed")
        ) {
            Text(speedLabel(speed), style = MonoSmall)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            PLAYBACK_SPEEDS.forEach { option ->
                DropdownMenuItem(
                    text = { Text(speedLabel(option)) },
                    onClick = {
                        open = false
                        onSpeedChange(option)
                    },
                    modifier = Modifier.testTag("speed-$option")
                )
            }
        }
    }
}
