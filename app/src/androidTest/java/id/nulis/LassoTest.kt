package id.nulis

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LassoTest {
    private fun line(y: Float): PageStroke {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..20) inputs.add(type = InputToolType.STYLUS, x = 100f + i * 10f, y = y, elapsedTimeMillis = i * 5L, pressure = 0.5f)
        return PageStroke(Stroke(spikeBrushes(size = 6f)[0].second, inputs))
    }

    /** Dua potongan hasil hapus-sebagian, sudah lewat simpan-muat. */
    private fun pieces() = decodePage(encodePage(partialErase(listOf(line(100f)), Offset(200f, 50f), Offset(200f, 150f), 8f)))

    private fun assertMoved(before: PageStroke, after: PageStroke, dx: Float, dy: Float) {
        val a = before.bounds()!!
        val b = after.bounds()!!
        assertEquals(a.left + dx, b.left, 1f)
        assertEquals(a.top + dy, b.top, 1f)
        assertEquals(a.right + dx, b.right, 1f)
        assertEquals(a.bottom + dy, b.bottom, 1f)
    }

    @Test
    fun movedWholeStrokeAndCutPiecesSurviveSaveLoadWithoutDrift() {
        val before = pieces() + line(400f)
        val moved = before.map { it.moved(50f, 30f).moved(-10f, 5f) }
        val bytes = encodePage(moved)
        var again = bytes
        repeat(20) { again = encodePage(decodePage(again)) }
        assertArrayEquals(bytes, again)
        for ((a, b) in before.zip(decodePage(bytes))) {
            assertMoved(a, b, 40f, 35f)
            assertArrayEquals("shape tersimpan tidak disentuh", a.shapeBytes, b.shapeBytes)
        }
    }

    @Test
    fun pastedCopiesSurviveSaveLoadAndLeaveTheOriginalsAlone() {
        val originals = pieces() + line(400f)
        val before = encodePage(originals)
        val by = pasteShift(Selection(1, originals.toSet()).frame, 2100f, 2970f, samePage = true)
        val back = decodePage(encodePage(originals + originals.map { it.moved(by.x, by.y) }))
        assertEquals(originals.size * 2, back.size)
        for ((a, b) in originals.zip(back.takeLast(originals.size))) assertMoved(a, b, by.x, by.y)
        assertArrayEquals(before, encodePage(originals))
    }

    @Test
    fun scaledStrokeGrowsFromTheAnchorWithItsThicknessAndSurvivesSaveLoad() {
        val before = line(400f)
        val anchor = before.bounds()!!.topLeft
        val after = decodePage(encodePage(listOf(before.scaledBy(2f, anchor)))).single()
        assertEquals(before.stroke.brush.size * 2, after.stroke.brush.size, 1e-4f)
        assertEquals(before.stroke.inputs.size, after.stroke.inputs.size)
        val a = before.bounds()!!
        val b = after.bounds()!!
        assertEquals(a.left, b.left, 2f)
        assertEquals(a.top, b.top, 2f)
        assertEquals(a.width * 2, b.width, 3f)
        assertEquals(a.height * 2, b.height, 3f)
    }

    @Test
    fun recoloredCutPieceKeepsItsCutShapeAndAlpha() {
        val piece = pieces().first().moved(20f, 0f)
        val red = piece.recolored(0xFFC62828.toInt())
        val back = decodePage(encodePage(listOf(red))).single()
        assertEquals(0xFFC62828.toInt(), back.stroke.brush.colorIntArgb)
        assertMoved(piece, back, 0f, 0f)
    }

    @Test
    fun eraserAndLassoFollowAMovedPiece() {
        val moved = pieces().map { it.moved(0f, 300f) }
        assertTrue("tempat lama sudah kosong", partialErase(moved, Offset(150f, 50f), Offset(150f, 150f), 8f) === moved)
        assertTrue(moved.none { it.hitBy(Offset(150f, 50f), Offset(150f, 150f), 8f) })
        assertEquals(1, moved.count { it.hitBy(Offset(150f, 350f), Offset(150f, 450f), 8f) })
        assertEquals("potongan tetap terpotong", 3, partialErase(moved, Offset(150f, 350f), Offset(150f, 450f), 8f).size)
        val around = listOf(Offset(50f, 350f), Offset(350f, 350f), Offset(350f, 450f), Offset(50f, 450f))
        assertEquals(moved, lassoHit(moved, around))
        assertEquals(emptyList<PageStroke>(), lassoHit(moved, around.map { it - Offset(0f, 300f) }))
    }
}
