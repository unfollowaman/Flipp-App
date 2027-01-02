package com.example

import android.content.Context
import android.net.Uri
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID

/** Owns document scratch data in a private root separate from the rest of cacheDir. */
object ScratchFileManager {
    const val SCRATCH_ROOT_NAME = "flipp_scratch_v1"

    private val registryLock = Any()
    private val activeOperationPaths = mutableSetOf<String>()
    private val operationDirectoryPattern = Regex("operation-[0-9a-fA-F-]{36}")
    private val validFilePrefix = Regex("[A-Za-z0-9_-]{3,48}")
    private val validFileSuffix = Regex("\\.[A-Za-z0-9]{1,12}")
    private val validDirectorySegment = Regex("[A-Za-z0-9_-]{1,64}")

    /** Exact names and patterns created by prior Flipp versions in cacheDir itself. */
    private val legacyScratchNamePatterns = listOf(
        Regex("converted_zip_[A-Za-z0-9_-]+\\.zip"),
        Regex("converted_images_[A-Za-z0-9_-]+\\.zip"),
        Regex("combined_pdf_[A-Za-z0-9_-]+\\.pdf"),
        Regex("merged_pdf_[A-Za-z0-9_-]+\\.pdf"),
        Regex("split_[A-Za-z0-9_-]+\\.pdf"),
        Regex("protected_pdf_[A-Za-z0-9_-]+\\.pdf"),
        Regex("numbered_[A-Za-z0-9_-]+\\.pdf"),
        Regex("watermarked_[A-Za-z0-9_-]+\\.jpg"),
        Regex("text_generated_[A-Za-z0-9_-]+\\.pdf"),
        Regex("text_gen_[A-Za-z0-9_-]+\\.pdf"),
        Regex("unlocked_[A-Za-z0-9_-]+\\.pdf"),
        Regex("signed_[A-Za-z0-9_-]+\\.pdf"),
        Regex("page-[0-9]{3,}\\.(png|jpg)"),
        Regex("compressed_document\\.pdf"),
        Regex("pruned_document\\.pdf"),
        Regex("edited_document\\.pdf"),
        Regex("reordered_document\\.pdf"),
        Regex("converted_document\\.docx"),
        Regex("text_generated\\.pdf")
    )

    /** Starts one independently owned processing operation under [subdirName]. */
    fun beginOperation(
        cacheDir: File,
        subdirName: String = SCRATCH_ROOT_NAME
    ): ScratchOperation = synchronized(registryLock) {
        require(isValidDirectorySegment(subdirName)) { "Scratch subdirectory name must be safe" }
        val canonicalCacheDir = requireCacheDirectory(cacheDir)
        val root = ensureScratchRoot(canonicalCacheDir, subdirName)
        val operationDirectory = File(root, "operation-${UUID.randomUUID()}")
        if (!operationDirectory.mkdir()) {
            throw IOException("Unable to create temporary operation directory")
        }

        val canonicalOperationDirectory = operationDirectory.canonicalFile
        if (Files.isSymbolicLink(operationDirectory.toPath()) ||
            canonicalOperationDirectory.parentFile != root.canonicalFile
        ) {
            operationDirectory.delete()
            throw IOException("Temporary operation directory is outside the Flipp scratch root")
        }

        activeOperationPaths.add(canonicalOperationDirectory.path)
        ScratchOperation(canonicalOperationDirectory, root.canonicalFile)
    }

    /**
     * Creates one result file. The returned artifact owns the file until closed; a failed or
     * cancelled writer always closes its operation and removes partial output.
     */
    fun createArtifact(
        cacheDir: File,
        prefix: String,
        suffix: String,
        writer: (ScratchOperation, File) -> Unit
    ): ScratchArtifact {
        val operation = beginOperation(cacheDir)
        try {
            val file = operation.createTempFile(prefix, suffix)
            writer(operation, file)
            if (!file.isFile || file.length() <= 0L) {
                throw IOException("Temporary result was not created or is empty")
            }
            return operation.retain(file)
        } finally {
            operation.close()
        }
    }

