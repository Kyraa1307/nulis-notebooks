package id.nulis

import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/*
 * Zip: "data.json" (entri pertama), "page/<urutan notebook>/<idx>" = blob goresan apa adanya,
 * "file/<urutan notebook>" = foto cover atau PDF,
 * sejak versi 2: "objects/<urutan notebook>/<idx>" = teks/foto halaman, "image/<urutan di manifes>" = file foto halaman. Nama entri hanya dicocokkan, tidak pernah jadi path tulis.
 */
private const val VERSION = 3 // 1 = tanpa teks dan foto, 2 = tanpa tipe kertas per halaman; keduanya tetap bisa dipulihkan
private const val MANIFEST = "data.json"

// Berlaku saat membuat dan memulihkan: cadangan yang berhasil dibuat selalu bisa dipulihkan.
private const val MAX_MANIFEST = 16L shl 20
private const val MAX_BLOB = 64L shl 20
private const val MAX_FILE = 1L shl 30
private const val MAX_IMAGE = 32L shl 20
private const val MAX_TOTAL = 4L shl 30
private const val MAX_PAGES = 100_000

private const val CORRUPT = "File cadangan rusak atau tidak bisa dibaca."
private const val FOREIGN = "File ini bukan cadangan Nulis."

/** [message] siap ditampilkan ke user. */
class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

private class Manifest(
    val folders: List<Folder>,
    val books: List<Pair<Notebook, List<Page>>>,
    val images: List<String>,
    val withObjects: Set<String>, // nama entri objek yang harus ada
)

private fun hasFile(cover: String) = cover.startsWith("covers/") || cover.startsWith(PDF_DIR)
private fun pageEntry(book: Int, idx: Int) = "page/$book/$idx"
private fun fileEntry(book: Int) = "file/$book"
private fun objectsEntry(book: Int, idx: Int) = "objects/$book/$idx"
private fun imageEntry(i: Int) = "image/$i"

private fun InputStream.copyAtMost(out: OutputStream, max: Long): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) return total
        total += n
        if (total > max) throw BackupException("Isi cadangan melebihi batas ukuran.")
        out.write(buffer, 0, n)
    }
}

/** Tulis semua data ke [out] (ditutup di sini). Lempar [BackupException] = cadangan tidak lengkap, buang hasilnya. */
suspend fun writeBackup(db: NulisDb, store: PageStore, filesDir: File, out: OutputStream) {
    val dao = db.dao()
    try {
        ZipOutputStream(out.buffered()).use { zip ->
            var total = 0L
            fun entry(name: String, input: InputStream, max: Long) {
                zip.putNextEntry(ZipEntry(name))
                total += input.copyAtMost(zip, minOf(max, MAX_TOTAL - total))
                zip.closeEntry()
            }
            // Antrean autosave masuk dulu, dan tidak ada simpanan baru selama membaca.
            store.saved {
                db.withTransaction {
                    val folders = dao.allFolders()
                    val books = dao.allNotebooks().map { it to dao.allPages(it.id) }
                    val objects = HashMap<Long, ByteArray>()
                    val images = LinkedHashMap<String, String>() // file -> notebook pemakainya
                    for ((notebook, pages) in books) for (page in pages) {
                        val blob = dao.objects(page.id)?.takeIf { it.isNotEmpty() } ?: continue
                        objects[page.id] = blob
                        for (o in decodeObjects(blob)) if (o.isPhoto) images[o.image] = notebook.name
                    }
                    val manifest = manifest(folders, books, objects.keys, images.keys).toString().toByteArray()
                    parse(manifest) // data yang akan ditolak saat pulihkan tidak boleh dilaporkan sukses
                    entry(MANIFEST, manifest.inputStream(), MAX_MANIFEST)
                    books.forEachIndexed { i, (notebook, pages) ->
                        for (page in pages) {
                            val blob = dao.strokes(page.id) ?: throw BackupException("Halaman di \"${notebook.name}\" hilang.")
                            entry(pageEntry(i, page.idx), blob.inputStream(), MAX_BLOB)
                            objects[page.id]?.let { entry(objectsEntry(i, page.idx), it.inputStream(), MAX_OBJECT_BYTES) }
                        }
                        if (hasFile(notebook.cover)) {
                            val file = File(filesDir, notebook.cover)
                            if (!file.isFile) throw BackupException("Cadangan gagal: file cover/PDF \"${notebook.name}\" tidak ada.")
                            file.inputStream().use { entry(fileEntry(i), it, MAX_FILE) }
                        }
                    }
                    images.entries.forEachIndexed { i, (image, owner) ->
                        val file = File(filesDir, image)
                        if (!file.isFile) throw BackupException("Cadangan gagal: foto di \"$owner\" tidak ada.")
                        file.inputStream().use { entry(imageEntry(i), it, MAX_IMAGE) }
                    }
                }
            }
        }
    } catch (e: BackupException) {
        throw e
    } catch (e: Exception) {
        throw BackupException(if (e.isFull()) FULL else "Cadangan gagal dibuat.", e)
    }
}

