package com.momosubtitle.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.translation.CaptionLanguages
import com.momosubtitle.core.translation.M2m100Models
import com.momosubtitle.core.translation.Translation
import com.momosubtitle.core.translation.TranslationModels
import com.momosubtitle.core.translation.TranslationUnavailableException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Hindi and English, both ways, on a real caption line, on this phone.
 *
 * Not a unit test on a string: this asks the app which engine this phone will
 * actually use for each direction, translates a line a person would really see,
 * and writes down the engine, the output, how long it took and what the engine
 * had to download to do it.
 *
 * Both directions are hard legs. If one of them cannot run - no model, no engine,
 * nothing returned - the run is red and the report says which leg and why. See
 * [ProofLegs]: a leg that never ran must never look like a leg that passed.
 */
@RunWith(AndroidJUnit4::class)
class HindiEnglishProofTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private val hindiLine = "आज हम बात करेंगे उस आदमी के बारे में जो गाँव से शहर आया था।"
    private val englishLine = "The first thing I want to ask about is the winter launch."

    private fun hasScript(s: String, script: Character.UnicodeScript) =
        s.any { Character.UnicodeScript.of(it.code) == script }

    @Test
    fun bothDirectionsTranslateOnThisPhone() {
        val report = StringBuilder()
        report.appendLine("engine chosen for hi->en: ${Translation.choice(context, "hi", "en")}")
        report.appendLine("engine chosen for en->hi: ${Translation.choice(context, "en", "hi")}")
        report.appendLine("engine chosen with no pair given: ${Translation.choice(context)}")
        report.appendLine("reason: ${Translation.engineReason(context)}")
        report.appendLine("M2M100 asset bytes: ${M2m100Models.bytes} (${M2m100Models.bytes / 1_000_000} MB)")
        for (pair in listOf("en" to "hi", "hi" to "en")) {
            val bytes = TranslationModels.totalBytesFor(pair.first, pair.second)
            val route = runCatching { TranslationModels.route(pair.first, pair.second) }
            report.appendLine(
                "offline (OPUS) ${pair.first}->${pair.second}: " +
                    if (route.isSuccess) {
                        "${bytes / 1_000_000} MB over ${route.getOrThrow().size} hop(s), " +
                            "release ${route.getOrThrow().joinToString { it.tag }}"
                    } else {
                        "no published model - ${route.exceptionOrNull()?.message}"
                    }
            )
        }

        val legs = listOf(
            runBlocking { leg(hindiLine, "hi", "en", Character.UnicodeScript.LATIN, report) },
            runBlocking { leg(englishLine, "en", "hi", Character.UnicodeScript.DEVANAGARI, report) }
        )

        report.appendLine()
        report.appendLine("hindi in : $hindiLine")
        report.appendLine("english in : $englishLine")

        File(context.filesDir, "burnin").mkdirs()
        // Write the file after the legs are appended, or the LEG lines - the ones
        // the workflow greps - never reach the report at all.
        try {
            ProofLegs.require(legs, report)
        } finally {
            File(context.filesDir, "burnin/hindi-english-report.txt").writeText(report.toString())
        }
    }

    /**
     * Runs one direction and records what happened. Returns the leg so the
     * caller can fail the run on it - this function never decides that a leg
     * that produced nothing is fine.
     */
    private suspend fun leg(
        text: String,
        source: String,
        target: String,
        script: Character.UnicodeScript,
        report: StringBuilder
    ): ProofLegs.Leg {
        val label = "$source->$target"
        val leg = ProofLegs.Leg(label)

        val route = runCatching { TranslationModels.route(source, target) }
        if (route.isFailure) {
            leg.skipped("no published model - ${route.exceptionOrNull()?.message}")
            report.appendLine("$label: $text")
            return leg
        }

        val engine = runCatching { Translation.engine(context, source, target) }
            .getOrElse { failure ->
                leg.failed(
                    "no engine on this phone - " +
                        (failure as? TranslationUnavailableException)?.message.orEmpty()
                )
                report.appendLine("$label: $text")
                return leg
            }

        val started = System.currentTimeMillis()
        val prepared = runCatching { engine.prepare(source, target) }
        val prepareMs = System.currentTimeMillis() - started
        if (prepared.isFailure) {
            runCatching { engine.close() }
            leg.failed("engine could not prepare - ${prepared.exceptionOrNull()?.message}")
            report.appendLine("$label: $text")
            return leg
        }

        val out = runCatching { engine.translate(text, source, target) }
        val totalMs = System.currentTimeMillis() - started
        runCatching { engine.close() }
        report.appendLine(
            "$label: ${engine.javaClass.simpleName} prepared in $prepareMs ms, " +
                "line in ${totalMs - prepareMs} ms (total $totalMs ms)"
        )
        report.appendLine("$label in : $text")

        val translated = out.getOrElse { failure ->
            leg.failed("translate threw - ${failure.message}")
            report.appendLine("$label out: (nothing)")
            return leg
        }
        report.appendLine("$label out: $translated")

        val trimmed = translated.trim()
        when {
            trimmed.isBlank() ->
                leg.failed("the engine returned nothing")
            !hasScript(trimmed, script) ->
                leg.failed("output is not in the expected script: $trimmed")
            trimmed == text.trim() ->
                leg.failed("output is the input, unchanged: $trimmed")
            else ->
                leg.passed("$trimmed (prepare $prepareMs ms, line ${totalMs - prepareMs} ms)")
        }
        return leg
    }
}
