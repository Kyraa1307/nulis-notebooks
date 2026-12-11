package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DropTest {
    @Test
    fun onFolderMovesAndOnBookGroups() {
        assertEquals(Drop.Move(3), dropAction(1, "f3", inFolder = false))
        assertEquals(Drop.Group(2), dropAction(1, "n2", inFolder = false))
    }

    @Test
    fun elsewhereOrOnItselfDoesNothing() {
        assertNull(dropAction(1, null, inFolder = false))
        assertNull(dropAction(1, "n1", inFolder = false))
        assertNull(dropAction(1, DROP_ROOT, inFolder = false))
    }

    @Test
    fun sectionHeadingIsNotATarget() {
        assertNull(dropAction(1, HEADING_FOLDERS, inFolder = false))
        assertNull(dropAction(1, HEADING_NOTEBOOKS, inFolder = false))
    }

    @Test
    fun tappingActiveSortChipFlipsDirectionAndOtherChipStartsAtItsDefault() {
        val newest = Sort()
        assertEquals("↓", newest.arrow)
        assertEquals(listOf(3, 2, 1), newest.apply(listOf(3, 2, 1))) // urutan DAO apa adanya
        val oldest = newest.tap(byName = false)
        assertEquals("↑", oldest.arrow)
        assertEquals(listOf(1, 2, 3), oldest.apply(listOf(3, 2, 1)))
        assertEquals(newest, oldest.tap(byName = false))
        val az = oldest.tap(byName = true)
        assertEquals(Sort(byName = true), az)
        assertEquals("↑", az.arrow)
        assertEquals("↓", az.tap(byName = true).arrow)
    }

    @Test
    fun insideFolderOnlyTheRootAreaActs() {
        assertNull(dropAction(1, "n2", inFolder = true))
        assertEquals(Drop.Move(null), dropAction(1, DROP_ROOT, inFolder = true))
    }
}
