package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfLayoutTest {
    // Halaman 0 tinggi, 1 pendek, 2 = tinggi bawaan (halaman kosong tambahan).
    private val layout = PageLayout(2100f, 2970f, listOf(4000f, 1000f, null))

    @Test
    fun pagesStackByTheirOwnHeightOnGrainBoundaries() {
        for (i in 0..2) {
            val next = layout.top(i + 1)
            assertTrue(next - layout.top(i) >= layout.height(i) + 60f)
            assertEquals(0f, next % GRAIN_TILE, 0f)
        }
        assertEquals(1000f, layout.height(1), 0f)
        assertEquals(2970f, layout.height(2), 0f)
        assertEquals(layout.pitch, layout.top(3) - layout.top(2), 0f)
    }

    @Test
    fun indexAtFollowsVariableTops() {
        for (i in 0..2) {
            assertEquals(i, layout.indexAt(layout.top(i), 3))
            assertEquals(i, layout.indexAt(layout.top(i + 1) - 1f, 3))
        }
        assertEquals(0, layout.indexAt(-500f, 3))
        assertEquals(2, layout.indexAt(1e9f, 3))
    }

    @Test
    fun uniformLayoutIsUnchanged() {
        val a4 = PageLayout.A4
        assertEquals(7 * a4.pitch, a4.top(7), 0f)
        assertEquals(7, a4.indexAt(7.5f * a4.pitch, 20))
    }

    @Test
    fun bitmapWidthIsBucketedAndCapped() {
        assertEquals(1024, pdfWidth(600f, 1.4f))
        assertEquals(1024, pdfWidth(1024f, 1.4f))
        for (ratio in listOf(0.05f, 0.5f, 1.4f, 20f)) {
            val w = pdfWidth(20000f, ratio)
            assertTrue(w >= 1 && w <= 4096 && w * ratio <= 4097f && w * w * ratio <= 8_100_000f)
        }
    }
}
