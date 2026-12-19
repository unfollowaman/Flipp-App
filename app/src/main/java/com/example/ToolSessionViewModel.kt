package com.example

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Activity-scoped volatile session state holder for Flipp tool screens.
 *
 * Keeps in-progress scratch artifacts, large text buffers, and transient drawn signatures alive
 * across configuration changes (screen rotation, dark/window-size changes) WITHOUT serializing
 * large strings, secrets, or binary data into the Android savedInstanceState Bundle.
 *
 * State is cleared explicitly when navigating back out of a tool or when the Activity finishes.
 */
class ToolSessionViewModel : ViewModel() {
    private val lock = Any()
    private val artifactStates = mutableMapOf<String, ScratchArtifactState>()
    private val textStates = mutableMapOf<String, MutableState<String>>()
    private val bitmapStates = mutableMapOf<String, MutableState<Bitmap?>>()
    private val strokeStates = mutableMapOf<String, MutableState<List<List<Offset>>>>()

    fun artifactState(toolKey: String): ScratchArtifactState = synchronized(lock) {
        artifactStates.getOrPut(toolKey) { ScratchArtifactState(null) }
    }

    fun textState(key: String, initialValue: String = ""): MutableState<String> = synchronized(lock) {
        textStates.getOrPut(key) { mutableStateOf(initialValue) }
    }

    fun bitmapState(key: String): MutableState<Bitmap?> = synchronized(lock) {
        bitmapStates.getOrPut(key) { mutableStateOf(null) }
    }

    fun strokesState(key: String): MutableState<List<List<Offset>>> = synchronized(lock) {
        strokeStates.getOrPut(key) { mutableStateOf(emptyList()) }
    }

    fun clearTool(toolKey: String) {
        synchronized(lock) {
            artifactStates.remove(toolKey)?.dispose()

            val prefix = "$toolKey:"
            val matchingTextKeys = textStates.keys.filter { it.startsWith(prefix) }
            matchingTextKeys.forEach { key ->
                textStates.remove(key)?.value = ""
            }

            val matchingBitmapKeys = bitmapStates.keys.filter { it.startsWith(prefix) }
            matchingBitmapKeys.forEach { key ->
                bitmapStates.remove(key)?.let { holder ->
                    val old = holder.value
                    holder.value = null
                    if (old != null && !old.isRecycled) {
                        old.recycle()
                    }
                }
            }

            val matchingStrokeKeys = strokeStates.keys.filter { it.startsWith(prefix) }
            matchingStrokeKeys.forEach { key ->
                strokeStates.remove(key)?.value = emptyList()
            }
        }
    }

    override fun onCleared() {
        synchronized(lock) {
            artifactStates.values.forEach { it.dispose() }
            artifactStates.clear()

            textStates.values.forEach { it.value = "" }
            textStates.clear()

            bitmapStates.values.forEach { holder ->
                val bmp = holder.value
                holder.value = null
                if (bmp != null && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
            bitmapStates.clear()

            strokeStates.values.forEach { it.value = emptyList() }
            strokeStates.clear()
        }
        super.onCleared()
    }
}

@Composable
fun rememberToolScratchArtifactState(toolKey: String): ScratchArtifactState {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.artifactState(toolKey)
    }
    return rememberScratchArtifactState()
}

@Composable
fun rememberToolTextState(toolKey: String, fieldKey: String, initialValue: String = ""): MutableState<String> {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.textState("$toolKey:$fieldKey", initialValue)
    }
    return androidx.compose.runtime.remember { mutableStateOf(initialValue) }
}

@Composable
fun rememberToolBitmapState(toolKey: String, fieldKey: String): MutableState<Bitmap?> {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.bitmapState("$toolKey:$fieldKey")
    }
    return androidx.compose.runtime.remember { mutableStateOf(null) }
}

@Composable
fun rememberToolStrokesState(toolKey: String, fieldKey: String): MutableState<List<List<Offset>>> {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.strokeStatesKey("$toolKey:$fieldKey")
    }
    return androidx.compose.runtime.remember { mutableStateOf(emptyList()) }
}

private fun ToolSessionViewModel.strokeStatesKey(key: String): MutableState<List<List<Offset>>> =
    strokesState(key)
