package com.momosubtitle.app

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * A video shared from another app has to land on the Import screen with that
 * file already chosen, because a share grant is transient and nobody should have
 * to go hunting for the file picker afterwards.
 */
@RunWith(AndroidJUnit4::class)
class ShareImportTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var shared: File

    @Before
    fun copyTheSampleOut() {
        shared = File(target.filesDir, "shared-demo.mp4")
        InstrumentationRegistry.getInstrumentation().context.assets.open("sample.mp4").use { source ->
            shared.outputStream().use { sink -> source.copyTo(sink) }
        }
    }

    @Test
    fun aVideoSharedFromAnotherAppOpensTheImportScreenWithThatFile() {
        val intent = Intent(target, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, Uri.fromFile(shared))
        }

        ActivityScenario.launch<MainActivity>(intent).use {
            compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
                runCatching {
                    compose.onAllNodesWithText("Import media", substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }
            // The screen has to show the file that arrived, by name.
            compose.waitUntil(timeoutMillis = DeviceSpeed.allowance(30_000L)) {
                runCatching {
                    compose.onAllNodesWithText("shared-demo.mp4", substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }
            compose.onNodeWithText("shared-demo.mp4", substring = true).assertExists()
        }
    }
}
