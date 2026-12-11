package id.nulis

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

@RunWith(AndroidJUnit4::class)
class PdfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, NulisDb::class.java).build()
    private val dao = db.dao()

    // Folder sendiri: file milik user tidak pernah disentuh.
    private val root = File(context.cacheDir, "pdf-test").apply { deleteRecursively() }
    private val files = File(root, "files").apply { mkdirs() }
    private val cache = File(root, "cache").apply { mkdirs() }

    @After
    fun close() {
        db.close()
        root.deleteRecursively()
    }

    private fun pdf(vararg sizes: Pair<Int, Int>): ByteArray {
        val doc = PdfDocument()
        sizes.forEachIndexed { i, (w, h) ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
            page.canvas.drawRect(0f, 0f, w / 2f, h / 2f, Paint().apply { color = Color.BLACK })
            doc.finishPage(page)
        }
        return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
    }

    private suspend fun import(open: () -> InputStream) = importPdf(dao, files, cache, open, "Slide", null)

    private fun leftovers() = root.walk().filter { it.isFile }.toList()

    @Test
    fun everyPdfPageBecomesANotebookPageWithItsOwnRatio() = runBlocking<Unit> {
        val bytes = pdf(600 to 800, 800 to 400)
        val id = import { bytes.inputStream() }

        val notebook = dao.notebook(id)!!
        assertEquals("Slide", notebook.name)
        assertEquals(false, notebook.landscape)
        assertTrue(File(files, notebook.cover).readBytes().contentEquals(bytes))
        assertNull(dao.coverPage(id))
        val pages = dao.pages(id)
        assertEquals(listOf(0, 1), pages.map { it.pdfPage })
        assertEquals(4f / 3, pages[0].ratio!!, 0.001f)
        assertEquals(0.5f, pages[1].ratio!!, 0.001f)
        assertEquals(1, leftovers().size)

        // Latar transparan jadi putih, isinya tergambar.
        val shot = PdfPages.render(File(files, notebook.cover), 0, 300)!!
        assertEquals(400, shot.height)
        assertEquals(Color.BLACK, shot.getPixel(10, 10))
        assertEquals(Color.WHITE, shot.getPixel(290, 390))

        // Halaman kosong tambahan tidak berlatar PDF.
        dao.addPage(id, 1)
        assertNull(dao.pages(id).last().pdfPage)
    }

    @Test
    fun badFilesLeaveNothingBehind() = runBlocking<Unit> {
        val sources: List<() -> InputStream> = listOf(
            { ByteArray(0).inputStream() },
            { "bukan pdf".toByteArray().inputStream() },
            { throw IOException("write failed: ENOSPC (No space left on device)") },
        )
        for (source in sources) {
            try {
                import(source)
                fail("harus ditolak")
            } catch (e: PdfImportException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
        assertTrue(dao.search("", byName = false).first().isEmpty())
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun permanentDeleteRemovesOnlyThatNotebooksFile() = runBlocking<Unit> {
        val bytes = pdf(600 to 800)
        val first = dao.notebook(import { bytes.inputStream() })!!
        val second = dao.notebook(import { bytes.inputStream() })!!
        deleteNotebook(dao, files, first)
        assertEquals(false, File(files, first.cover).exists())
        assertTrue(File(files, second.cover).exists())
    }
}
