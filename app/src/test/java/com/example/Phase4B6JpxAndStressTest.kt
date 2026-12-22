package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.ItextGProductionAdapter
import com.example.pdfengine.PdfBoxProductionAdapter
import com.example.pdfengine.PdfEncryptionScheme
import com.example.pdfengine.PdfEnginePilotFlags
import com.example.pdfengine.PilotPasswordCredential
import com.example.pdfengine.ProductionPdfBackend
import com.example.pdfengine.ProductionPdfEngineRouter
import com.example.pdfengine.ProductionPdfResult
import com.itextpdf.text.Document
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.pdf.PdfArray
import com.itextpdf.text.pdf.PdfDictionary
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfStream
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.filter.FilterFactory
import com.tom_roush.pdfbox.filter.MissingImageReaderException
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.DeflaterOutputStream
import kotlin.system.measureNanoTime

/**
 * Phase 4B.6 Workstreams C & F: JPX/JPEG 2000 preservation & decode boundary +
 * repeatable lifecycle, stress, cancellation, large PDF, and concurrent execution verification
 * (host JVM / Robolectric SDK 34 only — NOT Android ART runtime telemetry).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4B6JpxAndStressTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val itext = ItextGProductionAdapter()
    private val pdfBox = PdfBoxProductionAdapter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_4b6_jpx_stress_").toFile()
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
        assertTrue("Expected 0 leftover PdfBox scratch dirs, found $remaining", remaining.isEmpty())
    }

    private fun sampleJpxBytes(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x00, 0x0C, 0x6A, 0x50, 0x20, 0x20,
        0x0D, 0x0A, 0x87.toByte(), 0x0A,
        0xFF.toByte(), 0x4F, 0xFF.toByte(), 0x51,
        0x00, 0x29, 0x00, 0x00
    )

    private fun createPdfWithJpx(
        name: String,
        markerText: String,
        payload: ByteArray = sampleJpxBytes(),
        flateWrapped: Boolean = false
    ): File {
        val target = File(workDir, name)
        val src = File(workDir, "src_$name").also { out ->
            FileOutputStream(out).use { fos ->
                val d = Document(PageSize.A4)
                PdfWriter.getInstance(d, fos)
                d.open()
                d.add(Paragraph(markerText))
                d.close()
            }
        }
        val reader = PdfReader(src.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                val body = if (flateWrapped) {
                    ByteArrayOutputStream().also { baos ->
                        DeflaterOutputStream(baos).use { it.write(payload) }
                    }.toByteArray()
                } else {
                    payload
                }
                val stream = PdfStream(body).apply {
                    put(PdfName.TYPE, PdfName.XOBJECT)
                    put(PdfName.SUBTYPE, PdfName.IMAGE)
                    put(PdfName.WIDTH, PdfNumber(4))
                    put(PdfName.HEIGHT, PdfNumber(4))
                    put(PdfName.COLORSPACE, PdfName.DEVICERGB)
                    put(PdfName.BITSPERCOMPONENT, PdfNumber(8))
                    if (flateWrapped) {
                        put(PdfName.FILTER, PdfArray().apply { add(PdfName.FLATEDECODE); add(PdfName.JPXDECODE) })
                    } else {
                        put(PdfName.FILTER, PdfName.JPXDECODE)
                    }
                }
                val ref = stamper.writer.addToBody(stream).indirectReference
                val pageDict = reader.getPageN(1)
                val resources = pageDict.getAsDict(PdfName.RESOURCES) ?: PdfDictionary().also {
                    pageDict.put(PdfName.RESOURCES, it)
                }
                val xObjects = resources.getAsDict(PdfName.XOBJECT) ?: PdfDictionary().also {
                    resources.put(PdfName.XOBJECT, it)
                }
                xObjects.put(PdfName("ImJpx"), ref)
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun createJpxContentStreamPdf(name: String, body: ByteArray): File {
        val rawHead = buildString {
            append("%PDF-1.7\n")
            append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
            append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >>\nendobj\n")
            append("4 0 obj\n<< /Length ${body.size} /Filter /JPXDecode >>\nstream\n")
        }
        val tail = "\nendstream\nendobj\n" +
            "xref\n0 5\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n" +
            "0000000115 00000 n \n0000000196 00000 n \n" +
            "trailer\n<< /Size 5 /Root 1 0 R >>\nstartxref\n290\n%%EOF"
        return File(workDir, name).apply {
            FileOutputStream(this).use { out ->
                out.write(rawHead.toByteArray(Charsets.ISO_8859_1))
                out.write(body)
                out.write(tail.toByteArray(Charsets.ISO_8859_1))
            }
        }
    }

    private fun encryptAes128(source: File, name: String, pw: String): File {
        val target = File(workDir, name)
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                stamper.setEncryption(
                    pw.toByteArray(Charsets.UTF_8),
                    pw.toByteArray(Charsets.UTF_8),
                    PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                    PdfWriter.ENCRYPTION_AES_128
                )
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun encryptR5(source: File, name: String, pw: String): File {
        val target = File(workDir, name)
        val reader = PdfReader(source.readBytes())
        try {
            FileOutputStream(target).use { out ->
                val stamper = PdfStamper(reader, out)
                stamper.setEncryption(
                    pw.toByteArray(Charsets.UTF_8),
                    pw.toByteArray(Charsets.UTF_8),
                    PdfWriter.ALLOW_PRINTING or PdfWriter.ALLOW_COPY,
                    PdfWriter.ENCRYPTION_AES_256
                )
                stamper.close()
            }
        } finally {
            reader.close()
        }
        return target
    }

    private fun encryptR6(source: File, name: String, pw: String): File {
        val target = File(workDir, name)
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(source).use { doc ->
            val policy = StandardProtectionPolicy(pw, pw, AccessPermission().apply {
                setCanPrint(true)
                setCanExtractContent(true)
            }).apply { encryptionKeyLength = 256 }
            doc.protect(policy)
            doc.save(target)
        }
        return target
    }

    @Test
    fun workstreamC_jpxPreservationAcrossEncryptionAndDecodeBoundaries() {
        val jpxPlain = createPdfWithJpx("jpx_plain.pdf", "JPX_PLAIN_4B6")
        val jpxMalformedImg = createPdfWithJpx(
            "jpx_mal_img.pdf",
            "JPX_MAL_IMG_4B6",
            payload = byteArrayOf(0x00, 0x13, 0x37, 0x7F, 0x55)
        )
        val jpxMultiFilter = createPdfWithJpx("jpx_flate.pdf", "JPX_FLATE_4B6", flateWrapped = true)

        val pw = "JpxStress#4B6"
        val jpxAes128 = encryptAes128(jpxPlain, "jpx_aes128.pdf", pw)
        val jpxR5 = encryptR5(jpxPlain, "jpx_r5.pdf", pw)
        val jpxR6 = encryptR6(jpxPlain, "jpx_r6.pdf", pw)

        PilotPasswordCredential.fromTempString(pw).use { cred ->
            for ((label, file, credForCase) in listOf(
                Triple("plain", jpxPlain, null),
                Triple("malformed_img_xobj", jpxMalformedImg, null),
                Triple("multi_flate_jpx", jpxMultiFilter, null),
                Triple("aes128", jpxAes128, cred),
                Triple("aes256_r5", jpxR5, cred),
                Triple("aes256_r6", jpxR6, cred)
            )) {
                val uri = Uri.fromFile(file)
                val meta = pdfBox.inspectMetadata(context, uri, credForCase)
                val text = pdfBox.extractText(context, uri, credForCase)
                val enc = pdfBox.inspectEncryption(context, uri, credForCase)
                assertTrue("$label metadata failed: $meta", meta is ProductionPdfResult.Success)
                assertTrue("$label text failed: $text", text is ProductionPdfResult.Success)
                assertTrue("$label enc failed: $enc", enc is ProductionPdfResult.Success)

                val out = ByteArrayOutputStream()
                val unlock = pdfBox.unlockPdf(context, uri, credForCase, out)
                assertTrue("$label unlock failed: $unlock", unlock is ProductionPdfResult.Success && out.size() > 0)

                PDDocument.load(out.toByteArray()).use { pd ->
                    assertFalse("$label still encrypted after unlock", pd.isEncrypted)
                    val xObj = pd.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT)
                    val imJpx = xObj?.getCOSStream(COSName.getPDFName("ImJpx"))
                    assertNotNull("$label ImJpx missing", imJpx)
                    val filterItem = imJpx!!.getDictionaryObject(COSName.FILTER)
                    if (label == "multi_flate_jpx") {
                        val arr = filterItem as COSArray
                        assertEquals(COSName.FLATE_DECODE, arr.getObject(0))
                        assertEquals(COSName.JPX_DECODE, arr.getObject(1))
                    } else {
                        assertEquals(COSName.JPX_DECODE, filterItem)
                    }
                    if (label != "multi_flate_jpx" && label != "malformed_img_xobj") {
                        val raw = imJpx.createRawInputStream().use { it.readBytes() }
                        assertArrayEquals("$label raw JPX payload altered", sampleJpxBytes(), raw)
                    }
                }
            }
        }

        // Actual JPX decode boundary (JPXFilter.decode natively throws MissingImageReaderException:
        // "Cannot read JPX image: JP2Android is not installed.", and runWithJpxCodecGuard also wraps
        // any direct NoClassDefFoundError on JP2Decoder/JP2Encoder/JPXFilter into MissingImageReaderException).
        PDFBoxResourceLoader.init(context.applicationContext)
        val jpxFilter = FilterFactory.INSTANCE.getFilter(COSName.JPX_DECODE)
        val directDecodeFailure = runCatching {
            pdfBox.runWithJpxCodecGuard {
                jpxFilter.decode(ByteArrayInputStream(sampleJpxBytes()), ByteArrayOutputStream(), COSDictionary(), 0)
            }
        }.exceptionOrNull()
        assertTrue(
            "Direct JPXFilter.decode must fail with MissingImageReaderException, got $directDecodeFailure",
            directDecodeFailure is MissingImageReaderException
        )

        val directEncodeFailure = runCatching {
            pdfBox.runWithJpxCodecGuard {
                com.tom_roush.pdfbox.cos.COSStream().createOutputStream(COSName.JPX_DECODE).use { out ->
                    out.write(sampleJpxBytes())
                }
            }
        }.exceptionOrNull()
        assertTrue(
            "COSStream JPXDecode encode boundary without JP2 encoder must fail cleanly, got $directEncodeFailure",
            directEncodeFailure is IOException
        )

        for (missingClass in listOf(
            "com/gemalto/jp2/JP2Decoder",
            "com/gemalto/jp2/JP2Encoder",
            "com/tom_roush/pdfbox/filter/JPXFilter"
        )) {
            val wrapped = runCatching {
                pdfBox.runWithJpxCodecGuard<Unit> { throw NoClassDefFoundError(missingClass) }
            }.exceptionOrNull()
            assertTrue("Expected MissingImageReaderException for $missingClass", wrapped is MissingImageReaderException)
            assertTrue(wrapped?.cause is NoClassDefFoundError)
        }

        for ((label, bytes) in listOf(
            "valid_hdr_content" to sampleJpxBytes(),
            "malformed_jpx_content" to byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())
        )) {
            val contentJpx = createJpxContentStreamPdf("jpx_$label.pdf", bytes)
            val res = pdfBox.extractText(context, Uri.fromFile(contentJpx))
            assertTrue(
                "$label expected ProcessingFailure(MissingImageReaderException), got $res",
                res is ProductionPdfResult.Failure &&
                    res.error is PdfOperationError.ProcessingFailure &&
                    res.error.cause is MissingImageReaderException
            )
        }

        // Guard rejects/propagates unrelated LinkageError and non-JPX NoClassDefFoundError
        for (expectedErr in listOf(
            NoClassDefFoundError("com/example/OtherMissingClass"),
            UnsatisfiedLinkError("native_foo"),
            ExceptionInInitializerError(IllegalStateException("init boom"))
        )) {
            try {
                pdfBox.runWithJpxCodecGuard<Unit> { throw expectedErr }
                fail("Unrelated LinkageError ${expectedErr::class.simpleName} must propagate")
            } catch (thrown: Throwable) {
                assertTrue(thrown === expectedErr)
            }
        }

        // Confirm exactly 2 narrow gemalto JP2 -dontwarn rules if running with app CWD
        val proguard = File("proguard-rules.pro").takeIf { it.isFile }
            ?: File("app/proguard-rules.pro").takeIf { it.isFile }
        if (proguard != null) {
            val dontwarnLines = proguard.readLines().map { it.trim() }.filter { it.startsWith("-dontwarn") }
            assertEquals(
                listOf(
                    "-dontwarn com.itextpdf.license.LicenseKey",
                    "-dontwarn com.gemalto.jp2.JP2Decoder",
                    "-dontwarn com.gemalto.jp2.JP2Encoder"
                ),
                dontwarnLines
            )
        }
        assertZeroScratchLeftovers()
    }

    @Test
    fun workstreamF_repeatedLifecycleLargePdfAndConcurrentStress() {
        val plain80p = File(workDir, "stress_80p.pdf")
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            repeat(80) { i ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(48f, 750f)
                    cs.showText("Stress 80p marker page ${i + 1}")
                    cs.endText()
                }
            }
            doc.save(plain80p)
        }
        val enc80pR6 = encryptR6(plain80p, "stress_80p_r6.pdf", "StressPw#80")
        val jpxR6 = encryptR6(createPdfWithJpx("stress_jpx.pdf", "STRESS_JPX_MARKER"), "stress_jpx_r6.pdf", "StressPw#80")
        val enc1pR5 = encryptR5(
            createPdfWithJpx("stress_r5_src.pdf", "STRESS_R5_MARKER"),
            "stress_r5.pdf",
            "StressPw#80"
        )

        val authority = "com.example.test.phase4b6.stress"
        val opens = AtomicInteger(0)
        val closes = AtomicInteger(0)
        val resolver = Shadows.shadowOf(context.contentResolver)

        fun trackedUri(tag: String, file: File): Uri {
            val uri = Uri.parse("content://$authority/$tag")
            opens.incrementAndGet()
            resolver.registerInputStream(
                uri,
                object : FilterInputStream(FileInputStream(file)) {
                    override fun close() {
                        closes.incrementAndGet()
                        super.close()
                    }
                }
            )
            return uri
        }

        PilotPasswordCredential.fromTempString("StressPw#80").use { pw ->
            PilotPasswordCredential.fromTempString("WrongStress#").use { wrong ->
                // 1. 15x repeated R=5 + R=6 unlocks
                val r5UnlockMs = measureNanoTime {
                    repeat(15) { i ->
                        val out = ByteArrayOutputStream()
                        val res = pdfBox.unlockPdf(context, trackedUri("r5_$i", enc1pR5), pw, out)
                        assertTrue("R=5 iter $i failed: $res", res is ProductionPdfResult.Success && out.size() > 0)
                    }
                } / 1_000_000L

                val r6UnlockMs = measureNanoTime {
                    repeat(15) { i ->
                        val out = ByteArrayOutputStream()
                        val res = pdfBox.unlockPdf(context, trackedUri("r6_$i", jpxR6), pw, out)
                        assertTrue("R=6 iter $i failed: $res", res is ProductionPdfResult.Success && out.size() > 0)
                    }
                } / 1_000_000L

                // 2. 20x repeated metadata inspection & text extraction (encrypted + plain)
                val metaMs = measureNanoTime {
                    repeat(20) { i ->
                        val res = pdfBox.inspectMetadata(context, trackedUri("meta_$i", if (i % 2 == 0) plain80p else enc80pR6), if (i % 2 == 0) null else pw)
                        assertTrue("meta iter $i failed: $res", res is ProductionPdfResult.Success && res.value.pageCount == 80)
                    }
                } / 1_000_000L

                val textMs = measureNanoTime {
                    repeat(20) { i ->
                        val res = pdfBox.extractText(context, trackedUri("txt_$i", if (i % 2 == 0) plain80p else jpxR6), if (i % 2 == 0) null else pw)
                        assertTrue("text iter $i failed: $res", res is ProductionPdfResult.Success && res.value.isNotEmpty())
                    }
                } / 1_000_000L

                // 3. 10x repeated JPX-preserving unlock + 15x wrong-password loop
                val jpxMs = measureNanoTime {
                    repeat(10) { i ->
                        val out = ByteArrayOutputStream()
                        val res = pdfBox.unlockPdf(context, trackedUri("jpx_$i", jpxR6), pw, out)
                        assertTrue(res is ProductionPdfResult.Success && out.size() > 0)
                    }
                } / 1_000_000L

                val wrongMs = measureNanoTime {
                    repeat(15) { i ->
                        val out = ByteArrayOutputStream()
                        val res = pdfBox.unlockPdf(context, trackedUri("wrong_$i", jpxR6), wrong, out)
                        assertTrue(res is ProductionPdfResult.Failure && res.error == PdfOperationError.InvalidPassword)
                        assertEquals(0, out.size())
                    }
                } / 1_000_000L

                // 4. Concurrent bounded 4-thread execution against ProductionPdfEngineRouter (flag-enabled test instance)
                val pilotRouter = ProductionPdfEngineRouter(
                    flags = PdfEnginePilotFlags(pdfBoxPilotEnabled = true, pdfBoxR6UnlockPilotEnabled = true),
                    pdfBoxAdapter = pdfBox
                )
                val pool = Executors.newFixedThreadPool(4)
                val concurrentMs = measureNanoTime {
                    val futures = (0 until 12).map { idx ->
                        pool.submit(Callable {
                            val u = Uri.fromFile(enc80pR6)
                            when (idx % 3) {
                                0 -> pilotRouter.inspectMetadata(context, u, pw)
                                1 -> pilotRouter.extractText(context, Uri.fromFile(jpxR6), pw)
                                else -> pilotRouter.unlockPdf(context, u, pw, ByteArrayOutputStream())
                            }
                        })
                    }
                    pool.shutdown()
                    assertTrue("Concurrent stress pool timed out", pool.awaitTermination(60, TimeUnit.SECONDS))
                    futures.forEachIndexed { idx, f ->
                        val res = f.get()
                        assertTrue("Concurrent task $idx failed: $res", res is ProductionPdfResult.Success && res.backend == ProductionPdfBackend.PDFBOX_ANDROID)
                    }
                } / 1_000_000L

                println(
                    "[4B6_STRESS] host_jvm_only=true " +
                        "plain80pBytes=${plain80p.length()} r6_80pBytes=${enc80pR6.length()} jpxR6Bytes=${jpxR6.length()} r5Bytes=${enc1pR5.length()} " +
                        "r5_15x_ms=$r5UnlockMs r6_15x_ms=$r6UnlockMs meta80p_20x_ms=$metaMs text_20x_ms=$textMs " +
                        "jpx_10x_ms=$jpxMs wrong_15x_ms=$wrongMs concurrent12_4threads_ms=$concurrentMs"
                )
            }
        }

        // Large 80p unlock verification + zero stream leaks + zero scratch leftovers + unethicalreading untouched
        val largeOut = ByteArrayOutputStream()
        PilotPasswordCredential.fromTempString("StressPw#80").use { pw ->
            val bigUnlock = pdfBox.unlockPdf(context, trackedUri("big_80p_unlock", enc80pR6), pw, largeOut)
            assertTrue("80p R=6 unlock failed: $bigUnlock", bigUnlock is ProductionPdfResult.Success)
        }
        val bigText = PDDocument.load(largeOut.toByteArray()).use { doc ->
            assertFalse(doc.isEncrypted)
            assertEquals(80, doc.numberOfPages)
            com.tom_roush.pdfbox.text.PDFTextStripper().getText(doc)
        }
        assertTrue(bigText.contains("Stress 80p marker page 80"))
        assertEquals("Every opened stream across stress loops must close", opens.get(), closes.get())
        assertFalse(PdfReader.unethicalreading)
        assertZeroScratchLeftovers()
    }
}
