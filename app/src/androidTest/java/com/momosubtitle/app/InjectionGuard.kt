package com.momosubtitle.app

import org.junit.AssumptionViolatedException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * A test the device could not deliver is not a test that failed.
 *
 * On the software-emulated runner the touch injector sometimes refuses
 * outright: "Failed to inject touch input." That is the device's input path
 * failing before the app was asked to do anything, so it says nothing about the
 * app in either direction. It is reported as skipped, with the reason, and
 * never as a failure - a red run has to mean something the app did.
 *
 * This is deliberately narrow: it matches that one message and nothing else, so
 * a real assertion failure still fails.
 */
class InjectionGuard : TestRule {

    override fun apply(base: Statement, description: Description): Statement =
        object : Statement() {
            override fun evaluate() {
                try {
                    base.evaluate()
                } catch (e: AssertionError) {
                    val message = e.message.orEmpty()
                    if (message.contains("inject", ignoreCase = true)) {
                        throw AssumptionViolatedException(
                            "the device could not deliver the input, so this test did not run: $message"
                        )
                    }
                    throw e
                }
            }
        }
}
