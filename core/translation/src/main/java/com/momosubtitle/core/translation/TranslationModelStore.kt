package com.momosubtitle.core.translation

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Fetches and verifies the translation models, the same way the speech model is
 * fetched: resumable download to a .part file, then a SHA-256 check before the
 * file is used. Nothing is bundled in the APK and nothing is fetched from a
 * third party — the files live on this project's own release.
 */
class TranslationModelStore(private val context: Context) {

    fun dirFor(direction: TranslationDirection): File =
        File(context.filesDir, "models/translation/${direction.id}")

    fun isInstalled(direction: TranslationDirection): Boolean =
        direction.files.all { file ->
            val f = File(dirFor(direction), file.name)
            f.exists() && f.length() == file.bytes
        }

    suspend fun ensure(direction: TranslationDirection, onProgress: (Float) -> Unit = {}) =
        ensureBundle(direction.files, dirFor(direction), onProgress)

    /**
     * The same fetch, size check and SHA-256 check for a set of files that is
     * not a language pair — M2M100 is one model for every pair, so it has no
     * direction to be keyed by.
     */
    suspend fun ensureBundle(
        files: List<ModelFile>,
        dir: File,
        onProgress: (Float) -> Unit = {}
    ) =
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val total = files.sumOf { it.bytes }.toFloat().coerceAtLeast(1f)
            var doneBytes = 0L
            for (file in files) {
                val target = File(dir, file.name)
                if (!(target.exists() && target.length() == file.bytes && sha256(target) == file.sha256)) {
                    download(file, target)
                    if (target.length() != file.bytes) {
                        throw TranslationUnavailableException(
                            "${file.name} arrived with the wrong size (${target.length()} of ${file.bytes} bytes)"
                        )
                    }
                    val digest = sha256(target)
                    if (digest != file.sha256) {
                        target.delete()
                        throw TranslationUnavailableException(
                            "${file.name} failed its SHA-256 check"
                        )
                    }
                }
                doneBytes += file.bytes
                onProgress((doneBytes / total).coerceIn(0f, 1f))
            }
        }

    private fun download(file: ModelFile, target: File) {
        val part = File(target.parentFile, target.name + ".part")
        var attempt = 0
        while (true) {
            attempt++
            val have = if (part.exists()) part.length() else 0L
            val connection = (URL(file.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
            }
            try {
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("HTTP $code for ${file.name}")
                }
                if (code == HttpURLConnection.HTTP_OK) part.delete()
                connection.inputStream.use { input ->
                    part.appendBytes(ByteArray(0))
                    java.io.FileOutputStream(part, true).use { out ->
                        input.copyTo(out, 1 shl 16)
                    }
                }
                if (part.length() == file.bytes) {
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    return
                }
            } catch (io: IOException) {
                if (attempt >= 4) throw TranslationUnavailableException(
                    "Could not download ${file.name}: ${io.message}", io
                )
                Thread.sleep(1_000L * attempt)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
