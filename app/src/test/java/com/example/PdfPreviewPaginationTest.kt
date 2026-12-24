package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    shadows = [
        PdfPreviewPaginationTest.ShadowPagedPdfRenderer::class,
        PdfPreviewPaginationTest.ShadowPagedPdfRendererPage::class
    ]
)
class PdfPreviewPaginationTest {

    class PreviewProvider : ContentProvider() {
        companion object {
            var file: File? = null
        }

        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = null

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            return file?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        }
    }

    @Implements(PdfRenderer::class)
    class ShadowPagedPdfRenderer {
        companion object {
            var totalPages = 14
        }

        @Implementation
        fun __constructor__(input: ParcelFileDescriptor) = Unit

        @Implementation
        fun getPageCount(): Int = totalPages

        @Implementation
        fun openPage(index: Int): PdfRenderer.Page {
            if (index !in 0 until totalPages) {
                throw IllegalArgumentException("Out of range $index")
            }
            return Shadow.newInstanceOf(PdfRenderer.Page::class.java)
        }

        @Implementation
        fun close() = Unit
    }

    @Implements(PdfRenderer.Page::class)
    class ShadowPagedPdfRendererPage {
        @Implementation
        fun getWidth(): Int = 800

        @Implementation
        fun getHeight(): Int = 1200

        @Implementation
        fun render(destination: Bitmap, destClip: Rect?, transform: Matrix?, renderMode: Int) = Unit

        @Implementation
        fun close() = Unit
    }

    @Before
    fun setUp() {
        ShadowPagedPdfRenderer.totalPages = 14
    }

    @Test
    fun loadPdfThumbnailRange_loadsArbitraryRangesBeyondFourPages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempPdf = File.createTempFile("paged_thumbs_", ".pdf", context.cacheDir).apply {
            writeText("%PDF-1.4 dummy")
            deleteOnExit()
        }
        PreviewProvider.file = tempPdf
        val provider = PreviewProvider().apply {
            attachInfo(context, ProviderInfo().apply { authority = "paged_thumbs_authority" })
        }
        ShadowContentResolver.registerProviderInternal("paged_thumbs_authority", provider)
        val uri = Uri.parse("content://paged_thumbs_authority/doc.pdf")

        // First page window (0..5)
        val firstBatch = loadPdfThumbnailRange(context, uri, startPage = 0, count = 6, maxThumbEdge = 360)
        assertEquals(setOf(0, 1, 2, 3, 4, 5), firstBatch.keys)
        firstBatch.values.forEach { bmp ->
            assertEquals(240, bmp.width)
            assertEquals(360, bmp.height)
            bmp.recycle()
        }

        // Far page window beyond old 4-page limit (indices 8..13, pages 9..14)
        val secondBatch = loadPdfThumbnailRange(context, uri, startPage = 8, count = 10, maxThumbEdge = 360)
        assertEquals(setOf(8, 9, 10, 11, 12, 13), secondBatch.keys)
        secondBatch.values.forEach { bmp ->
            assertEquals(240, bmp.width)
            assertEquals(360, bmp.height)
            bmp.recycle()
        }

        // Past-EOF range returns empty cleanly
        val pastEnd = loadPdfThumbnailRange(context, uri, startPage = 20, count = 4)
        assertTrue(pastEnd.isEmpty())
    }
}
