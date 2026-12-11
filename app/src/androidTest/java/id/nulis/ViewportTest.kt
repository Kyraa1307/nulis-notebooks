package id.nulis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.InputToolType
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class ViewportTest {
    private val a4 = PageLayout.A4

    private fun assertNear(expected: Offset, actual: Offset, tol: Float = 1e-2f) =
        assertTrue("$expected != $actual", abs(expected.x - actual.x) <= tol && abs(expected.y - actual.y) <= tol)

    /** Titik layar -> (halaman, koordinat halaman), seperti yang dilakukan editor untuk pena/penghapus. */
    private fun pagePoint(view: Viewport, screen: Offset, widthPx: Float, pages: Int): Pair<Int, Offset> {
        val world = view.toWorld(screen, view.scale(a4, widthPx))
        val i = a4.indexAt(world.y, pages)
        return i to a4.toPage(world, i)
    }

    @Test
    fun a4IsPortraitInTenthsOfMillimeterAndPitchFollowsGrainTile() {
        assertEquals(2100f, a4.width)
        assertEquals(2970f, a4.height)
        assertEquals(0f, a4.pitch % GRAIN_TILE)
        assertTrue(a4.gap > 0f)
    }

    @Test
    fun samePaperSpotGivesSamePageCoordinatesAtAnyZoomOrOrientation() {
        // Titik (500, 700) di halaman ke-3 (index 2).
        val target = Offset(500f, a4.top(2) + 700f)
        for ((width, zoom) in listOf(2032f to 1f, 3048f to 1f, 2032f to 3.7f, 3048f to 0.6f)) {
            val view = Viewport(zoom, x = 100f, y = a4.top(2) - 50f)
            val s = view.scale(a4, width)
            val screen = Offset((target.x - view.x) * s, (target.y - view.y) * s)
            val (page, local) = pagePoint(view, screen, width, pages = 5)
            assertEquals(2, page)
            assertNear(Offset(500f, 700f), local)
        }
    }

    @Test
    fun gapBelongsToPageAboveAndOutsideIsClampedToStack() {
        assertEquals(0, a4.indexAt(a4.height + 1f, 3))
        assertEquals(1, a4.indexAt(a4.pitch, 3))
        assertEquals(0, a4.indexAt(-500f, 3))
        assertEquals(2, a4.indexAt(a4.top(10), 3))
    }

    @Test
    fun pinchKeepsThePointBetweenFingersStill() {
        val width = 2032f
        val view = Viewport(1.5f, 200f, 900f)
        val center = Offset(800f, 600f)
        val before = view.toWorld(center, view.scale(a4, width))
        val zoomed = view.panZoom(center, center, 2f, a4, width)
        assertEquals(3f, zoomed.zoom)
        assertNear(before, zoomed.toWorld(center, zoomed.scale(a4, width)))
    }

    @Test
    fun zoomIsLimited() {
        assertEquals(5f, Viewport().panZoom(Offset.Zero, Offset.Zero, 100f, a4, 2032f).zoom)
        assertEquals(0.5f, Viewport().panZoom(Offset.Zero, Offset.Zero, 0.001f, a4, 2032f).zoom)
    }

    @Test
    fun pullingPastLastPageIsLimitedAndReported() {
        val (w, h) = 2032f to 2800f
        val far = Viewport(y = 1e6f)
        val held = far.clamped(a4, w, h, pages = 2, pulling = true)
        val pull = held.pull(a4, w, h, 2)
        assertTrue("tarikan $pull", pull >= ADD_PAGE_PULL && pull <= 0.5f + 1e-4f)

        val released = far.clamped(a4, w, h, pages = 2, pulling = false)
        assertEquals(0f, released.pull(a4, w, h, 2))
        // Halaman terakhir pas di bawah layar, tidak lewat.
        val s = released.scale(a4, w)
        assertEquals(2 * a4.pitch, released.y + h / s, 0.5f)
    }

    @Test
    fun narrowPageIsCenteredWideOneStaysInside() {
        val small = Viewport(zoom = 0.5f, x = 999f).clamped(a4, 2032f, 2800f, 1, false)
        assertEquals(-a4.width / 2, small.x, 0.5f) // layar selebar 2 halaman: halaman di tengah
        val big = Viewport(zoom = 2f, x = -300f).clamped(a4, 2032f, 2800f, 1, false)
        assertEquals(0f, big.x)
    }

    @Test
    fun drawnStrokeFollowsScrollAndZoom() {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..20) inputs.add(InputToolType.STYLUS, 100f + i * 5f, 200f, i * 4L)
        val strokes = listOf(PageStroke(Stroke(spikeBrushes(size = 20f)[0].second, inputs)))
        val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        // Halaman ke-2, digeser dan di-zoom: titik halaman (150, 200) harus jatuh di layar ((150 - 50) * 2, (200 - 50) * 2).
        val view = Viewport(x = 50f, y = a4.top(1) + 50f)
        drawPageStrokes(Canvas(bitmap), CanvasStrokeRenderer.create(), strokes, view, a4.top(1), s = 2f)

        assertTrue("goresan tidak ikut digeser", Color.alpha(bitmap.getPixel(200, 300)) > 0)
        assertEquals("goresan masih di koordinat halaman mentah", 0, Color.alpha(bitmap.getPixel(150, 200)))
    }

    @Test
    fun movedStrokeKeepsEverythingButY() {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..20) {
            inputs.add(InputToolType.STYLUS, 100f + i * 5f, a4.top(3) + 40f + i, i * 4L, pressure = 0.03f * i, tiltRadians = 0.2f)
        }
        val stroke = Stroke(spikeBrushes(size = 5f)[1].second, inputs)
        val moved = stroke.movedUp(a4.top(3))

        assertEquals(stroke.brush, moved.brush)
        assertEquals(inputs.size, moved.inputs.size)
        for (i in 0 until inputs.size) {
            val (p, q) = stroke.inputs.get(i) to moved.inputs.get(i)
            assertEquals(p.x, q.x)
            assertEquals(p.y - a4.top(3), q.y, 1e-3f)
            assertEquals(p.pressure, q.pressure)
            assertEquals(p.elapsedTimeMillis, q.elapsedTimeMillis)
        }
        val (b1, b2) = stroke.shape.computeBoundingBox()!! to moved.shape.computeBoundingBox()!!
        assertEquals(b1.yMin - a4.top(3), b2.yMin, 0.05f)
        assertEquals(b1.xMax, b2.xMax, 0.05f)
    }
}
