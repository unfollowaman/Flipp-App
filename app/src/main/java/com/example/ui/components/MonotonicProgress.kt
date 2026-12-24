package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Enforces honest, monotonic, smooth progress state for background document tasks:
 * 1. Never decreases or resets mid-task once an operation starts.
 * 2. Translates raw stage/page fractions monotonically onto `[0f, 0.99f]` without faking 90-99% stalls.
 * 3. Finishes cleanly at `1.0f` (`100%`) with a brief completion beat before UI advances to Stage 4.
 * 4. Exposes explicit cancellation/error termination without ever reaching `100%`.
 */
@Stable
class ToolProgressController(
    initialProgress: Float = 0f,
    initialLabel: String = "",
    initialDetail: String = ""
) {
    var progress by mutableFloatStateOf(initialProgress.coerceIn(0f, 1f))
        private set

    var statusLabel by mutableStateOf(initialLabel)
        private set

    var detail by mutableStateOf(initialDetail)
        private set

    private val lock = Any()

    fun reset() {
        synchronized(lock) {
            progress = 0f
            statusLabel = ""
            detail = ""
        }
    }

    fun begin(
        initialFraction: Float = 0.04f,
        label: String,
        detail: String = ""
    ) {
        synchronized(lock) {
            progress = initialFraction.coerceIn(0.01f, 0.95f)
            statusLabel = label
            this.detail = detail
        }
    }

    /**
     * Advances progress strictly monotonically up to `0.99f` while work is running.
     * Any out-of-order smaller fraction is ignored so the bar never steps backward.
     */
    fun advance(
        fraction: Float,
        label: String? = null,
        detail: String? = null
    ) {
        synchronized(lock) {
            val clamped = fraction.coerceIn(0f, 0.99f)
            if (clamped > progress) {
                progress = clamped
            }
            if (label != null && label.isNotBlank()) {
                statusLabel = label
            }
            if (detail != null && detail.isNotBlank()) {
                this.detail = detail
            }
        }
    }

    /**
     * Maps `[completed, total]` page/file progress smoothly onto `[startFraction, endFraction]`.
     */
    fun advanceRange(
        completed: Int,
        total: Int,
        startFraction: Float = 0.10f,
        endFraction: Float = 0.94f,
        label: String? = null,
        detail: String? = null
    ) {
        val ratio = if (total > 0) {
            (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        } else {
            0.5f
        }
        val mapped = startFraction + (endFraction - startFraction) * ratio
        advance(mapped, label = label, detail = detail)
    }

    /**
     * Creates a thread-safe throttled callback `(fraction, statusDetail)` for `Dispatchers.IO` tasks
     * that dispatches monotonic state updates onto `Dispatchers.Main`.
     */
    fun createThrottledDispatcher(
        scope: CoroutineScope,
        minStep: Float = 0.02f,
        isStillActive: () -> Boolean
    ): (Float, String) -> Unit {
        var lastDispatched = 0f
        val postLock = Any()
        return { fraction, status ->
            val clamped = fraction.coerceIn(0f, 0.99f)
            val shouldDispatch = synchronized(postLock) {
                if (clamped - lastDispatched >= minStep || clamped >= 0.92f) {
                    lastDispatched = maxOf(lastDispatched, clamped)
                    true
                } else {
                    false
                }
            }
            if (shouldDispatch) {
                scope.launch(Dispatchers.Main) {
                    if (isStillActive()) {
                        advance(clamped, detail = status)
                    }
                }
            }
        }
    }

    /**
     * Creates a thread-safe throttled callback `(completed, total)` mapping counts monotonically
     * onto `[startFraction, endFraction]` on `Dispatchers.Main`.
     */
    fun createRangeThrottledDispatcher(
        scope: CoroutineScope,
        startFraction: Float = 0.10f,
        endFraction: Float = 0.94f,
        minStep: Float = 0.02f,
        detailFormatter: (Int, Int) -> String,
        isStillActive: () -> Boolean
    ): (Int, Int) -> Unit {
        val inner = createThrottledDispatcher(scope, minStep, isStillActive)
        return { completed, total ->
            val ratio = if (total > 0) {
                (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            } else {
                0.5f
            }
            val mapped = startFraction + (endFraction - startFraction) * ratio
            inner(mapped, detailFormatter(completed, total))
        }
    }

    /**
     * Marks completion cleanly at `1.0f` (`100%`) and holds briefly so the user sees the
     * checkmark/completion bar before transitioning to the Completion screen.
     */
    suspend fun finishCleanly(
        finalLabel: String = "Complete!",
        finalDetail: String? = null,
        settleDelayMs: Long = 260L
    ) {
        synchronized(lock) {
            progress = 1f
            statusLabel = finalLabel
            if (finalDetail != null) {
                detail = finalDetail
            }
        }
        if (settleDelayMs > 0L) {
            withContext(Dispatchers.Default) {
                delay(settleDelayMs)
            }
        }
    }
}

@Composable
fun rememberToolProgressController(
    initialProgress: Float = 0f,
    initialLabel: String = "",
    initialDetail: String = ""
): ToolProgressController = remember {
    ToolProgressController(
        initialProgress = initialProgress,
        initialLabel = initialLabel,
        initialDetail = initialDetail
    )
}
