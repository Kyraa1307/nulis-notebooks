package id.nulis

import android.content.ContentResolver
import android.database.sqlite.SQLiteFullException
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.roundToInt

/** Awalan [Notebook.cover] untuk notebook hasil impor: path file PDF-nya, relatif ke filesDir. */
const val PDF_DIR = "pdf/"
private const val CACHE_BYTES = 128 * 1024 * 1024
private const val THUMB_PX = 384f

/** [message] siap ditampilkan ke user. */
class PdfImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

internal const val FULL = "Penyimpanan penuh. Kosongkan ruang lalu coba lagi."
internal fun Throwable.isFull() = this is SQLiteFullException || message?.contains("ENOSPC") == true

private fun openPdf(file: File): PdfRenderer {
    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    return try {
        PdfRenderer(fd)
    } catch (e: Exception) {
        fd.close()
        throw e
    }
}

/** Tinggi/lebar tiap halaman. */
private fun pageRatios(file: File): List<Float> {
    if (file.length() == 0L) throw PdfImportException("File PDF kosong.")
    try {
        openPdf(file).use { pdf ->
            if (pdf.pageCount == 0) throw PdfImportException("PDF ini tidak punya halaman.")
            return List(pdf.pageCount) { i ->
                pdf.openPage(i).use { p ->
                    if (p.width <= 0 || p.height <= 0) throw PdfImportException("File PDF rusak.")
                    p.height.toFloat() / p.width
                }
            }
        }
    } catch (e: SecurityException) {
        throw PdfImportException("PDF ini dikunci kata sandi, belum bisa diimpor.", e)
    } catch (e: IOException) {
        throw PdfImportException("File rusak atau bukan PDF.", e)
    } catch (e: IllegalStateException) {
        throw PdfImportException("File PDF rusak.", e)
    }
}

/**
 * Salin PDF ke [filesDir] dan buat notebooknya. Gagal di mana pun = tidak ada notebook dan tidak ada file tersisa.
 * Disalin lewat [cacheDir] dulu: kalau proses mati di tengah jalan, sisanya dibersihkan Android sendiri.
 */
@Throws(PdfImportException::class)
suspend fun importPdf(
    dao: NulisDao,
    filesDir: File,
    cacheDir: File,
    open: () -> InputStream,
    name: String,
    folderId: Long?,
): Long {
    val path = "$PDF_DIR${UUID.randomUUID()}.pdf"
    val temp = File(cacheDir, "import-${UUID.randomUUID()}.pdf")
    val file = File(filesDir, path)
    var done = false
    try {
        try {
            open().use { input -> temp.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) {
            throw PdfImportException(if (e.isFull()) FULL else "File tidak bisa dibaca.", e)
        }
        val ratios = pageRatios(temp)
        file.parentFile!!.mkdirs()
        if (!temp.renameTo(file)) throw PdfImportException("PDF gagal disimpan.")
        val notebook = Notebook(
            name = name, cover = path, pageType = PageType.PLAIN, spacingMm = 7f, paperColor = PaperColor.WHITE,
            updatedAt = System.currentTimeMillis(), folderId = folderId,
            // Lebar notebook (dan halaman kosong tambahan) mengikuti arah halaman pertama.
            landscape = ratios.first() < 1f,
        )
        return try {
            dao.createPdfNotebook(notebook, ratios).also { done = true }
        } catch (e: Exception) {
            throw PdfImportException(if (e.isFull()) FULL else "PDF gagal disimpan.", e)
        }
    } finally {
        temp.delete()
        if (!done) file.delete()
    }
}

/** Judul notebook dari nama file. */
fun pdfName(resolver: ContentResolver, uri: Uri): String {
    val shown = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) {
        Log.w("Nulis", "nama file PDF tidak terbaca", e)
        null
    }
    return shown.orEmpty().replace(Regex("(?i)\\.pdf$"), "").trim().take(MAX_NAME).ifEmpty { "PDF" }
}

/** Render halaman PDF: satu akses PdfRenderer pada satu waktu, hasilnya di cache berbatas. */
object PdfPages {
    private val mutex = Mutex()
    private var opened: Pair<String, PdfRenderer>? = null // dibuka sekali, dipakai ulang selama filenya sama

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** Halaman [page] selebar [width] px di atas putih; null = gagal. */
    suspend fun render(file: File, page: Int, width: Int): Bitmap? {
        val key = "${file.path}#$page@$width"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) { mutex.withLock { cache.get(key) ?: draw(file, page, width)?.also { cache.put(key, it) } } }
    }

    /** Lebar dan tinggi asli halaman [page] dalam titik (1/72 inci); null = tidak terbaca. */
    suspend fun pageSize(file: File, page: Int): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                renderer(file).openPage(page).use { it.width to it.height }
            } catch (e: Exception) {
                Log.e("Nulis", "${file.name} halaman $page tidak terbaca", e)
                null
            }
        }
    }

    private fun renderer(file: File): PdfRenderer = opened?.takeIf { it.first == file.path }?.second ?: openPdf(file).also {
        opened?.second?.close()
        opened = file.path to it
    }

    private fun draw(file: File, page: Int, width: Int): Bitmap? = try {
        renderer(file).openPage(page).use { p ->
            val height = (width.toFloat() * p.height / p.width).roundToInt().coerceAtLeast(1)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE) // PDF tanpa latar = transparan
                p.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                prepareToDraw()
            }
        }
    } catch (e: OutOfMemoryError) {
        cache.evictAll()
        Log.e("Nulis", "memori habis merender ${file.name} halaman $page", e)
        null
    } catch (e: Exception) {
        Log.e("Nulis", "${file.name} halaman $page gagal dirender", e)
        null
    }
}

/** Gambar kecil satu halaman (miniatur dan sampul); null = belum jadi atau gagal. */
@Composable
fun pdfPageBitmap(path: String, page: Int, ratio: Float = 1.4f): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, path, page) {
        value = PdfPages.render(File(context.filesDir, path), page, pdfWidth(THUMB_PX, ratio))?.asImageBitmap()
    }
    return bitmap
}
