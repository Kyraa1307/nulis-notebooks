package id.nulis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.ink.brush.InputToolType
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorToolsTest {
    private fun stroke(tools: ToolSettings): Stroke {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..20) inputs.add(InputToolType.STYLUS, 40f + i * 5f, 50f, i * 4L, pressure = 0.5f)
        return Stroke(penBrush(tools), inputs)
    }

    /** Semua jenis pena, termasuk stabilo dan tebal tetap, tersimpan dan terbaca utuh. */
    @Test
    fun everyPenKindSurvivesSaveAndLoad() {
        for (pen in Tool.entries - Tool.ERASER) {
            val s = PageStroke(stroke(ToolSettings(pen = pen, pencilOpacity = 0.5f)))
            assertNull(pen.name, roundTripProblem(s))
        }
    }

    @Test
    fun blackInkIsDrawnLightOnDarkPaperWithoutChangingTheStroke() {
        val tools = ToolSettings().update(Tool.PEN) { it.copy(selected = 2).withSize(20f) }
        val strokes = listOf(PageStroke(stroke(tools)))
        for (dark in listOf(false, true)) {
            val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
            drawPageStrokes(Canvas(bitmap), CanvasStrokeRenderer.create(grainTextures), strokes, Viewport(), 0f, 1f, dark)
            val pixel = bitmap.getPixel(90, 50)
            assertTrue("tidak tergambar", Color.alpha(pixel) > 0)
            assertEquals("gelap=$dark warna=${Integer.toHexString(pixel)}", dark, Color.red(pixel) > 128)
        }
        assertEquals(0xFF111111.toInt(), strokes[0].stroke.brush.colorIntArgb)
    }
}
