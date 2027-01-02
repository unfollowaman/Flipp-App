package com.example.pdfengine

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import com.example.ImageUtils
import com.example.PdfCompressionMetrics
import com.example.PdfCompressionPreset
import com.example.ScratchFileManager
import com.example.ScratchOperation
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBoolean
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Disk-backed, memory-bounded PDF compressor implemented on PdfBox-Android + BouncyCastle.
 *
 * Preserves all Problem 4 guarantees:
 * - Stages input & output in [ScratchFileManager] using `MemoryUsageSetting.setupTempFileOnly()`.
 * - Deduplicates shared `COSStream` image XObjects across pages/forms via identity tracking.
 * - Transcodes eligible large unmasked `/DCTDecode` and `/FlateDecode`/raw RGB/Gray images
 *   concurrently in bounded batches (`MAX_BATCH_IMAGES = 8`, `16 MB` memory budget).
 * - Never enlarges a PDF (falls back to original bytes unless output is strictly smaller).
 * - Rejects encrypted PDFs cleanly without bypassing owner protections.
 */
internal object PdfBoxCompressionSupport {

    private const val IO_BUFFER_BYTES = 64 * 1024
    private const val MAX_RAW_FLATE_PIXELS = 24_000_000L
    private const val SMALL_JPEG_SKIP_BYTES = 24 * 1024
    private const val SMALL_NON_IMAGE_IN_MEMORY_BYTES = 256 * 1024L
    private const val MAX_NON_IMAGE_STREAM_COMPRESS_BYTES = 32L * 1024L * 1024L
    private const val MAX_BATCH_IMAGES = 8
    private const val MAX_BATCH_MEMORY_BUDGET_BYTES = 16L * 1024L * 1024L
    private const val MAX_CANDIDATE_STREAM_READ_BYTES = 16L * 1024L * 1024L

    private fun computeBatchMemoryBudgetBytes(): Long {
        val maxHeap = Runtime.getRuntime().maxMemory().coerceAtLeast(32L * 1024L * 1024L)
        return (maxHeap / 10L).coerceIn(8L * 1024L * 1024L, MAX_BATCH_MEMORY_BUDGET_BYTES)
    }

    private data class EligibleImageMeta(
        val stream: COSStream,
        val isJpeg: Boolean,
        val channels: Int,
        val width: Int,
        val height: Int,
        val origCompressedBytes: Int,
        val estimatedBatchBytes: Long
    )

    private data class ImageCandidate(
        val stream: COSStream,
        val isJpeg: Boolean,
        val channels: Int,
        val width: Int,
        val height: Int,
        val outWidth: Int,
        val outHeight: Int,
        val origCompressedBytes: Int,
        val jpegBytes: ByteArray?,
        val sampledArgbPixels: IntArray?
    )

    private data class TranscodedImage(
        val stream: COSStream,
        val jpegBytes: ByteArray,
        val width: Int,
        val height: Int
    )

