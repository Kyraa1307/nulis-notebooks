package id.nulis

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EraserTest {
    private fun horizontalLine(y: Float): Stroke {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..20) inputs.add(type = InputToolType.STYLUS, x = 100f + i * 10f, y = y, elapsedTimeMillis = i * 5L, pressure = 0.5f)
        return Stroke(spikeBrushes(size = 6f)[0].second, inputs)
    }

    @Test
    fun eraserPathHitsOnlyStrokesItCrosses() {
        val top = horizontalLine(100f)
        val bottom = horizontalLine(400f)
        // Gosok vertikal melewati garis atas saja.
        val hit = strokesHitBy(listOf(top, bottom), Offset(200f, 50f), Offset(200f, 150f), radius = 8f)
        assertEquals(listOf(top), hit)
    }

    @Test
    fun partialEraseCutsOnlyTheRubbedPartAndPiecesSurviveRoundTrip() {
        val top = PageStroke(horizontalLine(100f)) // x 100..300
        val bottom = PageStroke(horizontalLine(400f))
        val after = partialErase(listOf(top, bottom), Offset(200f, 50f), Offset(200f, 150f), radius = 8f)

        assertTrue("garis bawah tidak tersentuh", after.contains(bottom))
        val pieces = after - bottom
        assertEquals(2, pieces.size)
        val boxes = pieces.map { it.stroke.shape.computeBoundingBox()!! }.sortedBy { it.xMin }
        assertTrue("potongan kiri berhenti sebelum gosokan: ${boxes[0]}", boxes[0].xMax < 200f - 8f + 1f)
        assertTrue("potongan kanan mulai sesudah gosokan: ${boxes[1]}", boxes[1].xMin > 200f + 8f - 1f)
        for (p in pieces) assertEquals(null, roundTripProblem(p))
    }

    @Test
    fun eraserTapNearButNotOnStrokeHitsNothing() {
        val line = horizontalLine(100f)
        assertEquals(emptyList<Stroke>(), strokesHitBy(listOf(line), Offset(200f, 160f), Offset(200f, 160f), radius = 8f))
    }
}
