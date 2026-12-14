package com.momosubtitle.app

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

/**
 * One UiAutomation for the whole run.
 *
 * Asking the instrumentation for uiAutomation repeatedly has thrown
 * "java.lang.IllegalStateException: UiAutomationService ... already registered!"
 * on the emulator, and the throw is on the main looper, so it kills the process
 * and takes the rest of the suite with it: it has done that during
 * StudioSmoothnessTest and again during ProcessingProgressTest. Every test reaches
 * the device through here instead, so the connection is made once and reused.
 */
object Harness {

    val automation: UiAutomation by lazy {
        InstrumentationRegistry.getInstrumentation().uiAutomation
    }

    /** Runs a shell command through the one connection, and never throws. */
    fun shell(command: String): String = runCatching {
        val fd = automation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().readText()
    }.getOrDefault("")

    /** Takes a screenshot, or returns null; a capture must never fail a test. */
    fun screenshot(): android.graphics.Bitmap? = runCatching { automation.takeScreenshot() }.getOrNull()
}