/**
 * Tambahkan isi cadangan sebagai data baru (id dan nama file baru); data lama tidak diubah.
 * Semua atau tidak sama sekali. Mengembalikan jumlah notebook yang ditambahkan.
 * shortcut: proses mati tepat di antara pindah file dan commit meninggalkan file yatim, bersihkan saat start kalau jadi masalah.
 */
suspend fun restoreBackup(db: NulisDb, filesDir: File, cacheDir: File, open: () -> InputStream): Int {
    val dao = db.dao()
    val temp = File(cacheDir, "restore-${UUID.randomUUID()}")
    val moved = mutableListOf<File>()
    var done = false
    try {
        if (!temp.mkdirs()) throw BackupException("Pulihkan gagal: tidak bisa menyiapkan folder sementara.")
        val (manifest, unpacked) = unpack(open, temp)
        db.withTransaction {
            val renamed = manifest.images.withIndex().associate { (i, old) ->
                val name = IMAGE_DIR + UUID.randomUUID()
                val file = File(filesDir, name)
                file.parentFile!!.mkdirs()
                if (!unpacked.getValue(imageEntry(i)).renameTo(file)) throw IOException("gagal memindahkan file")
                moved += file
                old to name
            }
            val folderIds = manifest.folders.associate { it.id to dao.insert(it.copy(id = 0)) }
            manifest.books.forEachIndexed { i, (notebook, pages) ->
                var cover = notebook.cover
                if (hasFile(cover)) {
                    cover = if (cover.startsWith(PDF_DIR)) "$PDF_DIR${UUID.randomUUID()}.pdf" else "covers/${UUID.randomUUID()}"
                    val file = File(filesDir, cover)
                    file.parentFile!!.mkdirs()
                    if (!unpacked.getValue(fileEntry(i)).renameTo(file)) throw IOException("gagal memindahkan file")
                    moved += file
                }
                val id = dao.insert(notebook.copy(cover = cover, folderId = notebook.folderId?.let { folderIds.getValue(it) }))
                for (page in pages) {
                    // Foto yang tidak ada di daftar = cadangan rusak (getValue melempar).
                    val objects = unpacked[objectsEntry(i, page.idx)]?.let { file ->
                        encodeObjects(decodeObjects(file.readBytes()).map { if (it.isPhoto) it.copy(image = renamed.getValue(it.image)) else it })
                    }
                    dao.insert(
                        Page(
                            notebookId = id, idx = page.idx, strokes = unpacked.getValue(pageEntry(i, page.idx)).readBytes(),
                            bookmarked = page.bookmarked, pdfPage = page.pdfPage, ratio = page.ratio, objects = objects ?: ByteArray(0),
                            pageType = page.pageType, spacingMm = page.spacingMm,
                        ),
                    )
                }
            }
        }
        done = true
        return manifest.books.size
    } catch (e: BackupException) {
        throw e
    } catch (e: Throwable) { // termasuk OutOfMemoryError dan JSON bersarang terlalu dalam
        throw BackupException(if (e.isFull()) FULL else CORRUPT, e)
    } finally {
        temp.deleteRecursively()
        if (!done) moved.forEach { it.delete() }
    }
}

/** Buka zip ke [temp] dengan nama buatan sendiri; hanya entri yang disebut manifes yang diterima. */
private fun unpack(open: () -> InputStream, temp: File): Pair<Manifest, Map<String, File>> =
    ZipInputStream(open().buffered()).use { zip ->
        if (zip.nextEntry?.name != MANIFEST) throw BackupException(FOREIGN)
        val manifest = parse(ByteArrayOutputStream().also { zip.copyAtMost(it, MAX_MANIFEST) }.toByteArray())
        val expected = HashMap<String, Long>() // nama entri -> batas ukuran
        manifest.books.forEachIndexed { i, (notebook, pages) ->
            for (page in pages) expected[pageEntry(i, page.idx)] = MAX_BLOB
            if (hasFile(notebook.cover)) expected[fileEntry(i)] = MAX_FILE
        }
        for (name in manifest.withObjects) expected[name] = MAX_OBJECT_BYTES
        for (i in manifest.images.indices) expected[imageEntry(i)] = MAX_IMAGE
        val unpacked = HashMap<String, File>()
        var total = 0L
        while (true) {
            val name = (zip.nextEntry ?: break).name
            val max = expected.remove(name) ?: throw BackupException(CORRUPT) // asing atau ganda
            val file = File(temp, unpacked.size.toString())
            file.outputStream().use { total += zip.copyAtMost(it, minOf(max, MAX_TOTAL - total)) }
            unpacked[name] = file
        }
        if (expected.isNotEmpty()) throw BackupException("File cadangan tidak lengkap.")
        manifest to unpacked
    }

