package id.nulis

import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.InputToolType
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReloadRenderTest {
    /** Dulu potongan hasil hapus-sebagian tidak tergambar sama sekali setelah halaman dimuat ulang. */
    @Test
    fun partiallyErasedStrokesStillDrawAfterReload() {
        val renderer = CanvasStrokeRenderer.create(grainTextures)
        for (tool in listOf(Tool.PEN, Tool.PENCIL, Tool.CALLIGRAPHY, Tool.HIGHLIGHTER)) {
            val inputs = MutableStrokeInputBatch()
            for (i in 0..40) inputs.add(InputToolType.STYLUS, 20f + i * 8f, 50f, i * 5L, pressure = 0.7f)
            val brush = penBrush(ToolSettings.decode(null).copy(pen = tool)).copyWithColorIntArgb(Color.BLACK)
            val parts = partialErase(listOf(PageStroke(Stroke(brush, inputs))), Offset(180f, 0f), Offset(180f, 100f), 20f)
            // Dua kali simpan-muat: byte shape tidak boleh berubah dan gambarnya tetap ada.
            val saved = encodePage(parts)
            val back = decodePage(saved)
            assertTrue("$tool byte tetap", encodePage(back).contentEquals(saved))
            val shot = renderHardware(400, 100) { c ->
                c.drawColor(Color.WHITE)
                for (s in back) renderer.draw(c, s.stroke, android.graphics.Matrix())
            }
            fun inkAt(x: Int) = (0 until 100).any { Color.green(shot.getPixel(x, it)) < 235 }
            assertTrue("$tool sisa kiri", (40..140).any(::inkAt))
            assertTrue("$tool sisa kanan", (220..330).any(::inkAt))
            assertTrue("$tool bagian terhapus kosong", !inkAt(180))
        }
    }
}
