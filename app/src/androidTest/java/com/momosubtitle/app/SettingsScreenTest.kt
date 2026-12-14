package com.momosubtitle.app

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
    val compose = createComposeRule()

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theSettingsGroupsAreAllThere() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        render(dark = true)
        capture(outDir, "settings-dark.png")

        listOf(
            "Appearance", "Theme", "Performance", "Caption language",
            "Caption style", "Export quality", "Temporary files", "Privacy", "Licences"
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
    }

    private fun render(dark: Boolean) {
        compose.setContent {
            MomoSubtitleTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.background) { SettingsScreen() }
            }
        }
        compose.waitForIdle()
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
