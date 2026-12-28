package com.example

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.lifecycle.ViewModel

/**
 * Keeps page annotations, genuine content-edit operations, temporary redaction previews,
 * lazily inspected page text blocks, and unified Undo/Redo history in memory across Activity
 * configuration changes without parceling large stroke/content structures.
 */
class EditPdfAnnotationViewModel : ViewModel() {

    private data class HistorySnapshot(
        val annotations: Map<Int, PageAnnotationSet>,
        val contentOps: Map<Int, List<PdfContentOperation>>,
        val redactions: Map<Int, List<PdfRedactionRegion>>
    )

    val annotationsByPage: SnapshotStateMap<Int, PageAnnotationSet> = mutableStateMapOf()
    val contentOpsByPage: SnapshotStateMap<Int, List<PdfContentOperation>> = mutableStateMapOf()
    val redactionsByPage: SnapshotStateMap<Int, List<PdfRedactionRegion>> = mutableStateMapOf()
    val inspectedPages: SnapshotStateMap<Int, PdfPageInspectionResult> = mutableStateMapOf()
    private val inspectedOrder = ArrayDeque<Int>()

    private val undoStack = mutableStateListOf<HistorySnapshot>()
    private val redoStack = mutableStateListOf<HistorySnapshot>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    val totalContentOpCount: Int
        get() = contentOpsByPage.values.sumOf { it.size }

    val totalRedactionCount: Int
        get() = redactionsByPage.values.sumOf { it.size }

    val totalEditCount: Int
        get() = annotationsByPage.values.sumOf { it.editCount } +
            totalContentOpCount +
            totalRedactionCount

    fun cacheInspection(pageNumber: Int, result: PdfPageInspectionResult) {
        inspectedPages[pageNumber] = result
        inspectedOrder.remove(pageNumber)
        inspectedOrder.addLast(pageNumber)
        while (inspectedOrder.size > MAX_INSPECTED_PAGES_CACHE) {
            val evicted = inspectedOrder.removeFirst()
            if (evicted != pageNumber) {
                inspectedPages.remove(evicted)
            }
        }
    }

    fun snapshotForUndo() {
        val current = currentSnapshot()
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

    fun upsertContentOperation(pageIndex: Int, op: PdfContentOperation) {
        snapshotForUndo()
        val current = contentOpsByPage[pageIndex].orEmpty().toMutableList()
        when (op) {
            is PdfContentOperation.ReplaceText -> {
                current.removeAll {
                    (it is PdfContentOperation.ReplaceText && it.blockId == op.blockId) ||
                        (it is PdfContentOperation.DeleteText && it.blockId == op.blockId)
                }
            }
            is PdfContentOperation.DeleteText -> {
                current.removeAll {
                    (it is PdfContentOperation.ReplaceText && it.blockId == op.blockId) ||
                        (it is PdfContentOperation.DeleteText && it.blockId == op.blockId)
                }
            }
            is PdfContentOperation.InsertText -> Unit
        }
        current += op
        contentOpsByPage[pageIndex] = current
    }

    fun revertBlockContentOp(pageIndex: Int, blockId: String) {
        val current = contentOpsByPage[pageIndex] ?: return
        val filtered = current.filterNot {
            (it is PdfContentOperation.ReplaceText && it.blockId == blockId) ||
                (it is PdfContentOperation.DeleteText && it.blockId == blockId)
        }
        if (filtered.size == current.size) return
        snapshotForUndo()
        if (filtered.isEmpty()) contentOpsByPage.remove(pageIndex) else contentOpsByPage[pageIndex] = filtered
    }

    fun addRedactionRegion(region: PdfRedactionRegion) {
        snapshotForUndo()
        val current = redactionsByPage[region.pageNumber].orEmpty()
        redactionsByPage[region.pageNumber] = current + region
    }

    fun removeRedactionRegion(pageNumber: Int, regionId: String) {
        val current = redactionsByPage[pageNumber] ?: return
        val filtered = current.filterNot { it.id == regionId }
        if (filtered.size == current.size) return
        snapshotForUndo()
        if (filtered.isEmpty()) redactionsByPage.remove(pageNumber) else redactionsByPage[pageNumber] = filtered
    }

    fun clearPageRedactions(pageNumber: Int) {
        if (redactionsByPage[pageNumber].isNullOrEmpty()) return
        snapshotForUndo()
        redactionsByPage.remove(pageNumber)
    }

    /**
     * Clears queued redactions and undo/redo history after an irreversible redaction export so UI
     * state never falsely suggests that already-exported permanent redactions can be reversed.
     */
    fun clearRedactionHistoryAfterPermanentExport() {
        redactionsByPage.clear()
        undoStack.clear()
        redoStack.clear()
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        redoStack.add(currentSnapshot())
        val previous = undoStack.removeAt(undoStack.lastIndex)
        restoreSnapshot(previous)
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        undoStack.add(currentSnapshot())
        val next = redoStack.removeAt(redoStack.lastIndex)
        restoreSnapshot(next)
        return true
    }

    fun clearAll() {
        annotationsByPage.clear()
        contentOpsByPage.clear()
        redactionsByPage.clear()
        inspectedPages.clear()
        inspectedOrder.clear()
        undoStack.clear()
        redoStack.clear()
    }

    private fun currentSnapshot(): HistorySnapshot = HistorySnapshot(
        annotations = annotationsByPage.toMap(),
        contentOps = contentOpsByPage.mapValues { it.value.toList() },
        redactions = redactionsByPage.mapValues { it.value.toList() }
    )

    private fun restoreSnapshot(snapshot: HistorySnapshot) {
        annotationsByPage.clear()
        annotationsByPage.putAll(snapshot.annotations)
        contentOpsByPage.clear()
        contentOpsByPage.putAll(snapshot.contentOps)
        redactionsByPage.clear()
        redactionsByPage.putAll(snapshot.redactions)
    }

    private companion object {
        const val MAX_HISTORY = 50
        const val MAX_INSPECTED_PAGES_CACHE = 8
    }
}
