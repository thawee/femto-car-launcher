package io.github.seijikohara.femto.ui.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How long the dashboard offers Undo before a reset or a clear happens. */
internal const val UNDO_WINDOW_MS = 5_000L

/** A dashboard tap that discards something, and so waits out [UNDO_WINDOW_MS] first. */
internal enum class UndoableAction { RESET_TRIP, CLEAR_ROUTE }

/**
 * Holds one [UndoableAction] back for [UNDO_WINDOW_MS]. Waiting before the change, rather than restoring after it,
 * leaves the trip log and the route untouched by a tap that is undone. Used on the main thread alone.
 */
internal class UndoWindow(
    private val scope: CoroutineScope,
) {
    private class Held(
        val timer: Job,
        val commit: suspend () -> Unit,
    )

    private var held: Held? = null
    private val mutablePending = MutableStateFlow<UndoableAction?>(null)
    val pending: StateFlow<UndoableAction?> = mutablePending.asStateFlow()

    /** Hold [commit] back. One already held for another action runs at once; a repeated tap changes nothing. */
    fun hold(
        action: UndoableAction,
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
