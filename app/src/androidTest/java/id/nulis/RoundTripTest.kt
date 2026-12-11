package id.nulis

import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoundTripTest {
    @Test
    fun encodeDecodeLosesOnlySubPixelAndIsStableOnResaveForEverySpikeBrush() {
        for ((name, brush) in spikeBrushes(size = 12f)) {
            val inputs = MutableStrokeInputBatch()
            for (i in 0 until 50) {
                // Tekanan dan kemiringan bervariasi supaya semua kanal ikut dicek.
                inputs.add(
                    type = InputToolType.STYLUS,
                    x = 100f + i * 7.3f,
                    y = 200f + i * i * 0.37f,
                    elapsedTimeMillis = i * 4L,
                    pressure = 0.01f + 0.019f * i,
                    tiltRadians = 0.4f + 0.01f * i,
                    orientationRadians = 0.02f * i,
                )
            }
            assertEquals("brush $name", null, roundTripProblem(PageStroke(Stroke(brush, inputs))))
        }
    }
}
