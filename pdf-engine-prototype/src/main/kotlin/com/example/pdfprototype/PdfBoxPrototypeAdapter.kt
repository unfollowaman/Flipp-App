package com.example.pdfprototype

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Isolated prototype adapter wrapping `com.tom-roush:pdfbox-android:2.0.27.0` (Apache-2.0)
 * with temp-file-backed scratch paging ([MemoryUsageSetting.setupTempFileOnly]) and zero
 * global `Security.removeProvider("BC")` mutation.
 */
class PdfBoxPrototypeAdapter(
    context: Context,
    private val scratchRoot: File
) : PdfEngineAdapter {

    override val engineId: PdfEngineId = PdfEngineId.PDFBOX_ANDROID

    override val capabilities: Map<PdfOperation, CapabilitySupport> = mapOf(
        PdfOperation.INSPECT to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.RENDER_PAGE to CapabilitySupport.PARTIALLY_SUPPORTED, // Slower pure-Java renderer; prefer Android PdfRenderer
        PdfOperation.EXTRACT_TEXT to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.MERGE to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.SPLIT to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.DELETE_PAGES to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.REORDER_PAGES to CapabilitySupport.FULLY_SUPPORTED,
        PdfOperation.PROTECT_AES256 to CapabilitySupport.FULLY_SUPPORTED, // ISO 32000-2 AES-256 R=6
        PdfOperation.UNLOCK to CapabilitySupport.FULLY_SUPPORTED,         // Reads both R=5 and R=6
        PdfOperation.COMPRESS_LOSSLESS to CapabilitySupport.PARTIALLY_SUPPORTED // No PDF 1.5 ObjStm/XRefStm write in 2.0.x
    )

    private val appContext = context.applicationContext

    @Volatile
    private var initialized = false

    private fun ensureInitialized() {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    PDFBoxResourceLoader.init(appContext)
                    initialized = true
                }
            }
        }
    }

    private fun createTempUsage(): Pair<File, MemoryUsageSetting> {
        val dir = File(scratchRoot, "pdfbox_proto_${UUID.randomUUID()}")
        dir.mkdirs()
        return dir to MemoryUsageSetting.setupTempFileOnly().setTempDir(dir)
    }

    private fun loadDocument(
        input: PdfInput,
        password: PasswordCredential?,
        usage: MemoryUsageSetting
    ): PdfEngineResult<PDDocument> {
        ensureInitialized()
        val file = input.requireExistingFile()
            ?: return PdfEngineResult.InvalidDocument(engineId, "Input file is missing or empty.")

        return try {
            val doc = if (password != null) {
                password.useChars { pwChars ->
                    PDDocument.load(file, String(pwChars), usage)
                }
            } else {
                PDDocument.load(file, usage)
            }
            PdfEngineResult.Success(doc)
        } catch (_: InvalidPasswordException) {
            if (password == null) {
                PdfEngineResult.EncryptedInputRequired(engineId, "PDF requires a password.")
            } else {
                PdfEngineResult.WrongPassword(engineId)
            }
        } catch (e: IOException) {
            PdfEngineResult.InvalidDocument(engineId, "PDFBox load failed: ${e.javaClass.simpleName}")
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PDFBox error: ${e.javaClass.simpleName}")
        }
    }

    override fun inspect(
        input: PdfInput,
        password: PasswordCredential?
    ): PdfEngineResult<PdfDocumentMetadata> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, password, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { doc ->
                val enc = doc.encryption
                val info = doc.documentInformation
                val pages = (0 until doc.numberOfPages).map { idx ->
                    val page = doc.getPage(idx)
                    val media = page.mediaBox
                    val crop = page.cropBox ?: media
                    PdfPageInfo(
                        zeroBasedIndex = idx,
                        mediaWidthPt = media.width,
                        mediaHeightPt = media.height,
                        cropWidthPt = crop.width,
                        cropHeightPt = crop.height,
                        rotationDegrees = page.rotation
                    )
                }
                PdfEngineResult.Success(
                    PdfDocumentMetadata(
                        engineId = engineId,
                        pageCount = doc.numberOfPages,
                        pdfVersion = doc.version.toString(),
                        isEncrypted = doc.isEncrypted,
                        encryptionRevision = enc?.revision,
                        encryptionVersion = enc?.version,
                        title = info?.title,
                        producer = info?.producer,
                        pages = pages
                    )
                )
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun renderPage(
        input: PdfInput,
        pageIndex: Int,
        maxEdgePx: Int,
        password: PasswordCredential?
    ): PdfEngineResult<Bitmap> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, password, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) {
                    return PdfEngineResult.InvalidDocument(
                        engineId,
                        "Page index $pageIndex out of bounds (0 until ${doc.numberOfPages})."
                    )
                }
                val page = doc.getPage(pageIndex)
                val crop = page.cropBox ?: page.mediaBox
                val longestPt = maxOf(crop.width, crop.height).coerceAtLeast(1f)
                val scale = (maxEdgePx.coerceIn(64, 4096) / longestPt).coerceIn(0.1f, 4f)
                val renderer = PDFRenderer(doc)
                val bitmap = renderer.renderImage(pageIndex, scale, ImageType.ARGB)
                PdfEngineResult.Success(bitmap)
            }
        } catch (e: Exception) {
            PdfEngineResult.InvalidDocument(engineId, "PDFBox render failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun extractText(
        input: PdfInput,
        password: PasswordCredential?
    ): PdfEngineResult<String> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, password, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { doc ->
                val stripper = PDFTextStripper()
                PdfEngineResult.Success(stripper.getText(doc).trim())
            }
        } catch (e: Exception) {
            PdfEngineResult.InvalidDocument(engineId, "PDFBox extract failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun merge(inputs: List<PdfInput>, output: PdfOutputSink): PdfEngineResult<Long> {
        if (inputs.isEmpty()) {
            return PdfEngineResult.InvalidDocument(engineId, "No inputs provided for merge.")
        }
        ensureInitialized()
        val (tempDir, usage) = createTempUsage()
        return try {
            val merger = PDFMergerUtility()
            for (inp in inputs) {
                val f = inp.requireExistingFile()
                    ?: return PdfEngineResult.InvalidDocument(engineId, "Merge input missing or empty.")
                merger.addSource(f)
            }
            val counter = CountingOutputStream(output.openOutputStream().buffered())
            counter.use { out ->
                merger.destinationStream = out
                merger.mergeDocuments(usage)
                out.flush()
            }
            PdfEngineResult.Success(counter.count)
        } catch (_: InvalidPasswordException) {
            PdfEngineResult.EncryptedInputRequired(engineId, "One or more PDFs are password-protected.")
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PDFBox merge failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun split(
        input: PdfInput,
        startPageOneBased: Int,
        endPageOneBased: Int,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, null, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { src ->
                if (startPageOneBased < 1 || endPageOneBased > src.numberOfPages || startPageOneBased > endPageOneBased) {
                    return PdfEngineResult.InvalidDocument(engineId, "Invalid split range $startPageOneBased..$endPageOneBased.")
                }
                PDDocument(usage).use { dst ->
                    for (p in startPageOneBased..endPageOneBased) {
                        dst.importPage(src.getPage(p - 1))
                    }
                    val counter = CountingOutputStream(output.openOutputStream().buffered())
                    counter.use { out ->
                        dst.save(out)
                        out.flush()
                    }
                    PdfEngineResult.Success(counter.count)
                }
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PDFBox split failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun deletePages(
        input: PdfInput,
        pagesToDeleteOneBased: Set<Int>,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, null, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { doc ->
                val keepIndices = (0 until doc.numberOfPages).filter { (it + 1) !in pagesToDeleteOneBased }
                if (keepIndices.isEmpty()) {
                    return PdfEngineResult.InvalidDocument(engineId, "Cannot delete all pages.")
                }
                pagesToDeleteOneBased
                    .filter { it in 1..doc.numberOfPages }
                    .sortedDescending()
                    .forEach { oneBased -> doc.removePage(oneBased - 1) }

                val counter = CountingOutputStream(output.openOutputStream().buffered())
                counter.use { out ->
                    doc.save(out)
                    out.flush()
                }
                PdfEngineResult.Success(counter.count)
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PDFBox delete failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun protectAes256(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, null, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { doc ->
                val ap = AccessPermission().apply {
                    setCanPrint(true)
                    setCanExtractContent(true)
                    setCanExtractForAccessibility(false)
                    setCanModify(false)
                    setCanModifyAnnotations(false)
                    setCanAssembleDocument(false)
                    setCanFillInForm(false)
                }
                password.useChars { pwChars ->
                    val pwStr = String(pwChars)
                    val spp = StandardProtectionPolicy(pwStr, pwStr, ap).apply {
                        encryptionKeyLength = 256
                        permissions = ap
                    }
                    doc.protect(spp)
                }
                val counter = CountingOutputStream(output.openOutputStream().buffered())
                counter.use { out ->
                    doc.save(out)
                    out.flush()
                }
                PdfEngineResult.Success(counter.count)
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PDFBox protect failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun unlock(
        input: PdfInput,
        password: PasswordCredential,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, password, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { doc ->
                doc.isAllSecurityToBeRemoved = true
                val counter = CountingOutputStream(output.openOutputStream().buffered())
                counter.use { out ->
                    doc.save(out)
                    out.flush()
                }
                PdfEngineResult.Success(counter.count)
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PDFBox unlock failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    override fun compressLossless(
        input: PdfInput,
        output: PdfOutputSink
    ): PdfEngineResult<Long> {
        val (tempDir, usage) = createTempUsage()
        return try {
            val loadResult = loadDocument(input, null, usage)
            if (loadResult is PdfEngineResult.Failure) return loadResult
            (loadResult as PdfEngineResult.Success).value.use { doc ->
                // PDFBox 2.0.x cannot write PDF 1.5 ObjStm/XRefStm; default save() is measured intentionally to document bloat vs iTextG/QPDF.
                val counter = CountingOutputStream(output.openOutputStream().buffered())
                counter.use { out ->
                    doc.save(out)
                    out.flush()
                }
                PdfEngineResult.Success(counter.count)
            }
        } catch (e: Exception) {
            PdfEngineResult.IoFailure(engineId, "PDFBox compress failed: ${e.javaClass.simpleName}")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    /** Expose helper check verifying whether this PDF already holds AcroForm cryptographic signatures. */
    fun hasExistingSignatures(input: PdfInput): Boolean {
        val (tempDir, usage) = createTempUsage()
        return try {
            val res = loadDocument(input, null, usage)
            if (res !is PdfEngineResult.Success) return false
            res.value.use { doc -> doc.signatureDictionaries.isNotEmpty() }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
