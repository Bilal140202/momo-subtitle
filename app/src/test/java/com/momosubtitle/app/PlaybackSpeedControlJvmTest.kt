package com.momosubtitle.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.editor.PlaybackSpeedControl
import com.momosubtitle.feature.editor.speedLabel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The studio's speed control, on the JVM.
 *
 * It shows the speed it is given and reports the one chosen. That is all it does,
 * so this is all there is to prove: the screen applies the choice to the player,
 * and whether the player honours it is the device's business.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlaybackSpeedControlJvmTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theButtonShowsTheSpeedTheScreenIsUsing() {
        compose.setContent {
            MomoSubtitleTheme {
                PlaybackSpeedControl(speed = 1.5f, onSpeedChange = {})
            }
        }
        compose.onNodeWithTag("playback-speed").assertTextEquals("1.5×")
    }

    @Test
    fun choosingHalfSpeedReportsIt() {
        var chosen = -1f
        compose.setContent {
            MomoSubtitleTheme {
                PlaybackSpeedControl(speed = 1f, onSpeedChange = { chosen = it })
            }
        }
        compose.onNodeWithTag("playback-speed").performClick()
        compose.onNodeWithTag("speed-0.5").performClick()
        assertEquals("the control must report the speed that was chosen", 0.5f, chosen, 0f)
    }

    @Test
    fun everySpeedIsWrittenTheWayPeopleWriteIt() {
        assertEquals("1×", speedLabel(1f))
        assertEquals("0.5×", speedLabel(0.5f))
        assertEquals("1.5×", speedLabel(1.5f))
        assertEquals("2×", speedLabel(2f))
    }
}
