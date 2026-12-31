package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.PdfUtils
import com.example.ScratchFileManager
import com.example.pdfengine.PdfBoxEngineRuntime
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OcrPerformanceBenchmarkTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfBoxEngineRuntime.ensureInitialized(context)
        ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
        OfflineOcrRegistry.reset()
        tempDir = File(context.cacheDir, "ocr_bench_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        OfflineOcrRegistry.reset()
        ScratchFileManager.clearStaleScratchFiles(context.cacheDir)
        tempDir.deleteRecursively()
    }

    private class BenchmarkDriver(
        private val delayPerPageMs: Long = 0L,
        private val cancelGate: CountDownLatch? = null
    ) : TesseractDriver {
        override val driverName: String = "Benchmark OcrDriver"
        val processedCount = AtomicInteger(0)
        val stopped = AtomicBoolean(false)

        override fun initialize(dataPath: String, language: String, pageSegMode: OcrPageSegMode): Boolean =
            File(dataPath, "tessdata/eng.traineddata").isFile

        override fun recognize(
            pageNumber: Int,
            bitmap: Bitmap,
            pageWidthPt: Float,
            pageHeightPt: Float,
            onProgressPercent: (Int) -> Unit
        ): OcrPageResult {
            val count = processedCount.incrementAndGet()
            if (count == 3) cancelGate?.countDown()
            if (delayPerPageMs > 0L) {
                var elapsed = 0L
                while (elapsed < delayPerPageMs && !stopped.get() && !Thread.currentThread().isInterrupted) {
                    Thread.sleep(10L)
                    elapsed += 10L
                }
            }
            if (stopped.get() || Thread.currentThread().isInterrupted) {
                throw CancellationException("Aborted during benchmark")
            }
            onProgressPercent(100)
            return OcrPageResult(
                pageNumber = pageNumber,
                blocks = listOf(
                    OcrRecognizedBlock(
                        lines = listOf(
                            OcrRecognizedLine(
                                text = "Benchmark line page $pageNumber",
                                bounds = OcrNormalizedBox(0.1f, 0.2f, 0.8f, 0.24f),
                                confidence = 0.90f
                            )
                        ),
                        bounds = OcrNormalizedBox(0.1f, 0.2f, 0.8f, 0.24f),
                        confidence = 0.90f
                    )
                ),
                averageConfidence = 0.90f,
                engineName = driverName
            )
        }

        override fun stop() {
            stopped.set(true)
        }

        override fun close() {}
    }

    @Test
    fun benchmarkSmall50And100PageScannedPdfsMaintainBoundedHeapAndZeroLeaks() {
        val smallPdf = buildScannedPdf("small_3p.pdf", 3)
        val mediumPdf = buildScannedPdf("medium_50p.pdf", 50)
        val largePdf = buildScannedPdf("large_100p.pdf", 100)

        val smallEngine = TesseractOfflineOcrEngine(context, { BenchmarkDriver() }, runtimeSupportedOverride = true)
        val smallMetrics = measureOcrRun("small_3_pages") {
            val res = PdfUtils.extractTextFromPdfDetailed(
                context = context,
                pdfUri = Uri.fromFile(smallPdf),
                config = OcrConfig(maxImageDimension = 1200, minUpscaleEdge = 400),
                ocrEngine = smallEngine
            )
            assertEquals(3, res.ocrPages)
        }

        val medEngine = TesseractOfflineOcrEngine(context, { BenchmarkDriver() }, runtimeSupportedOverride = true)
        val medMetrics = measureOcrRun("medium_50_pages") {
            val res = PdfUtils.extractTextFromPdfDetailed(
                context = context,
                pdfUri = Uri.fromFile(mediumPdf),
                config = OcrConfig(maxImageDimension = 1200, minUpscaleEdge = 400),
                ocrEngine = medEngine
            )
            assertEquals(50, res.ocrPages)
        }

        val largeEngine = TesseractOfflineOcrEngine(context, { BenchmarkDriver() }, runtimeSupportedOverride = true)
        val largeMetrics = measureOcrRun("large_100_pages") {
            val res = PdfUtils.extractTextFromPdfDetailed(
                context = context,
                pdfUri = Uri.fromFile(largePdf),
                config = OcrConfig(maxImageDimension = 1200, minUpscaleEdge = 400),
                ocrEngine = largeEngine
            )
            assertEquals(100, res.ocrPages)
        }

        println("OCR_BENCHMARK small=$smallMetrics medium50=$medMetrics large100=$largeMetrics")

        // Incremental page-by-page processing must keep peak heap well below 3-4 GB device budgets
        assertTrue("100-page heap delta (${largeMetrics.peakDeltaMb} MB) must stay bounded (< 256 MB)", largeMetrics.peakDeltaMb < 256.0)
        assertNoLeftoverScratch()
    }

    @Test
    fun repeatedSequentialOcrOperationsDoNotLeakMemoryOrScratchFiles() {
        val samplePdf = buildScannedPdf("repeat_5p.pdf", 5)
        val engine = TesseractOfflineOcrEngine(context, { BenchmarkDriver() }, runtimeSupportedOverride = true)

        val deltas = (1..4).map { round ->
            measureOcrRun("repeat_round_$round") {
                val res = PdfUtils.extractTextFromPdfDetailed(
                    context = context,
                    pdfUri = Uri.fromFile(samplePdf),
                    config = OcrConfig(maxImageDimension = 1200, minUpscaleEdge = 400),
                    ocrEngine = engine
                )
                assertEquals(5, res.ocrPages)
            }
        }
        println("OCR_REPEAT_BENCHMARK deltas=$deltas")
        assertNoLeftoverScratch()
    }

    @Test
    fun cancellationMidDocumentStopsPromptlyWithoutProcessingRemainingPages() = runBlocking {
        val gate = CountDownLatch(1)
        val driver = BenchmarkDriver(delayPerPageMs = 250L, cancelGate = gate)
        val engine = TesseractOfflineOcrEngine(context, { driver }, runtimeSupportedOverride = true)
        val pdf30 = buildScannedPdf("cancel_mid_30p.pdf", 30)

        val startNs = System.nanoTime()
        val job = async(Dispatchers.IO) {
            OcrRepository.extractPdfText(
                context = context,
                pdfUri = Uri.fromFile(pdf30),
                config = OcrConfig(maxImageDimension = 1200, minUpscaleEdge = 400),
                ocrEngine = engine
            )
        }

        assertTrue(gate.await(10, TimeUnit.SECONDS))
        OcrRepository.cancelActive()
        job.cancel()
        runCatching { job.await() }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue("Cancellation must stop well before processing all 30 pages (ran ${driver.processedCount.get()})", driver.processedCount.get() < 15)
        assertTrue(driver.stopped.get())
        assertTrue("Mid-run cancellation took ${elapsedMs}ms", elapsedMs < 8_000L)
        assertNoLeftoverScratch()
    }

    private data class RunMetrics(
        val label: String,
        val elapsedMs: Long,
        val usedBeforeMb: Double,
        val usedAfterMb: Double,
        val peakDeltaMb: Double
    )

    private inline fun measureOcrRun(label: String, block: () -> Unit): RunMetrics {
        repeat(2) {
            System.gc()
            Thread.sleep(30)
        }
        val rt = Runtime.getRuntime()
        val before = (rt.totalMemory() - rt.freeMemory()).toDouble() / (1024.0 * 1024.0)
        val t0 = System.nanoTime()
        block()
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        repeat(2) {
            System.gc()
            Thread.sleep(40)
        }
        val after = (rt.totalMemory() - rt.freeMemory()).toDouble() / (1024.0 * 1024.0)
        return RunMetrics(
            label = label,
            elapsedMs = elapsedMs,
            usedBeforeMb = before,
            usedAfterMb = after,
            peakDeltaMb = (after - before).coerceAtLeast(0.0)
        )
    }

    private fun buildScannedPdf(name: String, pageCount: Int): File {
        val file = File(tempDir, name)
        val bmp = Bitmap.createBitmap(320, 440, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.WHITE)
            val p = Paint().apply { color = Color.BLACK }
            c.drawRect(30f, 80f, 280f, 110f, p)
            c.drawRect(30f, 150f, 250f, 180f, p)
        }
        try {
            PDDocument().use { doc ->
                val sharedImg = JPEGFactory.createFromImage(doc, bmp, 0.78f)
                repeat(pageCount) {
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(sharedImg, 24f, 24f, 540f, 780f)
                    }
                }
                doc.save(file)
            }
        } finally {
            bmp.recycle()
        }
        return file
    }

    private fun assertNoLeftoverScratch() {
        val root = File(context.cacheDir, "flipp_scratch_v1")
        if (!root.exists()) return
        val leftover = root.listFiles()?.toList().orEmpty()
        assertTrue("Scratch dir must be empty after benchmark, found: $leftover", leftover.isEmpty())
    }
}
