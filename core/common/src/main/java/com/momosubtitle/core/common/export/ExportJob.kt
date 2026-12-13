package com.momosubtitle.core.common.export

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The three things a burn does, in the order it does them. */
enum class ExportStage(val label: String) {
    PREPARE("Preparing the video"),
    RENDER("Drawing the captions on every frame"),
    SAVE("Saving the file")
}

/** One caption as the renderer needs it, without the editor's model. */
data class ExportCue(val startMs: Long, val endMs: Long, val lines: List<String>)

/** Everything a burn needs to run without the screen that started it. */
data class ExportRequest(
    val inputUri: String,
    val outputUri: String,
    val outputName: String,
    val cues: List<ExportCue>,
    /** Video bitrate in kbps, or 0 to keep what the source has. */
    val videoKbps: Int = 0,
    /** Which caption preset to burn: clean, social or boxed. */
    val captionStyle: String = "clean"
)

/**
 * The export as both the screen and the notification see it.
 *
 * A burn outlives the screen that started it, so its state cannot live in a
 * composable: the service writes here and the screen reads here, and the two
 * show the same numbers because they are the same numbers.
 */
object ExportJob {

    data class State(
        val running: Boolean = false,
        val stage: ExportStage? = null,
        val percent: Int = 0,
        /** The time left, or the time taken while there is no rate yet. */
        val detail: String? = null,
        val savedName: String? = null,
        val savedUri: String? = null,
        val error: String? = null
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Handed to the service through the process, not through the intent: a
     * burn request is a list of captions, which is not something to push
     * through a Binder transaction.
     */
    @Volatile
    var pendingRequest: ExportRequest? = null

    fun begin() {
        _state.value = State(running = true, stage = ExportStage.PREPARE, percent = 0)
    }

    fun progress(stage: ExportStage, percent: Int, detail: String?) {
        _state.update { it.copy(running = true, stage = stage, percent = percent, detail = detail) }
    }

    fun finished(name: String, uri: String) {
        _state.value = State(running = false, percent = 100, savedName = name, savedUri = uri)
    }

    fun failed(message: String) {
        _state.value = State(running = false, error = message)
    }

    fun cancelled() {
        _state.value = State(running = false)
    }

    fun reset() {
        _state.value = State()
    }
}