    /** Convenience overload that keeps a screen from managing a raw file output stream. */
    fun createArtifact(
        cacheDir: File,
        prefix: String,
        suffix: String,
        writer: (OutputStream) -> Unit
    ): ScratchArtifact = createArtifact(cacheDir, prefix, suffix) { operation, file ->
        operation.openOutputStream(file).use(writer)
    }

    /**
     * Removes abandoned operation directories and verified legacy names only. Active operations
     * in this process and unrelated files anywhere else in cacheDir are preserved.
     */
    fun clearStaleScratchFiles(cacheDir: File) {
        try {
            val canonicalCacheDir = requireCacheDirectory(cacheDir)
            cleanLegacyFiles(canonicalCacheDir)

            synchronized(registryLock) {
                for (subdirName in listOf(SCRATCH_ROOT_NAME, LEGACY_PILOT_SCRATCH_SUBDIR)) {
                    val root = File(canonicalCacheDir, subdirName)
                    if (!root.exists() || Files.isSymbolicLink(root.toPath()) || !root.isDirectory) continue

                    val canonicalRoot = root.canonicalFile
                    if (canonicalRoot.parentFile != canonicalCacheDir) continue

                    root.listFiles()?.forEach { candidate ->
                        if (!operationDirectoryPattern.matches(candidate.name)) return@forEach

                        if (Files.isSymbolicLink(candidate.toPath())) {
                            candidate.delete()
                            return@forEach
                        }

                        if (!candidate.isDirectory) return@forEach
                        val canonicalOperationDirectory = candidate.canonicalFile
                        if (canonicalOperationDirectory.parentFile != canonicalRoot) return@forEach
                        if (canonicalOperationDirectory.path in activeOperationPaths) return@forEach

                        deleteOwnedTree(canonicalOperationDirectory, canonicalOperationDirectory)
                    }
                }
            }
        } catch (e: Exception) {
            AppLogger.e("ScratchFileManager", "Unable to clean app-private temporary files", e)
        }
    }

    internal fun deleteOperationDirectory(directory: File, scratchRoot: File) {
        synchronized(registryLock) {
            try {
                val canonicalDirectory = directory.canonicalFile
                val canonicalRoot = scratchRoot.canonicalFile
                if (operationDirectoryPattern.matches(directory.name) &&
                    canonicalDirectory.parentFile == canonicalRoot &&
                    !Files.isSymbolicLink(directory.toPath())
                ) {
                    deleteOwnedTree(canonicalDirectory, canonicalDirectory)
                }
            } catch (e: Exception) {
                AppLogger.e("ScratchFileManager", "Unable to remove an app-private temporary operation", e)
            } finally {
                activeOperationPaths.remove(directory.canonicalPath)
            }
        }
    }

    internal fun validateChildPath(directory: File, file: File): File {
        val canonicalDirectory = directory.canonicalFile
        val canonicalFile = file.canonicalFile
        require(canonicalFile != canonicalDirectory && isWithin(canonicalFile, canonicalDirectory)) {
            "Temporary file path is outside its owning operation"
        }
        return canonicalFile
    }