private fun manifest(
    folders: List<Folder>,
    books: List<Pair<Notebook, List<PageRef>>>,
    withObjects: Set<Long>,
    images: Set<String>,
) = JSONObject()
    .put("app", "nulis")
    .put("version", VERSION)
    .put("images", JSONArray(images.toList()))
    .put(
        "folders",
        JSONArray(folders.map { JSONObject().put("id", it.id).put("name", it.name).put("updatedAt", it.updatedAt).put("deletedAt", it.deletedAt) }),
    )
    .put(
        "notebooks",
        JSONArray(
            books.map { (n, pages) ->
                JSONObject()
                    .put("name", n.name).put("cover", n.cover).put("pageType", n.pageType.name)
                    .put("spacingMm", n.spacingMm.toDouble()).put("paperColor", n.paperColor.name).put("updatedAt", n.updatedAt)
                    .put("folderId", n.folderId).put("favorite", n.favorite).put("deletedAt", n.deletedAt)
                    .put("pageSize", n.pageSize.name).put("landscape", n.landscape)
                    .put(
                        "pages",
                        JSONArray(
                            pages.map {
                                JSONObject().put("idx", it.idx).put("bookmarked", it.bookmarked)
                                    .put("pdfPage", it.pdfPage).put("ratio", it.ratio?.toDouble()).put("objects", it.id in withObjects)
                                    .put("pageType", it.pageType?.name).put("spacingMm", it.spacingMm?.toDouble())
                            },
                        ),
                    )
            },
        ),
    )

private fun JSONObject.longOrNull(key: String) = if (isNull(key)) null else getLong(key)
private fun <T> JSONArray.objects(read: (JSONObject) -> T) = List(length()) { read(getJSONObject(it)) }

/** Baca dan validasi manifes. [Folder.id] dan [Notebook.folderId] di hasilnya masih id lama. */
private fun parse(bytes: ByteArray): Manifest {
    if (bytes.size > MAX_MANIFEST) throw BackupException("Isi cadangan melebihi batas ukuran.")
    val root = JSONObject(String(bytes))
    if (root.optString("app") != "nulis") throw BackupException(FOREIGN)
    val version = root.getInt("version")
    if (version > VERSION) throw BackupException("Cadangan ini dibuat Nulis yang lebih baru. Perbarui aplikasi dulu.")
    require(version in 1..VERSION)
    val images = if (version < 2) emptyList() else root.getJSONArray("images").let { a -> List(a.length()) { a.getString(it) } }
    require(images.size <= MAX_PAGES && images.all(IMAGE_NAME::matches) && images.toSet().size == images.size)
    val withObjects = HashSet<String>()
    var book = 0

    val folders = root.getJSONArray("folders").objects {
        Folder(it.getLong("id"), it.getString("name"), it.getLong("updatedAt"), it.longOrNull("deletedAt"))
    }
    val folderIds = folders.map { it.id }.toSet()
    require(folderIds.size == folders.size)

    var count = 0
    val books = root.getJSONArray("notebooks").objects { n ->
        val notebook = Notebook(
            name = n.getString("name"),
            cover = n.getString("cover"),
            pageType = PageType.valueOf(n.getString("pageType")),
            spacingMm = n.getDouble("spacingMm").toFloat(),
            paperColor = PaperColor.valueOf(n.getString("paperColor")),
            updatedAt = n.getLong("updatedAt"),
            folderId = n.longOrNull("folderId"),
            favorite = n.getBoolean("favorite"),
            deletedAt = n.longOrNull("deletedAt"),
            pageSize = PageSize.valueOf(n.getString("pageSize")),
            landscape = n.getBoolean("landscape"),
        )
        require(notebook.spacingMm in 1f..100f)
        require(notebook.folderId == null || notebook.folderId in folderIds)
        val i = book++
        val pages = n.getJSONArray("pages").objects {
            if (version >= 2 && it.getBoolean("objects")) withObjects += objectsEntry(i, it.getInt("idx"))
            Page(
                notebookId = 0, idx = it.getInt("idx"), strokes = ByteArray(0), bookmarked = it.getBoolean("bookmarked"),
                pdfPage = it.longOrNull("pdfPage")?.toInt(),
                ratio = if (it.isNull("ratio")) null else it.getDouble("ratio").toFloat(),
                // Tidak ada di cadangan lama = ikut notebook.
                pageType = if (it.isNull("pageType")) null else PageType.valueOf(it.getString("pageType")),
                spacingMm = if (it.isNull("spacingMm")) null else it.getDouble("spacingMm").toFloat(),
            )
        }
        count += pages.size
        require(count <= MAX_PAGES)
        require(pages.any { it.idx >= 0 } && pages.map { it.idx }.toSet().size == pages.size)
        for (p in pages) {
            require(p.idx in COVER_IDX..MAX_PAGES)
            require(p.spacingMm == null || p.spacingMm in 1f..100f)
            require(p.ratio == null || (p.ratio > 0f && p.ratio.isFinite()))
            require(p.pdfPage == null || (p.pdfPage >= 0 && notebook.cover.startsWith(PDF_DIR)))
        }
        notebook to pages
    }
    return Manifest(folders, books, images, withObjects)
}

