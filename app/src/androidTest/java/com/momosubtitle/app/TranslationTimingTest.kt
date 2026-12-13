package com.momosubtitle.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.translation.Translation
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * How long translation actually takes on a device, measured rather than guessed.
 *
 * The field report was a screen sitting on "Translating to Hindi" for minutes
 * with no way to tell whether it was working. This measures the same work: the
 * engine the device would use, prepared once, then forty-nine lines translated,
 * then a second pass over the same lines to separate the one-time cost of
 * opening the model from the per-line cost.
 */
@RunWith(AndroidJUnit4::class)
class TranslationTimingTest {

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private val lines = listOf(
        "Our team is hard at work when it comes to the baby monster tickets and stuff like that",
        "They sold out in like 45 seconds",
        "That was so fast",
        "But don't be hopeful",
        "Very cool",
        "The first thing I want to ask about is the winter launch",
        "We moved it twice and the team still shipped on time",
        "Nobody outside the room knew how close it was",
        "It took eight months to get the first one right",
        "The factory in Shenzhen stopped answering emails in March",
        "So we drove to the warehouse and counted them ourselves",
        "There were four hundred boxes and half of them were empty",
        "He said the order would arrive before the holiday",
        "It did not arrive before the holiday",
        "The customers were patient for about a week",
        "Then the emails started",
        "We answered every one of them by hand",
        "It was the only thing we could do",
        "The new model is smaller and cheaper to make",
        "It ships in three colours",
        "The battery lasts about a day and a half",
        "Charging takes forty minutes",
        "The case is made from recycled plastic",
        "We tested it in a freezer and it still worked",
        "The screen is brighter than the old one",
        "It is also heavier, which nobody asked for",
        "The price stays the same as last year",
        "We are not raising it this time",
        "That was a decision we argued about for weeks",
        "The team wanted to raise it by ten percent",
        "I did not want to",
        "In the end we kept it where it was",
        "The packaging is cardboard now, no plastic at all",
        "It opens without scissors, which sounds small until you try it",
        "The instructions are one page instead of eight",
        "We filmed a short video instead",
        "It is on the website if you want to watch it",
        "The first batch goes out on Monday",
        "The second batch is already in the country",
        "If you ordered in the first hour you are in the first batch",
        "Everyone else waits about two weeks",
        "We will email you a tracking number",
        "If something goes wrong, reply to that email",
        "A person reads it, not a robot",
        "That is the whole update",
        "Thank you for waiting",
        "It has been a strange year",
        "We are still here",
        "See you next time"
    )

    @Test
    fun translationCostIsMeasuredColdAndWarm() {
        val outDir = File(target.filesDir, "burnin").apply { mkdirs() }
        val engineName = Translation.engineName(target)
        val translator = Translation.engine(target)
        val report = StringBuilder()
        report.appendLine("engine: $engineName")
        report.appendLine("lines: ${lines.size}")
        try {
            val coldStart = System.currentTimeMillis()
            runBlocking { translator.prepare("en", "hi") }
            val prepared = System.currentTimeMillis()
            report.appendLine("prepare (opening the model): ${prepared - coldStart} ms")

            var first = 0L
            runBlocking {
                for ((i, line) in lines.withIndex()) {
                    val t0 = System.currentTimeMillis()
                    translator.translate(line, "en", "hi")
                    val dt = System.currentTimeMillis() - t0
                    if (i == 0) {
                        first = dt
                        report.appendLine("first line: $dt ms")
                    }
                }
            }
            val afterFirstPass = System.currentTimeMillis()
            report.appendLine("first pass of ${lines.size} lines: ${afterFirstPass - prepared} ms")
            report.appendLine("per line, first pass: ${(afterFirstPass - prepared) / lines.size} ms")

            val warmStart = System.currentTimeMillis()
            runBlocking {
                for (line in lines) translator.translate(line, "en", "hi")
            }
            val warm = System.currentTimeMillis() - warmStart
            report.appendLine("second pass of ${lines.size} lines: $warm ms")
            report.appendLine("per line, second pass: ${warm / lines.size} ms")
            report.appendLine(
                "a 49-line run costs about ${(afterFirstPass - coldStart) / 1000.0} s the first time " +
                    "and ${warm / 1000.0} s after that, on this device"
            )
            report.appendLine("first line cost ${first} ms, which is where a slow start shows up")
        } finally {
            translator.close()
        }
        File(outDir, "translation-timing.txt").writeText(report.toString())
    }
}
