package id.nulis

import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class PageStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // In-memory: database asli aplikasi (dan notebook user) tidak pernah disentuh.
    private val db = Room.inMemoryDatabaseBuilder(context, NulisDb::class.java).build()
    private val dao = db.dao()
    private val store = PageStore(dao)

    @After
    fun close() = db.close()

    private fun page() = runBlocking {
        val id = dao.createNotebook(
            Notebook(name = "t", cover = "0", pageType = PageType.RULED, spacingMm = 7f, paperColor = PaperColor.WHITE, updatedAt = 1),
        )
        dao.pages(id).single().id
    }

    private fun strokes(n: Int) = List(n) { k ->
        val inputs = MutableStrokeInputBatch()
        for (i in 0..10) inputs.add(InputToolType.STYLUS, 50f + i * 10f, 100f + k * 30f, i * 4L, pressure = 0.5f)
        PageStroke(Stroke(spikeBrushes(size = 5f)[k % 3].second, inputs))
    }

    @Test
    fun loadRightAfterManyQuickSavesReturnsTheLastOne() = runBlocking {
        val id = page()
        val versions = (1..30).map { strokes(it) }
        for (v in versions) store.save(id, v)

        // Tanpa menunggu: muat harus menunggu antrean dan tidak membaca blob basi.
        assertEquals(30, store.load(id)!!.size)
        assertArrayEquals(encodePage(versions.last()), dao.strokes(id))
    }

    @Test
    fun loadedStrokesAreWhatWasSaved() = runBlocking {
        val id = page()
        val saved = strokes(3)
        store.save(id, saved)
        val back = store.load(id)!!
        assertEquals(saved.map { it.stroke.brush }, back.map { it.stroke.brush })
        assertEquals(saved.map { it.stroke.inputs.size }, back.map { it.stroke.inputs.size })
    }

    @Test
    fun savesToDifferentPagesAllLand() = runBlocking {
        val first = page()
        val notebookId = dao.notebooks(null, byName = false).first().single().id
        val second = dao.addPage(notebookId, now = 2)
        store.save(first, strokes(2))
        store.save(second, strokes(5))
        store.flush()
        assertEquals(2, decodePage(dao.strokes(first)!!).size)
        assertEquals(5, decodePage(dao.strokes(second)!!).size)
    }

    @Test
    fun corruptPageIsReportedAndLeftAsIs() = runBlocking {
        val id = page()
        val junk = byteArrayOf(1, 2, 3, 4, 5)
        dao.savePage(id, junk, now = 1)
        try {
            store.load(id)
            fail("blob rusak diterima")
        } catch (_: IOException) {
        }
        assertArrayEquals(junk, dao.strokes(id))
    }

    @Test
    fun deletingPagesRenumbersAndNeverMovesContent() = runBlocking {
        val first = page()
        val nb = dao.notebooks(null, byName = false).first().single().id
        val second = dao.addPage(nb, now = 2)
        val third = dao.addPage(nb, now = 3)
        val fourth = dao.addPage(nb, now = 4)
        // Simpanan masih di antrean saat hapus dipanggil.
        listOf(first, second, third, fourth).forEachIndexed { i, id -> store.save(id, strokes(i + 1)) }

        assertEquals(true, store.delete(nb, setOf(first, third)))
        store.save(first, strokes(9)) // simpanan telat ke halaman yang sudah tidak ada
        store.flush()

        assertEquals(listOf(PageRef(second, 0), PageRef(fourth, 1)), dao.pages(nb))
        assertEquals(2, store.load(second)!!.size)
        assertEquals(4, store.load(fourth)!!.size)
        assertNull(dao.strokes(first))
        assertNull(dao.strokes(third))
        // id tidak dipakai ulang, urutan berlanjut.
        val added = dao.addPage(nb, now = 5)
        assertEquals(true, added > fourth)
        assertEquals(listOf(0, 1, 2), dao.pages(nb).map { it.idx })
    }

    @Test
    fun coverAndLastContentPageCannotBeDeleted() = runBlocking {
        val only = page()
        val nb = dao.notebooks(null, byName = false).first().single().id
        val cover = dao.coverPage(nb)!!
        assertEquals(false, store.delete(nb, setOf(only)))
        val second = dao.addPage(nb, now = 2)
        assertEquals(false, store.delete(nb, setOf(only, second)))
        store.delete(nb, setOf(cover, second))
        assertEquals(cover, dao.coverPage(nb))
        assertEquals(listOf(PageRef(only, 0)), dao.pages(nb))
    }

    @Test
    fun bookmarkIsStoredPerPage() = runBlocking {
        val first = page()
        val nb = dao.notebooks(null, byName = false).first().single().id
        val second = dao.addPage(nb, now = 2)
        dao.setBookmark(second, true)
        assertEquals(listOf(PageRef(first, 0), PageRef(second, 1, bookmarked = true)), dao.pages(nb))
        dao.setBookmark(second, false)
        assertEquals(false, dao.pages(nb)[1].bookmarked)
    }

    @Test
    fun missingPageIsNull() = runBlocking {
        assertNull(store.load(999))
    }
}
