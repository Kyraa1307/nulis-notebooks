package id.nulis

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.math.roundToInt

private const val EXPORT_DPI = 200f
private const val JPEG_QUALITY = 92
private const val POINTS_PER_UNIT = 72f / (25.4f * UNITS_PER_MM)

/** [message] siap ditampilkan ke user. */
class PdfExportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Gambar lewat GPU ke bitmap: renderer Ink yang sama dengan di layar (mesh, tekstur, opasitas per titik). */
internal fun renderHardware(width: Int, height: Int, draw: (android.graphics.Canvas) -> Unit): Bitmap {
    val reader = ImageReader.newInstance(
        width, height, PixelFormat.RGBA_8888, 1,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
    )
    val node = RenderNode("ekspor").apply { setPosition(0, 0, width, height) }
    val renderer = HardwareRenderer()
    try {
        renderer.setSurface(reader.surface)
        renderer.setContentRoot(node)
        val canvas = node.beginRecording()
        try {
            draw(canvas)
        } finally {
            node.endRecording()
        }
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val image = reader.acquireNextImage() ?: throw IOException("GPU tidak menghasilkan gambar")
        image.use {
            it.hardwareBuffer!!.use { buffer ->
                val shared = Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB))!!
                return shared.copy(Bitmap.Config.ARGB_8888, false).also { shared.recycle() }
            }
        }
    } finally {
        renderer.destroy()
        node.discardDisplayList()
        reader.close()
    }
}

/**
 * Tulis seluruh notebook (cover + halaman) sebagai PDF ke [out]. Satu bitmap halaman di memori pada satu waktu.
 * Goresan dibaca lewat [store], jadi yang masih di antrean autosave ikut.
 */
@Throws(PdfExportException::class, IOException::class)
suspend fun exportPdf(
    dao: NulisDao,
    store: PageStore,
    filesDir: File,
    notebookId: Long,
    out: OutputStream,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
) = withContext(Dispatchers.IO) {
    val notebook = dao.notebook(notebookId) ?: throw PdfExportException("Notebook tidak ditemukan.")
    val paper = PageLayout.of(notebook.pageSize, notebook.landscape)
    val imported = notebook.cover.startsWith(PDF_DIR)
    val pages = pageStates(if (imported) null else dao.coverPage(notebookId), dao.pages(notebookId), paper.width)
    val layout = paper.copy(heights = pages.map { it.height })
    val photo = notebook.cover.takeIf { it.startsWith("covers/") }
        ?.let {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(filesDir, it))) { decoder, info, _ ->
                decoder.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / 1600)) // sama dengan di editor
            }.asImageBitmap()
        }
    val ink = CanvasStrokeRenderer.create(grainTextures)

    // Hanya halaman ini dan tetangganya yang dipegang.
    val loaded = HashMap<Int, List<PageStroke>>()
    suspend fun strokes(i: Int): List<PageStroke> = loaded[i] ?: try {
        (store.load(pages[i].id) ?: throw IOException("halaman tidak ada")).also { loaded[i] = it }
    } catch (e: IOException) {
        throw PdfExportException("Halaman ${i + 1} tidak bisa dibaca, ekspor dibatalkan.", e)
    }

    val pdf = ImagePdfWriter(out)
    for ((i, page) in pages.withIndex()) {
        onProgress(i, pages.size)
        loaded.keys.retainAll { it >= i - 1 }
        // Goresan boleh menjulur ke halaman tetangga, sama seperti di layar.
        val near = (maxOf(0, i - 1)..minOf(pages.lastIndex, i + 1)).map { it to strokes(it) }

        val height = layout.height(i)
        var widthPt = layout.width * POINTS_PER_UNIT
        var heightPt = height * POINTS_PER_UNIT
        val file = File(filesDir, notebook.cover)
        // Halaman impor kembali ke ukuran aslinya.
        page.pdfPage?.let { n ->
            val size = PdfPages.pageSize(file, n) ?: throw PdfExportException("Latar PDF halaman ${i + 1} tidak bisa dibaca.")
            widthPt = size.first.toFloat()
            heightPt = size.second.toFloat()
        }
        val widthPx = pdfExportWidth(widthPt / 72f * EXPORT_DPI, height / layout.width)
        val heightPx = (widthPx * height / layout.width).roundToInt().coerceAtLeast(1)
        val background = page.pdfPage?.let {
            PdfPages.render(file, it, widthPx) ?: throw PdfExportException("Latar PDF halaman ${i + 1} tidak bisa digambar.")
        }

        val objects: List<PageObject>
        val images: Map<String, Bitmap>
        try {
            objects = store.loadObjects(page.id)
            images = objects.filter { it.isPhoto }
                .associate { it.image to ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(filesDir, it.image))) }
        } catch (e: IOException) {
            throw PdfExportException("Teks atau foto halaman ${i + 1} tidak bisa dibaca, ekspor dibatalkan.", e)
        }

        val s = widthPx / layout.width
        val bitmap = renderHardware(widthPx, heightPx) { canvas ->
            val size = Size(widthPx.toFloat(), heightPx.toFloat())
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), size) {
                drawPage(notebook, layout.width, height, page, Offset.Zero, s, photo, background)
            }
            drawPageObjects(canvas, objects, Viewport(), 0f, s, isDarkPage(notebook, page), images::get)
            for ((j, list) in near) {
                drawPageStrokes(canvas, ink, list, Viewport(), layout.top(j) - layout.top(i), s, isDarkPage(notebook, pages[j]))
            }
        }
        val jpeg = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpeg)) throw IOException("kompresi gagal")
        bitmap.recycle()
        pdf.page(widthPt, heightPt, jpeg.toByteArray(), widthPx, heightPx)
    }
    pdf.finish()
}

/**
 * Menu "Ekspor PDF": panggil hasilnya dengan notebooknya. User memilih tempat simpan lewat pemilih sistem;
 * dialog proses dan pesan hasilnya diurus di sini.
 */
@Composable
fun rememberPdfExport(dao: NulisDao): (Notebook) -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableStateOf<Long?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val id = target
        target = null
        if (uri == null || id == null) return@rememberLauncherForActivityResult
        progress = "Menyiapkan PDF..."
        scope.launch {
            val message = withContext(NonCancellable + Dispatchers.IO) {
                try {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("tujuan tidak bisa dibuka")
                    out.buffered().use {
                        exportPdf(dao, PageStore.get(context), context.filesDir, id, it) { done, total ->
                            progress = "Mengekspor halaman ${done + 1} dari $total..."
                        }
                    }
                    "PDF tersimpan."
                } catch (e: Throwable) { // termasuk OutOfMemoryError: jangan sampai dilaporkan berhasil
                    Log.e("Nulis", "ekspor PDF gagal", e)
                    try {
                        DocumentsContract.deleteDocument(context.contentResolver, uri)
                    } catch (cleanup: Exception) {
                        Log.w("Nulis", "file ekspor setengah jadi tidak bisa dihapus", cleanup)
                    }
                    when {
                        e is PdfExportException -> e.message!!
                        e.message?.contains("ENOSPC") == true -> "Ekspor gagal: penyimpanan penuh."
                        e is SecurityException -> "Ekspor gagal: tidak boleh menulis ke tempat itu."
                        else -> "Ekspor PDF gagal."
                    }
                }
            }
            progress = null
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    progress?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text(text)
                }
            },
            confirmButton = {},
        )
    }

    return { notebook ->
        target = notebook.id
        save.launch(notebook.name.replace(Regex("[\\\\/:*?\"<>|]"), "-") + ".pdf")
    }
}
