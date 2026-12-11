package id.nulis

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.brush.StockBrushes
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import kotlin.math.abs
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class PageCodecTest {
    private fun line(brushIndex: Int, y: Float): Stroke {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..40) inputs.add(
            type = InputToolType.STYLUS, x = 100f + i * 9.1f, y = y + i * 0.7f, elapsedTimeMillis = i * 4L,
            pressure = 0.05f + 0.02f * i, tiltRadians = 0.3f,
        )
        return Stroke(spikeBrushes(size = 6f)[brushIndex].second, inputs)
    }

    /** Pena, pensil, kaligrafi utuh + dua potongan hasil hapus-sebagian pada garis pena keempat. */
    private fun samplePage(): List<PageStroke> {
        val whole = listOf(line(0, 100f), line(1, 300f), line(2, 500f)).map { PageStroke(it) }
        return partialErase(whole + PageStroke(line(0, 700f)), Offset(280f, 650f), Offset(280f, 800f), radius = 10f)
    }

    private fun box(s: Stroke) = s.shape.computeBoundingBox()!!

    @Test
    fun loadedPageKeepsBrushPointsAndCutShapes() {
        val page = samplePage()
        assertEquals("3 utuh + 2 potongan", 5, page.size)
        val back = decodePage(encodePage(page))

        assertEquals(page.size, back.size)
        for ((a, b) in page.zip(back)) {
            assertEquals(a.stroke.brush.family, b.stroke.brush.family)
            assertEquals(a.stroke.brush.colorLong, b.stroke.brush.colorLong)
            assertEquals(a.stroke.brush.size, b.stroke.brush.size, 0f)
            assertEquals(a.stroke.brush.epsilon, b.stroke.brush.epsilon, 0f)
            assertEquals(a.stroke.inputs.size, b.stroke.inputs.size)
            assertEquals("hanya potongan yang membawa shape", a.shapeBytes != null, b.shapeBytes != null)
            val (ba, bb) = box(a.stroke) to box(b.stroke)
            val d = maxOf(abs(ba.xMin - bb.xMin), abs(ba.yMin - bb.yMin), abs(ba.xMax - bb.xMax), abs(ba.yMax - bb.yMax))
            assertTrue("bentuk bergeser ${d}px: $ba -> $bb", d <= 1f)
        }
    }

    @Test
    fun saveAfterLoadIsByteIdenticalOverManyCycles() {
        val first = encodePage(samplePage())
        var bytes = first
        repeat(20) { bytes = encodePage(decodePage(bytes)) }
        assertArrayEquals(first, bytes)
    }

    @Test
    fun emptyPageRoundTrips() {
        assertEquals(emptyList<PageStroke>(), decodePage(encodePage(emptyList())))
    }

    @Test
    fun corruptDataIsRejectedWithoutCrash() {
        val good = encodePage(samplePage())
        assertRejected(ByteArray(0))
        assertRejected("bukan halaman".toByteArray())
        assertRejected(good.copyOf().also { it[4] = 99 }) // versi tidak dikenal
        for (n in 0 until good.size) assertRejected(good.copyOf(n)) // terpotong di setiap panjang
        assertRejected(good + 0) // sisa byte di akhir
        // Byte acak diubah: boleh ditolak atau terbaca, tapi tidak boleh crash.
        val rnd = Random(3)
        repeat(300) {
            val bad = good.copyOf()
            bad[rnd.nextInt(bad.size)] = rnd.nextInt(256).toByte()
            try { decodePage(bad) } catch (_: IOException) { }
        }
    }

    private fun assertRejected(bytes: ByteArray) {
        try {
            decodePage(bytes)
            fail("diterima padahal rusak: ${bytes.size} byte")
        } catch (_: IOException) {
        }
    }

    @Test
    fun strokesFromTheRemovedMarkerPenStillLoadAndSave() {
        val brush = Brush.createWithColorIntArgb(StockBrushes.marker(), 0xFF111111.toInt(), 5f, 0.1f)
        val back = decodePage(encodePage(listOf(PageStroke(Stroke(brush, line(0, 100f).inputs))))).single()
        assertEquals(StockBrushes.marker(), back.stroke.brush.family)
        assertEquals(1, decodePage(encodePage(listOf(back))).size)
    }

    @Test
    fun cutPieceIsNotRegrownFromItsPoints() {
        val piece = samplePage().last { it.shapeBytes != null }
        val back = decodePage(encodePage(listOf(piece))).single()
        assertNull("utuh tidak perlu shape", decodePage(encodePage(listOf(PageStroke(line(0, 1f))))).single().shapeBytes)
        // Potongan jauh lebih pendek dari garis aslinya (100..464): kalau dibangun ulang dari titik, lebarnya kembali penuh.
        assertTrue(box(back.stroke).width < 300f)
    }
}
