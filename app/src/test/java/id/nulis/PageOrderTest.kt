package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Test

class PageOrderTest {
    private val ids = listOf(10L, 11L, 12L)

    @Test
    fun movesFirstToLastAndLastToFirst() {
        assertEquals(listOf(11L, 12L, 10L), placed(ids, 10, 2))
        assertEquals(listOf(12L, 10L, 11L), placed(ids, 12, 0))
    }

    @Test
    fun insertsNewPageInTheMiddleAndClampsOutOfRange() {
        assertEquals(listOf(10L, 99L, 11L, 12L), placed(ids, 99, 1))
        assertEquals(listOf(11L, 12L, 10L), placed(ids, 10, 50))
    }
}
