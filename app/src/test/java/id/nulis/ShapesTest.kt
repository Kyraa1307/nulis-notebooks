package id.nulis

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class ShapesTest {
    private val rnd = Random(7)
    private fun jitter(p: Offset, j: Float = 4f) = p + Offset(rnd.nextFloat() * 2 * j - j, rnd.nextFloat() * 2 * j - j)

    /** Titik goyang sepanjang sudut-sudut, seperti gambar tangan. */
    private fun draw(vararg xy: Int) = path(xy.toList().chunked(2).map { Offset(it[0].toFloat(), it[1].toFloat()) })

    private fun path(corners: List<Offset>) =
        corners.zipWithNext().flatMap { (a, b) -> (0 until 30).map { jitter(a + (b - a) * (it / 30f)) } } + jitter(corners.last())

    private fun oval(rx: Float, ry: Float, tilt: Float = 0f, sweep: Float = 1f) = (0..120).map {
        val t = (it / 120f * sweep * 2 * PI).toFloat()
        val x = rx * cos(t)
        val y = ry * sin(t)
        jitter(Offset(500 + x * cos(tilt) - y * sin(tilt), 500 + x * sin(tilt) + y * cos(tilt)))
    }

    private fun assertNear(corners: List<Offset>, got: List<Offset>) {
        for (c in corners) assertTrue("sudut $c tidak ada di $got", got.any { (it - c).getDistance() < 25f })
    }

    @Test
    fun straightishStrokeBecomesALineBetweenItsEnds() {
        val got = recognizeShape(draw(100, 100, 600, 300))!!
        assertEquals(2, got.size)
        assertNear(listOf(Offset(100f, 100f), Offset(600f, 300f)), got)
    }

    @Test
    fun triangleKeepsItsThreeCorners() {
        val c = listOf(Offset(300f, 100f), Offset(520f, 450f), Offset(80f, 440f))
        val got = recognizeShape(path(c + c[0]))!!
        assertEquals(4, got.size)
        assertEquals(got.first(), got.last())
        assertNear(c, got)
    }

    @Test
    fun rectangleUprightAndTilted() {
        val upright = listOf(Offset(100f, 100f), Offset(500f, 100f), Offset(500f, 350f), Offset(100f, 350f))
        val tilted = listOf(Offset(200f, 100f), Offset(546f, 300f), Offset(446f, 473f), Offset(100f, 273f))
        for (c in listOf(upright, tilted)) {
            val got = recognizeShape(path(c + c[0]))!!
            assertEquals(5, got.size)
            assertNear(c, got)
        }
    }

    @Test
    fun circleAndTiltedEllipseBecomeEllipses() {
        for (points in listOf(oval(200f, 200f), oval(250f, 120f), oval(250f, 120f, tilt = 0.6f))) {
            val got = recognizeShape(points)!!
            assertTrue("bukan elips: ${got.size} titik", got.size > 20)
            for (p in points) assertTrue(got.minOf { (it - p).getDistance() } < 40f)
        }
    }

    @Test
    fun unsureShapesStayAsDrawn() {
        assertNull("sudut siku terbuka", recognizeShape(draw(100, 100, 100, 400, 400, 400)))
        assertNull("zigzag", recognizeShape(draw(0, 0, 100, 200, 200, 0, 300, 200, 400, 0)))
        assertNull("setengah lingkaran", recognizeShape(oval(200f, 200f, sweep = 0.5f)))
        assertNull(
            "bintang",
            recognizeShape((0..5).map { val t = (it * 4 * PI / 5).toFloat(); Offset(500 + 200 * sin(t), 500 - 200 * cos(t)) }.let(::path)),
        )
        assertNull("bolak-balik", recognizeShape(draw(0, 0, 400, 5, 0, 10)))
        assertNull("titik", recognizeShape(listOf(Offset(1f, 1f), Offset(2f, 1f))))
        assertNull(recognizeShape(emptyList()))
    }

    @Test
    fun holdMeansStillAtTheEndForLongEnough() {
        val moving = (0..20).map { Offset(it * 20f, 0f) }
        val times = LongArray(21) { it * 10L }
        assertFalse(heldStill(moving, times, slop = 10f))
        // Diam sesudahnya: satu event angkat 600 ms kemudian di tempat yang hampir sama.
        assertTrue(heldStill(moving + Offset(403f, 2f), times + 800L, slop = 10f))
        assertFalse("baru 300 ms", heldStill(moving + Offset(403f, 2f), times + 500L, slop = 10f))
        // Event terakhir jauh dari sebelumnya: bukan diam.
        assertFalse(heldStill(moving + Offset(480f, 0f), times + 900L, slop = 10f))
    }

    @Test
    fun lassoSelectsByMajorityOfOutlinePoints() {
        val square = listOf(Offset(0f, 0f), Offset(100f, 0f), Offset(100f, 100f), Offset(0f, 100f))
        assertTrue(mostlyInside(listOf(Offset(10f, 10f), Offset(50f, 50f), Offset(150f, 50f)), square))
        assertFalse(mostlyInside(listOf(Offset(10f, 10f), Offset(150f, 10f), Offset(150f, 50f)), square))
        assertFalse(mostlyInside(emptyList(), square))
        assertFalse("garis bukan lingkaran", mostlyInside(listOf(Offset(10f, 10f)), square.take(2)))
    }
}
