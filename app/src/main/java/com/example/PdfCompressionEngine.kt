package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.pdf.PRStream
import com.itextpdf.text.pdf.PdfArray
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfStream
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Compression presets exposed by Compress PDF.
 * Legacy callers passing "RECOMMENDED" or "MAXIMUM" remain 100% compatible.
 */
enum class PdfCompressionPreset(
    val apiLevel: String,
    val title: String,
    val subtitle: String,
    val maxImageEdgePx: Int,
    val jpegQuality: Int,
    val minImageBytesThreshold: Int,
    val stripHeavyXmpMetadata: Boolean
) {
    RECOMMENDED(
        apiLevel = "RECOMMENDED",
        title = "Balanced",
        subtitle = "Optimizes large images & PDF streams with crisp readability",
        maxImageEdgePx = 1600,
        jpegQuality = 78,
        minImageBytesThreshold = 12 * 1024,
        stripHeavyXmpMetadata = false
    ),
    MAXIMUM(
        apiLevel = "MAXIMUM",
        title = "Maximum",
        subtitle = "Compact 1080px images for smallest size & fastest sharing",
        maxImageEdgePx = 1080,
        jpegQuality = 56,
        minImageBytesThreshold = 8 * 1024,
        stripHeavyXmpMetadata = true
    ),
    LOSSLESS(
        apiLevel = "LOSSLESS",
        title = "Lossless",
        subtitle = "Object-stream & unused-object cleanup with zero pixel change",
        maxImageEdgePx = Int.MAX_VALUE,
        jpegQuality = 100,
        minImageBytesThreshold = Int.MAX_VALUE,
        stripHeavyXmpMetadata = false
    );

    companion object {
        fun fromLevelString(level: String?): PdfCompressionPreset = when (level?.trim()?.uppercase()) {
            "MAXIMUM", "HIGH", "EXTREME" -> MAXIMUM
            "LOSSLESS" -> LOSSLESS
            else -> RECOMMENDED
        }
    }
}

data class PdfCompressionMetrics(
    val originalBytes: Long,
    val outputBytes: Long,
    val imagesAnalyzed: Int,
    val imagesOptimized: Int,
    val skippedNonLossyOrUnsupported: Int
)

/**
 * Fast, bounded-memory PDF compressor built on iTextG + Android native libjpeg-turbo/Skia codecs.
 *
 * Key optimizations over naive `PdfStamper.setFullCompression()`:
 * 1. Stages input into scratch storage so `PdfReader(path)` uses seekable disk I/O instead of
 *    repeatedly resizing giant in-memory byte arrays on ART.
 * 2. Deduplicates shared image XObjects by indirect object number and transcodes eligible large
 *    unmasked `/DCTDecode` and `/FlateDecode`/raw RGB/Gray images concurrently on a bounded pool.
 * 3. Keeps any image untouched if re-encoding fails to beat the original stream by >= 10%,
 *    and guarantees final output is never larger than the input PDF.
 * 4. Preserves owner/encryption protections cleanly (`PdfReader.unethicalreading` stays `false`).
 */
internal object PdfCompressionEngine {

    private const val IO_BUFFER_BYTES = 64 * 1024
    private const val MAX_RAW_FLATE_PIXELS = 24_000_000L
    private const val SMALL_JPEG_SKIP_BYTES = 24 * 1024
    private const val MAX_BATCH_IMAGES = 8
    private const val MAX_BATCH_MEMORY_BUDGET_BYTES = 16L * 1024L * 1024L

    private data class EligibleImageMeta(
        val objNum: Int,
        val isJpeg: Boolean,
        val channels: Int,
        val width: Int,
        val height: Int,
        val filterName: PdfName?,
        val origCompressedBytes: Int,
        val estimatedBatchBytes: Long
    )

    private data class ImageCandidate(
        val objNum: Int,
        val isJpeg: Boolean,
        val channels: Int,
        val width: Int,
        val height: Int,
        val origCompressedBytes: Int,
        val payloadBytes: ByteArray
    )

