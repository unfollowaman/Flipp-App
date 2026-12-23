package com.example.pdfengine.validation

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.example.PdfOperationError
import com.example.PdfUtils
import com.example.pdfengine.ItextGProductionAdapter
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEncryptionScheme
import com.example.pdfengine.PdfEnginePilotFlags
import com.example.pdfengine.PilotPasswordCredential
import com.example.pdfengine.PilotPdfOperation
import com.example.pdfengine.ProductionPdfBackend
import com.example.pdfengine.ProductionPdfEngineRouter
import com.example.pdfengine.ProductionPdfResult
import com.example.toUserMessage
import com.itextpdf.text.Document
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfStream
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.filter.FilterFactory
import com.tom_roush.pdfbox.filter.MissingImageReaderException
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Isolated R8-minified validation harness compiled ONLY into the `r8Validation` buildType.
 *
 * Makes `ProductionPdfEngineRouter`, `PdfBoxProductionAdapter`, `ItextGProductionAdapter`,
 * `PilotPasswordCredential`, and R=5/R=6/JPX paths reachable under full R8 shrinking and
 * obfuscation without modifying `main`, `debug`, `release`, or `proguard-rules.pro`.
 */
class Phase4B6ValidationActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runSelfCheck(applicationContext)
        finish()
    }

    companion object {
        fun runSelfCheck(context: Context): String {
            check(!PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED)
            check(!PdfEnginePilotFlags.DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED)

            val defaultRouter = ProductionPdfEngineRouter()
            check(defaultRouter.resolveBackend(PilotPdfOperation.INSPECT_METADATA) == ProductionPdfBackend.ITEXTG)
            check(defaultRouter.resolveUnlockBackend() == ProductionPdfBackend.ITEXTG)

            val pdfBox = PdfBoxProductionAdapter()
            val itext = ItextGProductionAdapter()
            val pilotRouter = ProductionPdfEngineRouter(
                flags = PdfEnginePilotFlags(pdfBoxPilotEnabled = true, pdfBoxR6UnlockPilotEnabled = true),
                pdfBoxAdapter = pdfBox
            )

            val dir = File(context.cacheDir, "r8_validation_tmp").apply { mkdirs() }
            try {
                val base = File(dir, "base.pdf")
                FileOutputStream(base).use { out ->
                    val d = Document(PageSize.A4)
                    PdfWriter.getInstance(d, out)
                    d.open()
                    d.add(Paragraph("R8_VALIDATION_MARKER"))
                    d.close()
                }
                // Embed /JPXDecode image stream
                val jpxSrc = File(dir, "jpx.pdf")
                val r = PdfReader(base.readBytes())
                try {
                    FileOutputStream(jpxSrc).use { out ->
                        val st = PdfStamper(r, out)
                        val jpxBytes = byteArrayOf(0x00, 0x00, 0x00, 0x0C, 0x6A, 0x50, 0x20, 0x20)
                        val stream = PdfStream(jpxBytes).apply {
                            put(PdfName.TYPE, PdfName.XOBJECT)
                            put(PdfName.SUBTYPE, PdfName.IMAGE)
                            put(PdfName.WIDTH, PdfNumber(4))
                            put(PdfName.HEIGHT, PdfNumber(4))
                            put(PdfName.COLORSPACE, PdfName.DEVICERGB)
                            put(PdfName.BITSPERCOMPONENT, PdfNumber(8))
                            put(PdfName.FILTER, PdfName.JPXDECODE)
                        }
                        val ref = st.writer.addToBody(stream).indirectReference
                        val pageDict = r.getPageN(1)
                        val res = pageDict.getAsDict(PdfName.RESOURCES) ?: PdfDictionary().also {
                            pageDict.put(PdfName.RESOURCES, it)
                        }
                        val xObj = res.getAsDict(PdfName.XOBJECT) ?: PdfDictionary().also {
                            res.put(PdfName.XOBJECT, it)
                        }
                        xObj.put(PdfName("ImJpx"), ref)
                        st.close()
                    }
                } finally {
                    r.close()
                }

                // R=5 single-pw
                val r5File = File(dir, "r5.pdf")
                FileOutputStream(r5File).use { PdfUtils.protectPdf(context, Uri.fromFile(jpxSrc), "R8Pw#5", it) }
                // R=6 single-pw & split-pw
                PDFBoxResourceLoader.init(context.applicationContext)
                val r6Single = File(dir, "r6_single.pdf")
                PDDocument.load(jpxSrc).use { doc ->
                    doc.protect(StandardProtectionPolicy("R8Pw#6", "R8Pw#6", AccessPermission()).apply {
                        encryptionKeyLength = 256
                    })
                    doc.save(r6Single)
                }
                val r6Split = File(dir, "r6_split.pdf")
                PDDocument.load(jpxSrc).use { doc ->
                    doc.protect(StandardProtectionPolicy("OwnerR8", "UserR8", AccessPermission().apply {
                        setCanPrint(false)
                        setCanExtractContent(false)
                    }).apply { encryptionKeyLength = 256 })
                    doc.save(r6Split)
                }

                // Metadata, encryption inspection, and text extraction under R8
                val jpxUri = Uri.fromFile(jpxSrc)
                val metaPlain = pilotRouter.inspectMetadata(context, jpxUri)
                check(metaPlain is ProductionPdfResult.Success && !metaPlain.value.isEncrypted && metaPlain.value.pageCount == 1)
                val encPlain = pilotRouter.inspectEncryption(context, jpxUri)
                check(encPlain is ProductionPdfResult.Success && encPlain.value.scheme == PdfEncryptionScheme.UNENCRYPTED)
                val textPlain = pilotRouter.extractText(context, jpxUri)
                check(textPlain is ProductionPdfResult.Success && textPlain.value.contains("R8_VALIDATION_MARKER"))

                val r5UnlockedFile = File(dir, "r5_unlocked.pdf")
                PilotPasswordCredential.fromTempString("R8Pw#5").use { pw5 ->
                    val iMeta = itext.inspectMetadata(context, Uri.fromFile(r5File), pw5)
                    check(iMeta is ProductionPdfResult.Success && iMeta.value.isEncrypted)
                    val pMeta5 = pilotRouter.inspectMetadata(context, Uri.fromFile(r5File), pw5)
                    check(pMeta5 is ProductionPdfResult.Success && pMeta5.value.isEncrypted)
                    val pEnc5 = pilotRouter.inspectEncryption(context, Uri.fromFile(r5File), pw5)
                    check(pEnc5 is ProductionPdfResult.Success && pEnc5.value.scheme == PdfEncryptionScheme.AES_256_R5)
                    val res5 = FileOutputStream(r5UnlockedFile).use { out ->
                        pilotRouter.unlockPdf(context, Uri.fromFile(r5File), pw5, out)
                    }
                    check(res5 is ProductionPdfResult.Success && r5UnlockedFile.length() > 0L)
                }

                val r6UnlockedFile = File(dir, "r6_unlocked.pdf")
                PilotPasswordCredential.fromTempString("R8Pw#6").use { pw6 ->
                    val pMeta6 = pilotRouter.inspectMetadata(context, Uri.fromFile(r6Single), pw6)
                    check(pMeta6 is ProductionPdfResult.Success && pMeta6.value.isEncrypted)
                    val pEnc6 = pilotRouter.inspectEncryption(context, Uri.fromFile(r6Single), pw6)
                    check(pEnc6 is ProductionPdfResult.Success && pEnc6.value.scheme == PdfEncryptionScheme.AES_256_R6)
                    val pText6 = pilotRouter.extractText(context, Uri.fromFile(r6Single), pw6)
                    check(pText6 is ProductionPdfResult.Success && pText6.value.contains("R8_VALIDATION_MARKER"))
                    val res6 = FileOutputStream(r6UnlockedFile).use { out ->
                        pilotRouter.unlockPdf(context, Uri.fromFile(r6Single), pw6, out)
                    }
                    check(res6 is ProductionPdfResult.Success && res6.value.sourceScheme == PdfEncryptionScheme.AES_256_R6 && r6UnlockedFile.length() > 0L)
                }

                // Reopen R=5 and R=6 outputs and verify encryption removed + JPX stream preserved + text readable
                for (unlockedFile in listOf(r5UnlockedFile, r6UnlockedFile)) {
                    val uUri = Uri.fromFile(unlockedFile)
                    val reopenPb = pilotRouter.inspectEncryption(context, uUri)
                    check(reopenPb is ProductionPdfResult.Success && !reopenPb.value.isEncrypted)
                    val reopenIt = itext.inspectMetadata(context, uUri)
                    check(reopenIt is ProductionPdfResult.Success && !reopenIt.value.isEncrypted)
                    val reopenTxt = pilotRouter.extractText(context, uUri)
                    check(reopenTxt is ProductionPdfResult.Success && reopenTxt.value.contains("R8_VALIDATION_MARKER"))
                    PDDocument.load(unlockedFile).use { pd ->
                        check(!pd.isEncrypted)
                        val xObj = pd.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT)
                        val imJpx = xObj?.getCOSStream(COSName.getPDFName("ImJpx"))
                        check(imJpx != null && imJpx.getDictionaryObject(COSName.FILTER) == COSName.JPX_DECODE)
                    }
                }

                // Wrong, empty, and null/missing password handling
                PilotPasswordCredential.fromTempString("WrongR8").use { wrong ->
                    val outW = ByteArrayOutputStream()
                    val resW = pilotRouter.unlockPdf(context, Uri.fromFile(r6Single), wrong, outW)
                    check(resW is ProductionPdfResult.Failure && resW.error == PdfOperationError.InvalidPassword && outW.size() == 0)
                    check(resW.error.toUserMessage("Locked", "Failed") == "Locked")
                }
                PilotPasswordCredential.fromTempString("").use { empty ->
                    val outE = ByteArrayOutputStream()
                    val resE = pilotRouter.unlockPdf(context, Uri.fromFile(r6Single), empty, outE)
                    check(resE is ProductionPdfResult.Failure && resE.error == PdfOperationError.MissingPassword && outE.size() == 0)
                }
                val outNull = ByteArrayOutputStream()
                val resNull = pilotRouter.unlockPdf(context, Uri.fromFile(r6Single), null, outNull)
                check(resNull is ProductionPdfResult.Failure && resNull.error == PdfOperationError.MissingPassword && outNull.size() == 0)

                // Split-password user-only rejection vs owner-password success
                PilotPasswordCredential.fromTempString("UserR8").use { userOnly ->
                    val outU = ByteArrayOutputStream()
                    val resU = pilotRouter.unlockPdf(context, Uri.fromFile(r6Split), userOnly, outU)
                    check(resU is ProductionPdfResult.Failure && resU.error == PdfOperationError.InvalidPassword && outU.size() == 0)
                }
                val r6SplitUnlocked = File(dir, "r6_split_unlocked.pdf")
                PilotPasswordCredential.fromTempString("OwnerR8").use { ownerPw ->
                    val resO = FileOutputStream(r6SplitUnlocked).use { out ->
                        pilotRouter.unlockPdf(context, Uri.fromFile(r6Split), ownerPw, out)
                    }
                    check(resO is ProductionPdfResult.Success && resO.value.authenticatedAsOwner == true && r6SplitUnlocked.length() > 0L)
                }
                check((pilotRouter.inspectEncryption(context, Uri.fromFile(r6SplitUnlocked)) as ProductionPdfResult.Success).value.isEncrypted.not())

                // Direct & content-stream JPX decode boundary + LinkageError guard checks
                val jpxErr = runCatching {
                    FilterFactory.INSTANCE.getFilter(COSName.JPX_DECODE)
                        .decode(ByteArrayInputStream(byteArrayOf(0, 0)), ByteArrayOutputStream(), COSDictionary(), 0)
                }.exceptionOrNull()
                check(jpxErr is MissingImageReaderException)

                val jpxContent = File(dir, "jpx_content.pdf").apply {
                    val body = byteArrayOf(0x00, 0x00, 0x00, 0x0C, 0x6A, 0x50, 0x20, 0x20)
                    val head = "%PDF-1.7\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n" +
                        "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
                        "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >>\nendobj\n" +
                        "4 0 obj\n<< /Length ${body.size} /Filter /JPXDecode >>\nstream\n"
                    val tail = "\nendstream\nendobj\nxref\n0 5\n0000000000 65535 f \n" +
                        "0000000009 00000 n \n0000000058 00000 n \n0000000115 00000 n \n0000000196 00000 n \n" +
                        "trailer\n<< /Size 5 /Root 1 0 R >>\nstartxref\n290\n%%EOF"
                    FileOutputStream(this).use { out ->
                        out.write(head.toByteArray(Charsets.ISO_8859_1))
                        out.write(body)
                        out.write(tail.toByteArray(Charsets.ISO_8859_1))
                    }
                }
                val contentJpxRes = pilotRouter.extractText(context, Uri.fromFile(jpxContent))
                check(
                    contentJpxRes is ProductionPdfResult.Failure &&
                        contentJpxRes.error is PdfOperationError.ProcessingFailure &&
                        contentJpxRes.error.cause is MissingImageReaderException
                )

                val jpxNoClassWrapped = runCatching {
                    pdfBox.runWithJpxCodecGuard<Unit> { throw NoClassDefFoundError("com/gemalto/jp2/JP2Decoder") }
                }.exceptionOrNull()
                check(jpxNoClassWrapped is MissingImageReaderException)

                val unrelatedErr = UnsatisfiedLinkError("unrelated_native_lib")
                var caughtUnrelated = false
                try {
                    pdfBox.runWithJpxCodecGuard<Unit> { throw unrelatedErr }
                } catch (err: UnsatisfiedLinkError) {
                    caughtUnrelated = (err === unrelatedErr)
                }
                check(caughtUnrelated)

                check(!PdfReader.unethicalreading)
                val remaining = File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR).listFiles().orEmpty()
                check(remaining.isEmpty())
                return "R8_SELF_CHECK_OK"
            } finally {
                dir.deleteRecursively()
            }
        }
    }
}