    private fun requireCacheDirectory(cacheDir: File): File {
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            throw IOException("Unable to access app-private cache directory")
        }
        if (!cacheDir.isDirectory) throw IOException("App-private cache path is not a directory")
        return cacheDir.canonicalFile
    }

    private const val LEGACY_PILOT_SCRATCH_SUBDIR = "pdfbox_pilot"

    private fun ensureScratchRoot(cacheDir: File, subdirName: String): File {
        val root = File(cacheDir, subdirName)
        if (Files.isSymbolicLink(root.toPath())) {
            throw IOException("Flipp scratch root cannot be a symbolic link")
        }
        if (!root.exists() && !root.mkdir()) {
            throw IOException("Unable to create Flipp scratch root")
        }
        if (!root.isDirectory || root.canonicalFile.parentFile != cacheDir) {
            throw IOException("Flipp scratch root is not contained in app-private cache")
        }
        return root.canonicalFile
    }

    private fun cleanLegacyFiles(cacheDir: File) {
        cacheDir.listFiles()?.forEach { candidate ->
            if (legacyScratchNamePatterns.none { it.matches(candidate.name) }) return@forEach
            if (candidate.parentFile?.canonicalFile != cacheDir) return@forEach
            if (Files.isSymbolicLink(candidate.toPath())) {
                // A matching symlink is unlinked, never traversed.
                candidate.delete()
            } else if (candidate.isFile) {
                candidate.delete()
            }
        }
    }

    private fun deleteOwnedTree(candidate: File, operationRoot: File): Boolean {
        if (!candidate.exists()) return true
        if (Files.isSymbolicLink(candidate.toPath())) return candidate.delete()

        val canonicalCandidate = candidate.canonicalFile
        val canonicalOperationRoot = operationRoot.canonicalFile
        if (!isWithin(canonicalCandidate, canonicalOperationRoot)) return false

        if (candidate.isDirectory) {
            val children = candidate.listFiles() ?: return false
            for (child in children) {
                if (!deleteOwnedTree(child, canonicalOperationRoot)) return false
            }
        }
        return !candidate.exists() || candidate.delete()
    }

    private fun isWithin(candidate: File, parent: File): Boolean {
        var current: File? = candidate.canonicalFile
        val canonicalParent = parent.canonicalFile
        while (current != null) {
            if (current == canonicalParent) return true
            current = current.parentFile
        }
        return false
    }

    internal fun isValidFileNamePart(prefix: String, suffix: String): Boolean =
        validFilePrefix.matches(prefix) && validFileSuffix.matches(suffix)

    internal fun isValidDirectorySegment(segment: String): Boolean =
        validDirectorySegment.matches(segment)
}

