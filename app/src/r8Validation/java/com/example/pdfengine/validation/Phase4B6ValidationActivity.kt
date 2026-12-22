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

                PilotPasswordCredential.fromTempString("R8Pw#5").use { pw5 ->
                    val iMeta = itext.inspectMetadata(context, Uri.fromFile(r5File), pw5)
                    check(iMeta is ProductionPdfResult.Success && iMeta.value.isEncrypted)
                    val out5 = ByteArrayOutputStream()
                    val res5 = pilotRouter.unlockPdf(context, Uri.fromFile(r5File), pw5, out5)
                    check(res5 is ProductionPdfResult.Success && out5.size() > 0)
                }
                PilotPasswordCredential.fromTempString("R8Pw#6").use { pw6 ->
                    val out6 = ByteArrayOutputStream()
                    val res6 = pilotRouter.unlockPdf(context, Uri.fromFile(r6Single), pw6, out6)
                    check(res6 is ProductionPdfResult.Success && res6.value.sourceScheme == PdfEncryptionScheme.AES_256_R6)
                }
                PilotPasswordCredential.fromTempString("WrongR8").use { wrong ->
                    val resW = pilotRouter.unlockPdf(context, Uri.fromFile(r6Single), wrong, ByteArrayOutputStream())
                    check(resW is ProductionPdfResult.Failure && resW.error == PdfOperationError.InvalidPassword)
                    check(resW.error.toUserMessage("Locked", "Failed") == "Locked")
                }
                PilotPasswordCredential.fromTempString("UserR8").use { userOnly ->
                    val resU = pilotRouter.unlockPdf(context, Uri.fromFile(r6Split), userOnly, ByteArrayOutputStream())
                    check(resU is ProductionPdfResult.Failure && resU.error == PdfOperationError.InvalidPassword)
                }
                val jpxErr = runCatching {
                    FilterFactory.INSTANCE.getFilter(COSName.JPX_DECODE)
                        .decode(ByteArrayInputStream(byteArrayOf(0, 0)), ByteArrayOutputStream(), COSDictionary(), 0)
                }.exceptionOrNull()
                check(jpxErr is MissingImageReaderException)

                val remaining = File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR).listFiles().orEmpty()
                check(remaining.isEmpty())
                return "R8_SELF_CHECK_OK"
            } finally {
                dir.deleteRecursively()
            }
        }
    }
}
