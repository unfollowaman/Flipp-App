package com.example

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.lifecycle.ViewModel

/**
 * Keeps page annotations and Undo/Redo history in memory across Activity configuration changes
 * without parceling large stroke paths.
 */
class EditPdfAnnotationViewModel : ViewModel() {
    val annotationsByPage: SnapshotStateMap<Int, PageAnnotationSet> = mutableStateMapOf()

    private val undoStack = mutableStateListOf<Map<Int, PageAnnotationSet>>()
    private val redoStack = mutableStateListOf<Map<Int, PageAnnotationSet>>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    val totalEditCount: Int
        get() = annotationsByPage.values.sumOf { it.editCount }

    fun snapshotForUndo() {
        val current = annotationsByPage.toMap()
        if (undoStack.lastOrNull() != current) {
            undoStack.add(current)
            if (undoStack.size > MAX_HISTORY) {
                undoStack.removeAt(0)
            }
            redoStack.clear()
        }
    }

    fun updatePage(
        pageIndex: Int,
        recordHistory: Boolean = true,
        transform: (PageAnnotationSet) -> PageAnnotationSet
    ) {
        if (recordHistory) {
            snapshotForUndo()
        }
        val current = annotationsByPage[pageIndex] ?: PageAnnotationSet()
        val updated = transform(current)
        if (updated.isEmpty && updated.text == null) {
            annotationsByPage.remove(pageIndex)
        } else {
            annotationsByPage[pageIndex] = updated
        }
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        redoStack.add(annotationsByPage.toMap())
        val previous = undoStack.removeAt(undoStack.lastIndex)
        replaceAll(previous)
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        undoStack.add(annotationsByPage.toMap())
        val next = redoStack.removeAt(redoStack.lastIndex)
        replaceAll(next)
        return true
    }

    fun clearAll() {
        annotationsByPage.clear()
        undoStack.clear()
        redoStack.clear()
    }

    private fun replaceAll(state: Map<Int, PageAnnotationSet>) {
        annotationsByPage.clear()
        annotationsByPage.putAll(state)
    }

    private companion object {
        const val MAX_HISTORY = 50
    }
}
