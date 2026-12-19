package com.example

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Compose-owned holder for one exported result. Replacing or disposing the state closes the old
 * artifact; a late result delivered after disposal is closed immediately.
 */
class ScratchArtifactState internal constructor(initialArtifact: ScratchArtifact?) : MutableState<ScratchArtifact?> {
    private val lock = Any()
    private val state = mutableStateOf(initialArtifact)
    private var disposed = false

    override var value: ScratchArtifact?
        get() = state.value
        set(newArtifact) {
            synchronized(lock) {
                if (disposed) {
                    if (newArtifact !== state.value) newArtifact?.close()
                    return
                }
                val previous = state.value
                if (previous === newArtifact) return
                previous?.close()
                state.value = newArtifact
            }
        }

    override fun component1(): ScratchArtifact? = value

    override fun component2(): (ScratchArtifact?) -> Unit = { value = it }

    val isAvailable: Boolean
        get() = synchronized(lock) {
            !disposed && state.value?.let { artifact ->
                !artifact.isClosed && artifact.file.isFile && artifact.file.length() > 0L
            } == true
        }

    fun clear() {
        value = null
    }

    internal fun dispose() {
        synchronized(lock) {
            if (disposed) return
            disposed = true
            val previous = state.value
            state.value = null
            previous?.close()
        }
    }
}

@Composable
fun rememberScratchArtifactState(initialArtifact: ScratchArtifact? = null): ScratchArtifactState {
    val state = remember { ScratchArtifactState(initialArtifact) }
    DisposableEffect(state) {
        onDispose { state.dispose() }
    }
    return state
}

/** Transfers a completed artifact to its Compose state, even if the worker is being cancelled. */
suspend fun ScratchArtifactState.publish(artifact: ScratchArtifact) {
    var published = false
    try {
        withContext(NonCancellable + Dispatchers.Main) {
            value = artifact
            published = true
        }
    } finally {
        if (!published) artifact.close()
    }
}
