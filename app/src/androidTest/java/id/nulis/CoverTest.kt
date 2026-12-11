package id.nulis

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CoverTest {
    @Test
    fun oldCoverKeysKeepTheirDesigns() {
        val old = listOf(
            "Biru bergaris", "Merah berpita", "Hijau bertitik", "Kuning kotak",
            "Ungu bergelombang", "Hitam polos berlabel", "Toska diagonal", "Merah muda bulat",
        )
        assertEquals(old, (0..7).map { coverName(it) })
    }

    @Test
    fun everyCoverIsInExactlyOneCategory() {
        assertTrue(coverCount >= 30)
        assertEquals((0 until coverCount).toList(), coverCategories.flatMap { it.second }.sorted())
        assertTrue(coverCategories.all { it.second.isNotEmpty() })
    }
}
