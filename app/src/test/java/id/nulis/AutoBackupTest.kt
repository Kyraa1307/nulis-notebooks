package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {
    private val day = 24 * 60 * 60 * 1000L
    private fun auto(dayOfMonth: Int) = "Nulis-otomatis-2026-01-%02d-0900.zip".format(dayOfMonth)

    @Test
    fun dueAfter24HoursOrWhenTheClockMovedBack() {
        val now = 100 * day
        assertTrue(isBackupDue(now, 0))
        assertTrue(isBackupDue(now, now - day))
        assertFalse(isBackupDue(now, now - day + 1))
        assertFalse(isBackupDue(now, now))
        assertTrue(isBackupDue(now, now + 1))
    }

    @Test
    fun keepsSevenNewestAndRemovesUnfinished() {
        val unfinished = "Nulis-otomatis-2026-01-20-0900-proses.zip"
        val renamed = "Nulis-otomatis-2026-01-21-0900-proses (1).zip"
        val names = (1..9).map(::auto).shuffled() + unfinished + renamed
        assertEquals(setOf(auto(1), auto(2), unfinished, renamed), oldBackups(names, auto(9)).toSet())
        assertEquals(emptyList<String>(), oldBackups((1..7).map(::auto), auto(7)))
    }

    @Test
    fun neverRemovesFilesItDidNotName() {
        val others = listOf(
            "Nulis-cadangan-2020-01-01-0900.zip", "foto.jpg", "nulis-otomatis-2020-01-01-0900.zip",
            "Salinan Nulis-otomatis-2020-01-01-0900.zip", "Nulis-otomatis-penting.zip", "Nulis-otomatis-2020-01-01-0900.zip.bak",
        )
        assertEquals(listOf(auto(1)), oldBackups((1..8).map(::auto) + others, auto(8)))
    }

    @Test
    fun neverRemovesTheBackupJustWritten() {
        // Jam perangkat mundur: cadangan baru bernama paling tua.
        assertEquals(listOf(auto(2)), oldBackups((1..8).map(::auto), auto(1)))
    }
}