    fun compress(
        context: Context,
        pdfUri: Uri,
        level: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfCompressionMetrics {
        val preset = PdfCompressionPreset.fromLevelString(level)
        val operation = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
            onProgress(0.08f, "Reading PDF structure...")

            val localSource = if (ContentResolver.SCHEME_FILE.equals(pdfUri.scheme, ignoreCase = true)) {
                pdfUri.path?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
            } else {
                null
            }

            val stagedInput: File
            val inputSize: Long
            if (localSource != null) {
                stagedInput = localSource
                inputSize = localSource.length()
            } else {
                stagedInput = operation.createTempFile("comp_in_", ".pdf")
                val openStream = context.contentResolver.openInputStream(pdfUri)
                    ?: throw IllegalStateException("Failed to open input stream")
                inputSize = openStream.use { input ->
                    FileOutputStream(stagedInput).use { out ->
                        copyStreamBuffered(input, out)
                    }
                }
            }

            if (inputSize <= 0L) {
                throw IllegalArgumentException("Input PDF is empty")
            }

            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
            onProgress(0.16f, "Scanning pages and embedded images...")
            PdfBoxEngineRuntime.ensureInitialized(context)

            val scratchDir = operation.createSubdirectory("pdfbox_compress")
            val stagedOutput = operation.createTempFile("comp_out_", ".pdf")
            var imagesAnalyzed = 0
            var imagesOptimized = 0
            var imagesSkipped = 0

            val doc = PdfBoxEngineRuntime.runWithJpxCodecGuard {
                try {
                    PDDocument.load(stagedInput, PdfBoxEngineRuntime.tempFileUsage(scratchDir))
                } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
                    throw PdfPasswordException(e.message ?: "PDF requires password before compression", e)
                }
            }
            doc.use { loaded ->
                if (loaded.isEncrypted) {
                    throw PdfPasswordException("PDF requires password before compression")
                }

                // Strip dead page thumbnails & optional heavy XMP metadata safely.
                for (i in 0 until loaded.numberOfPages) {
                    PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                    loaded.getPage(i).cosObject.removeItem(COSName.THUMB)
                }
                if (preset.stripHeavyXmpMetadata) {
                    val catalogDict = loaded.documentCatalog.cosObject
                    val metaStream = catalogDict.getCOSStream(COSName.METADATA)
                    if (metaStream != null && metaStream.length > 4096L) {
                        catalogDict.removeItem(COSName.METADATA)
                    }
                }

                val seenStreams = Collections.newSetFromMap(IdentityHashMap<COSStream, Boolean>())
                val eligibleMetas = ArrayList<EligibleImageMeta>()

                for (cosObj in loaded.document.objects) {
                    PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                    val stream = cosObj.getObject() as? COSStream ?: continue
                    if (!seenStreams.add(stream)) continue

                    val isImage = COSName.IMAGE == stream.getCOSName(COSName.SUBTYPE)
                    if (isImage) {
                        if (preset != PdfCompressionPreset.LOSSLESS) {
                            imagesAnalyzed += 1
                            val meta = inspectCandidateMetadata(stream, preset)
                            if (meta != null) {
                                eligibleMetas.add(meta)
                            } else {
                                imagesSkipped += 1
                            }
                        }
                    } else {
                        val streamType = stream.getCOSName(COSName.TYPE)
                        val isSystemStream = streamType == COSName.XREF || streamType == COSName.OBJ_STM
                        if (!isSystemStream && stream.filters == null && stream.length in 129L..MAX_NON_IMAGE_STREAM_COMPRESS_BYTES) {
                            compressNonImageStreamBounded(stream, operation)
                        }
                    }
                }

                if (eligibleMetas.isNotEmpty()) {
                    val totalEligible = eligibleMetas.size
                    onProgress(0.28f, "Optimizing $totalEligible image(s)...")
                    val batches = partitionIntoMemoryBoundedBatches(eligibleMetas)
                    val workerCount = minOf(
                        batches.maxOfOrNull { it.size } ?: 1,
                        minOf(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1))
                    )
                    val pool = if (workerCount > 1) Executors.newFixedThreadPool(workerCount) else null
                    var processedSoFar = 0
                    try {
                        for (batchMeta in batches) {
                            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                            val batchCandidates = ArrayList<ImageCandidate>(batchMeta.size)
                            for (meta in batchMeta) {
                                PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                                val candidate = extractPayloadForCandidate(meta, preset)
                                if (candidate != null) {
                                    batchCandidates.add(candidate)
                                } else {
                                    imagesSkipped += 1
                                    processedSoFar += 1
                                }
                            }
                            if (batchCandidates.isNotEmpty()) {
                                val batchBaseDone = processedSoFar
                                val transcoded = transcodeBatch(batchCandidates, preset, pool) { inBatchDone ->
                                    val totalDone = batchBaseDone + inBatchDone
                                    val frac = 0.28f + (0.54f * (totalDone.toFloat() / totalEligible.toFloat()))
                                    onProgress(frac, "Optimizing images ($totalDone/$totalEligible)...")
                                }
                                processedSoFar += batchCandidates.size
                                for (result in transcoded) {
                                    PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                                    val targetStream = result.stream
                                    targetStream.createRawOutputStream().use { rawOut ->
                                        rawOut.write(result.jpegBytes)
                                    }
                                    targetStream.setItem(COSName.FILTER, COSName.DCT_DECODE)
                                    targetStream.setItem(COSName.COLORSPACE, COSName.DEVICERGB)
                                    targetStream.setInt(COSName.BITS_PER_COMPONENT, 8)
                                    targetStream.setInt(COSName.WIDTH, result.width)
                                    targetStream.setInt(COSName.HEIGHT, result.height)
                                    targetStream.removeItem(COSName.DECODE_PARMS)
                                    imagesOptimized += 1
                                }
                            } else {
                                val frac = 0.28f + (0.54f * (processedSoFar.toFloat() / totalEligible.toFloat()))
                                onProgress(frac, "Optimizing images ($processedSoFar/$totalEligible)...")
                            }
                        }
                    } finally {
                        pool?.shutdownNow()
                    }
                }

                PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                onProgress(0.86f, "Packing compressed PDF streams...")
                PdfBoxEngineRuntime.runWithJpxCodecGuard {
                    loaded.save(stagedOutput)
                }
            }

            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
            val candidateSize = stagedOutput.length()
            val finalSource = if (candidateSize in 1 until inputSize) stagedOutput else stagedInput
            val finalBytes = BufferedOutputStream(outputStream, IO_BUFFER_BYTES).let { out ->
                FileInputStream(finalSource).use { input ->
                    val written = copyStreamBuffered(input, out)
                    out.flush()
                    written
                }
            }