    private data class TranscodedImage(
        val objNum: Int,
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
            checkNotInterrupted()
            onProgress(0.08f, "Reading PDF structure...")

            val localSource = if (android.content.ContentResolver.SCHEME_FILE.equals(pdfUri.scheme, ignoreCase = true)) {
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

            checkNotInterrupted()
            onProgress(0.16f, "Scanning pages and embedded images...")

            val stagedOutput = operation.createTempFile("comp_out_", ".pdf")
            var imagesAnalyzed = 0
            var imagesOptimized = 0
            var imagesSkipped = 0

            val reader = PdfReader(stagedInput.absolutePath)
            try {
                if (reader.isEncrypted) {
                    throw BadPasswordException("PDF requires password before compression")
                }

                // Strip dead page thumbnails & heavy XMP metadata (if requested) safely before ObjStm write.
                for (page in 1..reader.numberOfPages) {
                    checkNotInterrupted()
                    reader.getPageN(page)?.remove(PdfName.THUMB)
                }
                if (preset.stripHeavyXmpMetadata) {
                    val catalog = reader.catalog
                    val metaStream = catalog?.getAsStream(PdfName.METADATA)
                    if (metaStream != null && metaStream.length() > 4096) {
                        catalog.remove(PdfName.METADATA)
                    }
                }
                reader.removeUnusedObjects()

                val eligibleMetas = ArrayList<EligibleImageMeta>()

                for (objNum in 1 until reader.xrefSize) {
                    checkNotInterrupted()
                    val pdfObj = reader.getPdfObject(objNum) as? PRStream ?: continue
                    val isImage = PdfName.IMAGE == pdfObj.getAsName(PdfName.SUBTYPE)
                    if (isImage) {
                        if (preset != PdfCompressionPreset.LOSSLESS) {
                            imagesAnalyzed += 1
                            val meta = inspectCandidateMetadata(objNum, pdfObj, preset)
                            if (meta != null) {
                                eligibleMetas.add(meta)
                            } else {
                                imagesSkipped += 1
                            }
                        }
                    } else if (pdfObj.get(PdfName.FILTER) == null && pdfObj.length > 128) {
                        val raw = PdfReader.getStreamBytesRaw(pdfObj)
                        if (raw.size > 128) {
                            pdfObj.setData(raw, true, 6)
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
                            checkNotInterrupted()
                            val batchCandidates = ArrayList<ImageCandidate>(batchMeta.size)
                            for (meta in batchMeta) {
                                checkNotInterrupted()
                                val stream = reader.getPdfObject(meta.objNum) as? PRStream
                                val candidate = stream?.let { extractPayloadForCandidate(meta, it) }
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
                                    checkNotInterrupted()
                                    val targetStream = reader.getPdfObject(result.objNum) as? PRStream ?: continue
                                    targetStream.setData(result.jpegBytes, false)
                                    targetStream.put(PdfName.FILTER, PdfName.DCTDECODE)
                                    targetStream.put(PdfName.COLORSPACE, PdfName.DEVICERGB)
                                    targetStream.put(PdfName.BITSPERCOMPONENT, PdfNumber(8))
                                    targetStream.put(PdfName.WIDTH, PdfNumber(result.width))
                                    targetStream.put(PdfName.HEIGHT, PdfNumber(result.height))
                                    targetStream.remove(PdfName.DECODEPARMS)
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

                checkNotInterrupted()
                onProgress(0.86f, "Packing compressed PDF streams...")

                BufferedOutputStream(FileOutputStream(stagedOutput), IO_BUFFER_BYTES).use { out ->
                    val stamper = PdfStamper(reader, out)
                    try {
                        stamper.setFullCompression()
                        stamper.writer.compressionLevel = if (preset == PdfCompressionPreset.LOSSLESS) 6 else 5
                    } finally {
                        stamper.close()
                    }
                    out.flush()
                }
            } finally {
                reader.close()
            }

            checkNotInterrupted()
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
        objNum: Int,
        stream: PRStream,
        preset: PdfCompressionPreset
    ): EligibleImageMeta? {
        if (stream.getAsBoolean(PdfName.IMAGEMASK)?.booleanValue() == true) return null
        if (stream.contains(PdfName.MASK) || stream.contains(PdfName.SMASK)) return null
        if (stream.contains(PdfName.DECODE)) return null

        val bpc = stream.getAsNumber(PdfName.BITSPERCOMPONENT)?.intValue() ?: 8
        if (bpc != 8) return null

        val width = stream.getAsNumber(PdfName.WIDTH)?.intValue() ?: return null
        val height = stream.getAsNumber(PdfName.HEIGHT)?.intValue() ?: return null
        if (width <= 0 || height <= 0) return null
        if (maxOf(width, height) <= 120) return null

        val channels = resolveSafeChannelCount(stream) ?: return null
        val filterName = resolveSingleFilterName(stream)
        val compressedLen = stream.length

        return when (filterName) {
            PdfName.DCTDECODE -> {
                if (compressedLen < preset.minImageBytesThreshold) return null
                val targetScale = minOf(1f, preset.maxImageEdgePx.toFloat() / maxOf(width, height).toFloat())
                val approxDecoded = (width * targetScale).toLong() * (height * targetScale).toLong() * 4L
                EligibleImageMeta(
                    objNum = objNum,
                    isJpeg = true,
                    channels = channels,
                    width = width,
                    height = height,
                    filterName = filterName,
                    origCompressedBytes = compressedLen.coerceAtLeast(1),
                    estimatedBatchBytes = compressedLen.toLong() + approxDecoded
                )
            }

            PdfName.FLATEDECODE, null -> {
                if (filterName == PdfName.FLATEDECODE && compressedLen < preset.minImageBytesThreshold) return null
                val totalPixels = width.toLong() * height.toLong()
                if (totalPixels > MAX_RAW_FLATE_PIXELS) return null
                val decodedBytes = totalPixels * channels.toLong()
                EligibleImageMeta(
                    objNum = objNum,
                    isJpeg = false,
                    channels = channels,
                    width = width,
                    height = height,
                    filterName = filterName,
                    origCompressedBytes = compressedLen.coerceAtLeast(1),
                    estimatedBatchBytes = decodedBytes + (1024L * 1024L)
                )
            }

            else -> null // Skip JPXDecode, CCITTFaxDecode, JBIG2Decode, LZW, chained unknown filters
        }
    }

    private fun extractPayloadForCandidate(
        meta: EligibleImageMeta,
        stream: PRStream
    ): ImageCandidate? {
        return if (meta.isJpeg) {
            val rawJpeg = PdfReader.getStreamBytesRaw(stream)
            if (rawJpeg.size < meta.origCompressedBytes && rawJpeg.isEmpty()) return null
            ImageCandidate(
                objNum = meta.objNum,
                isJpeg = true,
                channels = meta.channels,
                width = meta.width,
                height = meta.height,
                origCompressedBytes = rawJpeg.size.coerceAtLeast(1),
                payloadBytes = rawJpeg
            )
        } else {
            val decoded = PdfReader.getStreamBytes(stream)
            val expectedBytes = meta.width.toLong() * meta.height.toLong() * meta.channels.toLong()
            if (decoded.size.toLong() < expectedBytes) return null
            ImageCandidate(
                objNum = meta.objNum,
                isJpeg = false,
                channels = meta.channels,
                width = meta.width,
                height = meta.height,
                origCompressedBytes = meta.origCompressedBytes,
                payloadBytes = decoded
            )
        }
    }

    private fun partitionIntoMemoryBoundedBatches(metas: List<EligibleImageMeta>): List<List<EligibleImageMeta>> {
        val batches = ArrayList<List<EligibleImageMeta>>()
        var current = ArrayList<EligibleImageMeta>(MAX_BATCH_IMAGES)
        var currentBytes = 0L
        for (meta in metas) {
            val wouldExceedBudget = current.isNotEmpty() &&
                (current.size >= MAX_BATCH_IMAGES || currentBytes + meta.estimatedBatchBytes > MAX_BATCH_MEMORY_BUDGET_BYTES)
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

    private fun resolveSingleFilterName(stream: PRStream): PdfName? {
        val filter = stream.getDirectObject(PdfName.FILTER) ?: return null
        return when (filter) {
            is PdfName -> filter
            is PdfArray -> if (filter.size() == 1) filter.getAsName(0) else PdfName("UNSUPPORTED_CHAIN")
            else -> PdfName("UNSUPPORTED_FILTER")
        }
    }

    private fun resolveSafeChannelCount(stream: PRStream): Int? {
        val cs = stream.getDirectObject(PdfName.COLORSPACE) ?: return null
        if (cs == PdfName.DEVICERGB) return 3
        if (cs == PdfName.DEVICEGRAY) return 1
        if (cs is PdfArray && cs.size() >= 2 && cs.getAsName(0) == PdfName.ICCBASED) {
            val iccStream = cs.getAsStream(1) ?: return null
            return when (iccStream.getAsNumber(PdfName.N)?.intValue()) {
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
        pool: java.util.concurrent.ExecutorService?,
        onBatchProgress: (Int) -> Unit
    ): List<TranscodedImage> {
        if (pool == null || candidates.size <= 1) {
            val results = ArrayList<TranscodedImage>(candidates.size)
            candidates.forEachIndexed { idx, candidate ->
                checkNotInterrupted()
                transcodeOne(candidate, preset)?.let(results::add)
                onBatchProgress(idx + 1)
            }
            return results
        }

        val completedCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val futures = candidates.map { candidate ->
            pool.submit(Callable {
                checkNotInterrupted()
                val res = transcodeOne(candidate, preset)
                val done = completedCounter.incrementAndGet()
                onBatchProgress(done)
                res
            })
        }
        return futures.mapNotNull { it.get() }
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
            null // Never fail entire PDF if one exotic stream cannot decode via Android BitmapFactory
        }
    }

    private fun transcodeJpegCandidate(
        candidate: ImageCandidate,
        preset: PdfCompressionPreset
    ): TranscodedImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(candidate.payloadBytes, 0, candidate.payloadBytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        val maxSrcEdge = maxOf(srcW, srcH)
        if (maxSrcEdge <= preset.maxImageEdgePx && candidate.origCompressedBytes <= SMALL_JPEG_SKIP_BYTES) {
            return null
        }

        var sample = 1
        while (maxOf(srcW / (sample * 2), srcH / (sample * 2)) >= preset.maxImageEdgePx) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(
            candidate.payloadBytes,
            0,
            candidate.payloadBytes.size,
            decodeOpts
        ) ?: return null

        return encodeAndKeepOnlyIfSmaller(
            objNum = candidate.objNum,
            decoded = decoded,
            origCompressedBytes = candidate.origCompressedBytes,
            preset = preset
        )
    }

    private fun transcodeRawPixelCandidate(
        candidate: ImageCandidate,
        preset: PdfCompressionPreset
    ): TranscodedImage? {
        val w = candidate.width
        val h = candidate.height
        val channels = candidate.channels
        val raw = candidate.payloadBytes

        val longest = maxOf(w, h)
        val scale = minOf(1f, preset.maxImageEdgePx.toFloat() / longest.toFloat())
        val outW = (w * scale).toInt().coerceAtLeast(1)
        val outH = (h * scale).toInt().coerceAtLeast(1)

        val pixels = IntArray(outW * outH)
        var dstIdx = 0
        val maxSrcY = h - 1
        val maxSrcX = w - 1
        val denomY = maxOf(1, outH - 1)
        val denomX = maxOf(1, outW - 1)
        for (y in 0 until outH) {
            val srcY = if (outH == h) y else (y.toLong() * maxSrcY / denomY).toInt()
            val rowOffset = srcY * w * channels
            for (x in 0 until outW) {
                val srcX = if (outW == w) x else (x.toLong() * maxSrcX / denomX).toInt()
                val base = rowOffset + srcX * channels
                pixels[dstIdx++] = if (channels == 3) {
                    val r = raw[base].toInt() and 0xFF
                    val g = raw[base + 1].toInt() and 0xFF
                    val b = raw[base + 2].toInt() and 0xFF
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    val yVal = raw[base].toInt() and 0xFF
                    (0xFF shl 24) or (yVal shl 16) or (yVal shl 8) or yVal
                }
            }
        }

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, outW, 0, 0, outW, outH)
        return encodeAndKeepOnlyIfSmaller(
            objNum = candidate.objNum,
            decoded = bitmap,
            origCompressedBytes = candidate.origCompressedBytes,
            preset = preset
        )
    }

    private fun encodeAndKeepOnlyIfSmaller(
        objNum: Int,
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
                objNum = objNum,
                jpegBytes = outBytes,
                width = finalBitmap.width,
                height = finalBitmap.height
            )
        } finally {
            if (!finalBitmap.isRecycled) finalBitmap.recycle()
        }
    }

    private fun copyStreamBuffered(input: java.io.InputStream, output: OutputStream): Long {
        val buf = ByteArray(IO_BUFFER_BYTES)
        var total = 0L
        while (true) {
            checkNotInterrupted()
            val n = input.read(buf)
            if (n <= 0) break
            output.write(buf, 0, n)
            total += n
        }
        output.flush()
        return total
    }

    private fun checkNotInterrupted() {
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException("PDF compression interrupted")
        }
    }
}
