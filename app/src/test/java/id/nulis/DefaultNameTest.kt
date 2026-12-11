package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultNameTest {
    @Test
    fun numbersUntitledNotebooks() {
        assertEquals("My Notebook 1", defaultName(emptyList()))
        assertEquals("My Notebook 1", defaultName(listOf("Fisika", "My Notebook lama")))
        assertEquals("My Notebook 4", defaultName(listOf("My Notebook 1", "My Notebook 3")))
    }
}
