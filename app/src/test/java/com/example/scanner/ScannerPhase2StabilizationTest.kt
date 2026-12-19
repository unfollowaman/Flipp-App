package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScannerPhase2StabilizationTest {

    private class StoreOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    private fun createTempScanImage(dir: File, name: String): File {
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun emptyCameraCaptureFileIsDeletedAndReportsReadableError() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = PdfScannerViewModel(
            ioDispatcher = Dispatchers.Unconfined,
            computeDispatcher = Dispatchers.Unconfined
        )
        val emptyCapture = vm.createCameraCaptureFile(context.cacheDir)
        assertTrue(emptyCapture.exists())
        assertEquals(0L, emptyCapture.length())

        vm.onCameraPhotoCaptured(emptyCapture)

        assertFalse("Zero-byte camera capture file must be deleted", emptyCapture.exists())
        assertFalse(vm.uiState.value.isBusy)
        assertNotNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.pages.isEmpty())

        vm.resetSession()
    }

    @Test
    fun viewModelClearDisposesScratchDirectoryAndExportSurvivesRepeatedSaves() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = StoreOwner()
        val vm = androidx.lifecycle.ViewModelProvider(
            owner,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    return PdfScannerViewModel(
                        ioDispatcher = Dispatchers.Unconfined,
                        computeDispatcher = Dispatchers.Unconfined
                    ) as T
                }
            }
        )[PdfScannerViewModel::class.java]

        val op = vm.ensureSessionOperation(context.cacheDir)
        val sessionDir = op.directory
        val img = createTempScanImage(sessionDir, "scan_page.png")
        val page = ScannedPage(
            source = ScannedPageSource.ImageFile(img),
            detectedQuad = DocumentQuad.DEFAULT_INSET,
            cropQuad = DocumentQuad.DEFAULT_INSET,
            sourceLabel = "Scan 1"
        )
        vm.insertOrReplacePage(page, replacingId = null, openEdit = true)

        // Rapid slider/enhancement updates must settle cleanly on the latest adjustment
        vm.updateActivePagePreset(EnhancementPreset.GRAYSCALE)
        vm.updateActivePageAdjustments { it.copy(contrast = 1.2f) }
        vm.updateActivePageAdjustments { it.copy(brightness = 0.1f, threshold = 0.6f) }
        assertEquals(EnhancementPreset.GRAYSCALE, vm.uiState.value.activePage?.adjustments?.preset)
        assertEquals(0.1f, vm.uiState.value.activePage?.adjustments?.brightness ?: 0f, 0.001f)

        // Prepare export and verify repeated SAF save to two URIs succeeds
        vm.finishPageEditAndOpenReview()
        var exportedFile: File? = null
        vm.prepareExport(context.cacheDir) { prepared ->
            exportedFile = prepared.primaryFile
        }
        val readyFile = requireNotNull(exportedFile)
        assertTrue(readyFile.isFile && readyFile.length() > 0L)

        val dest1 = File.createTempFile("scan_export_1_", ".pdf").apply { deleteOnExit() }
        val dest2 = File.createTempFile("scan_export_2_", ".pdf").apply { deleteOnExit() }
        vm.saveExportToUri(context, android.net.Uri.fromFile(dest1), readyFile)
        vm.saveExportToUri(context, android.net.Uri.fromFile(dest2), readyFile)
        assertTrue(dest1.length() > 0L)
        assertEquals(dest1.length(), dest2.length())

        // Clearing the ViewModelStore (Activity finish) disposes the scratch directory cleanly
        owner.viewModelStore.clear()
        assertFalse("Session scratch directory must be cleaned on ViewModel clear", sessionDir.exists())
    }
}
