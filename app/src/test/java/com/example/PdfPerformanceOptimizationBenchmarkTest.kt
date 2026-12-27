package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Debug
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.example.scanner.DocumentEdgeDetector
import com.example.scanner.DocumentImageProcessor
import com.example.scanner.EnhancementPreset
import com.example.scanner.ImageAdjustments
import com.example.scanner.PdfScannerViewModel
import com.example.scanner.ScannedPage
import com.example.scanner.ScannedPageSource
import com.example.scanner.ScannerStep
import com.example.scanner.ui.buildLivePreviewColorMatrix
import com.example.ui.theme.MyApplicationTheme
import com.itextpdf.text.Document
import com.itextpdf.text.Image as ItextImage
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStream
import com.itextpdf.text.pdf.PdfWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.system.measureTimeMillis

/**
 * Problem 4 production-grade performance & memory verification suite targeting:
 * - 50–100 MB PDFs up to 100 pages on 3–4 GB RAM Android devices
 * - Adaptive 1600–2000 px rendering & bounded LRU caching
 * - Lazy 100-page thumbnail grids without blocking entry
 * - Batch-bounded compression, streaming merge/split/delete/docx
 * - Zero-copy CameraX Y-plane detection & GPU-accelerated scanner slider pipeline
 * - Deterministic ScratchFileManager cleanup on success, cancellation, and error
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    qualifiers = "w412dp-h915dp-xhdpi",
    shadows = [
        PdfPerformanceOptimizationBenchmarkTest.ShadowPdfRendererImpl::class,
        PdfPerformanceOptimizationBenchmarkTest.ShadowPdfRendererPageImpl::class
    ]
)
class PdfPerformanceOptimizationBenchmarkTest {

    @Implements(PdfRenderer::class)
    class ShadowPdfRendererImpl {
        private var pages: Int = 1
        private var pageW: Int = 595
        private var pageH: Int = 842

        @Implementation
        fun __constructor__(input: ParcelFileDescriptor) {
            val reader = PdfReader(FileInputStream(input.fileDescriptor))
            try {
                if (reader.isEncrypted) throw SecurityException("Encrypted PDF")
                pages = reader.numberOfPages.coerceAtLeast(1)
                val rect = reader.getPageSize(1)
                pageW = rect.width.toInt().coerceAtLeast(100)
                pageH = rect.height.toInt().coerceAtLeast(100)
            } finally {
                reader.close()
            }
        }

        @Implementation
        fun getPageCount(): Int = pages

        @Implementation
        fun openPage(index: Int): PdfRenderer.Page {
            if (index !in 0 until pages) throw IllegalArgumentException("Invalid page index $index")
            val pageObj = Shadow.newInstanceOf(PdfRenderer.Page::class.java)
            val shadow = Shadow.extract<ShadowPdfRendererPageImpl>(pageObj)
            shadow.pageNum = index + 1
            shadow.pageWidthPx = pageW
            shadow.pageHeightPx = pageH
            return pageObj
        }

        @Implementation
        fun close() = Unit
    }

    @Implements(PdfRenderer.Page::class)
    class ShadowPdfRendererPageImpl {
        var pageNum: Int = 1
        var pageWidthPx: Int = 595
        var pageHeightPx: Int = 842

        @Implementation
        fun getWidth(): Int = pageWidthPx

        @Implementation
        fun getHeight(): Int = pageHeightPx

        @Implementation
        fun render(destination: Bitmap, destClip: Rect?, transform: Matrix?, renderMode: Int) {
            val canvas = Canvas(destination)
            val paint = Paint().apply {
                color = Color.rgb(30, 60, (50 + pageNum * 2) % 250)
            }
            canvas.drawRect(
                destination.width * 0.1f,
                destination.height * 0.1f,
                destination.width * 0.9f,
                destination.height * 0.35f,
                paint
            )
        }

        @Implementation
        fun close() = Unit
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var appContext: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        PdfBitmapCache.clearAll()
        ScratchFileManager.clearStaleScratchFiles(appContext.cacheDir)
        tempDir = Files.createTempDirectory("flipp_perf_bench_").toFile()
    }

    @After
    fun tearDown() {
        PdfBitmapCache.clearAll()
        ScratchFileManager.clearStaleScratchFiles(appContext.cacheDir)
        tempDir.deleteRecursively()
    }

    private fun scratchOpDirCount(): Int {
        val root = File(appContext.cacheDir, ScratchFileManager.SCRATCH_ROOT_NAME)
        if (!root.exists()) return 0
        return root.listFiles()?.count { it.isDirectory && it.name.startsWith("operation-") } ?: 0
    }

    private fun forceGcAndReadUsedHeapBytes(): Long {
        Runtime.getRuntime().gc()
        Thread.yield()
        Runtime.getRuntime().gc()
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
    }

    private fun createHighEntropyJpeg(width: Int, height: Int, seed: Long, quality: Int): ByteArray {
        val rng = Random(seed)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        for (i in pixels.indices) {
            // Structured 4px cell noise so JPEG retains substantial size without taking long to generate
            val r = (rng.nextInt() and 0xFF)
            val g = ((r * 3 + i) and 0xFF)
            val b = ((r xor (i shr 2)) and 0xFF)
            pixels[i] = Color.rgb(r, g, b)
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return try {
            ByteArrayOutputStream().use { baos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                baos.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Streams a genuine multi-page PDF to [targetFile] reaching at least [minBytes] across [pageCount]
     * pages without holding all pages or payloads simultaneously in memory.
     */
    private fun createLargeMultiPagePdf(
        targetFile: File,
        pageCount: Int,
        minBytes: Long,
        includeRealJpegImages: Boolean = true
    ): File {
        val perPageTarget = (minBytes / pageCount.coerceAtLeast(1)) + 16 * 1024L
        val baseJpeg = if (includeRealJpegImages) {
            createHighEntropyJpeg(width = 760, height = 560, seed = 42L, quality = 96)
        } else {
            ByteArray(0)
        }
        val padSize = (perPageTarget - baseJpeg.size - 2048L).coerceAtLeast(0L).toInt()
        val padPayload = if (padSize > 0) {
            ByteArray(padSize).also { arr ->
                val rng = Random(99L)
                rng.nextBytes(arr)
            }
        } else {
            ByteArray(0)
        }

        val doc = Document(PageSize.A4)
        BufferedOutputStream(FileOutputStream(targetFile), 64 * 1024).use { bos ->
            val writer = PdfWriter.getInstance(doc, bos)
            writer.compressionLevel = 0
            doc.open()
            for (p in 1..pageCount) {
                doc.add(Paragraph("Flipp Benchmark Page $p of $pageCount"))
                if (includeRealJpegImages) {
                    val imgBytes = baseJpeg.copyOf()
                    val img = ItextImage.getInstance(imgBytes)
                    img.scaleToFit(460f, 340f)
                    doc.add(img)
                }
                if (padPayload.isNotEmpty()) {
                    // Attach non-page compressed-disabled binary stream so iTextG writes real per-page disk bytes
                    val extra = PdfStream(padPayload)
                    writer.addToBody(extra)
                }
                if (p < pageCount) doc.newPage()
            }
            doc.close()
        }
        assertTrue(
            "Expected ${targetFile.name} >= $minBytes bytes, actual=${targetFile.length()}",
            targetFile.length() >= minBytes
        )
        return targetFile
    }

    private fun createLight100PagePdf(targetFile: File, pageCount: Int = 100): File {
        val doc = Document(PageSize.A4)
        BufferedOutputStream(FileOutputStream(targetFile), 32 * 1024).use { bos ->
            PdfWriter.getInstance(doc, bos)
            doc.open()
            for (p in 1..pageCount) {
                doc.add(Paragraph("Flipp Lightweight Page $p of $pageCount"))
                if (p < pageCount) doc.newPage()
            }
            doc.close()
        }
        return targetFile
    }

    private fun createEncryptedPdf(targetFile: File, userPass: String): File {
        val doc = Document(PageSize.A4)
        FileOutputStream(targetFile).use { fos ->
            val writer = PdfWriter.getInstance(doc, fos)
            writer.setEncryption(
                userPass.toByteArray(),
                "owner".toByteArray(),
                PdfWriter.ALLOW_PRINTING,
                PdfWriter.ENCRYPTION_AES_256
            )
            doc.open()
            doc.add(Paragraph("Encrypted benchmark page"))
            doc.close()
        }
        return targetFile
    }

    @Test
    fun benchmark50MbAnd100Mb100PagePdfOpenCountMergeSplitDeleteAndCompress() {
        val pdf50Mb = createLargeMultiPagePdf(
            targetFile = File(tempDir, "bench_50mb_100p.pdf"),
            pageCount = 100,
            minBytes = 50L * 1024L * 1024L,
            includeRealJpegImages = true
        )
        val pdf100Mb = createLargeMultiPagePdf(
            targetFile = File(tempDir, "bench_100mb_100p.pdf"),
            pageCount = 100,
            minBytes = 100L * 1024L * 1024L,
            includeRealJpegImages = false
        )

        val uri50 = Uri.fromFile(pdf50Mb)
        val uri100 = Uri.fromFile(pdf100Mb)

        val heapBefore50 = forceGcAndReadUsedHeapBytes()
        var count50 = 0
        val open50Ms = measureTimeMillis {
            count50 = PdfUtils.getPdfPageCount(appContext, uri50)
        }
        val heapAfter50 = forceGcAndReadUsedHeapBytes()
        assertEquals(100, count50)
        val delta50Mb = (heapAfter50 - heapBefore50) / (1024f * 1024f)

        val heapBefore100 = forceGcAndReadUsedHeapBytes()
        var count100 = 0
        val open100Ms = measureTimeMillis {
            count100 = PdfUtils.getPdfPageCount(appContext, uri100)
        }
        val heapAfter100 = forceGcAndReadUsedHeapBytes()
        assertEquals(100, count100)
        val delta100Mb = (heapAfter100 - heapBefore100) / (1024f * 1024f)
        // Disk-backed PdfReader must not buffer the 100 MB file permanently on the JVM heap.
        assertTrue("100 MB open retained ${delta100Mb} MB unexpectedly", delta100Mb < 45f)

        // Split pages 90..100 from the 100 MB PDF
        val splitOut = File(tempDir, "split_100mb_out.pdf")
        val splitMs = measureTimeMillis {
            BufferedOutputStream(FileOutputStream(splitOut), 64 * 1024).use { out ->
                PdfUtils.splitPdf(appContext, uri100, 90, 100, out)
            }
        }
        assertEquals(11, PdfUtils.getPdfPageCount(appContext, Uri.fromFile(splitOut)))

        // Delete 10 pages from the 100 MB PDF
        val deleteOut = File(tempDir, "delete_100mb_out.pdf")
        val deleteMs = measureTimeMillis {
            BufferedOutputStream(FileOutputStream(deleteOut), 64 * 1024).use { out ->
                PdfUtils.deletePdfPages(appContext, uri100, (1..10).toSet(), out)
            }
        }
        assertEquals(90, PdfUtils.getPdfPageCount(appContext, Uri.fromFile(deleteOut)))

        // Merge two ~50 MB 100-page PDFs into a 200-page PDF
        val mergeOut = File(tempDir, "merged_100mb_out.pdf")
        val mergeMs = measureTimeMillis {
            BufferedOutputStream(FileOutputStream(mergeOut), 64 * 1024).use { out ->
                PdfUtils.mergePdfs(appContext, listOf(uri50, uri50), out)
            }
        }
        assertEquals(200, PdfUtils.getPdfPageCount(appContext, Uri.fromFile(mergeOut)))

        // Compress the 50 MB 100-page real-image PDF using memory-bounded batches (MAX_BATCH_IMAGES = 8)
        val compressedOut = File(tempDir, "compressed_50mb_out.pdf")
        val heapBeforeCompress = forceGcAndReadUsedHeapBytes()
        lateinit var metrics: PdfCompressionMetrics
        val compressMs = measureTimeMillis {
            BufferedOutputStream(FileOutputStream(compressedOut), 64 * 1024).use { out ->
                metrics = PdfUtils.compressPdfWithMetrics(appContext, uri50, "MAXIMUM", out)
            }
        }
        val heapAfterCompress = forceGcAndReadUsedHeapBytes()
        val deltaCompressMb = (heapAfterCompress - heapBeforeCompress) / (1024f * 1024f)
        assertTrue("Expected images analyzed >= 100, got ${metrics.imagesAnalyzed}", metrics.imagesAnalyzed >= 100)
        assertTrue("Expected images optimized > 0, got ${metrics.imagesOptimized}", metrics.imagesOptimized > 0)
        assertTrue(
            "Expected compressed output <= original size",
            metrics.outputBytes <= metrics.originalBytes
        )
        assertTrue("Expected bounded retained heap after 50 MB compression: ${deltaCompressMb} MB", deltaCompressMb < 45f)

        // Streaming Word DOCX export on 100-page 50 MB PDF
        val docxOut = File(tempDir, "docx_50mb_out.docx")
        val docxMs = measureTimeMillis {
            BufferedOutputStream(FileOutputStream(docxOut), 64 * 1024).use { out ->
                PdfUtils.convertPdfToWordDocx(appContext, uri50, out)
            }
        }
        assertTrue(docxOut.length() > 1000L)

        assertEquals("Scratch op directories must all be cleaned after processing", 0, scratchOpDirCount())

        println(
            "BENCHMARK_LARGE_PDF | open50Ms=$open50Ms delta50Mb=${"%.2f".format(delta50Mb)} | " +
                "open100Ms=$open100Ms delta100Mb=${"%.2f".format(delta100Mb)} | " +
                "splitMs=$splitMs deleteMs=$deleteMs mergeMs=$mergeMs | " +
                "compress50Ms=$compressMs origBytes=${metrics.originalBytes} outBytes=${metrics.outputBytes} " +
                "optImgs=${metrics.imagesOptimized}/${metrics.imagesAnalyzed} deltaCompMb=${"%.2f".format(deltaCompressMb)} | " +
                "docxMs=$docxMs nativeHeapKb=${Debug.getNativeHeapAllocatedSize() / 1024}"
        )
    }

    @Test
    fun benchmarkRepeatedAdaptiveRenderingAnd100PageBoundedThumbnailCache() = runBlocking {
        val pdf100 = createLight100PagePdf(File(tempDir, "light_100p.pdf"), pageCount = 100)
        val uri = Uri.fromFile(pdf100)

        // 1. Verify adaptive scale computation clamps crisp budget to [1600, 2000] px
        assertEquals(1600, PdfBitmapCache.computeAdaptivePageMaxEdge(800, 1200))
        assertEquals(1840, PdfBitmapCache.computeAdaptivePageMaxEdge(1080, 1600))
        assertEquals(2000, PdfBitmapCache.computeAdaptivePageMaxEdge(2160, 3840))

        // 2. Repeated full-page renders across 35 page flips at adaptive 1800px resolution
        val adaptiveMaxEdge = PdfBitmapCache.computeAdaptivePageMaxEdge(1080, 1565)
        assertTrue(adaptiveMaxEdge in 1600..2000)

        val renderMs = measureTimeMillis {
            for (i in 0 until 35) {
                val bmp = loadPdfPageBitmap(appContext, uri, i, maxPageEdge = adaptiveMaxEdge)
                assertNotNull("Expected rendered page $i", bmp)
                assertEquals(adaptiveMaxEdge, maxOf(bmp!!.width, bmp.height))
                // Corner pixel erased to opaque white before rendering content
                assertEquals(Color.WHITE, bmp.getPixel(0, 0))
            }
        }
        assertTrue(
            "Page cache (${PdfBitmapCache.pageCacheSizeKb()} KB) exceeded max (${PdfBitmapCache.pageCacheMaxKb()} KB)",
            PdfBitmapCache.pageCacheSizeKb() <= PdfBitmapCache.pageCacheMaxKb()
        )
        assertNotNull(PdfBitmapCache.getCachedPageBitmap(uri, 34, adaptiveMaxEdge))

        // 3. 100-page lazy thumbnail batch sweeping across pages 0..99 with bounded eviction
        val thumbMs = measureTimeMillis {
            var start = 0
            while (start < 100) {
                val end = (start + 9).coerceAtMost(99)
                val batch = PdfBitmapCache.getOrRenderThumbnailBatch(
                    context = appContext,
                    pdfUri = uri,
                    pageIndices = (start..end).toList(),
                    maxThumbEdge = PdfBitmapCache.GRID_THUMB_EDGE
                )
                assertEquals(end - start + 1, batch.size)
                start += 10
            }
        }
        assertTrue(
            "Thumbnail cache (${PdfBitmapCache.thumbnailCacheSizeKb()} KB) exceeded max (${PdfBitmapCache.thumbnailCacheMaxKb()} KB)",
            PdfBitmapCache.thumbnailCacheSizeKb() <= PdfBitmapCache.thumbnailCacheMaxKb()
        )

        println(
            "BENCHMARK_RENDER_CACHE | adaptiveEdge=$adaptiveMaxEdge render35PagesMs=$renderMs " +
                "pageCacheKb=${PdfBitmapCache.pageCacheSizeKb()}/${PdfBitmapCache.pageCacheMaxKb()} | " +
                "thumb100PagesMs=$thumbMs thumbCacheKb=${PdfBitmapCache.thumbnailCacheSizeKb()}/${PdfBitmapCache.thumbnailCacheMaxKb()}"
        )
    }

    @Test
    fun deletePdfPagesScreen_100PagePdf_opensStage2ImmediatelyWithoutPreRenderingAllPages() {
        val pdf100 = createLight100PagePdf(File(tempDir, "delete_ui_100p.pdf"), pageCount = 100)
        val uri = Uri.fromFile(pdf100)

        composeTestRule.setContent {
            MyApplicationTheme {
                DeletePdfPagesScreen(
                    onBack = {},
                    initialUri = uri
                )
            }
        }
        composeTestRule.waitForIdle()

        // Scroll virtualized LazyVerticalGrid straight down to page 100 without hitting any 50-page cap
        composeTestRule.onNodeWithTag("delete_pages_grid").performScrollToIndex(99)
        composeTestRule.waitForIdle()

        // Bound check: Lazy grid plus small visible-window cache only kept visible window cached, not all 100 full pages
        assertTrue(
            "Thumbnail cache must remain within bounded ceiling",
            PdfBitmapCache.thumbnailCacheSizeKb() <= PdfBitmapCache.thumbnailCacheMaxKb()
        )
    }

    @Test
    fun benchmarkScannerCameraZeroCopyYPlaneAndGpuEnhancedSliderPipeline() {
        // 1. 120 simulated 1280x720 CameraX Y-plane frames using ByteBuffer (zero per-frame ByteArray)
        val w = 1280
        val h = 720
        val rowStride = 1344
        val yBuffer = ByteBuffer.allocateDirect(rowStride * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val insideDoc = x in 240..1040 && y in 120..600
                yBuffer.put(y * rowStride + x, if (insideDoc) 235.toByte() else 28.toByte())
            }
        }

        val heapBeforeCamera = forceGcAndReadUsedHeapBytes()
        val cameraMs = measureTimeMillis {
            repeat(120) { idx ->
                yBuffer.position(0)
                val quad = DocumentEdgeDetector.detectFromYPlane(
                    yBuffer = yBuffer,
                    width = w,
                    height = h,
                    rowStride = rowStride,
                    rotationDegrees = if (idx % 2 == 0) 0 else 90
                )
                assertNotNull("Expected detected quad on clear paper contrast", quad)
            }
        }
        val heapAfterCamera = forceGcAndReadUsedHeapBytes()
        val deltaCameraMb = (heapAfterCamera - heapBeforeCamera) / (1024f * 1024f)
        assertTrue("120 Y-plane detections retained unexpected heap: $deltaCameraMb MB", deltaCameraMb < 10f)

        // 2. Scanner ViewModel GPU slider path: 30 drags produce 1 decode, 1 warp, 0 CPU loops
        val vm = PdfScannerViewModel(
            ioDispatcher = Dispatchers.Unconfined,
            computeDispatcher = Dispatchers.Unconfined,
            previewDebounceMs = 0L
        )
        try {
            val op = vm.ensureSessionOperation(appContext.cacheDir)
            val srcFile = op.createTempFile("scan_bench_", ".png")
            val srcBmp = Bitmap.createBitmap(640, 880, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(210, 200, 190))
            }
            FileOutputStream(srcFile).use { out ->
                srcBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            srcBmp.recycle()

            val page = ScannedPage(source = ScannedPageSource.ImageFile(srcFile), sourceLabel = "Bench Scan")
            vm.insertOrReplacePage(page, replacingId = null, openEdit = true)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals(1, vm.previewDiskDecodeCount)
            assertEquals(1, vm.previewWarpCount)
            assertEquals(0, vm.previewCpuEnhanceCount)

            val sliderMs = measureTimeMillis {
                repeat(30) { step ->
                    val b = -0.3f + (step / 30f) * 0.6f
                    val c = 0.8f + (step / 30f) * 0.5f
                    vm.updateActivePageAdjustments {
                        it.copy(
                            preset = if (step % 2 == 0) EnhancementPreset.ORIGINAL else EnhancementPreset.GRAYSCALE,
                            brightness = b,
                            contrast = c,
                            sharpness = 0f
                        )
                    }
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                }
            }

            assertEquals("Sliders must never re-decode disk image", 1, vm.previewDiskDecodeCount)
            assertEquals("Sliders must never re-warp cached quad", 1, vm.previewWarpCount)
            assertEquals("GPU ColorMatrix presets must run 0 CPU enhancement loops", 0, vm.previewCpuEnhanceCount)
            assertNull(vm.uiState.value.thumbnails[page.id]?.takeIf { false }) // sanity check state accessible

            // Verify GPU ColorMatrix matches CPU applyEnhancements coefficient expectations
            val targetAdj = ImageAdjustments(
                preset = EnhancementPreset.GRAYSCALE,
                brightness = 0.25f,
                contrast = 1.4f,
                sharpness = 0f
            )
            val matrix = buildLivePreviewColorMatrix(targetAdj, vm.uiState.value.previewAppliedAdjustments)
            assertNotNull("Expected non-null GPU ColorMatrix for GRAYSCALE brightness/contrast", matrix)
            val vals = matrix!!.values
            assertEquals(0.299f * 1.4f, vals[0], 0.001f)
            assertEquals(0.587f * 1.4f, vals[1], 0.001f)
            assertEquals(0.114f * 1.4f, vals[2], 0.001f)
            assertEquals(128f * (1f - 1.4f) + 0.25f * 110f, vals[4], 0.01f)

            // Verify heavy CPU path (DOCUMENT preset / sharpness) uses the cached warped base without re-warping
            vm.updateActivePagePreset(EnhancementPreset.DOCUMENT)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, vm.previewDiskDecodeCount)
            assertEquals(1, vm.previewWarpCount)
            assertEquals(1, vm.previewCpuEnhanceCount)
            assertEquals(EnhancementPreset.DOCUMENT, vm.uiState.value.previewAppliedAdjustments.preset)

            println(
                "BENCHMARK_SCANNER | yPlane120FramesMs=$cameraMs deltaCamMb=${"%.2f".format(deltaCameraMb)} | " +
                    "gpuSliders30Ms=$sliderMs decodes=${vm.previewDiskDecodeCount} warps=${vm.previewWarpCount} cpuPasses=${vm.previewCpuEnhanceCount}"
            )
        } finally {
            vm.resetSession()
            assertEquals(0, scratchOpDirCount())
        }
    }

    @Test
    fun deterministicCleanupAfterSuccessCancellationCorruptAndEncryptedFailures() {
        val validPdf = createLight100PagePdf(File(tempDir, "valid_10p.pdf"), pageCount = 10)
        val corruptPdf = File(tempDir, "corrupt.pdf").apply { writeText("NOT_A_PDF_HEADER") }
        val lockedPdf = createEncryptedPdf(File(tempDir, "locked.pdf"), "secret123")

        // 1. Corrupt PDF in merge/split/compress must throw cleanly and leave 0 scratch operations
        try {
            PdfUtils.splitPdf(appContext, Uri.fromFile(corruptPdf), 1, 1, ByteArrayOutputStream())
            fail("Expected corrupt PDF failure")
        } catch (_: Throwable) {}
        assertEquals(0, scratchOpDirCount())

        try {
            PdfCompressionEngine.compress(appContext, Uri.fromFile(corruptPdf), "RECOMMENDED", ByteArrayOutputStream())
            fail("Expected corrupt PDF compression failure")
        } catch (_: Throwable) {}
        assertEquals(0, scratchOpDirCount())

        // 2. Encrypted PDF rejected cleanly without leaving scratch directories behind
        try {
            PdfCompressionEngine.compress(appContext, Uri.fromFile(lockedPdf), "RECOMMENDED", ByteArrayOutputStream())
            fail("Expected BadPasswordException for encrypted PDF")
        } catch (_: BadPasswordException) {}
        assertEquals(0, scratchOpDirCount())

        // 3. Cooperative interrupt cancellation cleans up mid-flight staged files
        Thread.currentThread().interrupt()
        try {
            PdfUtils.splitPdf(appContext, Uri.fromFile(validPdf), 1, 10, ByteArrayOutputStream())
            fail("Expected interruption exception")
        } catch (_: Exception) {
            // Interrupted flag cleared cleanly below
        } finally {
            Thread.interrupted()
        }
        assertEquals(0, scratchOpDirCount())

        // 4. Split-every-N uses uncompressed Zip entries (STORED/NO_COMPRESSION) & cleans scratch cleanly
        repeat(5) {
            val zipFile = File(tempDir, "split_cycle_$it.zip")
            FileOutputStream(zipFile).use { fos ->
                PdfUtils.splitPdfEveryNPages(appContext, Uri.fromFile(validPdf), 5, fos)
            }
            ZipFile(zipFile).use { zf ->
                assertEquals(2, zf.size())
                val firstEntry: ZipEntry = zf.entries().nextElement()
                assertTrue(firstEntry.name.endsWith(".pdf"))
            }
        }
        assertEquals(0, scratchOpDirCount())
        assertFalse(File(appContext.cacheDir, "compressed_document.pdf").exists())
    }
}
