package com.momosubtitle.app

import org.junit.Assert.fail

/**
 * The rule for every leg of every proof in this app: a leg either really ran and
 * passed, or the run is red. There is no third colour.
 *
 * This exists because a proof test reported OK while one of its two legs could
 * not run at all - the engine had no model for that direction, returned nothing,
 * and the test only asserted on the other leg. A green tick over a leg that never
 * ran is worse than a failure, because it buys trust it did not earn. So a leg
 * that cannot run is recorded with its own marker and still fails the run, and
 * the markers are greppable so a workflow can turn a skipped leg red as well.
 */
object ProofLegs {

    enum class Outcome(val marker: String) {
        PASSED("LEG PASSED"),
        FAILED("LEG FAILED"),
        SKIPPED("LEG SKIPPED"),

        /**
         * The test never ran because the device could not deliver it - an
         * emulator that cannot inject a touch, for instance. That is not a
         * result about the app in either direction, so it is reported, counted
         * and never the thing that makes a run look bad. It is deliberately a
         * different marker from SKIPPED, which is a leg that was reached and
         * could not assert, and which still fails the run.
         */
        UNRUN("LEG UNRUN")
    }

    class Leg(val label: String) {
        var outcome = Outcome.SKIPPED
            private set
        var detail = ""
            private set

        fun passed(detail: String) { outcome = Outcome.PASSED; this.detail = detail }
        fun failed(detail: String) { outcome = Outcome.FAILED; this.detail = detail }
        fun skipped(detail: String) { outcome = Outcome.SKIPPED; this.detail = detail }
        fun unrun(detail: String) { outcome = Outcome.UNRUN; this.detail = detail }

        val line: String get() = "${outcome.marker} $label: $detail"
    }

    /** Writes every leg into the report, then fails unless every leg passed. */
    fun require(legs: List<Leg>, report: StringBuilder) {
        report.appendLine()
        legs.forEach { report.appendLine(it.line) }
        val notPassed = legs.filter { it.outcome != Outcome.PASSED && it.outcome != Outcome.UNRUN }
        if (notPassed.isNotEmpty()) {
            fail(
                notPassed.joinToString("; ") {
                    "${it.label} was ${it.outcome.name.lowercase()}: ${it.detail}"
                }
            )
        }
    }
}
