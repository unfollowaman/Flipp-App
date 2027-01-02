package com.example.pdfengine

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.example.PdfErrorMapper
import com.example.PdfOperationError
import com.example.R
import com.example.ScratchFileManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.filter.MissingImageReaderException
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.CancellationException
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared runtime, scratch-storage lifecycle, font loading, and JPX codec guard for
 * Flipp's unified PdfBox-Android + BouncyCastle 1.87 engine.
 */
internal object PdfBoxEngineRuntime {

    private const val IO_COPY_BUFFER_BYTES = 64 * 1024
    private const val LIBERATION_SANS_ASSET = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf"

    @Volatile
    private var pdfBoxInitialized = false
    private val initLock = Any()

    internal val isInitialized: Boolean
        get() = pdfBoxInitialized

    private val fontBytesCache = ConcurrentHashMap<String, ByteArray>()
    private const val MAX_CACHED_FONT_MAPS = 16
    private const val MAX_CODEPOINTS_PER_FONT_CACHE = 4096
    private val fontEncodabilityCache: MutableMap<PDFont, ConcurrentHashMap<Int, Boolean>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<PDFont, ConcurrentHashMap<Int, Boolean>>(MAX_CACHED_FONT_MAPS, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<PDFont, ConcurrentHashMap<Int, Boolean>>?
                ): Boolean = size > MAX_CACHED_FONT_MAPS
            }
        )

    fun ensureInitialized(context: Context) {
        if (!pdfBoxInitialized) {
            synchronized(initLock) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    pdfBoxInitialized = true
                }
            }
        }
    }

    fun checkNotInterrupted(message: String = "PDF operation interrupted") {
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException(message)
        }
    }

    fun copyStreamInterruptibly(input: InputStream, output: OutputStream): Long {
        val buffer = ByteArray(IO_COPY_BUFFER_BYTES)
        var total = 0L
        while (true) {
            checkNotInterrupted()
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            total += read
        }
        output.flush()
        return total
    }

    /**
     * Provides a seekable source [File] backed either by a direct `file://` path or a staged temp
     * file owned by [ScratchFileManager], plus a scratch directory for PDFBox temp-file paging.
     */
    inline fun <T> withSeekablePdfAndScratch(
        context: Context,
        pdfUri: Uri,
        block: (stagedFile: File, scratchDir: File) -> T
    ): T {
        checkNotInterrupted()
        val operation = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val scratchDir = operation.createSubdirectory("pdfbox_pages")
            val localFile = resolveLocalFileOrNull(pdfUri)
            val stagedFile = if (localFile != null) {
                localFile
            } else {
                val inputStream = context.contentResolver.openInputStream(pdfUri)
                    ?: throw FileNotFoundException("Failed to open input stream: $pdfUri")
                val target = operation.createTempFile("pdf_in_", ".pdf")
                val copied = inputStream.use { input ->
                    operation.openOutputStream(target).use { output ->
                        copyStreamInterruptibly(input, output)
                    }
                }
                if (copied <= 0L) {
                    throw java.io.EOFException("PDF input is empty")
                }
                target
            }
            if (!stagedFile.isFile || stagedFile.length() <= 0L) {
                throw java.io.EOFException("PDF input is empty")
            }
            ensureInitialized(context)
            return block(stagedFile, scratchDir)
        } finally {
            operation.close()
        }
    }

    fun resolveLocalFileOrNull(uri: Uri): File? {
        if (!ContentResolver.SCHEME_FILE.equals(uri.scheme, ignoreCase = true)) return null
        val path = uri.path
        if (path.isNullOrBlank()) return null
        val file = File(path)
        return if (file.isFile) file else null
    }

    fun tempFileUsage(scratchDir: File): MemoryUsageSetting {
        if (!scratchDir.exists()) scratchDir.mkdirs()
        return MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)
    }

    inline fun <T> withLoadedDocument(
        context: Context,
        pdfUri: Uri,
        password: String? = null,
        crossinline block: (PDDocument, File) -> T
    ): T = withSeekablePdfAndScratch(context, pdfUri) { stagedFile, scratchDir ->
        val usage = tempFileUsage(scratchDir)
        val doc = runWithJpxCodecGuard {
            try {
                if (!password.isNullOrEmpty()) {
                    PDDocument.load(stagedFile, password, usage)
                } else {
                    PDDocument.load(stagedFile, usage)
                }
            } catch (e: InvalidPasswordException) {
                throw PdfPasswordException(e.message ?: "Invalid or missing PDF password", e)
            }
        }
        doc.use { loaded ->
            runWithJpxCodecGuard { block(loaded, scratchDir) }
        }
    }

    inline fun <T> withLoadedDocumentCredential(
        context: Context,
        pdfUri: Uri,
        credential: PilotPasswordCredential?,
        crossinline block: (PDDocument, File) -> T
    ): T = withSeekablePdfAndScratch(context, pdfUri) { stagedFile, scratchDir ->
        val usage = tempFileUsage(scratchDir)
        val doc = runWithJpxCodecGuard {
            try {
                if (credential != null && !credential.isEmpty) {
                    credential.useChars { pwChars ->
                        PDDocument.load(stagedFile, String(pwChars), usage)
                    }
                } else {
                    PDDocument.load(stagedFile, usage)
                }
            } catch (e: InvalidPasswordException) {
                throw PdfPasswordException(e.message ?: "Invalid or missing PDF password", e)
            }
        }
        doc.use { loaded ->
            runWithJpxCodecGuard { block(loaded, scratchDir) }
        }
    }

    fun translatePdfBoxThrowable(
        throwable: Throwable,
        passwordWasProvided: Boolean
    ): PdfOperationError {
        if (throwable is CancellationException) throw throwable

        val chain = generateSequence(throwable) { it.cause }.toList()
        if (chain.any { it is CancellationException }) {
            throw chain.first { it is CancellationException }
        }
        if (chain.any { it is InvalidPasswordException || it is PdfPasswordException }) {
            return if (passwordWasProvided) {
                PdfOperationError.InvalidPassword
            } else {
                PdfOperationError.MissingPassword
            }
        }
        val securityEx = chain.filterIsInstance<SecurityException>().firstOrNull()
        if (securityEx != null) {
            return PdfErrorMapper.fromThrowable(securityEx, passwordWasProvided = passwordWasProvided)
        }
        if (chain.any { it is FileNotFoundException }) {
            return PdfOperationError.ProcessingFailure(cause = throwable)
        }
        if (chain.any { it is MissingImageReaderException }) {
            return PdfOperationError.ProcessingFailure(cause = throwable)
        }
        val ioEx = chain.firstOrNull { it is IOException && it !is EOFException }
        if (ioEx != null) {
            val msg = ioEx.message?.lowercase() ?: ""
            if (msg.contains("unknown encryption") ||
                msg.contains("unsupported encryption") ||
                msg.contains("unsupported security") ||
                msg.contains("while creating security handler for decryption") ||
                msg.contains("decryption material is not compatible") ||
                msg.contains("unknown revision") ||
                msg.contains("unsupported revision")
            ) {
                return PdfOperationError.UnsupportedEncryption
            }
            if (msg.contains("failed to create pdfbox scratch") ||
                msg.contains("no space") ||
                msg.contains("enospc") ||
                msg.contains("disk full") ||
                msg.contains("read-only file system")
            ) {
                return PdfOperationError.ProcessingFailure(cause = throwable)
            }
            if (msg.contains("missing") ||
                msg.contains("end-of-file") ||
                msg.contains("eof") ||
                msg.contains("header") ||
                msg.contains("corrupt") ||
                msg.contains("invalid") ||
                msg.contains("expected") ||
                msg.contains("trailer") ||
                msg.contains("xref") ||
                msg.contains("object") ||
                msg.contains("stream") ||
                msg.contains("pdf") ||
                msg.contains("parse") ||
                msg.contains("flate") ||
                msg.contains("page tree") ||
                msg.contains("dictionary") ||
                msg.contains("catalog")
            ) {
                return PdfOperationError.CorruptedDocument
            }
            return PdfErrorMapper.fromThrowable(throwable, passwordWasProvided = passwordWasProvided)
        }
        return PdfErrorMapper.fromThrowable(throwable, passwordWasProvided = passwordWasProvided)
    }

    inline fun <T> withScratchOutput(
        context: Context,
        outputStream: OutputStream,
        prefix: String = "pdf_out_",
        crossinline block: (stagedOut: File, scratchDir: File) -> T
    ): T {
        checkNotInterrupted()
        val operation = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val scratchDir = operation.createSubdirectory("pdfbox_work")
            val stagedOut = operation.createTempFile(prefix, ".pdf")
            ensureInitialized(context)
            val result = runWithJpxCodecGuard { block(stagedOut, scratchDir) }
            checkNotInterrupted()
            if (!stagedOut.isFile || stagedOut.length() <= 0L) {
                throw java.io.IOException("Generated PDF staging file is missing or empty")
            }
            val bufferedOut = BufferedOutputStream(outputStream, IO_COPY_BUFFER_BYTES)
            FileInputStream(stagedOut).use { input ->
                copyStreamInterruptibly(input, bufferedOut)
            }
            bufferedOut.flush()
            return result
        } finally {
            operation.close()
        }
    }

    fun <T> runWithJpxCodecGuard(block: () -> T): T = try {
        block()
    } catch (e: NoClassDefFoundError) {
        if (isJpxMissingClassError(e)) {
            val translated = MissingImageReaderException(
                "JPEG 2000 (JPXDecode) codec is unavailable in this build."
            )
            translated.initCause(e)
            throw translated
        }
        throw e
    }

    private fun isJpxMissingClassError(error: NoClassDefFoundError): Boolean {
        val msg = error.message.orEmpty()
        if (msg.contains("com/gemalto/jp2/JP2Decoder") ||
            msg.contains("com.gemalto.jp2.JP2Decoder") ||
            msg.contains("com/gemalto/jp2/JP2Encoder") ||
            msg.contains("com.gemalto.jp2.JP2Encoder") ||
            msg.contains("com/tom_roush/pdfbox/filter/JPXFilter") ||
            msg.contains("com.tom_roush.pdfbox.filter.JPXFilter")
        ) {
            return true
        }
        return error.stackTrace.any { frame ->
            frame.className == "com.tom_roush.pdfbox.filter.JPXFilter"
        }
    }

    @android.annotation.SuppressLint("ResourceType")
    private fun openFontResourceBytes(context: Context, @androidx.annotation.FontRes fontRes: Int): ByteArray =
        context.resources.openRawResource(fontRes).use { it.readBytes() }

    private fun readFontBytes(cacheKey: String, loader: () -> ByteArray?): ByteArray? {
        fontBytesCache[cacheKey]?.let { return it }
        val loaded = runCatching(loader).getOrNull() ?: return null
        fontBytesCache.putIfAbsent(cacheKey, loaded)
        return fontBytesCache[cacheKey] ?: loaded
    }

    /**
     * Resolves an appropriate [PDFont] for [document], selecting subset-embedded TTF fonts when
     * Unicode glyphs are present and falling back cleanly to Type-1 Helvetica for WinAnsi ASCII.
     */
    fun resolvePdfFont(
        context: Context,
        document: PDDocument,
        textSample: String,
        bold: Boolean
    ): PDFont {
        val needsUnicode = textSample.any { ch ->
            ch.code > 0x7E && ch != '\n' && ch != '\r' && ch != '\t'
        }
        if (needsUnicode) {
            val candidates = buildList {
                val bricolageRes = if (bold) R.font.bricolage_grotesque_bold else R.font.bricolage_grotesque_regular
                val bricolageKey = if (bold) "flipp_bricolage_bold.ttf" else "flipp_bricolage_reg.ttf"
                readFontBytes(bricolageKey) {
                    openFontResourceBytes(context, bricolageRes)
                }?.let { add(it) }

                readFontBytes("flipp_liberation_sans.ttf") {
                    context.assets.open(LIBERATION_SANS_ASSET).use { it.readBytes() }
                }?.let { add(it) }
            }

            val nonWhitespace = textSample.filterNot { it.isWhitespace() }
            var bestFont: PDFont? = null
            var bestSupported = -1

            for (fontBytes in candidates) {
                val font = runCatching {
                    ByteArrayInputStream(fontBytes).use { stream ->
                        PDType0Font.load(document, stream, true)
                    }
                }.getOrNull() ?: continue

                if (nonWhitespace.isEmpty()) {
                    return font
                }

                val supported = countEncodableChars(font, nonWhitespace)
                if (supported == nonWhitespace.length) {
                    return font
                }
                if (supported > bestSupported) {
                    bestSupported = supported
                    bestFont = font
                }
            }
            if (bestFont != null) return bestFont
        }

        val type1 = if (bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
        // If string contains symbols outside WinAnsi (e.g. control characters or smart dashes not mapped),
        // sanitize cleanly via filterEncodableText at draw time.
        return type1
    }

    fun countEncodableChars(font: PDFont, sample: String): Int {
        var count = 0
        var i = 0
        while (i < sample.length) {
            val cp = sample.codePointAt(i)
            val charCount = Character.charCount(cp)
            if (cp == '\n'.code || cp == '\r'.code || cp == '\t'.code || canEncodeCodePoint(font, cp)) {
                count += charCount
            }
            i += charCount
        }
        return count
    }

    fun filterEncodableText(font: PDFont, raw: String): String {
        if (raw.isEmpty()) return raw
        var sb: StringBuilder? = null
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            val charCount = Character.charCount(cp)
            val encodable = canEncodeCodePoint(font, cp)
            if (encodable) {
                sb?.appendCodePoint(cp)
            } else {
                if (sb == null) {
                    sb = StringBuilder(raw.length)
                    sb.append(raw, 0, i)
                }
                if (cp == '\t'.code || cp == '\u00A0'.code) {
                    sb.append(' ')
                } else {
                    sb.append('?')
                }
            }
            i += charCount
        }
        return sb?.toString() ?: raw
    }

    internal fun canEncodeCodePoint(font: PDFont, codePoint: Int): Boolean {
        val perFont = synchronized(fontEncodabilityCache) {
            fontEncodabilityCache.getOrPut(font) { ConcurrentHashMap() }
        }
        perFont[codePoint]?.let { return it }
        val encoded = try {
            font.encode(String(Character.toChars(codePoint)))
            true
        } catch (_: Exception) {
            false
        }
        if (perFont.size < MAX_CODEPOINTS_PER_FONT_CACHE) {
            perFont.putIfAbsent(codePoint, encoded)
        }
        return encoded
    }

    fun safeStringWidth(font: PDFont, text: String, fontSize: Float): Float {
        if (text.isEmpty()) return 0f
        return try {
            (font.getStringWidth(text) / 1000f) * fontSize
        } catch (_: Exception) {
            val filtered = filterEncodableText(font, text)
            if (filtered.isEmpty()) 0f else (font.getStringWidth(filtered) / 1000f) * fontSize
        }
    }
}