const val AUTO_TREE = "autoBackupTree"
const val AUTO_AT = "autoBackupAt"
const val AUTO_ERROR = "autoBackupError"

private const val AUTO_PREFIX = "Nulis-otomatis-"
private const val AUTO_KEEP = 7
private const val AUTO_INTERVAL = 24 * 60 * 60 * 1000L
private const val TREE_ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

// Hanya pola buatan sendiri (termasuk " (1)" dari penyedia): file yang diganti namanya oleh user tidak dihapus.
private val AUTO_NAME = Regex("""$AUTO_PREFIX\d{4}-\d{2}-\d{2}-\d{4}(-proses)?( \(\d+\))?\.zip""")
private val autoRunning = AtomicBoolean()

/** Jam yang dimundurkan ([last] di masa depan) juga dianggap jatuh tempo. */
fun isBackupDue(now: Long, last: Long) = now - last !in 0 until AUTO_INTERVAL

/** Nama yang boleh dihapus setelah [written] sukses: sisa -proses dan cadangan otomatis di luar $AUTO_KEEP terbaru. */
fun oldBackups(names: List<String>, written: String): List<String> {
    val (unfinished, finished) = names.filter { it != written && AUTO_NAME.matches(it) }.partition { "-proses" in it }
    return unfinished + finished.sortedDescending().drop(AUTO_KEEP - 1)
}

/** null = matikan. Izin folder lama dilepas; folder baru langsung jatuh tempo. */
fun setAutoBackupFolder(context: Context, tree: Uri?) {
    val resolver = context.contentResolver
    val prefs = context.getSharedPreferences("nulis", Context.MODE_PRIVATE)
    val old = prefs.getString(AUTO_TREE, null)
    if (tree != null) resolver.takePersistableUriPermission(tree, TREE_ACCESS)
    prefs.edit {
        if (tree == null) remove(AUTO_TREE) else putString(AUTO_TREE, tree.toString())
        remove(AUTO_AT)
        remove(AUTO_ERROR)
    }
    if (old != null && old != tree?.toString()) {
        try {
            resolver.releasePersistableUriPermission(Uri.parse(old), TREE_ACCESS)
        } catch (e: SecurityException) {
            Log.w("Nulis", "izin folder cadangan lama sudah hilang", e)
        }
    }
}

/** Dipanggil saat aplikasi ditinggalkan; gagal dicoba lagi pada kesempatan berikutnya. */
fun autoBackupIfDue(context: Context) {
    val app = context.applicationContext
    val prefs = app.getSharedPreferences("nulis", Context.MODE_PRIVATE)
    val tree = prefs.getString(AUTO_TREE, null) ?: return
    if (!isBackupDue(System.currentTimeMillis(), prefs.getLong(AUTO_AT, 0))) return
    if (!autoRunning.compareAndSet(false, true)) return
    CoroutineScope(Dispatchers.IO).launch(NonCancellable + Dispatchers.IO) {
        val error = try {
            writeAutoBackup(app, Uri.parse(tree))
            null
        } catch (e: Throwable) {
            Log.e("Nulis", "cadangan otomatis gagal", e)
            (e as? BackupException)?.message ?: "Folder tidak bisa dipakai. Pilih folder lagi."
        }
        // Folder diganti atau dimatikan selagi berjalan: hasil ini bukan untuk setelan sekarang.
        if (prefs.getString(AUTO_TREE, null) == tree) {
            prefs.edit {
                if (error == null) putLong(AUTO_AT, System.currentTimeMillis()).remove(AUTO_ERROR)
                else putString(AUTO_ERROR, error)
            }
        }
        autoRunning.set(false)
    }
}

