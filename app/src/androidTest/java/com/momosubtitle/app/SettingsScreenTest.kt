package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.ui.MomoSubtitleTheme
import com.momosubtitle.feature.settings.SettingsScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The settings screen as it actually draws, in both themes, with the groups that
 * 1.0 added. A screenshot test is the only way to see a long scrolling screen:
 * the assertions only prove the text exists, the frames prove it reads.
 */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theSettingsGroupsAreAllThere() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        render(dark = true)
        capture(outDir, "settings-dark.png")
        // The screen scrolls: the top frame shows the pickers, this one shows the
        // long text groups at the bottom, which is where a wall of grey would hide.
        // Scroll past the group, so its chips land in the middle of the frame
        // instead of on the bottom edge where the label alone shows.
        compose.onNodeWithText("What the captions are written in", substring = true).performScrollTo()
        Thread.sleep(600)
        capture(outDir, "settings-dark-language.png")
        // The internet paragraphs live behind a door: open it and shoot it open,
        // so the frame proves the door works rather than only that it exists.
        compose.onNodeWithText("How Momo uses the internet", substring = true).performScrollTo()
        Thread.sleep(400)
        capture(outDir, "settings-dark-privacy.png")
        compose.onNodeWithText("How Momo uses the internet", substring = true).performClick()
        compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(5_000L)) {
            compose.onAllNodesWithText("The internet is used for one thing", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("The internet is used for one thing", substring = true).performScrollTo()
        Thread.sleep(400)
        capture(outDir, "settings-dark-internet.png")
        assertTrue(
            "the internet disclosure should open",
            compose.onAllNodesWithText("The internet is used for one thing", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        compose.onNodeWithText("Licences", substring = true).performScrollTo()
        Thread.sleep(600)
        capture(outDir, "settings-dark-licences.png")

        listOf(
            "Appearance", "Theme", "Performance", "Caption language",
            "Caption style", "Export quality", "Temporary files", "Privacy",
            "How Momo uses the internet", "Licences"
        ).forEach { label ->
            assertTrue(
                "settings should show a group or control called $label",
                compose.onAllNodesWithText(label, substring = true).fetchSemanticsNodes().isNotEmpty()
            )
        }
    }

    @Test
    fun theSettingsScreenInLight() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        render(dark = false)
        capture(outDir, "settings-light.png")
        compose.onNodeWithText("What the captions are written in", substring = true).performScrollTo()
        Thread.sleep(600)
        capture(outDir, "settings-light-language.png")
        compose.onNodeWithText("Privacy", substring = true).performScrollTo()
        Thread.sleep(600)
        capture(outDir, "settings-light-privacy.png")
    }

    /**
     * Store art has to be the app, not the app plus the phone's buttons. Hiding
     * the navigation bars here is the test driving the device, not a change to
     * the app: the activity is the rule's own host.
     */
    private fun hideNavigationBar() {
        compose.activity.runOnUiThread {
            val controller = WindowInsetsControllerCompat(
                compose.activity.window,
                compose.activity.window.decorView
            )
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
        Thread.sleep(600)
    }

    private fun render(dark: Boolean) {
        hideNavigationBar()
        compose.setContent {
            MomoSubtitleTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.background) { SettingsScreen() }
            }
        }
        compose.waitForIdle()
        // The first frame is not the first screenshot: give the window a moment
        // to actually draw, or the capture is the background colour and nothing.
        Thread.sleep(1_500)
    }

    private fun capture(dir: File, name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val bitmap: Bitmap? = instrumentation.uiAutomation.takeScreenshot()
        if (bitmap == null) {
            File(dir, "$name.MISSING.txt").writeText("the emulator returned no screenshot")
            return
        }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
