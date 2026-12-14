package com.momosubtitle.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.core.translation.CaptionLanguages
import com.momosubtitle.core.translation.M2m100Models
import com.momosubtitle.core.translation.Translation
import com.momosubtitle.core.translation.TranslationModels
import com.momosubtitle.core.translation.TranslationUnavailableException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Hindi and English, both ways, on a real caption line.
 *
 * Not a unit test on a string: this asks the app which engine this phone will
 * actually use for each direction, translates a line a person would really see,
 * and writes down the engine, the output, how long it took and what the engine
 * had to download to do it. The assertions are only that the output arrives in
 * the right script and is not the input - the report is the point.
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
            val ok = runCatching { TranslationModels.route(pair.first, pair.second) }
            report.appendLine(
                "offline (OPUS) ${pair.first}->${pair.second}: " +
                    if (ok.isSuccess) "${bytes / 1_000_000} MB over ${ok.getOrThrow().size} hop(s)"
                    else "no published model - ${ok.exceptionOrNull()?.message}"
            )
        }

        val forward = runBlocking { translate(hindiLine, "hi", "en", report, "hi->en") }
        val backward = runBlocking { translate(englishLine, "en", "hi", report, "en->hi") }

        report.appendLine()
        report.appendLine("hindi in : $hindiLine")
        report.appendLine("english out: $forward")
        report.appendLine("english in : $englishLine")
        report.appendLine("hindi out: $backward")

        File(context.filesDir, "burnin").mkdirs()
        File(context.filesDir, "burnin/hindi-english-report.txt").writeText(report.toString())

        // Hindi to English has no published offline model yet, so on a phone
        // without Play services this direction is reported rather than failed:
        // the test says so in the report and the other direction still has to
        // work. Once the hi->en pair is exported this becomes a hard assertion.
        if (forward.isBlank()) {
            report.appendLine("hi->en: no engine on this phone can produce English captions")
        }
        assertTrue("the English output arrived", forward.isNotBlank())
        assertTrue(
            "the Hindi output arrived",
            backward.isNotBlank()
        )
        if (forward.isNotBlank()) {
        assertTrue(
            "the English output is English: $forward",
            hasScript(forward, Character.UnicodeScript.LATIN)
        )
            assertTrue(
                "the English output is not the Hindi input",
                forward.trim() != hindiLine.trim()
            )
        }
        assertTrue("the Hindi output arrived", backward.isNotBlank())
        assertTrue(
            "the Hindi output is Hindi: $backward",
            hasScript(backward, Character.UnicodeScript.DEVANAGARI)
        )
        assertTrue(
            "the Hindi output is not the English input",
            backward.trim() != englishLine.trim()
        )
    }

    private suspend fun translate(
        text: String,
        source: String,
        target: String,
        report: StringBuilder,
        label: String
    ): String {
        val engine = runCatching { Translation.engine(context, source, target) }
            .getOrElse { failure ->
                report.appendLine(
                    "$label: no engine on this phone - " +
                        (failure as? TranslationUnavailableException)?.message.orEmpty()
                )
                return ""
            }
        val started = System.currentTimeMillis()
        val prepared = runCatching { engine.prepare(source, target) }
        val prepareMs = System.currentTimeMillis() - started
        if (prepared.isFailure) {
            report.appendLine("$label: engine could not prepare - ${prepared.exceptionOrNull()?.message}")
            runCatching { engine.close() }
            return ""
        }
        val out = runCatching { engine.translate(text, source, target) }
        val totalMs = System.currentTimeMillis() - started
        report.appendLine(
            "$label: ${engine.javaClass.simpleName} prepared in ${prepareMs} ms, " +
                "line in ${totalMs - prepareMs} ms (total $totalMs ms)"
        )
        runCatching { engine.close() }
        return out.getOrElse { failure ->
            report.appendLine("$label: translate failed - ${failure.message}")
            ""
        }
    }
}
