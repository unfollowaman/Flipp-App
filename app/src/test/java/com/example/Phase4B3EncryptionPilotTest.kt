package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.ItextGProductionAdapter
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEncryptionScheme
import com.example.pdfengine.PdfEnginePilotFlags
import com.example.pdfengine.PilotPasswordCredential
import com.example.pdfengine.PilotPdfOperation
import com.example.pdfengine.ProductionPdfBackend
import com.example.pdfengine.ProductionPdfEngineRouter
import com.example.pdfengine.ProductionPdfResult
import com.example.pdfengine.classifyEncryptionScheme
import com.itextpdf.text.Document
import com.itextpdf.text.Image as ItextImage
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.Rectangle
import com.itextpdf.text.pdf.PdfArray
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime

/**
 * Phase 4B.3 controlled AES-256 (R=5 / R=6) unlocking pilot verification suite.
 *
 * IMPORTANT: Executes on host JVM / Robolectric SDK 34 only — NOT a physical Android device
 * or ART runtime.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4B3EncryptionPilotTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val itext = ItextGProductionAdapter()
    private val pdfBox = PdfBoxProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_phase4b3_").toFile()
    }

    @After
    fun tearDown() {
        Thread.interrupted()
        workDir.deleteRecursively()
        File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR).deleteRecursively()
    }

    private fun assertZeroScratchLeftovers() {
        val root = File(context.cacheDir, PdfBoxProductionAdapter.DEFAULT_SCRATCH_SUBDIR)
        val remaining = root.listFiles()?.toList().orEmpty()
        assertTrue("Expected zero leftover PdfBox scratch dirs, found $remaining", remaining.isEmpty())
    }

    private fun createTextPdf(
        name: String,
        pages: List<String>,
        pageSize: Rectangle = PageSize.A4,
        title: String? = null,
        author: String? = null,
        subject: String? = null,
        creator: String? = null,
        fullCompression: Boolean = false
    ): File {
        val target = File(workDir, name)
        FileOutputStream(target).use { out ->
            val doc = Document(pageSize)
            val writer = PdfWriter.getInstance(doc, out)
            if (fullCompression) {
                writer.setFullCompression()
            }
            if (title != null) doc.addTitle(title)
            if (author != null) doc.addAuthor(author)
            if (subject != null) doc.addSubject(subject)
            if (creator != null) doc.addCreator(creator)
            doc.open()
            pages.forEachIndexed { idx, line ->
                if (idx > 0) doc.newPage()
                doc.add(Paragraph(line))
            }
            doc.close()
        }
        return target
    }

    private fun createRotatedPdf(source: File, name: String): File {
        val target = File(workDir, name)
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                val rotations = listOf(0, 90, 180, 270)
                for (p in 1..reader.numberOfPages) {
                    val dict = reader.getPageN(p)
                    dict.put(PdfName.ROTATE, PdfNumber(rotations[(p - 1) % rotations.size]))
                    dict.put(PdfName.CROPBOX, PdfArray(floatArrayOf(18f, 18f, 540f, 740f)))
                }
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun createImagePdf(name: String, pageCount: Int, width: Int, height: Int, quality: Int): File {
        val target = File(workDir, name)
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4)
            PdfWriter.getInstance(doc, out)
            doc.open()
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint()
            try {
                for (i in 0 until pageCount) {
                    if (i > 0) doc.newPage()
                    canvas.drawColor(Color.rgb(240, 238, 228))
                    paint.color = Color.rgb((i * 31) % 210, (i * 47) % 190, 170)
                    canvas.drawRect(24f, 24f, (width - 24).toFloat(), (height - 24).toFloat(), paint)
                    paint.color = Color.BLACK
                    paint.textSize = 36f
                    canvas.drawText("Encrypted Scan ${i + 1}", 64f, 120f, paint)
                    val jpgOut = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, quality, jpgOut)
                    val img = ItextImage.getInstance(jpgOut.toByteArray())
                    img.scaleToFit(PageSize.A4.width - 72f, PageSize.A4.height - 72f)
                    doc.add(img)
                }
            } finally {
                bmp.recycle()
                doc.close()
            }
        }
        return target
    }

    private fun createMixedSizePdf(name: String): File {
        val target = File(workDir, name)
        FileOutputStream(target).use { out ->
            val doc = Document(Rectangle(226f, 840f))
            PdfWriter.getInstance(doc, out)
            doc.open()
            doc.add(Paragraph("NARROW_RECEIPT_4B3"))
            doc.setPageSize(Rectangle(1224f, 792f))
            doc.newPage()
            doc.add(Paragraph("WIDE_TABLOID_4B3"))
            doc.close()
        }
        return target
    }

    private fun createHindiMixedPdf(name: String): Pair<File?, String?> {
        val devanagariFont = listOf(
            "/usr/local/share/android-cli/packs/1.1.17123800/preview/layoutlib/data/fonts/NotoSansDevanagari-VF.ttf",
            "/usr/share/fonts/truetype/noto/NotoSansDevanagari-Regular.ttf",
            "/system/fonts/NotoSansDevanagari-Regular.ttf"
        ).map(::File).firstOrNull { it.isFile } ?: return null to null
        val latinFont = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf").takeIf { it.isFile }
            ?: return null to null

        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            doc.documentInformation = PDDocumentInformation().apply {
                title = "Hindi Unlocked Integrity"
                author = "Flipp Test"
                subject = "Devanagari AES-256"
                creator = "PdfBox-Android"
            }
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val lFont = PDType0Font.load(doc, latinFont)
            val hFont = PDType0Font.load(doc, devanagariFont)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(lFont, 13f)
                cs.newLineAtOffset(48f, 760f)
                cs.showText("English line: café résumé €100")
                cs.endText()
                cs.beginText()
                cs.setFont(hFont, 13f)
                cs.newLineAtOffset(48f, 725f)
                cs.showText(HINDI_SAMPLE)
                cs.endText()
            }
            doc.save(target)
        }
        return target to "${latinFont.name} + ${devanagariFont.name}"
    }

    private fun encryptR5WithItext(
        source: File,
        name: String,
        userPassword: String,
        ownerPassword: String = userPassword,
        permissions: Int = PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY
    ): File {
        val target = File(workDir, name)
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                stamper.setEncryption(
                    userPassword.toByteArray(),
                    ownerPassword.toByteArray(),
                    permissions,
                    PdfWriter.ENCRYPTION_AES_256
                )
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun encryptR6WithPdfBox(
        source: File,
        name: String,
        userPassword: String,
        ownerPassword: String = userPassword,
        permissions: AccessPermission = AccessPermission().apply {
            setCanPrint(true)
            setCanExtractContent(true)
        }
    ): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(source).use { doc ->
            val policy = StandardProtectionPolicy(ownerPassword, userPassword, permissions).apply {
                encryptionKeyLength = 256
            }
            doc.protect(policy)
            doc.save(target)
        }
        return target
    }

    private fun createUnsupportedEncryptPdf(name: String): File {
        // Minimal valid PDF structure whose /Encrypt dictionary declares an unsupported /V 5 /R 7 handler.
        val raw = """
            %PDF-1.7
            1 0 obj
            << /Type /Catalog /Pages 2 0 R >>
            endobj
            2 0 obj
            << /Type /Pages /Kids [3 0 R] /Count 1 >>
            endobj
            3 0 obj
            << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >>
            endobj
            4 0 obj
            << /Filter /Standard /V 5 /R 7 /Length 256 /P -1 /O <00> /U <00> >>
            endobj
            xref
            0 5
            0000000000 65535 f 
            0000000009 00000 n 
            0000000058 00000 n 
            0000000115 00000 n 
            0000000181 00000 n 
            trailer
            << /Size 5 /Root 1 0 R /Encrypt 4 0 R >>
            startxref
            270
            %%EOF
        """.trimIndent()
        return File(workDir, name).apply { writeBytes(raw.toByteArray(Charsets.ISO_8859_1)) }
    }

    private fun createPublicKeyEncryptPdf(name: String): File {
        val raw = """
            %PDF-1.7
            1 0 obj
            << /Type /Catalog /Pages 2 0 R >>
            endobj
            2 0 obj
            << /Type /Pages /Kids [3 0 R] /Count 1 >>
            endobj
            3 0 obj
            << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >>
            endobj
            4 0 obj
            << /Filter /Adobe.PubSec /SubFilter /adbe.pkcs7.s5 /V 4 /Length 128 >>
            endobj
            xref
            0 5
            0000000000 65535 f 
            0000000009 00000 n 
            0000000058 00000 n 
            0000000115 00000 n 
            0000000181 00000 n 
            trailer
            << /Size 5 /Root 1 0 R /Encrypt 4 0 R >>
            startxref
            270
            %%EOF
        """.trimIndent()
        return File(workDir, name).apply { writeBytes(raw.toByteArray(Charsets.ISO_8859_1)) }
    }

    private fun collapseWs(s: String): String = s.replace(Regex("\\s+"), "")

    @Test
    fun encryptionSchemeClassificationCoversAllDictionaryVariants() {
        assertEquals(PdfEncryptionScheme.UNENCRYPTED, classifyEncryptionScheme(false, null, null, null, null))
        assertEquals(PdfEncryptionScheme.RC4_40_OR_128, classifyEncryptionScheme(true, "Standard", 1, 2, 40))
        assertEquals(PdfEncryptionScheme.RC4_40_OR_128, classifyEncryptionScheme(true, "Standard", 2, 3, 128))
        assertEquals(PdfEncryptionScheme.RC4_40_OR_128, classifyEncryptionScheme(true, "Standard", 4, 4, 128, "V2", "V2"))
        assertEquals(PdfEncryptionScheme.AES_128, classifyEncryptionScheme(true, "Standard", 4, 4, 128, "AESV2", "AESV2"))
        assertEquals(PdfEncryptionScheme.AES_128, classifyEncryptionScheme(true, "Standard", 4, 4, 128, null, null))
        assertEquals(PdfEncryptionScheme.AES_256_R5, classifyEncryptionScheme(true, "Standard", 5, 5, 256, "AESV3", "AESV3"))
        assertEquals(PdfEncryptionScheme.AES_256_R6, classifyEncryptionScheme(true, "Standard", 5, 6, 256, "AESV3", "AESV3"))
        assertEquals(PdfEncryptionScheme.UNSUPPORTED, classifyEncryptionScheme(true, "Adobe.PubSec", 4, 4, 128))
        assertEquals(PdfEncryptionScheme.UNSUPPORTED, classifyEncryptionScheme(true, "Standard", 5, 7, 256, "AESV3", "AESV3"))
        assertEquals(PdfEncryptionScheme.UNSUPPORTED, classifyEncryptionScheme(true, "Standard", 5, 4, 256))
        assertEquals(PdfEncryptionScheme.UNSUPPORTED, classifyEncryptionScheme(true, "Standard", 9, 9, 512))
    }

    @Test
    fun unlockPilotHandlesR5R6UserOwnerPasswordsAndAllErrorCases() {
        val base = createTextPdf(
            name = "auth_base.pdf",
            pages = listOf("Confidential Phase 4B.3 Document"),
            title = "Secret Spec",
            author = "Flipp Security"
        )
        // R=5 produced via production PdfUtils.protectPdf (same user/owner password)
        val r5Same = File(workDir, "r5_same_pw.pdf")
        FileOutputStream(r5Same).use { out ->
            PdfUtils.protectPdf(context, Uri.fromFile(base), "R5Pass#2026", out)
        }
        // R=5 with distinct user/owner passwords & restricted permissions
        val r5Split = encryptR5WithItext(
            source = base,
            name = "r5_split_pw.pdf",
            userPassword = "UserR5#1",
            ownerPassword = "OwnerR5#9",
            permissions = PdfWriter.ALLOW_SCREENREADERS
        )
        // R=6 with distinct user/owner passwords & restricted permissions
        val r6Restricted = AccessPermission().apply {
            setCanPrint(false)
            setCanExtractContent(false)
            setCanModify(false)
            setCanModifyAnnotations(false)
            setCanExtractForAccessibility(true)
        }
        val r6Split = encryptR6WithPdfBox(
            source = base,
            name = "r6_split_pw.pdf",
            userPassword = "UserR6#1",
            ownerPassword = "OwnerR6#9",
            permissions = r6Restricted
        )

        // 1. R=5 inspection parity & unlock on both engines
        PilotPasswordCredential.fromTempString("R5Pass#2026").use { pw ->
            val iEnc = (itext.inspectEncryption(context, Uri.fromFile(r5Same), pw) as ProductionPdfResult.Success).value
            val bEnc = (pdfBox.inspectEncryption(context, Uri.fromFile(r5Same), pw) as ProductionPdfResult.Success).value
            assertEquals(PdfEncryptionScheme.AES_256_R5, iEnc.scheme)
            assertEquals(PdfEncryptionScheme.AES_256_R5, bEnc.scheme)
            assertEquals(5, iEnc.version); assertEquals(5, iEnc.revision); assertEquals(256, iEnc.keyLengthBits)
            assertEquals(5, bEnc.version); assertEquals(5, bEnc.revision); assertEquals(256, bEnc.keyLengthBits)
            println("[4B3_ENC] r5_same: iScheme=${iEnc.scheme} iCfm=${iEnc.streamCryptoFilter} bScheme=${bEnc.scheme} bCfm=${bEnc.streamCryptoFilter}")

            val iOut = ByteArrayOutputStream()
            val bOut = ByteArrayOutputStream()
            val iUnlock = itext.unlockPdf(context, Uri.fromFile(r5Same), pw, iOut)
            val bUnlock = pdfBox.unlockPdf(context, Uri.fromFile(r5Same), pw, bOut)
            assertTrue("iTextG R=5 unlock failed: $iUnlock", iUnlock is ProductionPdfResult.Success)
            assertTrue("PdfBox R=5 unlock failed: $bUnlock", bUnlock is ProductionPdfResult.Success)

            val bOutFile = File(workDir, "r5_unlocked_pb.pdf").apply { writeBytes(bOut.toByteArray()) }
            val iReopen = (itext.inspectEncryption(context, Uri.fromFile(bOutFile)) as ProductionPdfResult.Success).value
            val bReopen = (pdfBox.inspectEncryption(context, Uri.fromFile(bOutFile)) as ProductionPdfResult.Success).value
            assertFalse(iReopen.isEncrypted)
            assertFalse(bReopen.isEncrypted)
            assertEquals(PdfEncryptionScheme.UNENCRYPTED, iReopen.scheme)
            assertEquals(PdfEncryptionScheme.UNENCRYPTED, bReopen.scheme)
        }

        // 2. Separate user vs owner passwords on R=5 (compare permission semantics)
        PilotPasswordCredential.fromTempString("UserR5#1").use { userPw ->
            val iInfo = (itext.inspectEncryption(context, Uri.fromFile(r5Split), userPw) as ProductionPdfResult.Success).value
            val bInfo = (pdfBox.inspectEncryption(context, Uri.fromFile(r5Split), userPw) as ProductionPdfResult.Success).value
            println("[4B3_PERM] r5_user: i=${iInfo.permissions} b=${bInfo.permissions}")
            assertEquals(false, iInfo.permissions?.isOwnerAuthenticated)
            assertEquals(false, bInfo.permissions?.isOwnerAuthenticated)
            assertEquals(false, iInfo.permissions?.canPrint)
            assertEquals(false, bInfo.permissions?.canPrint)
            assertEquals(false, iInfo.permissions?.canExtractContent)
            assertEquals(false, bInfo.permissions?.canExtractContent)
            assertEquals(true, iInfo.permissions?.canExtractForAccessibility)
            assertEquals(true, bInfo.permissions?.canExtractForAccessibility)
        }
        PilotPasswordCredential.fromTempString("OwnerR5#9").use { ownerPw ->
            val iInfo = (itext.inspectEncryption(context, Uri.fromFile(r5Split), ownerPw) as ProductionPdfResult.Success).value
            val bInfo = (pdfBox.inspectEncryption(context, Uri.fromFile(r5Split), ownerPw) as ProductionPdfResult.Success).value
            println("[4B3_PERM] r5_owner: i=${iInfo.permissions} b=${bInfo.permissions}")
            assertEquals(true, iInfo.permissions?.isOwnerAuthenticated)
            assertEquals(true, bInfo.permissions?.isOwnerAuthenticated)
        }

        // 3. R=6 inspection & unlock (iTextG unsupported; PdfBox enforces owner-auth parity for unlock)
        PilotPasswordCredential.fromTempString("UserR6#1").use { userPw ->
            val iFail = itext.unlockPdf(context, Uri.fromFile(r6Split), userPw, ByteArrayOutputStream())
            assertTrue("iTextG must reject R=6 with UnsupportedEncryption, got $iFail", iFail is ProductionPdfResult.Failure && iFail.error == PdfOperationError.UnsupportedEncryption)

            val bInfo = (pdfBox.inspectEncryption(context, Uri.fromFile(r6Split), userPw) as ProductionPdfResult.Success).value
            assertEquals(PdfEncryptionScheme.AES_256_R6, bInfo.scheme)
            assertEquals(5, bInfo.version); assertEquals(6, bInfo.revision); assertEquals(256, bInfo.keyLengthBits)
            assertEquals("AESV3", bInfo.streamCryptoFilter)
            assertEquals(false, bInfo.permissions?.isOwnerAuthenticated)
            assertEquals(false, bInfo.permissions?.canPrint)
            assertEquals(false, bInfo.permissions?.canExtractContent)
            assertEquals(false, bInfo.permissions?.canModify)
            assertEquals(true, bInfo.permissions?.canExtractForAccessibility)
            println("[4B3_PERM] r6_user: scheme=${bInfo.scheme} perms=${bInfo.permissions}")

            val out = ByteArrayOutputStream()
            val unlockRes = pdfBox.unlockPdf(context, Uri.fromFile(r6Split), userPw, out)
            assertTrue(
                "PdfBox must reject user-only R=6 unlock to preserve owner restrictions, got $unlockRes",
                unlockRes is ProductionPdfResult.Failure && unlockRes.error == PdfOperationError.InvalidPassword
            )
            assertEquals("Rejected user-only unlock must write 0 bytes", 0, out.size())
        }
        PilotPasswordCredential.fromTempString("OwnerR6#9").use { ownerPw ->
            val out = ByteArrayOutputStream()
            val unlockRes = pdfBox.unlockPdf(context, Uri.fromFile(r6Split), ownerPw, out)
            assertTrue(unlockRes is ProductionPdfResult.Success)
            val unlocked = (unlockRes as ProductionPdfResult.Success).value
            assertEquals(PdfEncryptionScheme.AES_256_R6, unlocked.sourceScheme)
            assertEquals(true, unlocked.authenticatedAsOwner)
            val unlockedFile = File(workDir, "r6_owner_unlocked.pdf").apply { writeBytes(out.toByteArray()) }
            assertFalse((itext.inspectMetadata(context, Uri.fromFile(unlockedFile)) as ProductionPdfResult.Success).value.isEncrypted)
            assertFalse((pdfBox.inspectMetadata(context, Uri.fromFile(unlockedFile)) as ProductionPdfResult.Success).value.isEncrypted)
            println("[4B3_PERM] r6_owner: perms=${unlocked.sourcePermissions}")
        }

        // 4. Wrong password & missing password
        PilotPasswordCredential.fromTempString("WrongPw!").use { wrong ->
            val iWrong = itext.unlockPdf(context, Uri.fromFile(r5Same), wrong, ByteArrayOutputStream())
            val bWrongR5 = pdfBox.unlockPdf(context, Uri.fromFile(r5Same), wrong, ByteArrayOutputStream())
            val bWrongR6 = pdfBox.unlockPdf(context, Uri.fromFile(r6Split), wrong, ByteArrayOutputStream())
            assertTrue("Expected InvalidPassword (iTextG R5), got $iWrong", iWrong is ProductionPdfResult.Failure && iWrong.error == PdfOperationError.InvalidPassword)
            assertTrue("Expected InvalidPassword (PdfBox R5), got $bWrongR5", bWrongR5 is ProductionPdfResult.Failure && bWrongR5.error == PdfOperationError.InvalidPassword)
            assertTrue("Expected InvalidPassword (PdfBox R6), got $bWrongR6", bWrongR6 is ProductionPdfResult.Failure && bWrongR6.error == PdfOperationError.InvalidPassword)
        }
        val bMissingR6 = pdfBox.unlockPdf(context, Uri.fromFile(r6Split), null, ByteArrayOutputStream())
        val bMissingInspect = pdfBox.inspectEncryption(context, Uri.fromFile(r6Split), null)
        assertTrue(bMissingR6 is ProductionPdfResult.Failure && bMissingR6.error == PdfOperationError.MissingPassword)
        assertTrue(bMissingInspect is ProductionPdfResult.Failure && bMissingInspect.error == PdfOperationError.MissingPassword)

        // 5. Unsupported encryption dictionaries (V=5/R=7 & Adobe.PubSec)
        val unsupportedR7 = createUnsupportedEncryptPdf("unsupported_r7.pdf")
        val unsupportedPubSec = createPublicKeyEncryptPdf("unsupported_pubsec.pdf")
        val bR7 = pdfBox.unlockPdf(context, Uri.fromFile(unsupportedR7), PilotPasswordCredential.fromTempString("pw"), ByteArrayOutputStream())
        val bPubSec = pdfBox.unlockPdf(context, Uri.fromFile(unsupportedPubSec), PilotPasswordCredential.fromTempString("pw"), ByteArrayOutputStream())
        println("[4B3_UNSUP] r7=$bR7 pubSec=$bPubSec")
        assertTrue("Expected UnsupportedEncryption on V=5/R=7, got $bR7", bR7 is ProductionPdfResult.Failure && bR7.error == PdfOperationError.UnsupportedEncryption)
        assertTrue("Expected UnsupportedEncryption on Adobe.PubSec, got $bPubSec", bPubSec is ProductionPdfResult.Failure && bPubSec.error == PdfOperationError.UnsupportedEncryption)

        // 6. Corrupted PDF & failing OutputStream
        val corrupt = File(workDir, "corrupt.pdf").apply { writeBytes("%PDF-1.7\nBAD_DATA".toByteArray()) }
        val bCorrupt = pdfBox.unlockPdf(context, Uri.fromFile(corrupt), null, ByteArrayOutputStream())
        assertTrue("Expected CorruptedDocument, got $bCorrupt", bCorrupt is ProductionPdfResult.Failure && bCorrupt.error == PdfOperationError.CorruptedDocument)

        val failingOut = object : OutputStream() {
            override fun write(b: Int) = throw IOException("Simulated SAF write failure")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("Simulated SAF write failure")
        }
        PilotPasswordCredential.fromTempString("OwnerR6#9").use { ownerPw ->
            val writeFailRes = pdfBox.unlockPdf(context, Uri.fromFile(r6Split), ownerPw, failingOut)
            assertTrue("Expected ProcessingFailure on failing OutputStream, got $writeFailRes", writeFailRes is ProductionPdfResult.Failure && writeFailRes.error is PdfOperationError.ProcessingFailure)
        }

        // 7. SAF missing source, permission denial, and cooperative cancellation
        val authority = "com.example.test.phase4b3.saf"
        val openCount = AtomicInteger(0)
        val closeCount = AtomicInteger(0)
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = when (uri.lastPathSegment) {
                "missing" -> throw FileNotFoundException("Deleted SAF document")
                "denied" -> throw SecurityException("Permission Denial: no read grant")
                else -> null
            }
            override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
            override fun getType(uri: Uri): String? = "application/pdf"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, s: String?, sa: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val shadowResolver = org.robolectric.Shadows.shadowOf(context.contentResolver)

        val missingRes = pdfBox.unlockPdf(context, Uri.fromFile(File(workDir, "no_such_file.pdf")), null, ByteArrayOutputStream())
        val deniedRes = pdfBox.unlockPdf(context, Uri.parse("content://$authority/denied"), null, ByteArrayOutputStream())
        assertTrue(missingRes is ProductionPdfResult.Failure && missingRes.error is PdfOperationError.ProcessingFailure)
        assertTrue(deniedRes is ProductionPdfResult.Failure && deniedRes.error == PdfOperationError.PermissionDenied)

        val trackedUri = Uri.parse("content://$authority/tracked_r6")
        val trackedStream: InputStream = object : FilterInputStream(FileInputStream(r6Split)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                Thread.currentThread().interrupt()
                return super.read(b, off, len)
            }
            override fun close() {
                closeCount.incrementAndGet()
                super.close()
            }
        }
        openCount.incrementAndGet()
        shadowResolver.registerInputStream(trackedUri, trackedStream)
        try {
            pdfBox.unlockPdf(context, trackedUri, PilotPasswordCredential.fromTempString("UserR6#1"), ByteArrayOutputStream())
            fail("Interrupted unlock must throw CancellationException")
        } catch (_: CancellationException) {
            // Expected
        } finally {
            Thread.interrupted()
        }
        assertEquals("SAF stream must close on mid-copy cancellation", openCount.get(), closeCount.get())
        assertZeroScratchLeftovers()
    }

    @Test
    fun unlockContentAndStructureIntegrityMatrixAcrossAllFixtureTypes() {
        val pw = "IntegrityPw#4B3"
        val fixtures = mutableListOf<Triple<String, File, Boolean>>() // label, plainPdf, isImageOnly

        fixtures += Triple("single_1p", createTextPdf("m_1p.pdf", listOf("SINGLE_PAGE_4B3"), title = "One", author = "Auth", subject = "Subj", creator = "Creator"), false)
        fixtures += Triple("multi_20p", createTextPdf("m_20p.pdf", (1..20).map { "PAGE_${it}_MARKER_4B3" }), false)
        fixtures += Triple("large_50p", createTextPdf("m_50p.pdf", (1..50).map { "LARGE_${it}_MARKER_4B3" }), false)
        fixtures += Triple("huge_100p", createTextPdf("m_100p.pdf", (1..100).map { "HUNDRED_${it}_4B3" }), false)
        fixtures += Triple("rotated_4p", createRotatedPdf(createTextPdf("m_rot_src.pdf", (1..4).map { "ROT_PAGE_$it" }), "m_rot.pdf"), false)
        fixtures += Triple("image_8p", createImagePdf("m_img8.pdf", 8, 640, 480, 82), true)
        fixtures += Triple("mixed_sizes", createMixedSizePdf("m_mixed.pdf"), false)
        fixtures += Triple("objstm_compressed", createTextPdf("m_objstm.pdf", (1..12).map { "OBJSTM_LINE_$it" }, fullCompression = true, title = "ObjStm PDF"), false)

        val (hindiFile, fontLabel) = createHindiMixedPdf("m_hindi.pdf")
        if (hindiFile != null) {
            fixtures += Triple("hindi_mixed", hindiFile, false)
            println("[4B3_MATRIX] hindi_font=$fontLabel")
        }

        PilotPasswordCredential.fromTempString(pw).use { cred ->
            for ((label, plainPdf, isImageOnly) in fixtures) {
                val expectedMeta = (pdfBox.inspectMetadata(context, Uri.fromFile(plainPdf)) as ProductionPdfResult.Success).value
                val expectedText = (pdfBox.extractText(context, Uri.fromFile(plainPdf)) as ProductionPdfResult.Success).value

                val encR6 = encryptR6WithPdfBox(plainPdf, "enc_r6_$label.pdf", pw)
                val unlockedOut = ByteArrayOutputStream()
                val res = pdfBox.unlockPdf(context, Uri.fromFile(encR6), cred, unlockedOut)
                assertTrue("Unlock failed for R=6 fixture $label: $res", res is ProductionPdfResult.Success)
                val unlockedFile = File(workDir, "unlk_r6_$label.pdf").apply { writeBytes(unlockedOut.toByteArray()) }

                // Reopen with BOTH PdfBox and iTextG to confirm integrity
                val iMeta = (itext.inspectMetadata(context, Uri.fromFile(unlockedFile)) as ProductionPdfResult.Success).value
                val bMeta = (pdfBox.inspectMetadata(context, Uri.fromFile(unlockedFile)) as ProductionPdfResult.Success).value
                assertFalse("$label still encrypted (iTextG)", iMeta.isEncrypted)
                assertFalse("$label still encrypted (PdfBox)", bMeta.isEncrypted)
                assertEquals("$label pageCount mismatch (iTextG)", expectedMeta.pageCount, iMeta.pageCount)
                assertEquals("$label pageCount mismatch (PdfBox)", expectedMeta.pageCount, bMeta.pageCount)
                assertEquals("$label rotations mismatch", expectedMeta.pages.map { it.rotationDegrees }, bMeta.pages.map { it.rotationDegrees })
                assertEquals("$label rotations mismatch (iTextG)", expectedMeta.pages.map { it.rotationDegrees }, iMeta.pages.map { it.rotationDegrees })
                expectedMeta.pages.indices.forEach { idx ->
                    assertEquals("$label page $idx width mismatch", expectedMeta.pages[idx].mediaWidthPt, bMeta.pages[idx].mediaWidthPt, 0.5f)
                    assertEquals("$label page $idx height mismatch", expectedMeta.pages[idx].mediaHeightPt, bMeta.pages[idx].mediaHeightPt, 0.5f)
                }
                assertEquals("$label title mismatch", expectedMeta.title, bMeta.title)
                assertEquals("$label author mismatch", expectedMeta.author, bMeta.author)
                assertEquals("$label subject mismatch", expectedMeta.subject, bMeta.subject)
                assertEquals("$label creator mismatch", expectedMeta.creator, bMeta.creator)

                val bText = (pdfBox.extractText(context, Uri.fromFile(unlockedFile)) as ProductionPdfResult.Success).value
                val iText = (itext.extractText(context, Uri.fromFile(unlockedFile)) as ProductionPdfResult.Success).value
                if (isImageOnly) {
                    assertTrue("$label expected empty text", bText.isEmpty() && iText.isEmpty())
                } else {
                    assertEquals("$label collapsed text mismatch (PdfBox)", collapseWs(expectedText), collapseWs(bText))
                    assertEquals("$label collapsed text mismatch (iTextG)", collapseWs(expectedText), collapseWs(iText))
                }
                println("[4B3_MATRIX] r6_$label=PASS pages=${bMeta.pageCount} srcBytes=${encR6.length()} outBytes=${unlockedFile.length()}")
            }
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun performanceAndMemoryComparisonItextGVsPdfBoxOnR5() {
        val pw = "PerfPw#4B3"
        val samples = listOf(
            "small_1p" to createTextPdf("p_1.pdf", listOf("Perf 1p baseline")),
            "multi_20p" to createTextPdf("p_20.pdf", (1..20).map { i -> "P$i " + "Benchmark line. ".repeat(12) }),
            "large_50p" to createTextPdf("p_50.pdf", (1..50).map { i -> "L$i " + "Large benchmark line. ".repeat(14) }),
            "image_8p" to createImagePdf("p_img8.pdf", 8, 800, 600, 82)
        )
        val iterations = 10
        val rt = Runtime.getRuntime()

        PilotPasswordCredential.fromTempString(pw).use { cred ->
            for ((label, plain) in samples) {
                val r5 = encryptR5WithItext(plain, "perf_r5_$label.pdf", pw)
                val r6 = encryptR6WithPdfBox(plain, "perf_r6_$label.pdf", pw)
                val r5Uri = Uri.fromFile(r5)
                val r6Uri = Uri.fromFile(r6)

                // Warmup
                itext.unlockPdf(context, r5Uri, cred, ByteArrayOutputStream())
                pdfBox.unlockPdf(context, r5Uri, cred, ByteArrayOutputStream())

                var iBytes = 0L
                System.gc()
                val iHeapBefore = (rt.totalMemory() - rt.freeMemory()) / 1024
                val iTotalMs = measureNanoTime {
                    repeat(iterations) {
                        val out = ByteArrayOutputStream()
                        val res = itext.unlockPdf(context, r5Uri, cred, out) as ProductionPdfResult.Success
                        iBytes = res.value.bytesWritten
                    }
                } / 1_000_000L
                System.gc()
                val iHeapAfter = (rt.totalMemory() - rt.freeMemory()) / 1024

                var bBytes = 0L
                System.gc()
                val bHeapBefore = (rt.totalMemory() - rt.freeMemory()) / 1024
                val bTotalMs = measureNanoTime {
                    repeat(iterations) {
                        val out = ByteArrayOutputStream()
                        val res = pdfBox.unlockPdf(context, r5Uri, cred, out) as ProductionPdfResult.Success
                        bBytes = res.value.bytesWritten
                    }
                } / 1_000_000L
                System.gc()
                val bHeapAfter = (rt.totalMemory() - rt.freeMemory()) / 1024

                var bR6Bytes = 0L
                val bR6TotalMs = measureNanoTime {
                    repeat(iterations) {
                        val out = ByteArrayOutputStream()
                        val res = pdfBox.unlockPdf(context, r6Uri, cred, out) as ProductionPdfResult.Success
                        bR6Bytes = res.value.bytesWritten
                    }
                } / 1_000_000L

                println(
                    "[4B3_PERF] $label inR5=${r5.length()}B " +
                        "iTextR5=${iTotalMs / iterations}ms/${iBytes}B(heap ${iHeapBefore}->${iHeapAfter}KB) " +
                        "pbR5=${bTotalMs / iterations}ms/${bBytes}B(heap ${bHeapBefore}->${bHeapAfter}KB) " +
                        "pbR6=${bR6TotalMs / iterations}ms/${bR6Bytes}B (HOST_JVM_ONLY)"
                )
            }
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun featureFlagIndependenceAndProductionIsolationVerified() {
        assertFalse(PdfEnginePilotFlags.DEFAULT_PDFBOX_PILOT_ENABLED)
        assertFalse(PdfEnginePilotFlags.DEFAULT_PDFBOX_R6_UNLOCK_PILOT_ENABLED)
        assertFalse(PdfEnginePilotFlags.PRODUCTION_DEFAULT.pdfBoxPilotEnabled)
        assertFalse(PdfEnginePilotFlags.PRODUCTION_DEFAULT.pdfBoxR6UnlockPilotEnabled)

        val plain = createTextPdf("flag_base.pdf", listOf("Isolation Check 4B.3"))
        val r6 = encryptR6WithPdfBox(plain, "flag_r6.pdf", "FlagPw#4B3")

        // 1. Production default: all operations on iTextG, PdfBox never initialized
        val lazyAdapter = PdfBoxProductionAdapter()
        val defaultRouter = ProductionPdfEngineRouter(pdfBoxAdapter = lazyAdapter)
        assertEquals(ProductionPdfBackend.ITEXTG, defaultRouter.resolveBackend(PilotPdfOperation.INSPECT_METADATA))
        assertEquals(ProductionPdfBackend.ITEXTG, defaultRouter.resolveBackend(PilotPdfOperation.EXTRACT_TEXT))
        assertEquals(ProductionPdfBackend.ITEXTG, defaultRouter.resolveUnlockBackend())
        val defaultUnlock = PilotPasswordCredential.fromTempString("FlagPw#4B3").use { pw ->
            defaultRouter.unlockPdf(context, Uri.fromFile(r6), pw, ByteArrayOutputStream())
        }
        assertTrue(defaultUnlock is ProductionPdfResult.Failure && defaultUnlock.backend == ProductionPdfBackend.ITEXTG && defaultUnlock.error == PdfOperationError.UnsupportedEncryption)
        assertFalse("PdfBox must stay uninitialized under default flags", lazyAdapter.isInitialized)

        // 2. Read-only pilot ON, unlock pilot OFF -> unlock stays strictly on iTextG
        val readOnlyOnlyRouter = ProductionPdfEngineRouter(
            flags = PdfEnginePilotFlags(pdfBoxPilotEnabled = true, pdfBoxR6UnlockPilotEnabled = false),
            pdfBoxAdapter = lazyAdapter
        )
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, readOnlyOnlyRouter.resolveBackend(PilotPdfOperation.INSPECT_METADATA))
        assertEquals(ProductionPdfBackend.ITEXTG, readOnlyOnlyRouter.resolveUnlockBackend())

        // 3. Unlock pilot ON, read-only pilot OFF -> metadata/text stay on iTextG, unlock uses PdfBox
        val unlockOnlyRouter = ProductionPdfEngineRouter(
            flags = PdfEnginePilotFlags(pdfBoxPilotEnabled = false, pdfBoxR6UnlockPilotEnabled = true),
            pdfBoxAdapter = lazyAdapter
        )
        assertEquals(ProductionPdfBackend.ITEXTG, unlockOnlyRouter.resolveBackend(PilotPdfOperation.INSPECT_METADATA))
        assertEquals(ProductionPdfBackend.ITEXTG, unlockOnlyRouter.resolveBackend(PilotPdfOperation.EXTRACT_TEXT))
        assertEquals(ProductionPdfBackend.PDFBOX_ANDROID, unlockOnlyRouter.resolveUnlockBackend())
        val metaRes = unlockOnlyRouter.inspectMetadata(context, Uri.fromFile(plain))
        assertTrue(metaRes is ProductionPdfResult.Success && metaRes.backend == ProductionPdfBackend.ITEXTG)
        val r6UnlockRes = PilotPasswordCredential.fromTempString("FlagPw#4B3").use { pw ->
            unlockOnlyRouter.unlockPdf(context, Uri.fromFile(r6), pw, ByteArrayOutputStream())
        }
        assertTrue(r6UnlockRes is ProductionPdfResult.Success && r6UnlockRes.backend == ProductionPdfBackend.PDFBOX_ANDROID)

        // 4. Zero silent fallback when PdfBox fails
        val corrupt = File(workDir, "flag_corrupt.pdf").apply { writeBytes("%PDF-1.7\nBAD".toByteArray()) }
        val failRes = unlockOnlyRouter.unlockPdf(context, Uri.fromFile(corrupt), null, ByteArrayOutputStream())
        assertTrue(failRes is ProductionPdfResult.Failure && failRes.backend == ProductionPdfBackend.PDFBOX_ANDROID && failRes.error == PdfOperationError.CorruptedDocument)

        // 5. Legacy production PdfUtils untouched & unethicalreading remains false
        val legacyEnc = File(workDir, "legacy_r5.pdf")
        FileOutputStream(legacyEnc).use { out ->
            PdfUtils.protectPdf(context, Uri.fromFile(plain), "Legacy#4B3", out)
        }
        val legacyUnlk = ByteArrayOutputStream()
        PdfUtils.unlockPdf(context, Uri.fromFile(legacyEnc), "Legacy#4B3", legacyUnlk)
        assertTrue(legacyUnlk.size() > 0)
        assertFalse(PdfReader.unethicalreading)

        // 6. Password redaction & credential lifecycle
        val cred = PilotPasswordCredential.fromTempString("TopSecret#4B3")
        assertNotNull(cred.toString())
        assertEquals("PilotPasswordCredential(***)", cred.toString())
        cred.close()
        assertTrue(cred.isEmpty)
        assertNull(runCatching { cred.copyChars() }.getOrNull())
        assertZeroScratchLeftovers()
    }

    companion object {
        private const val HINDI_SAMPLE = "नमस्ते फ्लिप दस्तावेज़ 2026 हिन्दी — प्रमुख परीक्षण"
    }
}
