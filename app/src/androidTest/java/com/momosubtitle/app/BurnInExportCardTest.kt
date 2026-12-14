package com.momosubtitle.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.momosubtitle.core.subtitles.Cue
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.export.BurnInExportCard
import org.junit.Rule
import org.junit.Test

/**
 * The burn-in card has to render without crashing and offer the action and the
 * style presets a person is told to expect. The export itself is proven on a
 * real file by [BurnInTest].
 */
class BurnInExportCardTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theBurnInCardRendersItsActionAndPresets() {
        compose.setContent {
            MomoSubtitleTheme {
                BurnInExportCard(
                    mediaUri = "file:///sdcard/demo.mp4",
                    cues = listOf(Cue(startMs = 0, endMs = 1_200, lines = listOf("Hello"))),
                    projectName = "demo.mp4"
                )
            }
        }

        compose.onNodeWithText("Burn captions into the video").assertIsDisplayed()
        // The card is closed by default — the finished screen shows one line and the
        // style choice opens under it — so the presets and the action are asserted
        // after opening it, which is the way a person reaches them.
        compose.onNodeWithText("Style").performClick()
        compose.onNodeWithText("Export MP4 with captions").assertIsDisplayed()
        compose.onNodeWithText("Clean").assertIsDisplayed()
        compose.onNodeWithText("Social").assertIsDisplayed()
        compose.onNodeWithText("Boxed").assertIsDisplayed()
    }
}
