package com.momosubtitle.core.translation

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import com.google.mlkit.nl.translate.Translation as MlKitTranslation

/**
 * Google's on-device translation (ML Kit): free, about 30 MB per language,
 * downloaded on first use through Google Play services. Selected only when Play
 * services is present; the OPUS-MT engine covers phones without it.
 *
 * This is the only file that knows ML Kit exists. Everything else asks
 * [Translation.engine] for a [Translator].
 */
class MlKitTranslator(private val context: Context) : Translator {

    private val clients = HashMap<String, com.google.mlkit.nl.translate.Translator>()

    private fun mlCode(tag: String): String {
        val code = TranslateLanguage.fromLanguageTag(tag)
        if (code.isNullOrEmpty()) {
            throw TranslationUnavailableException(
                "${CaptionLanguages.label(tag)} is not a language the on-device translator supports."
            )
        }
        return code
    }

    private fun client(source: String, target: String): com.google.mlkit.nl.translate.Translator {
        val s = mlCode(source)
        val t = mlCode(target)
        return clients.getOrPut("$s>$t") {
            MlKitTranslation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(s)
                    .setTargetLanguage(t)
                    .build()
            )
        }
    }

    override suspend fun prepare(source: String, target: String): Unit = withContext(Dispatchers.IO) {
        val client = client(source, target)
        try {
            Tasks.await(
                client.downloadModelIfNeeded(DownloadConditions.Builder().build()),
                10,
                TimeUnit.MINUTES
            )
        } catch (t: Throwable) {
            throw TranslationUnavailableException(
                "Could not get the ${CaptionLanguages.label(target)} translation model: " +
                    (t.message ?: t.javaClass.simpleName),
                t
            )
        }
        Unit
    }

    override suspend fun translate(text: String, source: String, target: String): String =
        withContext(Dispatchers.IO) {
            if (text.isBlank()) return@withContext ""
            val client = client(source, target)
            try {
                Tasks.await(client.translate(text), 60, TimeUnit.SECONDS)
            } catch (t: Throwable) {
                throw TranslationUnavailableException(
                    "Translation stopped: " + (t.message ?: t.javaClass.simpleName),
                    t
                )
            }
        }

    override fun close() {
        clients.values.forEach { runCatching { it.close() } }
        clients.clear()
    }
}
