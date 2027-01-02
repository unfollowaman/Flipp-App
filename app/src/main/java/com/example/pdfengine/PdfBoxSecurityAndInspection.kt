package com.example.pdfengine

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.example.PdfPageGeometry
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.PDEncryption
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import kotlinx.coroutines.CancellationException
import java.io.OutputStream

/**
 * PdfBox-Android + BouncyCastle 1.87 security, encryption/decryption (RC4, AES-128, AES-256 R=5/R=6),
 * and document inspection engine.
 */
internal object PdfBoxSecurityAndInspection {

    fun isPdfEncrypted(context: Context, pdfUri: Uri): Boolean {
        try {
            context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
                try {
                    PdfRenderer(pfd).close()
                } catch (_: SecurityException) {
                    return true
                }
            }
        } catch (_: Throwable) {
            // Fall through to PdfBox inspection.
        }

        return try {
            PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri, password = null) { doc, _ ->
                doc.isEncrypted
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: InvalidPasswordException) {
            true
        } catch (t: Throwable) {
            val chain = generateSequence(t) { it.cause }
            chain.any { it is InvalidPasswordException || it is PdfPasswordException }
        }
    }

    fun validateUnencryptedPdfAndCountPages(context: Context, pdfUri: Uri): Int {
        return PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri, password = null) { doc, _ ->
            PdfBoxEngineRuntime.checkNotInterrupted()
            if (doc.isEncrypted) {
                throw PdfPasswordException("This PDF is password-protected.")
            }
            val count = doc.numberOfPages
            require(count > 0) { "The selected PDF contains no pages." }
            count
        }
    }

    fun getPdfPageGeometry(context: Context, pdfUri: Uri, pageIndex: Int): PdfPageGeometry {
        return PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            require(pageIndex in 0 until doc.numberOfPages) { "PDF page index is out of range" }
            pageGeometryOf(doc.getPage(pageIndex))
        }
    }

    fun pageGeometryOf(page: PDPage): PdfPageGeometry {
        val box = page.cropBox ?: page.mediaBox
        return PdfPageGeometry(
            left = box.lowerLeftX,
            bottom = box.lowerLeftY,
            width = box.width,
            height = box.height,
            rotation = page.rotation
        )
    }

    fun inspectEncryption(doc: PDDocument): PdfEncryptionInfo {
        val isEncrypted = doc.isEncrypted
        val enc = if (isEncrypted) {
            try {
                doc.encryption
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val filter = enc?.filter
        val version = enc?.version
        val revision = enc?.revision
        val keyLengthBits = enc?.length?.takeIf { it > 0 } ?: when (version) {
            1 -> 40
            2 -> 128
            5 -> 256
            else -> null
        }
        val streamCryptoFilter = enc?.let { resolveCryptFilterMethod(it, it.streamFilterName) }
        val stringCryptoFilter = enc?.let { resolveCryptFilterMethod(it, it.stringFilterName) }
        val scheme = classifyEncryptionScheme(
            isEncrypted = isEncrypted,
            filter = filter,
            version = version,
            revision = revision,
            keyLengthBits = keyLengthBits,
            streamCryptoFilter = streamCryptoFilter,
            stringCryptoFilter = stringCryptoFilter
        )
        val permissions = if (isEncrypted) {
            val access = doc.currentAccessPermission
            if (access != null) {
                PdfPermissionSnapshot(
                    isOwnerAuthenticated = access.isOwnerPermission,
                    canPrint = access.canPrint(),
                    canExtractContent = access.canExtractContent(),
                    canExtractForAccessibility = access.canExtractForAccessibility(),
                    canModify = access.canModify(),
                    canModifyAnnotations = access.canModifyAnnotations()
                )
            } else {
                null
            }
        } else {
            null
        }
        return PdfEncryptionInfo(
            backend = ProductionPdfBackend.PDFBOX_ANDROID,
            isEncrypted = isEncrypted,
            scheme = scheme,
            filter = filter,
            version = version,
            revision = revision,
            keyLengthBits = keyLengthBits,
            streamCryptoFilter = streamCryptoFilter,
            stringCryptoFilter = stringCryptoFilter,
            permissions = permissions
        )
    }

    private fun resolveCryptFilterMethod(enc: PDEncryption, filterName: COSName?): String? {
        if (filterName == null) return null
        return try {
            enc.getCryptFilterDictionary(filterName)?.cryptFilterMethod?.name
        } catch (_: Exception) {
            null
        }
    }

    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PilotPasswordCredential.fromTempString(password).use { cred ->
            protectPdf(context, pdfUri, cred, outputStream, onProgress)
        }
    }

    /**
     * Encrypts an unencrypted PDF using AES-256 Revision 6 (ISO 32000-2 / PDF 2.0) backed by
     * BouncyCastle 1.87, accepting a zeroable [PilotPasswordCredential].
     */
    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        credential: PilotPasswordCredential,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        require(!credential.isEmpty) { "Password cannot be empty" }
        onProgress(0.14f, "Opening PDF...")

        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri, password = null) { doc, _ ->
            PdfBoxEngineRuntime.checkNotInterrupted()
            if (doc.isEncrypted) {
                throw PdfPasswordException("PDF is already encrypted")
            }

            onProgress(0.42f, "Applying AES-256 encryption...")
            val accessPermission = AccessPermission().apply {
                setCanPrint(true)
                setCanExtractContent(true)
                setCanExtractForAccessibility(true)
                setCanModify(false)
                setCanAssembleDocument(false)
                setCanModifyAnnotations(false)
                setCanFillInForm(false)
                setCanPrintFaithful(true)
            }
            val policy = credential.useChars { chars ->
                val pw = String(chars)
                StandardProtectionPolicy(pw, pw, accessPermission).apply {
                    encryptionKeyLength = 256
                    isPreferAES = true
                }
            }

            onProgress(0.68f, "Encrypting document streams...")
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "protected_") { stagedOut, _ ->
                doc.protect(policy)
                doc.save(stagedOut)
            }
            onProgress(0.94f, "Finalizing protected PDF...")
        }
    }

    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PilotPasswordCredential.fromTempString(password).use { cred ->
            unlockPdf(context, pdfUri, cred, outputStream, onProgress)
        }
    }

    /**
     * Removes PDF encryption when authenticated with an owner (or matching single) password
     * via [PilotPasswordCredential].
     */
    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        credential: PilotPasswordCredential?,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.14f, "Opening encrypted PDF...")
        PdfBoxEngineRuntime.withLoadedDocumentCredential(
            context = context,
            pdfUri = pdfUri,
            credential = credential
        ) { doc, _ ->
            PdfBoxEngineRuntime.checkNotInterrupted()
            if (doc.isEncrypted && doc.currentAccessPermission?.isOwnerPermission != true) {
                throw PdfPasswordException("Owner password required to unlock PDF")
            }
            onProgress(0.50f, "Decrypting pages & removing lock...")
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "unlocked_") { stagedOut, _ ->
                doc.isAllSecurityToBeRemoved = true
                doc.save(stagedOut)
            }
            onProgress(0.94f, "Finalizing unlocked PDF...")
        }
    }
}
