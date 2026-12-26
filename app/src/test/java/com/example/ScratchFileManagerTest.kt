package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CancellationException

class ScratchFileManagerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val cacheDir: File
        get() = temporaryFolder.newFolder("cache")

    @Test
    fun successfulArtifactLivesUntilClosedThenIsRemoved() {
        val cache = cacheDir
        val artifact = ScratchFileManager.createArtifact(cache, "result_", ".pdf") { _, file ->
            file.writeText("processed result")
        }

        assertTrue(artifact.file.exists())
        assertEquals("processed result", artifact.openInputStream().bufferedReader().use { it.readText() })
        val operationDirectory = requireNotNull(artifact.file.parentFile)

        artifact.close()

        assertFalse(artifact.file.exists())
        assertFalse(operationDirectory.exists())
    }

    @Test
    fun createArtifactOwnsItsOutputStreamAndReturnsTheWrittenFile() {
        val cache = cacheDir
        val artifact = ScratchFileManager.createArtifact(cache, "streamed_", ".docx") { output ->
            output.write("OpenXML".toByteArray())
        }

        assertEquals("OpenXML", artifact.openInputStream().bufferedReader().use { it.readText() })
        artifact.close()
        assertScratchRootEmpty(cache)
    }

    @Test
    fun operationFilesAreRemovedAfterSuccessfulWork() {
        val cache = cacheDir
        lateinit var temporaryFile: File

        ScratchFileManager.beginOperation(cache).use { operation ->
            temporaryFile = operation.createTempFile("intermediate_", ".bin")
            operation.openOutputStream(temporaryFile).use { it.write(byteArrayOf(1, 2, 3)) }
            assertTrue(temporaryFile.exists())
        }

        assertFalse(temporaryFile.exists())
    }

    @Test
    fun writerFailureRemovesAllOperationFiles() {
        val cache = cacheDir

        assertThrows(IllegalStateException::class.java) {
            ScratchFileManager.createArtifact(cache, "failed_", ".pdf") { _, file ->
                file.writeText("partial result")
                throw IllegalStateException("processing failed")
            }
        }

        assertScratchRootEmpty(cache)
    }

    @Test
    fun cancellationRemovesAllOperationFiles() {
        val cache = cacheDir

        assertThrows(CancellationException::class.java) {
            ScratchFileManager.createArtifact(cache, "cancelled_", ".pdf") { _, file ->
                file.writeText("partial result")
                throw CancellationException("cancelled")
            }
        }

        assertScratchRootEmpty(cache)
    }

    @Test
    fun startupCleanupRemovesAbandonedOperationDirectories() {
        val cache = cacheDir
        val abandoned = File(File(cache, "flipp_scratch_v1"), "operation-${UUID.randomUUID()}")
        assertTrue(abandoned.mkdirs())
        val abandonedFile = File(abandoned, "partial_123.tmp").apply { writeText("abandoned") }

        ScratchFileManager.clearStaleScratchFiles(cache)

        assertFalse(abandonedFile.exists())
        assertFalse(abandoned.exists())
    }

    @Test
    fun cleanupPreservesFilesOwnedByARecentActiveOperation() {
        val cache = cacheDir
        val operation = ScratchFileManager.beginOperation(cache)
        val file = operation.createTempFile("active_", ".pdf").apply { writeText("active") }

        ScratchFileManager.clearStaleScratchFiles(cache)

        assertTrue(file.exists())
        assertEquals("active", file.readText())
        operation.close()
        assertFalse(file.exists())
    }

    @Test
    fun concurrentOperationsDoNotDeleteEachOthersFiles() {
        val cache = cacheDir
        val first = ScratchFileManager.beginOperation(cache)
        val second = ScratchFileManager.beginOperation(cache)
        val firstFile = first.createTempFile("result_", ".pdf").apply { writeText("one") }
        val secondFile = second.createTempFile("result_", ".pdf").apply { writeText("two") }

        assertNotEquals(firstFile.parentFile, secondFile.parentFile)
        first.close()
        ScratchFileManager.clearStaleScratchFiles(cache)

        assertFalse(firstFile.exists())
        assertTrue(secondFile.exists())
        assertEquals("two", secondFile.readText())
        second.close()
    }

    @Test
    fun sourceAndExportFilesRemainUntouched() {
        val cache = cacheDir
        val source = File(cache, "picked-original.pdf").apply { writeText("original") }
        val exportDirectory = temporaryFolder.newFolder("user-export")
        val exported = File(exportDirectory, "saved.pdf")
        val artifact = ScratchFileManager.createArtifact(cache, "result_", ".pdf") { _, file ->
            file.writeText("export me")
        }

        artifact.openInputStream().use { input -> exported.outputStream().use(input::copyTo) }
        artifact.close()
        ScratchFileManager.clearStaleScratchFiles(cache)

        assertEquals("original", source.readText())
        assertEquals("export me", exported.readText())
    }

    @Test
    fun unknownFilesAndDirectoriesInCacheAreNotDeleted() {
        val cache = cacheDir
        val unknownFile = File(cache, "unrelated-cache-entry.bin").apply { writeText("keep") }
        val unknownNestedDirectory = File(cache, "another-feature").apply { mkdirs() }
        val unknownNestedFile = File(unknownNestedDirectory, "keep.txt").apply { writeText("keep nested") }
        val unknownScratchDirectory = File(cache, "flipp_scratch_v1").apply { mkdirs() }
        val unknownScratchRootFile = File(unknownScratchDirectory, "unknown-entry.bin").apply {
            writeText("keep scratch root entry")
        }

        ScratchFileManager.clearStaleScratchFiles(cache)

        assertEquals("keep", unknownFile.readText())
        assertEquals("keep nested", unknownNestedFile.readText())
        assertEquals("keep scratch root entry", unknownScratchRootFile.readText())
    }

    @Test
    fun traversalAttemptsCannotCreateOrReadOutsideTheOperation() {
        val cache = cacheDir
        val source = File(cache, "source.pdf").apply { writeText("do not read or delete") }
        val operation = ScratchFileManager.beginOperation(cache)

        assertThrows(IllegalArgumentException::class.java) {
            operation.createSubdirectory("../escaped")
        }
        assertThrows(IllegalArgumentException::class.java) {
            operation.openInputStream(source)
        }

        operation.close()
        assertEquals("do not read or delete", source.readText())
    }

    @Test
    fun nestedScratchDirectoriesAreRemovedSafely() {
        val cache = cacheDir
        val operation = ScratchFileManager.beginOperation(cache)
        val nested = operation.createSubdirectory("nested/inner")
        val file = File(nested, "intermediate.dat").apply { writeText("temporary") }

        operation.close()

        assertFalse(file.exists())
        assertFalse(operation.directory.exists())
    }

    @Test
    fun cleanupIsIdempotentAndHandlesAlreadyMissingFiles() {
        val cache = cacheDir
        val operation = ScratchFileManager.beginOperation(cache)
        val file = operation.createTempFile("missing_", ".tmp")
        assertTrue(file.delete())

        operation.close()
        operation.close()
        ScratchFileManager.clearStaleScratchFiles(cache)
        ScratchFileManager.clearStaleScratchFiles(cache)

        assertFalse(file.exists())
        assertScratchRootEmpty(cache)
    }

    @Test
    fun closingAnArtifactDoesNotDeleteItsFileWhileAReadStreamIsOpen() {
        val cache = cacheDir
        val artifact = ScratchFileManager.createArtifact(cache, "leased_", ".txt") { _, file ->
            file.writeText("read lease")
        }
        val input = artifact.openInputStream()

        artifact.close()

        assertTrue(artifact.file.exists())
        assertEquals("read lease", input.bufferedReader().use { it.readText() })
        assertFalse(artifact.file.exists())
    }

    @Test
    fun cleanupRemovesOnlyVerifiedLegacyScratchNames() {
        val cache = cacheDir
        val legacyNames = listOf(
            "converted_zip_old.zip",
            "combined_pdf_old.pdf",
            "merged_pdf_old.pdf",
            "split_old.pdf",
            "protected_pdf_old.pdf",
            "numbered_old.pdf",
            "watermarked_old.jpg",
            "text_generated_old.pdf",
            "text_gen_old.pdf",
            "converted_images_old.zip",
            "unlocked_old.pdf",
            "signed_old.pdf",
            "page-001.png",
            "page-012.jpg",
            "compressed_document.pdf",
            "pruned_document.pdf",
            "edited_document.pdf",
            "reordered_document.pdf",
            "converted_document.docx",
            "text_generated.pdf"
        )
        legacyNames.forEach { File(cache, it).writeText("legacy") }

        ScratchFileManager.clearStaleScratchFiles(cache)

        legacyNames.forEach { assertFalse("Expected legacy scratch file $it to be removed", File(cache, it).exists()) }
    }

    @Test
    fun cleanupUnlinksScratchSymlinksWithoutFollowingTheirTargets() {
        val cache = cacheDir
        val externalDirectory = temporaryFolder.newFolder("external-target")
        val target = File(externalDirectory, "keep.txt").apply { writeText("outside scratch") }
        val root = File(cache, ScratchFileManager.SCRATCH_ROOT_NAME).apply { mkdirs() }
        val abandonedOperation = File(root, "operation-${UUID.randomUUID()}").apply { mkdirs() }
        val operationLink = File(abandonedOperation, "outside-link")
        val legacyLink = File(cache, "converted_zip_link.zip")

        try {
            Files.createSymbolicLink(operationLink.toPath(), target.toPath())
            Files.createSymbolicLink(legacyLink.toPath(), target.toPath())
        } catch (exception: Exception) {
            assumeNoException("Symbolic links are unavailable on this test host", exception)
        }

        ScratchFileManager.clearStaleScratchFiles(cache)

        assertFalse(Files.exists(operationLink.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        assertFalse(Files.exists(legacyLink.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        assertTrue(target.exists())
        assertEquals("outside scratch", target.readText())
    }

    @Test
    fun calculateScratchBytesSumsNestedScratchArtifactsAndIgnoresSymlinks() {
        val cache = cacheDir
        val nestedDir = File(File(cache, ScratchFileManager.SCRATCH_ROOT_NAME), "operation-abc").apply { mkdirs() }
        File(nestedDir, "draft.pdf").writeBytes(ByteArray(1234))
        File(cache, "top.tmp").writeBytes(ByteArray(266))

        val externalDir = temporaryFolder.newFolder("external-bytes")
        val externalFile = File(externalDir, "huge.bin").apply { writeBytes(ByteArray(5000)) }
        val symlink = File(nestedDir, "external-link.bin")
        try {
            Files.createSymbolicLink(symlink.toPath(), externalFile.toPath())
        } catch (_: Exception) {
        }

        assertEquals(1500L, com.example.screens.calculateScratchBytes(cache))
    }

    private fun assertScratchRootEmpty(cache: File) {
        val scratchRoot = File(cache, "flipp_scratch_v1")
        assertTrue(!scratchRoot.exists() || scratchRoot.listFiles().isNullOrEmpty())
    }
}
