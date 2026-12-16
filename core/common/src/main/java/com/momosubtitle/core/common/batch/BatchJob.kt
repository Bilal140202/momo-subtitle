package com.momosubtitle.core.common.batch

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Everything a batch run needs that is not a per-clip decision. */
data class BatchRequest(
    /** Content URIs and the names to call them by, in the order they were picked. */
    val sources: List<Pair<String, String>>,
    val settings: BatchSettings,
    val modelId: String,
    /** Where the caption files go, as a tree or folder URI the app can write. */
    val captionDir: String
)

/**
 * The batch as the screen and the notification see it.
 *
 * A queue runs for an hour with the phone in a pocket, so its state cannot live
 * in a composable: the service writes here and the screen reads here, and the two
 * show the same list because they are the same list.
 */
object BatchJob {

    data class State(
        val running: Boolean = false,
        val items: List<BatchItem> = emptyList(),
        val currentName: String? = null,
        val message: String? = null
    ) {
        val total: Int get() = items.size
        val finished: Int get() = items.count { it.finished }
        val failed: Int get() = items.count { it.status == BatchStatus.FAILED }
        val progress: Float get() = if (total == 0) 0f else finished.toFloat() / total
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Handed to the service through the process rather than through the intent: a
     * queue is a list of URIs and a set of choices, which is not something to push
     * through a Binder transaction.
     */
    @Volatile
    var pendingRequest: BatchRequest? = null

    /**
     * Takes the lock for a new run, or says why it cannot have one.
     *
     * A second batch started while one is walking would replace the first one's
     * list - the state is a single object - so the second is turned away with a
     * plain reason rather than silently costing someone an hour of work. Returns
     * null when the request was taken.
     */
    @Synchronized
    fun claim(request: BatchRequest): String? {
        if (_state.value.running || pendingRequest != null) {
            val reason = "A batch is already running. Let it finish, or stop it first."
            _state.value = _state.value.copy(message = reason)
            return reason
        }
        pendingRequest = request
        return null
    }

    fun begin(items: List<BatchItem>) {
        _state.value = State(running = true, items = items, currentName = null, message = null)
    }

    fun show(items: List<BatchItem>, currentName: String?) {
        _state.value = _state.value.copy(items = items, currentName = currentName)
    }

    fun end(items: List<BatchItem>, message: String?) {
        _state.value = State(running = false, items = items, currentName = null, message = message)
    }
}
