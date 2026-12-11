package id.nulis

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabsTest {
    @Test
    fun openingAddsOnceAndActivates() {
        val t = Tabs().open(1).open(2).open(1)
        assertEquals(listOf(1L, 2L), t.open)
        assertEquals(1L, t.active)
    }

    @Test
    fun closingActiveTabMovesToRightNeighbourThenLeftThenHome() {
        val t = Tabs(listOf(1, 2, 3), active = 2)
        assertEquals(Tabs(listOf(1, 3), active = 3), t.close(2))
        assertEquals(Tabs(listOf(1, 2), active = 2), Tabs(listOf(1, 2, 3), active = 3).close(3))
        assertEquals(Tabs(emptyList(), active = null), Tabs(listOf(1), active = 1).close(1))
    }

    @Test
    fun closingInactiveOrUnknownTabKeepsActive() {
        assertEquals(Tabs(listOf(2, 3), active = 3), Tabs(listOf(1, 2, 3), active = 3).close(1))
        assertEquals(Tabs(emptyList(), active = null), Tabs().close(5))
        assertEquals(Tabs(listOf(1), active = null), Tabs(listOf(1), active = null).close(9))
    }

    @Test
    fun keepOnlyClosesTabsOfNotebooksNoLongerVisible() {
        val t = Tabs(listOf(1, 2, 3), active = 2).keepOnly(setOf(1, 3))
        assertEquals(Tabs(listOf(1, 3), active = 3), t)
        assertEquals(t, t.keepOnly(setOf(1, 3, 4)))
    }

    /** MainActivity memakai search("") sebagai daftar semua notebook yang tampil; tab lain ditutup. */
    @Test
    fun emptySearchListsEveryVisibleNotebookForTabCleanup() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, NulisDb::class.java).build()
        try {
            val dao = db.dao()
            val folder = dao.insert(Folder(name = "F", updatedAt = 1))
            fun nb(folderId: Long?) = Notebook(
                name = "x", cover = "0", pageType = PageType.RULED, spacingMm = 7f,
                paperColor = PaperColor.WHITE, updatedAt = 1, folderId = folderId,
            )
            val root = dao.createNotebook(nb(null))
            val inFolder = dao.createNotebook(nb(folder))
            val trashed = dao.createNotebook(nb(null))
            dao.trashNotebooks(listOf(trashed), 2)
            assertEquals(setOf(root, inFolder), dao.search("", false).first().map { it.id }.toSet())
            dao.trashFolders(listOf(folder), 3)
            assertEquals(setOf(root), dao.search("", false).first().map { it.id }.toSet())
        } finally {
            db.close()
        }
    }

    @Test
    fun savedFormRoundTripsAndSurvivesGarbage() {
        for (t in listOf(Tabs(), Tabs(listOf(4, 7), active = 7), Tabs(listOf(4, 7), active = null))) {
            assertEquals(t, Tabs.decode(t.encode()))
        }
        assertEquals(Tabs(), Tabs.decode(null))
        assertEquals(Tabs(listOf(5), active = null), Tabs.decode("5,x,5|9"))
    }
}