            onProgress(1f, "Optimization complete")
            return PdfCompressionMetrics(
                originalBytes = inputSize,
                outputBytes = finalBytes,
                imagesAnalyzed = imagesAnalyzed,
                imagesOptimized = imagesOptimized,
                skippedNonLossyOrUnsupported = imagesSkipped
            )
        } finally {
            operation.close()
        }
    }

    private fun inspectCandidateMetadata(
        stream: COSStream,
        preset: PdfCompressionPreset
    ): EligibleImageMeta? {
        if ((stream.getDictionaryObject(COSName.IMAGE_MASK) as? COSBoolean)?.value == true) return null
        if (stream.containsKey(COSName.MASK) || stream.containsKey(COSName.SMASK)) return null
        if (stream.containsKey(COSName.DECODE)) return null

        val bpc = (stream.getDictionaryObject(COSName.BITS_PER_COMPONENT) as? COSNumber)?.intValue() ?: 8
        if (bpc != 8) return null

        val width = (stream.getDictionaryObject(COSName.WIDTH) as? COSNumber)?.intValue() ?: return null
        val height = (stream.getDictionaryObject(COSName.HEIGHT) as? COSNumber)?.intValue() ?: return null
        if (width <= 0 || height <= 0) return null
        if (maxOf(width, height) <= 120) return null

        val channels = resolveSafeChannelCount(stream) ?: return null
        val filterName = resolveSingleFilterName(stream)
        val compressedLen = stream.length.toInt().coerceAtLeast(1)

        return when (filterName) {
            COSName.DCT_DECODE -> {
                if (compressedLen < preset.minImageBytesThreshold) return null
                val targetScale = minOf(1f, preset.maxImageEdgePx.toFloat() / maxOf(width, height).toFloat())
                val approxDecoded = (width * targetScale).toLong() * (height * targetScale).toLong() * 4L
                EligibleImageMeta(
                    stream = stream,
                    isJpeg = true,
                    channels = channels,
                    width = width,
                    height = height,
                    origCompressedBytes = compressedLen,
                    estimatedBatchBytes = compressedLen.toLong() + approxDecoded
                )
            }

            COSName.FLATE_DECODE, null -> {
                if (filterName == COSName.FLATE_DECODE && compressedLen < preset.minImageBytesThreshold) return null
                val totalPixels = width.toLong() * height.toLong()
                if (totalPixels > MAX_RAW_FLATE_PIXELS) return null
                val scale = minOf(1f, preset.maxImageEdgePx.toFloat() / maxOf(width, height).toFloat())
                val outW = (width * scale).toInt().coerceAtLeast(1)
                val outH = (height * scale).toInt().coerceAtLeast(1)
                // Account for scanline buffer + sampled IntArray + ARGB_8888 Bitmap + JPEG staging buffer
                val scanlineBytes = width.toLong() * channels.toLong()
                val argbAndBitmapBytes = outW.toLong() * outH.toLong() * 8L
                EligibleImageMeta(
                    stream = stream,
                    isJpeg = false,
                    channels = channels,
                    width = width,
                    height = height,
                    origCompressedBytes = compressedLen,
                    estimatedBatchBytes = scanlineBytes + argbAndBitmapBytes + (512L * 1024L)
                )
            }

            else -> null
        }
    }

    private fun readStreamUpTo(input: java.io.InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream(8 * 1024)
        val buf = ByteArray(IO_BUFFER_BYTES)
        var total = 0L
        while (true) {
            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun readRawScanline(input: java.io.InputStream, buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
            val n = input.read(buffer, offset, buffer.size - offset)
            if (n <= 0) return false
            offset += n
        }
        return true
    }

    private fun extractPayloadForCandidate(
        meta: EligibleImageMeta,
        preset: PdfCompressionPreset
    ): ImageCandidate? {
        return try {
            if (meta.isJpeg) {
                val rawJpeg = meta.stream.createRawInputStream().use {
                    readStreamUpTo(it, MAX_CANDIDATE_STREAM_READ_BYTES)
                } ?: return null
                if (rawJpeg.isEmpty()) return null
                ImageCandidate(
                    stream = meta.stream,
                    isJpeg = true,
                    channels = meta.channels,
                    width = meta.width,
                    height = meta.height,
                    outWidth = meta.width,
                    outHeight = meta.height,
                    origCompressedBytes = rawJpeg.size.coerceAtLeast(1),
                    jpegBytes = rawJpeg,
                    sampledArgbPixels = null
                )
            } else {
                val w = meta.width
                val h = meta.height
                val channels = meta.channels
                val longest = maxOf(w, h)
                val scale = minOf(1f, preset.maxImageEdgePx.toFloat() / longest.toFloat())
                val outW = (w * scale).toInt().coerceAtLeast(1)
                val outH = (h * scale).toInt().coerceAtLeast(1)
                val rowBytes = w * channels
                val scanline = ByteArray(rowBytes)
                val sampledPixels = IntArray(outW * outH)
                val maxSrcY = h - 1
                val maxSrcX = w - 1
                val denomY = maxOf(1, outH - 1)
                val denomX = maxOf(1, outW - 1)

                meta.stream.createInputStream().use { decodedStream ->
                    var currentRow = -1
                    var dstIdx = 0
                    for (outY in 0 until outH) {
                        val targetSrcY = if (outH == h) outY else (outY.toLong() * maxSrcY / denomY).toInt()
                        while (currentRow < targetSrcY) {
                            if (!readRawScanline(decodedStream, scanline)) return null
                            currentRow += 1
                        }
                        for (outX in 0 until outW) {
                            val srcX = if (outW == w) outX else (outX.toLong() * maxSrcX / denomX).toInt()
                            val base = srcX * channels
                            sampledPixels[dstIdx++] = if (channels == 3) {
                                val r = scanline[base].toInt() and 0xFF
                                val g = scanline[base + 1].toInt() and 0xFF
                                val b = scanline[base + 2].toInt() and 0xFF
                                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            } else {
                                val yVal = scanline[base].toInt() and 0xFF
                                (0xFF shl 24) or (yVal shl 16) or (yVal shl 8) or yVal
                            }
                        }
                    }
                }
                ImageCandidate(
                    stream = meta.stream,
                    isJpeg = false,
                    channels = channels,
                    width = w,
                    height = h,
                    outWidth = outW,
                    outHeight = outH,
                    origCompressedBytes = meta.origCompressedBytes,
                    jpegBytes = null,
                    sampledArgbPixels = sampledPixels
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun partitionIntoMemoryBoundedBatches(metas: List<EligibleImageMeta>): List<List<EligibleImageMeta>> {
        val batchBudget = computeBatchMemoryBudgetBytes()
        val batches = ArrayList<List<EligibleImageMeta>>()
        var current = ArrayList<EligibleImageMeta>(MAX_BATCH_IMAGES)
        var currentBytes = 0L
        for (meta in metas) {
            val wouldExceedBudget = current.isNotEmpty() &&
                (current.size >= MAX_BATCH_IMAGES || currentBytes + meta.estimatedBatchBytes > batchBudget)
            if (wouldExceedBudget) {
                batches.add(current)
                current = ArrayList(MAX_BATCH_IMAGES)
                currentBytes = 0L
            }
            current.add(meta)
            currentBytes += meta.estimatedBatchBytes
        }
        if (current.isNotEmpty()) {
            batches.add(current)
        }
        return batches
    }

    private fun resolveSingleFilterName(stream: COSStream): COSName? {
        val filter = stream.getDictionaryObject(COSName.FILTER) ?: return null
        return when (filter) {
            is COSName -> filter
            is COSArray -> if (filter.size() == 1) filter.getObject(0) as? COSName else COSName.getPDFName("UNSUPPORTED_CHAIN")
            else -> COSName.getPDFName("UNSUPPORTED_FILTER")
        }
    }

    private fun resolveSafeChannelCount(stream: COSStream): Int? {
        val cs = stream.getDictionaryObject(COSName.COLORSPACE) ?: return null
        if (cs == COSName.DEVICERGB) return 3
        if (cs == COSName.DEVICEGRAY) return 1
        if (cs is COSArray && cs.size() >= 2 && cs.getObject(0) == COSName.ICCBASED) {
            val iccStream = cs.getObject(1) as? COSStream ?: return null
            return when ((iccStream.getDictionaryObject(COSName.N) as? COSNumber)?.intValue()) {
                3 -> 3
                1 -> 1
                else -> null
            }
        }
        return null
    }

    private fun transcodeBatch(
        candidates: List<ImageCandidate>,
        preset: PdfCompressionPreset,
        pool: ExecutorService?,
        onBatchProgress: (Int) -> Unit
    ): List<TranscodedImage> {
        if (pool == null || candidates.size <= 1) {
            val results = ArrayList<TranscodedImage>(candidates.size)
            candidates.forEachIndexed { idx, candidate ->
                PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                transcodeOne(candidate, preset)?.let(results::add)
                onBatchProgress(idx + 1)
            }
            return results
        }

        val completedCounter = AtomicInteger(0)
        val futures = candidates.map { candidate ->
            pool.submit(Callable {
                PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                val res = transcodeOne(candidate, preset)
                val done = completedCounter.incrementAndGet()
                onBatchProgress(done)
                res
            })
        }
        return try {
            futures.mapNotNull { future ->
                PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                future.get()
            }
        } catch (e: InterruptedException) {
            futures.forEach { it.cancel(true) }
            Thread.currentThread().interrupt()
            throw CancellationException("PDF compression interrupted", e)
        } catch (e: java.util.concurrent.ExecutionException) {
            futures.forEach { it.cancel(true) }
            val cause = e.cause
            if (cause is CancellationException) throw cause
            if (cause is InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancellationException("PDF compression interrupted", cause)
            }
            throw e
        }
    }

    private fun transcodeOne(candidate: ImageCandidate, preset: PdfCompressionPreset): TranscodedImage? {
        return try {
            if (candidate.isJpeg) {
                transcodeJpegCandidate(candidate, preset)
            } else {
                transcodeRawPixelCandidate(candidate, preset)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun transcodeJpegCandidate(
        candidate: ImageCandidate,
        preset: PdfCompressionPreset
    ): TranscodedImage? {
        val jpegData = candidate.jpegBytes ?: return null
        val bounds = ImageUtils.probeImageBounds(jpegData) ?: return null
        if (bounds.longestEdge <= preset.maxImageEdgePx && candidate.origCompressedBytes <= SMALL_JPEG_SKIP_BYTES) {
            return null
        }

        val sample = ImageUtils.computeInSampleSize(
            width = bounds.width,
            height = bounds.height,
            maxDimension = preset.maxImageEdgePx,
            tightFloor = true
        )

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(
            jpegData,
            0,
            jpegData.size,
            decodeOpts
        ) ?: return null

        return encodeAndKeepOnlyIfSmaller(
            stream = candidate.stream,
            decoded = decoded,
            origCompressedBytes = candidate.origCompressedBytes,
            preset = preset
        )
    }

    private fun transcodeRawPixelCandidate(
        candidate: ImageCandidate,
        preset: PdfCompressionPreset
    ): TranscodedImage? {
        val pixels = candidate.sampledArgbPixels ?: return null
        val outW = candidate.outWidth
        val outH = candidate.outHeight

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, outW, 0, 0, outW, outH)
        return encodeAndKeepOnlyIfSmaller(
            stream = candidate.stream,
            decoded = bitmap,
            origCompressedBytes = candidate.origCompressedBytes,
            preset = preset
        )
    }

    private fun encodeAndKeepOnlyIfSmaller(
        stream: COSStream,
        decoded: Bitmap,
        origCompressedBytes: Int,
        preset: PdfCompressionPreset
    ): TranscodedImage? {
        var finalBitmap = decoded
        try {
            val longest = maxOf(decoded.width, decoded.height)
            if (longest > preset.maxImageEdgePx) {
                val scale = preset.maxImageEdgePx.toFloat() / longest.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(scaled)
                val matrix = Matrix().apply { setScale(scale, scale) }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(decoded, matrix, paint)
                if (!decoded.isRecycled) decoded.recycle()
                finalBitmap = scaled
            }

            val baos = ByteArrayOutputStream(minOf(origCompressedBytes, 256 * 1024))
            val ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, baos)
            if (!ok) return null
            val outBytes = baos.toByteArray()
            if (outBytes.isEmpty() || outBytes.size >= (origCompressedBytes * 0.90).toInt()) {
                return null
            }
            return TranscodedImage(
                stream = stream,
                jpegBytes = outBytes,
                width = finalBitmap.width,
                height = finalBitmap.height
            )
        } finally {
            if (!finalBitmap.isRecycled) finalBitmap.recycle()
        }
    }

    private fun compressNonImageStreamBounded(
        stream: COSStream,
        operation: ScratchOperation
    ) {
        val declaredLen = stream.length
        if (declaredLen <= 128L || declaredLen > MAX_NON_IMAGE_STREAM_COMPRESS_BYTES) return
        if (declaredLen <= SMALL_NON_IMAGE_IN_MEMORY_BYTES) {
            val baos = ByteArrayOutputStream(declaredLen.toInt().coerceAtLeast(128))
            val actualBytes = stream.createRawInputStream().use { input ->
                val buf = ByteArray(IO_BUFFER_BYTES.coerceAtMost(declaredLen.toInt().coerceAtLeast(1024)))
                var total = 0L
                while (true) {
                    PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > SMALL_NON_IMAGE_IN_MEMORY_BYTES) return
                    baos.write(buf, 0, n)
                }
                total
            }
            if (actualBytes > 128L) {
                stream.createOutputStream(COSName.FLATE_DECODE).use { out ->
                    baos.writeTo(out)
                }
            }
            return
        }

        val stagedRaw = operation.createTempFile("raw_stream_", ".bin")
        try {
            val actualBytes = stream.createRawInputStream().use { input ->
                FileOutputStream(stagedRaw).use { out ->
                    copyStreamBufferedBounded(input, out, MAX_NON_IMAGE_STREAM_COMPRESS_BYTES)
                }
            }
            if (actualBytes in 129L..MAX_NON_IMAGE_STREAM_COMPRESS_BYTES) {
                FileInputStream(stagedRaw).use { input ->
                    stream.createOutputStream(COSName.FLATE_DECODE).use { out ->
                        copyStreamBuffered(input, out)
                    }
                }
            }
        } finally {
            stagedRaw.delete()
        }
    }

    private fun copyStreamBufferedBounded(
        input: java.io.InputStream,
        output: OutputStream,
        maxBytes: Long
    ): Long {
        val buf = ByteArray(IO_BUFFER_BYTES)
        var total = 0L
        while (true) {
            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                return -1L
            }
            output.write(buf, 0, n)
        }
        output.flush()
        return total
    }

    private fun copyStreamBuffered(input: java.io.InputStream, output: OutputStream): Long {
        val buf = ByteArray(IO_BUFFER_BYTES)
        var total = 0L
        while (true) {
            PdfBoxEngineRuntime.checkNotInterrupted("PDF compression interrupted")
            val n = input.read(buf)
            if (n <= 0) break
            output.write(buf, 0, n)
            total += n
        }
        output.flush()
        return total
    }
}
