package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParseSpacingTest {
    @Test
    fun acceptsValuesFrom3To20() {
        assertEquals(3f, parseSpacing("3"))
        assertEquals(20f, parseSpacing("20"))
        assertEquals(7f, parseSpacing("7"))
    }

    @Test
    fun rejectsValuesOutsideTheRange() {
        assertNull(parseSpacing("2.9"))
        assertNull(parseSpacing("20.1"))
    }

    @Test
    fun acceptsCommaDecimalAndSurroundingSpaces() {
        assertEquals(7.5f, parseSpacing("7,5"))
        assertEquals(7f, parseSpacing("  7  "))
    }

    @Test
    fun rejectsNonNumbers() {
        assertNull(parseSpacing(""))
        assertNull(parseSpacing("abc"))
        assertNull(parseSpacing("NaN"))
    }
}