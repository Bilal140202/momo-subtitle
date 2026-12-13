package com.momosubtitle.core.speech

import android.os.Build

/**
 * JNI bridge to the vendored whisper.cpp build (native/whisper, CMake target
 * momo_whisper_jni). Method names must match the C entry points exactly.
 *
 * Thread contract: one WhisperEngine instance owns one context pointer; calls
 * are sequential (the pipeline processes chunks one at a time).
 */
object WhisperJni {

    /**
     * Null when the native library loaded. Kept rather than letting the load throw
     * out of the object's init: a build without a library for this phone's CPU has
     * to fail as a message the user can read, not as a dead job or a crash.
     */
    val loadError: Throwable? = runCatching { System.loadLibrary("momo_whisper_jni") }.exceptionOrNull()

    val isAvailable: Boolean get() = loadError == null

    /** Throws a readable error when this device's ABI has no native library. */
    fun requireAvailable() {
        val error = loadError ?: return
        throw IllegalStateException(
            "This build has no transcription engine for this phone's CPU (" +
                Build.SUPPORTED_ABIS.joinToString(", ") + "). Install the arm64 or universal APK.",
            error
        )
    }

    /** Loads a GGML model file. Returns a context pointer; 0 means failure. */
    external fun initModel(modelPath: String): Long

    external fun freeModel(ptr: Long)

    /**
     * Runs full inference over a 16 kHz mono s16le WAV file and returns a JSON
     * document: {"language":"ko","durationMs":N,"segments":[{"startMs":..,"endMs":..,"text":".."}]}
     */
    external fun transcribeWav(
        ptr: Long,
        wavPath: String,
        threads: Int,
        translate: Boolean,
        language: String?
    ): String

    /** CPU/backend capability string from whisper.cpp (e.g. NEON/F16C flags). */
    external fun systemInfo(): String
}
