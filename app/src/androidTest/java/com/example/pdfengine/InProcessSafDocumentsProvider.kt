package com.example.pdfengine

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * In-process SAF-compatible [ContentProvider] test double for Android instrumentation runs.
 *
 * Simulates [DocumentsContract.Document] metadata columns, persisted-grant state, revoked grants,
 * missing sources, broken-pipe provider I/O failures, read-only destinations, writable
 * destinations, and duplicate display names across distinct document URIs without adding broad
 * storage permissions or external exported providers.
 */
class InProcessSafDocumentsProvider : ContentProvider() {

    data class Entry(
        val documentId: String,
        val displayName: String,
        val mimeType: String,
        val file: File?,
        val flags: Int = 0,
        var readGranted: Boolean = true,
        var writeGranted: Boolean = false,
        var persistable: Boolean = true,
        var simulateIoErrorOnRead: Boolean = false,
        var simulateSlowPipeForCancel: Boolean = false,
        var deleted: Boolean = false,
        val onFirstBytesFlushed: Runnable? = null
    )

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = entries[extractDocId(uri)]?.mimeType ?: "application/pdf"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val docId = extractDocId(uri) ?: return null
        val entry = entries[docId] ?: return null
        if (entry.deleted) throw FileNotFoundException("Deleted document: $docId")
        val cols = projection ?: arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_FLAGS,
            DocumentsContract.Document.COLUMN_SIZE
        )
        return MatrixCursor(cols, 1).apply {
            newRow().apply {
                for (col in cols) {
                    when (col) {
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID -> add(entry.documentId)
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME -> add(entry.displayName)
                        DocumentsContract.Document.COLUMN_MIME_TYPE -> add(entry.mimeType)
                        DocumentsContract.Document.COLUMN_FLAGS -> add(entry.flags)
                        DocumentsContract.Document.COLUMN_SIZE -> add(entry.file?.length() ?: 0L)
                        else -> add(null)
                    }
                }
            }
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = openFile(uri, mode, null)

    override fun openFile(
        uri: Uri,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor? {
        val docId = extractDocId(uri) ?: throw FileNotFoundException("Invalid SAF URI: $uri")
        val entry = entries[docId] ?: throw FileNotFoundException("Unknown SAF document: $docId")
        if (entry.deleted) {
            throw FileNotFoundException("SAF document deleted: $docId")
        }
        val wantsWrite = mode.contains('w') || mode.contains('t') || mode.contains('a')
        if (wantsWrite && !entry.writeGranted) {
            throw SecurityException("Permission Denial: destination document is read-only ($docId)")
        }
        if (!wantsWrite && !entry.readGranted) {
            throw SecurityException("Permission Denial: reading provider revoked ($docId)")
        }
        if (signal?.isCanceled == true) {
            throw android.os.OperationCanceledException("SAF read canceled via CancellationSignal")
        }
        openCount.incrementAndGet()

        if (!wantsWrite && entry.simulateIoErrorOnRead) {
            val pipe = ParcelFileDescriptor.createPipe()
            val writeEnd = pipe[1]
            // Write partial PDF header then close writer immediately to trigger broken-pipe EOF
            val writerThread = Thread({
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                        out.write("%PDF-1.7\n%BROKEN_PIPE".toByteArray())
                        out.flush()
                    }
                } catch (_: IOException) {
                }
            }, "saf-broken-pipe-$docId")
            activePipeThreads.add(writerThread)
            writerThread.start()
            return pipe[0]
        }

        if (!wantsWrite && entry.simulateSlowPipeForCancel) {
            val pipe = ParcelFileDescriptor.createPipe()
            val writeEnd = pipe[1]
            val writerThread = Thread({
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                        out.write("%PDF-1.7\n".toByteArray())
                        out.flush()
                        entry.onFirstBytesFlushed?.run()
                        try {
                            Thread.sleep(5_000L)
                        } catch (_: InterruptedException) {
                        }
                    }
                } catch (_: IOException) {
                }
            }, "saf-cancel-pipe-$docId")
            activePipeThreads.add(writerThread)
            writerThread.start()
            return pipe[0]
        }

        val target = entry.file ?: throw FileNotFoundException("No backing file for $docId")
        val pfdMode = if (wantsWrite) {
            ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        } else {
            ParcelFileDescriptor.MODE_READ_ONLY
        }
        return ParcelFileDescriptor.open(target, pfdMode)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY = "com.aistudio.flipp.zkxqpv.test.safprovider"

        val entries = ConcurrentHashMap<String, Entry>()
        val persistedDocumentIds = ConcurrentHashMap.newKeySet<String>()
        val activePipeThreads = java.util.concurrent.CopyOnWriteArrayList<Thread>()
        val openCount = AtomicInteger(0)

        fun buildUri(documentId: String): Uri = DocumentsContract.buildDocumentUri(AUTHORITY, documentId)

        fun register(entry: Entry): Uri {
            entries[entry.documentId] = entry
            if (entry.persistable && entry.readGranted) {
                persistedDocumentIds.add(entry.documentId)
            }
            return buildUri(entry.documentId)
        }

        fun revokeRead(documentId: String) {
            entries[documentId]?.readGranted = false
            persistedDocumentIds.remove(documentId)
        }

        fun isPersisted(documentId: String): Boolean = persistedDocumentIds.contains(documentId)

        fun clearAll() {
            for (t in activePipeThreads) {
                t.interrupt()
                try {
                    t.join(1_000L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            activePipeThreads.clear()
            entries.clear()
            persistedDocumentIds.clear()
            openCount.set(0)
        }

        private fun extractDocId(uri: Uri): String? {
            if (uri.authority != AUTHORITY) return null
            val segments = uri.pathSegments
            return if (segments.size >= 2 && segments[0] == "document") {
                segments[1]
            } else {
                uri.lastPathSegment
            }
        }
    }
}
