package id.nulis

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class PdfExportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, NulisDb::class.java).build()
    private val dao = db.dao()
    private val store = PageStore(dao)
    private val root = File(context.cacheDir, "export-test").apply { deleteRecursively(); mkdirs() }

    @After
    fun close() {
        db.close()
        root.deleteRecursively()
    }

    /** Garis mendatar di y, dari x 200 sampai 1900 (satuan halaman). */
    private fun line(tool: Tool, y: Float): PageStroke {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..40) inputs.add(InputToolType.STYLUS, 200f + i * 42.5f, y, i * 5L, pressure = 0.7f)
        val brush = penBrush(ToolSettings.decode(null).copy(pen = tool))
        return PageStroke(Stroke(brush.copyWithColorIntArgb(if (tool == Tool.HIGHLIGHTER) 0x66000000 else Color.BLACK), inputs))
    }

    private suspend fun export(id: Long, only: Set<Long>? = null): File {
        val file = File(root, "hasil.pdf")
        file.outputStream().use { exportPdf(dao, store, root, id, it, only) }
        return file
    }

    private fun <T> open(file: File, block: (PdfRenderer) -> T) =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use(block)

    private fun PdfRenderer.shot(i: Int) = openPage(i).use { p ->
        Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(Color.WHITE)
            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }

    /** Ada piksel jelas lebih gelap dari putih di sekitar tinggi [y] (satuan halaman, lebar 2100). */
    private fun Bitmap.inkAt(y: Float): Boolean {
        val s = width / 2100f
        val x = (1000 * s).toInt()
        return ((y - 40) * s).toInt().rangeTo(((y + 40) * s).toInt()).any { Color.green(getPixel(x, it)) < 215 }
    }

    @Test
    fun everyToolAndPendingStrokesReachThePdf() = runBlocking<Unit> {
        val id = dao.createNotebook(Notebook(0, "Catatan", "0", PageType.PLAIN, 7f, PaperColor.WHITE, 1))
        val tools = listOf(Tool.PEN, Tool.PENCIL, Tool.CALLIGRAPHY, Tool.HIGHLIGHTER)
        val strokes = tools.mapIndexed { i, t -> line(t, 400f + i * 400) }
        // Sebagian dihapus di tengah garis kedua dari bawah halaman: sisanya harus tetap tergambar.
        val erased = partialErase(listOf(line(Tool.PEN, 2400f)), androidx.compose.ui.geometry.Offset(1500f, 2350f), androidx.compose.ui.geometry.Offset(1500f, 2450f), 60f)
        // Tidak menunggu flush: ekspor harus mengambil yang masih antre.
        store.save(dao.pages(id).single().id, strokes + erased)

        open(export(id)) { pdf ->
            assertEquals(2, pdf.pageCount) // cover + 1
            pdf.openPage(1).use { assertEquals(595, it.width); assertEquals(841, it.height) } // A4 = 841,89 pt; PdfRenderer memotong desimal
            val shot = pdf.shot(1)
            tools.forEachIndexed { i, t -> assertTrue("tinta $t", shot.inkAt(400f + i * 400)) }
            assertTrue("sisa hapus sebagian", shot.inkAt(2400f))
            assertTrue("kertas tetap putih", !shot.inkAt(2800f))
        }
    }

    @Test
    fun importedPagesKeepTheirSizeAndBackground() = runBlocking<Unit> {
        val source = ByteArrayOutputStream()
        PdfDocument().apply {
            listOf(600 to 800, 800 to 400).forEachIndexed { i, (w, h) ->
                val page = startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                page.canvas.drawRect(0f, 0f, 100f, 100f, android.graphics.Paint())
                finishPage(page)
            }
            writeTo(source)
            close()
        }
        val id = importPdf(dao, root, root, { source.toByteArray().inputStream() }, "Slide", null)

        open(export(id)) { pdf ->
            assertEquals(2, pdf.pageCount)
            listOf(600 to 800, 800 to 400).forEachIndexed { i, (w, h) ->
                pdf.openPage(i).use { assertEquals(w, it.width); assertEquals(h, it.height) }
                assertTrue(Color.green(pdf.shot(i).getPixel(50, 50)) < 40)
            }
        }
    }

    @Test
    fun onlyChosenPagesAreWrittenWithTheirOwnPaperAndStrokes() = runBlocking<Unit> {
        val id = dao.createNotebook(Notebook(0, "Pilih", "0", PageType.RULED, 7f, PaperColor.WHITE, 1))
        val first = dao.pages(id).single().id
        val second = dao.addPage(id, 2)
        dao.setPageTemplate(second, PageType.PLAIN, 7f, 3)
        store.save(first, listOf(line(Tool.PEN, 400f)))
        store.save(second, listOf(line(Tool.PEN, 1200f)))

        open(export(id, setOf(second))) { pdf ->
            assertEquals(1, pdf.pageCount)
            val shot = pdf.shot(0)
            assertTrue(shot.inkAt(1200f))
            assertTrue("goresan halaman lain tidak ikut, dan tipe kertas halaman ini (polos) dipakai", !shot.inkAt(400f))
        }
    }

    @Test
    fun brokenPageFailsInsteadOfExportingBlank() = runBlocking<Unit> {
        val id = dao.createNotebook(Notebook(0, "Rusak", "0", PageType.PLAIN, 7f, PaperColor.WHITE, 1))
        dao.savePage(dao.pages(id).single().id, byteArrayOf(9, 9, 9), 2)
        try {
            export(id)
            fail("harus gagal")
        } catch (e: PdfExportException) {
            assertTrue("Halaman" in e.message!!)
        }
    }
}
