package id.nulis

import org.junit.Assert.assertFalse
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class NulisDbTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // In-memory: database asli aplikasi tidak pernah disentuh.
    private val db = Room.inMemoryDatabaseBuilder(context, NulisDb::class.java).build()
    private val dao = db.dao()

    @After
    fun close() = db.close()

    private fun notebook(name: String, updatedAt: Long = 1) = Notebook(
        name = name, cover = "0", pageType = PageType.GRID, spacingMm = 7.5f,
        paperColor = PaperColor.YELLOW, updatedAt = updatedAt,
    )

    @Test
    fun changeCoverDeletesOldPhotoButNeverReplacesPdf() = runBlocking {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val photo = saveCover(dir, "x".byteInputStream())
        val id = dao.createNotebook(notebook("A").copy(cover = photo))
        changeCover(dao, dir, id, "2")
        assertEquals("2", dao.notebook(id)!!.cover)
        assertFalse(File(dir, photo).exists())

        val pdf = dao.createNotebook(notebook("B").copy(cover = PDF_DIR + "a"))
        changeCover(dao, dir, pdf, "2")
        assertEquals(PDF_DIR + "a", dao.notebook(pdf)!!.cover)
    }

    private fun count(table: String) = db.query("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun insertAndReadNotebookStartsWithOneEmptyPage() = runBlocking {
        val id = dao.createNotebook(notebook("Fisika"))

        assertEquals(notebook("Fisika").copy(id = id), dao.notebook(id))
        val page = dao.pages(id).single()
        assertEquals(0, page.idx)
        assertTrue(decodePage(dao.strokes(page.id)!!).isEmpty())
    }

    @Test
    fun listIsNewestFirstAndRenameAndPaperColorMoveToTop() = runBlocking {
        val a = dao.createNotebook(notebook("A", updatedAt = 1))
        val b = dao.createNotebook(notebook("B", updatedAt = 2))
        suspend fun order() = dao.notebooks(null, byName = false).first().map { it.id }
        assertEquals(listOf(b, a), order())

        dao.rename(a, "A baru", now = 3)
        assertEquals("A baru", dao.notebook(a)!!.name)
        assertEquals(listOf(a, b), order())

        dao.setPaperColor(b, PaperColor.PINK, now = 4)
        assertEquals(PaperColor.PINK, dao.notebook(b)!!.paperColor)
        assertEquals(listOf(b, a), order())
    }

    @Test
    fun deleteNotebookCascadesOnlyItsPages() = runBlocking {
        val gone = dao.createNotebook(notebook("hapus"))
        dao.addPage(gone, now = 2)
        val kept = dao.createNotebook(notebook("simpan"))

        dao.delete(gone)

        assertNull(dao.notebook(gone))
        assertTrue(dao.pages(gone).isEmpty())
        assertEquals(1, dao.pages(kept).size)
        assertEquals(2, count("page")) // cover + halaman pertama milik "simpan"
    }

    @Test
    fun addPageAppendsInOrder() = runBlocking {
        val id = dao.createNotebook(notebook("A"))
        val second = dao.addPage(id, now = 5)
        dao.addPage(id, now = 6)

        assertEquals(listOf(0, 1, 2), dao.pages(id).map { it.idx })
        assertEquals(second, dao.pages(id)[1].id)
        assertEquals(6, dao.notebook(id)!!.updatedAt)
    }

    private suspend fun ids(notebook: Long) = dao.pages(notebook).map { it.id }

    @Test
    fun movingAndInsertingKeepIndexesDenseAndCoverInPlace() = runBlocking {
        val nb = dao.createNotebook(notebook("A"))
        val cover = dao.coverPage(nb)!!
        val a = ids(nb).single()
        val b = dao.addPage(nb, now = 2)
        val c = dao.addPage(nb, now = 3)

        dao.movePage(nb, a, 2, now = 4) // awal -> akhir
        assertEquals(listOf(b, c, a), ids(nb))
        dao.movePage(nb, a, 0, now = 5) // akhir -> awal
        assertEquals(listOf(a, b, c), ids(nb))
        val middle = dao.insertPageAfter(nb, a, now = 6)
        val first = dao.insertPageAfter(nb, cover, now = 7)

        assertEquals(listOf(first, a, middle, b, c), ids(nb))
        assertEquals(listOf(0, 1, 2, 3, 4), dao.pages(nb).map { it.idx })
        assertEquals(cover, dao.coverPage(nb))
        assertEquals(7, dao.notebook(nb)!!.updatedAt)
    }

    @Test
    fun duplicateCopiesEverythingButTheBookmark() = runBlocking {
        val nb = dao.createPdfNotebook(notebook("A").copy(cover = PDF_DIR + "a"), listOf(1.5f, 0.5f))
        val (a, b) = ids(nb)
        val strokes = Random(8).nextBytes(STROKE_CHUNK + 3)
        val objects = encodeObjects(listOf(PageObject(1f, 2f, 3f, 4f, text = "a", textSize = 50f)))
        dao.updateStrokes(a, strokes)
        dao.updateObjects(a, objects)
        dao.setPageTemplate(a, PageType.GRID, 6f, now = 2)
        dao.setBookmark(a, true)

        val copy = dao.duplicatePage(nb, a, now = 3)

        assertEquals(listOf(a, copy, b), ids(nb))
        assertEquals(PageRef(copy, 1, pdfPage = 0, ratio = 1.5f, pageType = PageType.GRID, spacingMm = 6f), dao.pages(nb)[1])
        assertArrayEquals(strokes, dao.strokes(copy))
        assertArrayEquals(objects, dao.objects(copy))
    }

    @Test
    fun notebookPaperReplacesPageOverrides() = runBlocking {
        val nb = dao.createNotebook(notebook("A"))
        val page = ids(nb).single()
        dao.setPageTemplate(page, PageType.TODO, 9f, now = 2)

        dao.setSpacing(nb, 6f, now = 3)
        assertEquals(PageRef(page, 0, pageType = PageType.TODO), dao.pages(nb).single())
        dao.setTemplate(nb, PageType.DOT, 6f, now = 4)
        assertEquals(PageRef(page, 0), dao.pages(nb).single())
        assertEquals(PageType.DOT, dao.notebook(nb)!!.pageType)
    }

    @Test
    fun savedStrokesComeBackByteIdentical() = runBlocking {
        val id = dao.createNotebook(notebook("A"))
        val page = dao.pages(id).single().id
        val inputs = MutableStrokeInputBatch()
        for (i in 0..40) inputs.add(InputToolType.STYLUS, 100f + i * 9.1f, 100f + i, i * 4L, pressure = 0.02f * i)
        val blob = encodePage(listOf(PageStroke(Stroke(spikeBrushes(size = 6f)[0].second, inputs))))

        assertEquals(1, dao.savePage(page, blob, now = 9))

        assertArrayEquals(blob, dao.strokes(page))
        assertEquals(1, decodePage(dao.strokes(page)!!).size)
        assertEquals(9, dao.notebook(id)!!.updatedAt)
    }

    /** CursorWindow Android cuma ~2 MB per baris: halaman padat harus tetap bisa dibaca. */
    @Test
    fun pageBiggerThanCursorWindowIsStillReadable() = runBlocking {
        val page = dao.pages(dao.createNotebook(notebook("A"))).single().id
        for (size in listOf(STROKE_CHUNK - 1, STROKE_CHUNK, STROKE_CHUNK + 1, 5 * 1024 * 1024 + 7)) {
            val blob = Random(size).nextBytes(size)
            dao.savePage(page, blob, now = 2)
            assertArrayEquals("ukuran $size", blob, dao.strokes(page))
        }
    }

    @Test
    fun missingPageIsReportedNotInvented() = runBlocking {
        assertNull(dao.strokes(999))
        assertEquals(0, dao.savePage(999, ByteArray(1), now = 1))
    }

    @Test
    fun newNotebookDefaultsToA4PortraitAndKeepsNewChoices() = runBlocking {
        val plain = dao.notebook(dao.createNotebook(notebook("A")))!!
        assertEquals(PageSize.A4, plain.pageSize)
        assertEquals(false, plain.landscape)

        val custom = notebook("B").copy(
            pageType = PageType.MONTHLY_PLANNER, paperColor = PaperColor.DARK, pageSize = PageSize.TABLOID, landscape = true,
        )
        val id = dao.createNotebook(custom)
        assertEquals(custom.copy(id = id), dao.notebook(id))
    }

    @Test
    fun coverIsAWritablePageOutsideTheNormalPageList() = runBlocking {
        val id = dao.createNotebook(notebook("A"))
        val cover = dao.coverPage(id)!!
        val first = dao.pages(id).single()

        assertTrue(cover != first.id)
        assertTrue(decodePage(dao.strokes(cover)!!).isEmpty())
        assertEquals(1, dao.savePage(cover, byteArrayOf(1, 2), now = 3))
        assertArrayEquals(byteArrayOf(1, 2), dao.strokes(cover))
        dao.addPage(id, now = 4)
        assertEquals(listOf(0, 1), dao.pages(id).map { it.idx })
    }

    @Test
    fun createFolderWithHoldsBothNotebooks() = runBlocking {
        val a = dao.createNotebook(notebook("a", updatedAt = 1))
        val b = dao.createNotebook(notebook("b", updatedAt = 2))
        val folder = dao.createFolderWith("Folder baru", listOf(a, b), now = 3)
        assertEquals(listOf(b, a), dao.notebooks(folder, byName = false).first().map { it.id })
        assertTrue(dao.notebooks(null, byName = false).first().isEmpty())
    }

    @Test
    fun foldersFavoritesSearchAndSort() = runBlocking {
        val folder = dao.insert(Folder(name = "Kuliah", updatedAt = 1))
        val other = dao.insert(Folder(name = "arsip", updatedAt = 2))
        // Urut nama tanpa beda huruf besar/kecil: "alpha" sebelum "Beta".
        val beta = dao.createNotebook(notebook("Beta", updatedAt = 1))
        val alpha = dao.createNotebook(notebook("alpha", updatedAt = 2))
        val inside = dao.createNotebook(notebook("Alpha dalam", updatedAt = 3))
        dao.moveNotebooks(listOf(inside), folder)

        assertEquals(listOf(alpha, beta), dao.notebooks(null, byName = false).first().map { it.id })
        assertEquals(listOf(alpha, beta), dao.notebooks(null, byName = true).first().map { it.id })
        dao.rename(alpha, "zeta", now = 0)
        assertEquals(listOf(beta, alpha), dao.notebooks(null, byName = true).first().map { it.id })
        assertEquals(listOf(inside), dao.notebooks(folder, byName = false).first().map { it.id })
        assertEquals(listOf(other, folder), dao.folders(byName = false).first().map { it.id })
        assertEquals(listOf(other, folder), dao.folders(byName = true).first().map { it.id })

        dao.renameFolder(other, "Zat", now = 5)
        assertEquals(listOf(folder, other), dao.folders(byName = true).first().map { it.id })

        dao.setFavorite(inside, true)
        assertEquals(listOf(inside), dao.favorites(byName = false).first().map { it.id })
        dao.setFavorite(inside, false)
        assertTrue(dao.favorites(byName = false).first().isEmpty())

        // Cari judul di semua folder, huruf besar/kecil sama, % dan _ bukan wildcard.
        assertEquals(listOf(inside), dao.search("DAL", byName = false).first().map { it.id })
        assertEquals(listOf(beta, alpha), dao.search("ETA", byName = false).first().map { it.id })
        assertTrue(dao.search("%", byName = false).first().isEmpty())

        dao.moveNotebooks(listOf(inside), null)
        assertEquals(3, dao.notebooks(null, byName = false).first().size)
    }

    @Test
    fun trashHidesAndRestoreBringsBackWithFolderContents() = runBlocking {
        val folder = dao.insert(Folder(name = "F", updatedAt = 1))
        val root = dao.createNotebook(notebook("root"))
        val inside = dao.createNotebook(notebook("dalam"))
        dao.moveNotebooks(listOf(inside), folder)
        dao.setFavorite(inside, true)

        dao.trashNotebooks(listOf(root), now = 10)
        assertTrue(dao.notebooks(null, false).first().isEmpty())
        assertEquals(listOf(root), dao.trashedNotebooks().first().map { it.id })
        assertEquals(10L, dao.notebook(root)!!.deletedAt)
        dao.restoreNotebooks(listOf(root))
        assertEquals(listOf(root), dao.notebooks(null, false).first().map { it.id })

        // Folder ke sampah: isinya ikut tersembunyi lewat foldernya, tidak hilang.
        dao.trashFolders(listOf(folder), now = 20)
        assertTrue(dao.folders(false).first().isEmpty())
        assertEquals(listOf(folder), dao.trashedFolders().first().map { it.id })
        assertTrue(dao.trashedNotebooks().first().isEmpty())
        assertTrue(dao.favorites(false).first().isEmpty())
        assertTrue(dao.search("dalam", false).first().isEmpty())
        assertEquals(1, dao.notebookCount(folder))

        dao.restoreFolders(listOf(folder))
        assertEquals(listOf(inside), dao.notebooks(folder, false).first().map { it.id })
        assertEquals(listOf(inside), dao.favorites(false).first().map { it.id })
        assertTrue(dao.trashedFolders().first().isEmpty())
    }

    @Test
    fun coverPhotoIsCopiedIntoFilesDir() {
        val dir = File(context.cacheDir, "cover-test").apply { deleteRecursively() }
        val photo = Random(1).nextBytes(4096)
        val first = saveCover(dir, photo.inputStream())
        val second = saveCover(dir, photo.inputStream())

        assertTrue(first, first.startsWith("covers/") && first != second)
        assertArrayEquals(photo, File(dir, first).readBytes())
        dir.deleteRecursively()
    }
}
