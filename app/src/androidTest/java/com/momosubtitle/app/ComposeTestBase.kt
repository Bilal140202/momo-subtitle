package com.momosubtitle.app

import android.os.Looper
import org.junit.Before

/**
 * Every Compose test runs its body on a thread with a Looper.
 *
 * Compose's lazy-list prefetcher builds its scheduler from Choreographer, and
 * Choreographer refuses to exist on a thread with no Looper: "The current thread
 * must have a looper". The Compose test harness drives frames from the
 * instrumentation thread, so a LazyColumn that enters composition during a frame
 * the test clock drove could hit that at random - it landed on StudioSmoothnessTest
 * in one run and on ScreenShotTest in the next, with the same stack, which is what
 * made it look like two bugs instead of one.
 *
 * Preparing a Looper on the test thread is the whole fix. The prefetcher's frames
 * then have a Looper to post to and simply do not run, which in a test is what we
 * want: no prefetch work competing with the frame the test is driving.
 *
 * Deliberately a base class rather than a fix per screen. A flake that lands
 * wherever a lazy list happens to recompose cannot be fixed screen by screen, and
 * a gate that reds at random gets ignored.
 */
abstract class ComposeTestBase {

    @Before
    fun giveTheTestThreadALooper() {
        // probe: the fix removed, to prove the test bites
    }
}