class ScratchOperation internal constructor(
    val directory: File,
    private val scratchRoot: File
) : Closeable {
    private val lock = Any()
    private var ownerClosed = false
    private var cleanupComplete = false
    private var retainedArtifactCount = 0
    private var openStreamCount = 0

    fun createTempFile(prefix: String, suffix: String): File = synchronized(lock) {
        check(!ownerClosed && !cleanupComplete) { "Temporary operation is closed" }
        require(ScratchFileManager.isValidFileNamePart(prefix, suffix)) {
            "Temporary file name must use a safe prefix and extension"
        }
        val file = File.createTempFile(prefix, suffix, directory)
        ScratchFileManager.validateChildPath(directory, file)
    }

    fun createSubdirectory(relativePath: String): File = synchronized(lock) {
        check(!ownerClosed && !cleanupComplete) { "Temporary operation is closed" }
        require(relativePath.isNotBlank()) { "Temporary directory path is empty" }
        val segments = relativePath.split('/', '\\')
        require(segments.all(ScratchFileManager::isValidDirectorySegment)) {
            "Temporary directory path contains an unsafe segment"
        }

        val subdirectory = File(directory, relativePath)
        ScratchFileManager.validateChildPath(directory, subdirectory)
        if (!subdirectory.exists() && !subdirectory.mkdirs()) {
            throw IOException("Unable to create temporary subdirectory")
        }
        if (!subdirectory.isDirectory) throw IOException("Temporary path is not a directory")
        ScratchFileManager.validateChildPath(directory, subdirectory)
    }

    fun openInputStream(file: File): InputStream = synchronized(lock) {
        check(!ownerClosed && !cleanupComplete) { "Temporary operation is closed" }
        openTrackedInputStream(ScratchFileManager.validateChildPath(directory, file))
    }

    fun openOutputStream(file: File): OutputStream = synchronized(lock) {
        check(!ownerClosed && !cleanupComplete) { "Temporary operation is closed" }
        openTrackedOutputStream(ScratchFileManager.validateChildPath(directory, file))
    }

    fun retain(file: File): ScratchArtifact = synchronized(lock) {
        check(!ownerClosed && !cleanupComplete) { "Temporary operation is closed" }
        val canonicalFile = ScratchFileManager.validateChildPath(directory, file)
        require(canonicalFile.isFile) { "Only an existing temporary file can be retained" }
        retainedArtifactCount += 1
        ScratchArtifact(this, canonicalFile)
    }

    override fun close() {
        synchronized(lock) {
            ownerClosed = true
            cleanupIfUnowned()
        }
    }

    internal fun openArtifactInputStream(artifact: ScratchArtifact): InputStream = synchronized(lock) {
        check(!artifact.isClosed) { "Temporary result has been closed" }
        check(!cleanupComplete) { "Temporary operation has been cleaned" }
        openTrackedInputStream(ScratchFileManager.validateChildPath(directory, artifact.file))
    }

    internal fun releaseArtifact(artifact: ScratchArtifact) {
        synchronized(lock) {
            if (artifact.isClosed) return
            artifact.isClosed = true
            retainedArtifactCount -= 1
            cleanupIfUnowned()
        }
    }

    internal fun artifactLength(artifact: ScratchArtifact): Long = synchronized(lock) {
        check(!artifact.isClosed) { "Temporary result has been closed" }
        ScratchFileManager.validateChildPath(directory, artifact.file).length()
    }

    private fun openTrackedInputStream(file: File): InputStream {
        val input = FileInputStream(file)
        openStreamCount += 1
        return object : FilterInputStream(input) {
            private var streamClosed = false

            override fun close() {
                synchronized(lock) {
                    if (streamClosed) return
                    streamClosed = true
                }
                try {
                    super.close()
                } finally {
                    releaseStream()
                }
            }
        }
    }

    private fun openTrackedOutputStream(file: File): OutputStream {
        val output = FileOutputStream(file)
        openStreamCount += 1
        return object : FilterOutputStream(output) {
            private var streamClosed = false

            override fun close() {
                synchronized(lock) {
                    if (streamClosed) return
                    streamClosed = true
                }
                try {
                    super.close()
                } finally {
                    releaseStream()
                }
            }
        }
    }

    private fun releaseStream() {
        synchronized(lock) {
            openStreamCount -= 1
            cleanupIfUnowned()
        }
    }

    private fun cleanupIfUnowned() {
        if (!ownerClosed || retainedArtifactCount > 0 || openStreamCount > 0 || cleanupComplete) return
        cleanupComplete = true
        ScratchFileManager.deleteOperationDirectory(directory, scratchRoot)
    }
}

class ScratchArtifact internal constructor(
    private val operation: ScratchOperation,
    val file: File
) : Closeable {
    internal var isClosed: Boolean = false

    fun openInputStream(): InputStream = operation.openArtifactInputStream(this)

    /** File-like convenience for existing export code; the returned stream holds a cleanup lease. */
    fun inputStream(): InputStream = openInputStream()

    fun copyTo(outputStream: OutputStream): Long = openInputStream().use { it.copyTo(outputStream) }

    /** Copies a result to the SAF destination selected by the user without retaining that output. */
    fun copyTo(context: Context, destination: Uri) {
        if (isClosed || !file.isFile || file.length() <= 0L) {
            throw IOException("Processed file is missing or empty")
        }
        val output = context.contentResolver.openOutputStream(destination)
            ?: throw IOException("Unable to open the selected export destination")
        output.use { stream ->
            val copied = copyTo(stream)
            stream.flush()
            if (copied <= 0L) {
                throw IOException("No data was written to the selected export destination")
            }
        }
    }

    fun length(): Long = operation.artifactLength(this)

    override fun close() = operation.releaseArtifact(this)
}
