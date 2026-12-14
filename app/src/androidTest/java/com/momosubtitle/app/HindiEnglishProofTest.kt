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
 * Hindi to English is a hard leg: it has to translate, and the words have to be
 * English. English to Hindi is a hard leg of a different kind: offline it must be
 * honestly unavailable, with a message a person can act on, because the model we
 * tried produced Hindi that kept the content words and lost the grammar. A leg
 * that cannot run must never look like one that passed - see [ProofLegs].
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
    fun hindiToEnglishTranslatesAndEnglishToHindiIsHonest() {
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
            unavailableLeg("en", "hi", report)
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
     * A direction that must not translate offline.
     *
     * Where Play services are present the translator serves it, and the leg
     * records that. Where they are not, the offline engine has to refuse with a
     * message rather than produce something: an empty caption would look like a
     * quiet failure and Hindi that reads right to someone who cannot read it
     * would look like success, and both are worse than "not available offline on
     * this phone".
     */
    private fun unavailableLeg(source: String, target: String, report: StringBuilder): ProofLegs.Leg {
        val label = "$source->$target"
        val leg = ProofLegs.Leg("$label offline")
        val chosen = Translation.choice(context, source, target)
        report.appendLine("$label: this phone's engine is $chosen")
        if (chosen != Translation.Engine.OPUS) {
            leg.passed("served by $chosen on this phone, so offline is not the path here")
            return leg
        }
        val route = runCatching { TranslationModels.route(source, target) }
        if (route.isSuccess) {
            leg.failed(
                "the offline engine still offers $label (${route.getOrThrow().size} hop(s)) " +
                    "after the direction was pulled for producing wrong Hindi"
            )
            return leg
        }
        val message = route.exceptionOrNull()?.message.orEmpty()
        if (message.contains("no offline translation model", ignoreCase = true)) {
            leg.passed("refused with a message a person can act on: $message")
        } else {
            leg.failed("refused, but not with the message the picker relies on: $message")
        }
        report.appendLine("$label refused: $message")
        return leg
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
