package com.momosubtitle.app

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.ui.MomoSubtitleTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * A lazy list that grows while the test drives the frame clock by hand.
 *
 * This is the shape that reddened the gate at random: Compose's lazy-list
 * prefetcher asks Choreographer for a scheduler, and Choreographer throws "The
 * current thread must have a looper" when the thread driving the frame has none.
 * It landed on StudioSmoothnessTest in one run and ScreenShotTest in the next, so
 * it looked like two screen bugs rather than one piece of test infrastructure.
 *
 * The first attempt at a fix gave every Compose test a Looper on its test thread.
 * The probe showed the looper appeared and the crash did not, and the full suite
 * then failed StudioTest deterministically: a Looper that is prepared but never
 * looped swallows the dispatches that used to run inline, so the undo step never
 * got recorded. That fix was reverted. What is left here is the shape of the
 * failure - a lazy list growing across driven frames - which is worth exercising
 * even though it does not reproduce the crash on its own.
 */
@RunWith(AndroidJUnit4::class)
class PrefetchFrameTest {

    @get:Rule
    val injectionGuard = InjectionGuard()

    @get:Rule
    val compose = createComposeRule()

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun aLazyListGrowsWhileTheTestDrivesFrames() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val report = StringBuilder()
        val looper = Looper.myLooper()
        report.appendLine("test thread: ${Thread.currentThread().name}, looper=$looper")

        val rows = mutableStateOf(3)
        compose.setContent {
            MomoSubtitleTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column {
                        LazyColumn(Modifier.testTag("list")) {
                            items((0 until rows.value).toList()) { i ->
                                Text("Line $i", Modifier.testTag("row-$i"))
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("row-2").assertExists()

        // Grow the list while driving the clock by hand, which is where the
        // prefetcher gets built on a frame the test itself asked for.
        compose.mainClock.autoAdvance = false
        rows.value = 40
        repeat(6) {
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(16)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        report.appendLine("rows after growing: ${rows.value}")
        File(outDir, "prefetch-frame-report.txt").writeText(report.toString())

        val legs = listOf(
            ProofLegs.Leg("a lazy list grows under a driven clock").also {
                // The last row is off screen: a LazyColumn only composes what is
                // visible, so it has to be scrolled to before it exists. Asserting
                // it without scrolling failed the first version of this test.
                val scrolled = runCatching {
                    compose.onNodeWithTag("list").performScrollToIndex(39)
                    compose.waitForIdle()
                    compose.onNodeWithTag("row-39").assertExists()
                }
                if (scrolled.isSuccess) it.passed("the list took 40 rows and scrolled to the last one")
                else it.failed("the list did not take the new rows: ${scrolled.exceptionOrNull()?.message}")
            }
        )
        try {
            ProofLegs.require(legs, report)
        } finally {
            File(outDir, "prefetch-frame-report.txt").writeText(report.toString())
        }
    }
}
