package com.momosubtitle.core.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportProgressTest {

    @Test
    fun thereIsNoTimeLeftUntilThereIsARate() {
        val p = ExportProgress()
        p.start(0)
        p.update(0.01f, 500)
        assertNull("no rate yet, so no number", p.secondsLeft())
        assertNull(p.timeLeftLabel())
    }

    @Test
    fun timeLeftComesFromTheMeasuredRate() {
        val p = ExportProgress()
        p.start(0)
        var t = 0L
        for (i in 1..20) {
            t += 2_000
            p.update(i / 20f, t)
        }
        assertEquals(0, p.secondsLeft())
    }

    @Test
    fun halfwayThroughAHundredSecondRenderSaysAboutFifty() {
        val p = ExportProgress()
        p.start(0)
        p.update(0.10f, 10_000)
        p.update(0.50f, 50_000)
        val left = p.secondsLeft()!!
        assertTrue("about half the render left, got $left", left in 40..60)
    }

    @Test
    fun percentIsTheRenderersOwnFraction() {
        val p = ExportProgress()
        p.start(0)
        p.update(0.427f, 4_000)
        assertEquals(43, p.percent())
    }

    @Test
    fun progressNeverWalksBackwards() {
        val p = ExportProgress()
        p.start(0)
        p.update(0.60f, 6_000)
        p.update(0.40f, 7_000)
        assertEquals(60, p.percent())
    }

    @Test
    fun `before a rate exists it says how long the render has taken`() {
        val p = ExportProgress()
        assertNull(p.elapsedLabel(1_000L))
        p.start(1_000L)
        assertEquals("just started", p.elapsedLabel(1_400L))
        assertEquals("3 s so far", p.elapsedLabel(4_000L))
        assertEquals("1 min so far", p.elapsedLabel(61_000L))
        assertNull(p.timeLeftLabel())
    }
}
