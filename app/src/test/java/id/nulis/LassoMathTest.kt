package id.nulis

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class LassoMathTest {
    private val frame = Rect(100f, 200f, 300f, 400f)

    @Test
    fun pasteKeepsPlaceOnAnotherPageAndShiftsOnTheSamePage() {
        assertEquals(Offset.Zero, pasteShift(frame, 1000f, 1000f, samePage = false))
        assertEquals(Offset(60f, 60f), pasteShift(frame, 1000f, 1000f, samePage = true))
    }

    @Test
    fun pasteIsPulledInsideASmallerPageAndNeverLandsOnTheOriginal() {
        assertEquals(Offset(-50f, -100f), pasteShift(frame, 250f, 300f, samePage = false))
        // Lebih besar dari halaman: rata kiri-atas.
        assertEquals(Offset(-100f, -200f), pasteShift(frame, 50f, 50f, samePage = false))
        // Di pojok kanan bawah halaman asal: geser berlawanan.
        assertEquals(Offset(-60f, -60f), pasteShift(frame, 300f, 400f, samePage = true))
    }

    @Test
    fun resizeFollowsTheDiagonalAndStaysValid() {
        fun factor(drag: Offset, smallestBrush: Float = 5f) = resizeFactor(frame, drag, smallestBrush, 1000f, 1000f)
        assertEquals(1f, factor(Offset.Zero), 1e-4f)
        assertEquals(1.5f, factor(Offset(100f, 100f)), 1e-4f)
        assertEquals(0.5f, factor(Offset(-100f, -100f)), 1e-4f)
        // Brush terkecil tidak turun di bawah 1 satuan.
        assertEquals(0.2f, factor(Offset(-900f, -900f)), 1e-4f)
        assertEquals("sudah lebih tipis dari batas: tidak bisa diperkecil", 1f, factor(Offset(-900f, -900f), 0.5f), 1e-4f)
        // Tepi kanan bawah berhenti di tepi halaman: (1000 - 200) / 200.
        assertEquals(4f, factor(Offset(5000f, 5000f)), 1e-4f)
        assertEquals("sudah lewat tepi halaman: tidak diperbesar", 1f, resizeFactor(frame, Offset(100f, 100f), 5f, 250f, 1000f), 1e-4f)
    }
}
