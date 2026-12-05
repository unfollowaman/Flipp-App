package com.example.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentEdgeAndPerspectiveTest {

    @Test
    fun detectDocumentQuadFindsWhitePageOnDarkBackground() {
        val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(20, 20, 24))
        val paint = Paint().apply { color = Color.rgb(245, 245, 240) }
        canvas.drawRect(36f, 48f, 204f, 272f, paint)

        val detected = DocumentEdgeDetector.detectDocumentQuad(bmp)
        bmp.recycle()

        assertNotNull("Expected high-contrast document quad to be detected", detected)
        val quad = detected!!
        assertTrue(quad.isConvex())
        assertEquals(36f / 240f, quad.topLeft.x, 0.08f)
        assertEquals(48f / 320f, quad.topLeft.y, 0.08f)
        assertEquals(204f / 240f, quad.bottomRight.x, 0.08f)
        assertEquals(272f / 320f, quad.bottomRight.y, 0.08f)
    }

    @Test
    fun detectDocumentQuadReturnsNullForBlankUniformFrame() {
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(120, 120, 120))
        val detected = DocumentEdgeDetector.detectDocumentQuad(bmp)
        bmp.recycle()

        assertNull("Uniform blank frame must not produce false document quad", detected)
    }

    @Test
    fun detectFromYPlaneSupportsSensorRotation() {
        val w = 120
        val h = 90
        val yPlane = ByteArray(w * h) { 25 }
        for (y in 18 until 72) {
            for (x in 24 until 96) {
                yPlane[y * w + x] = 240.toByte()
            }
        }
        val detected = DocumentEdgeDetector.detectFromYPlane(
            yPlane = yPlane,
            width = w,
            height = h,
            rowStride = w,
            rotationDegrees = 90
        )
        assertNotNull(detected)
        assertTrue(detected!!.isConvex())
        assertTrue(detected.area() in 0.2f..0.75f)
    }

    @Test
    fun autoCaptureStabilityTrackerTriggersAfterConsecutiveStableFramesAndEnforcesCooldown() {
        val tracker = AutoCaptureStabilityTracker(
            requiredStableFrames = 4,
            maxCornerDelta = 0.03f,
            minDocumentArea = 0.15f,
            cooldownMs = 2000L
        )
        val quad = DocumentQuad(
            topLeft = NormalizedPoint(0.15f, 0.15f),
            topRight = NormalizedPoint(0.85f, 0.15f),
            bottomRight = NormalizedPoint(0.85f, 0.85f),
            bottomLeft = NormalizedPoint(0.15f, 0.85f)
        )

        var r = tracker.onFrame(quad, 1000L)
        assertFalse(r.shouldAutoCapture)
        r = tracker.onFrame(quad, 1100L)
        assertFalse(r.shouldAutoCapture)
        r = tracker.onFrame(quad, 1200L)
        assertFalse(r.shouldAutoCapture)
        r = tracker.onFrame(quad, 1300L)
        assertTrue("4th stable frame should trigger auto-capture", r.shouldAutoCapture)

        // Immediately within cooldown should NOT re-trigger even after 4 stable frames
        repeat(4) { i ->
            r = tracker.onFrame(quad, 1400L + i * 100L)
        }
        assertFalse("Cooldown should suppress duplicate immediate auto-capture", r.shouldAutoCapture)

        // After cooldown expires, should trigger cleanly again
        r = tracker.onFrame(quad, 3600L)
        assertTrue("Should trigger again once cooldown has elapsed", r.shouldAutoCapture)
    }

    @Test
    fun documentQuadOrdersUnorderedPointsAndRejectsConcaveCornerMoves() {
        val ordered = DocumentQuad.fromUnorderedPoints(
            listOf(
                NormalizedPoint(0.9f, 0.85f),
                NormalizedPoint(0.1f, 0.1f),
                NormalizedPoint(0.15f, 0.9f),
                NormalizedPoint(0.85f, 0.12f)
            )
        )
        assertEquals(0.1f, ordered.topLeft.x, 0.001f)
        assertEquals(0.85f, ordered.topRight.x, 0.001f)
        assertEquals(0.9f, ordered.bottomRight.x, 0.001f)
        assertEquals(0.15f, ordered.bottomLeft.x, 0.001f)
        assertTrue(ordered.isConvex())

        // Attempting to drag topLeft past bottomRight (self-intersecting) must be rejected
        val rejected = ordered.withCornerUpdated(0, NormalizedPoint(0.95f, 0.95f))
        assertEquals(ordered, rejected)
    }

    @Test
    fun perspectiveTransformerSolvesExactHomographyAndUnwarpsTrapezoid() {
        val src = listOf(0.0 to 0.0, 100.0 to 0.0, 100.0 to 200.0, 0.0 to 200.0)
        val dst = listOf(10.0 to 20.0, 90.0 to 25.0, 95.0 to 190.0, 5.0 to 180.0)
        val h = PerspectiveTransformer.computeHomography(src, dst)
        assertNotNull(h)

        src.forEachIndexed { idx, (x, y) ->
            val (px, py) = PerspectiveTransformer.projectPoint(h!!, x, y)
            assertEquals(dst[idx].first, px, 1e-4)
            assertEquals(dst[idx].second, py, 1e-4)
        }

        // Draw a white trapezoid on a black canvas and unwarp it
        val source = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source)
        canvas.drawColor(Color.BLACK)
        val quad = DocumentQuad(
            topLeft = NormalizedPoint(0.20f, 0.15f),
            topRight = NormalizedPoint(0.80f, 0.15f),
            bottomRight = NormalizedPoint(0.90f, 0.85f),
            bottomLeft = NormalizedPoint(0.10f, 0.85f)
        )
        val path = Path().apply {
            moveTo(quad.topLeft.x * 200f, quad.topLeft.y * 200f)
            lineTo(quad.topRight.x * 200f, quad.topRight.y * 200f)
            lineTo(quad.bottomRight.x * 200f, quad.bottomRight.y * 200f)
            lineTo(quad.bottomLeft.x * 200f, quad.bottomLeft.y * 200f)
            close()
        }
        canvas.drawPath(path, Paint().apply { color = Color.WHITE })

        val warped = PerspectiveTransformer.warpPerspective(source, quad, maxOutputDimension = 200)
        source.recycle()
        try {
            assertTrue(warped.width in 100..200)
            assertTrue(warped.height in 100..200)
            // Center of unwarped page must be crisp white
            val centerPixel = warped.getPixel(warped.width / 2, warped.height / 2)
            assertTrue(
                "Expected bright white document center, got rgb=(${Color.red(centerPixel)},${Color.green(centerPixel)},${Color.blue(centerPixel)})",
                Color.red(centerPixel) > 230
            )
        } finally {
            warped.recycle()
        }
    }

    @Test
    fun perspectiveTransformerRespectsMaxOutputDimensionAndRotation() {
        val (outW, outH) = PerspectiveTransformer.computeOutputDimensions(
            sourceWidth = 6000,
            sourceHeight = 8000,
            quad = DocumentQuad.FULL_FRAME,
            maxOutputDimension = 1200
        )
        assertEquals(900, outW)
        assertEquals(1200, outH)

        val rect = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        val rotated = PerspectiveTransformer.rotateBitmap(rect, 90)
        try {
            assertEquals(40, rotated.width)
            assertEquals(80, rotated.height)
        } finally {
            rect.recycle()
            rotated.recycle()
        }
    }
}
