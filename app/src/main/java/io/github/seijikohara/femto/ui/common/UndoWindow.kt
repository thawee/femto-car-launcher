package io.github.seijikohara.femto.ui.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How long Undo is offered before a reset, a clear or a delete happens. */
internal const val UNDO_WINDOW_MS = 5_000L

/**
 * Holds one discarding action, named by a [T], back for [UNDO_WINDOW_MS]. Waiting before the change, rather than restoring after it,
 * leaves the data untouched by a tap that is undone. Used on the main thread alone.
 */
internal class UndoWindow<T : Any>(
    private val scope: CoroutineScope,
) {
    private class Held(
        val timer: Job,
        val commit: suspend () -> Unit,
    )

    private var held: Held? = null
    private val mutablePending = MutableStateFlow<T?>(null)
    val pending: StateFlow<T?> = mutablePending.asStateFlow()

    /** Hold [commit] back. One already held for another action runs at once; a repeated tap changes nothing. */
    fun hold(
        action: T,
        commit: suspend () -> Unit,
    ) {
        if (mutablePending.value == action) return
        finish()
        mutablePending.value = action
        held =
            Held(
                timer =
                    scope.launch {
                        delay(UNDO_WINDOW_MS)
                        finish()
                    },
                commit = commit,
            )
    }

    fun undo() {
        release()
    }

    private fun finish() {
        release()?.let { scope.launch { it.commit() } }
    }

    private fun release(): Held? =
        held.also {
            held = null
            mutablePending.value = null
            it?.timer?.cancel()
        }
}
