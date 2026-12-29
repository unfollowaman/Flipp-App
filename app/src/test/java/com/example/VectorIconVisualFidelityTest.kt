package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.VectorDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.screens.FlippToolCatalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class VectorIconVisualFidelityTest {

    private data class IconSpec(val name: String, val resId: Int)

    private val migratedIcons = listOf(
        IconSpec("ic_tool_compress", R.drawable.ic_tool_compress),
        IconSpec("ic_tool_delete_pages", R.drawable.ic_tool_delete_pages),
        IconSpec("ic_tool_document", R.drawable.ic_tool_document),
        IconSpec("ic_tool_image", R.drawable.ic_tool_image),
        IconSpec("ic_tool_lock", R.drawable.ic_tool_lock),
        IconSpec("ic_tool_merge", R.drawable.ic_tool_merge),
        IconSpec("ic_tool_page_numbers", R.drawable.ic_tool_page_numbers),
        IconSpec("ic_tool_paste_text", R.drawable.ic_tool_paste_text),
        IconSpec("ic_tool_pdf_doc", R.drawable.ic_tool_pdf_doc),
        IconSpec("ic_tool_reorder", R.drawable.ic_tool_reorder),
        IconSpec("ic_tool_sign_edit", R.drawable.ic_tool_sign_edit),
        IconSpec("ic_tool_split", R.drawable.ic_tool_split),
        IconSpec("ic_tool_unlock", R.drawable.ic_tool_unlock),
        IconSpec("ic_tool_watermark", R.drawable.ic_tool_watermark)
    )

    @Test
    fun allCatalogToolIcons_resolveToVectorDrawables_notBitmaps() {
        val context: Context = ApplicationProvider.getApplicationContext()
        FlippToolCatalog.allTools.forEach { entry ->
            val drawable = ContextCompat.getDrawable(context, entry.iconRes)
            assertNotNull("Expected drawable for ${entry.screenKey}", drawable)
            assertFalse(
                "Tool icon for ${entry.screenKey} should be a VectorDrawable, not BitmapDrawable",
                drawable is BitmapDrawable
            )
            assertTrue(
                "Tool icon for ${entry.screenKey} must be VectorDrawable (was ${drawable?.javaClass?.simpleName})",
                drawable is VectorDrawable
            )
        }
    }

    @Test
    fun renderSideBySideComparisonAndVerifySilhouetteFidelity() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val cellSize = 96
        val cols = 2
        val cellW = 420
        val cellH = 148
        val rows = (migratedIcons.size + cols - 1) / cols
        val sheet = Bitmap.createBitmap(cols * cellW, rows * cellH, Bitmap.Config.ARGB_8888)
        val sheetCanvas = Canvas(sheet)
        sheetCanvas.drawColor(Color.parseColor("#F5F5F0"))

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0D0D0D")
            textSize = 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#333333")
            textSize = 14f
            typeface = Typeface.MONOSPACE
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0D0D0D")
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#D0D0C8")
            strokeWidth = 2f
        }

        val lowScores = mutableListOf<String>()
        migratedIcons.forEachIndexed { idx, spec ->
            val pngStream = javaClass.classLoader?.getResourceAsStream("baseline_icons/${spec.name}.png")
            assertNotNull("Missing baseline PNG for ${spec.name}", pngStream)
            val pngRaw = pngStream!!.use { BitmapFactory.decodeStream(it) }
            assertNotNull("Failed decoding baseline PNG ${spec.name}", pngRaw)
            val pngScaled = Bitmap.createScaledBitmap(pngRaw, cellSize, cellSize, true)

            val vectorDrawable = ContextCompat.getDrawable(context, spec.resId)
            assertNotNull("Missing vector drawable ${spec.name}", vectorDrawable)
            val vectorBitmap = Bitmap.createBitmap(cellSize, cellSize, Bitmap.Config.ARGB_8888)
            val vecCanvas = Canvas(vectorBitmap)
            vectorDrawable!!.setBounds(0, 0, cellSize, cellSize)
            vectorDrawable.draw(vecCanvas)

            val iou = computeAlphaIoU(pngScaled, vectorBitmap)
            if (iou < 0.80f) {
                lowScores += "${spec.name} (IoU=${"%.2f".format(iou)})"
            }

            val col = idx % cols
            val row = idx / cols
            val ox = col * cellW
            val oy = row * cellH
            sheetCanvas.drawText("${spec.name} (IoU=${"%.2f".format(iou)})", ox + 14f, oy + 22f, labelPaint)
            sheetCanvas.drawText("PNG", ox + 42f, oy + 40f, subPaint)
            sheetCanvas.drawText("VECTOR", ox + 178f, oy + 40f, subPaint)

            sheetCanvas.drawRect(ox + 14f, oy + 46f, ox + 14f + cellSize, oy + 46f + cellSize, badgePaint)
            sheetCanvas.drawBitmap(pngScaled, null, Rect(ox + 14, oy + 46, ox + 14 + cellSize, oy + 46 + cellSize), null)

            sheetCanvas.drawRect(ox + 150f, oy + 46f, ox + 150f + cellSize, oy + 46f + cellSize, badgePaint)
            sheetCanvas.drawBitmap(vectorBitmap, null, Rect(ox + 150, oy + 46, ox + 150 + cellSize, oy + 46 + cellSize), null)

            sheetCanvas.drawLine(ox.toFloat(), (oy + cellH).toFloat(), (ox + cellW).toFloat(), (oy + cellH).toFloat(), dividerPaint)

            pngScaled.recycle()
            pngRaw.recycle()
            vectorBitmap.recycle()
        }

        val outDir = File("build/reports/icon_comparison").apply { mkdirs() }
        val outFile = File(outDir, "tool_icons_side_by_side.png")
        FileOutputStream(outFile).use { fos ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        sheet.recycle()

        assertTrue(
            "Icons with low silhouette overlap: $lowScores",
            lowScores.isEmpty()
        )
    }

    private fun computeAlphaIoU(a: Bitmap, b: Bitmap): Float {
        var intersection = 0
        var union = 0
        val w = a.width
        val h = a.height
        val pa = IntArray(w * h)
        val pb = IntArray(w * h)
        a.getPixels(pa, 0, w, 0, 0, w, h)
        b.getPixels(pb, 0, w, 0, 0, w, h)
        for (i in pa.indices) {
            val aa = (pa[i] ushr 24) >= 64
            val ab = (pb[i] ushr 24) >= 64
            if (aa || ab) union++
            if (aa && ab) intersection++
        }
        return if (union == 0) 0f else intersection.toFloat() / union.toFloat()
    }
}