private suspend fun writeAutoBackup(context: Context, tree: Uri) {
    val resolver = context.contentResolver
    val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val name = AUTO_PREFIX + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())
    var doc = DocumentsContract.createDocument(resolver, folder, "application/zip", "$name-proses.zip")
        ?: throw IOException("file tidak bisa dibuat")
    // Zip ditulis ke cache dulu: kunci simpanan hanya dipegang selama tulis lokal, bukan selama folder tujuan (cloud/USB) lambat.
    val temp = File.createTempFile("auto", ".zip", context.cacheDir)
    try {
        temp.outputStream().use { writeBackup(NulisDb.get(context), PageStore.get(context), context.filesDir, it) }
        val out = resolver.openOutputStream(doc, "wt") ?: throw IOException("tujuan tidak bisa dibuka")
        out.use { o -> temp.inputStream().use { it.copyTo(o) } }
        // Provider tanpa rename: cadangan sudah lengkap, biarkan bernama -proses; yang terbaru selalu dipertahankan oleh perapian berikutnya.
        try {
            doc = DocumentsContract.renameDocument(resolver, doc, "$name.zip") ?: doc
        } catch (e: Exception) {
            Log.w("Nulis", "cadangan otomatis tidak bisa diganti namanya", e)
        }
    } catch (e: Throwable) {
        try {
            DocumentsContract.deleteDocument(resolver, doc)
        } catch (cleanup: Exception) {
            Log.w("Nulis", "cadangan setengah jadi tidak bisa dihapus", cleanup)
        }
        throw e
    } finally {
        temp.delete()
    }
    // Cadangan sudah jadi: gagal merapikan yang lama tidak boleh dilaporkan sebagai gagal.
    try {
        val files = mutableListOf<Pair<String, String>>() // id dokumen, nama
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        resolver.query(children, columns, null, null, null)?.use {
            while (it.moveToNext()) files += it.getString(0) to it.getString(1).orEmpty()
        }
        val id = DocumentsContract.getDocumentId(doc)
        val written = files.firstOrNull { it.first == id }?.second ?: "$name.zip"
        val old = oldBackups(files.map { it.second }, written).toSet()
        for ((document, file) in files) {
            if (file in old && document != id) {
                DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, document))
            }
        }
    } catch (e: Exception) {
        Log.w("Nulis", "cadangan otomatis lama belum dihapus", e)
    }
}

/**
 * Menu pengaturan "Buat cadangan" dan "Pulihkan": hasilnya (buat, pulihkan).
 * Pemilih file sistem (tanpa izin penyimpanan), dialog proses, dan pesan hasil diurus di sini.
 */
@Composable
fun rememberBackup(): Pair<() -> Unit, () -> Unit> {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<String?>(null) }

    fun run(label: String, block: suspend () -> String) {
        progress = label
        scope.launch {
            val message = withContext(NonCancellable + Dispatchers.IO) {
                try {
                    block()
                } catch (e: Throwable) {
                    Log.e("Nulis", "$label gagal", e)
                    (e as? BackupException)?.message ?: "Gagal. Coba lagi."
                }
            }
            progress = null
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        run("Membuat cadangan...") {
            try {
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("tujuan tidak bisa dibuka")
                out.use { writeBackup(NulisDb.get(context), PageStore.get(context), context.filesDir, it) }
                "Cadangan tersimpan."
            } catch (e: Throwable) {
                try {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                } catch (cleanup: Exception) {
                    Log.w("Nulis", "cadangan setengah jadi tidak bisa dihapus", cleanup)
                }
                throw e
            }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        run("Memulihkan...") {
            val added = restoreBackup(NulisDb.get(context), context.filesDir, context.cacheDir) {
                context.contentResolver.openInputStream(uri) ?: throw IOException("file tidak bisa dibuka")
            }
            "Selesai: $added notebook ditambahkan."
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

    return Pair(
        { create.launch("Nulis-cadangan-${SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())}.zip") },
        { restore.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
    )
}
