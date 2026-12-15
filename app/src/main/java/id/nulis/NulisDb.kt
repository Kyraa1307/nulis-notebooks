package id.nulis

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID

// Nama enum tersimpan sebagai teks di database: jangan diganti nama, tambah di belakang saja.
/** Template kertas. Jarak garis/kotak/titik dari [Notebook.spacingMm]. */
enum class PageType { RULED, GRID, PLAIN, DOT, CORNELL, LEGAL, SINGLE_COLUMN, MONTHLY_PLANNER, TODO }

enum class PaperColor { WHITE, YELLOW, BLUE, PINK, GREEN, DARK }

/** Ukuran kertas tegak dalam mm (mendatar = ditukar, lihat [Notebook.landscape]). */
enum class PageSize(val widthMm: Float, val heightMm: Float) {
    A7(74f, 105f), A6(105f, 148f), A5(148f, 210f), A4(210f, 297f), A3(297f, 420f),
    LETTER(215.9f, 279.4f), TABLOID(279.4f, 431.8f),
}

/** Folder satu tingkat di Dokumen. */
@Entity(tableName = "folder")
data class Folder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    /** Bukan null = di sampah; notebook di dalamnya ikut tersembunyi tanpa diubah. */
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
)

@Entity(
    tableName = "notebook",
    // RESTRICT: folder hanya bisa dihapus permanen sesudah isinya dihapus (lewat [NulisDao.deleteFolder]).
    foreignKeys = [ForeignKey(Folder::class, ["id"], ["folder_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("folder_id")],
)
data class Notebook(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Cover bawaan (kunci bebas dari UI) atau path foto hasil [saveCover], relatif ke filesDir. */
    val cover: String,
    @ColumnInfo(name = "page_type") val pageType: PageType,
    @ColumnInfo(name = "spacing_mm") val spacingMm: Float,
    @ColumnInfo(name = "paper_color") val paperColor: PaperColor,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    /** null = langsung di Dokumen. */
    @ColumnInfo(name = "folder_id") val folderId: Long? = null,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    /** Bukan null = di sampah sejak waktu ini. */
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "page_size", defaultValue = "'A4'") val pageSize: PageSize = PageSize.A4,
    @ColumnInfo(defaultValue = "0") val landscape: Boolean = false,
)

@Entity(
    tableName = "page",
    foreignKeys = [ForeignKey(Notebook::class, ["id"], ["notebook_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("notebook_id", "idx", unique = true)],
)
data class Page(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "notebook_id") val notebookId: Long,
    val idx: Int,
    /** Format [encodePage]. Jangan SELECT langsung: baca lewat [NulisDao.strokes]. */
    val strokes: ByteArray,
    @ColumnInfo(defaultValue = "0") val bookmarked: Boolean = false,
    /** Nomor halaman (mulai 0) di file PDF [Notebook.cover] yang jadi latar; null = kertas biasa. */
    @ColumnInfo(name = "pdf_page") val pdfPage: Int? = null,
    /** Tinggi/lebar halaman PDF itu; lebarnya selalu selebar kertas notebook. */
    val ratio: Float? = null,
    /** Teks dan foto, format [encodeObjects]; kosong = tidak ada. */
    @ColumnInfo(defaultValue = "X''") val objects: ByteArray = ByteArray(0),
    /** Tipe kertas dan jarak garis halaman ini saja; null = ikut notebook. Warna selalu ikut notebook. */
    @ColumnInfo(name = "page_type") val pageType: PageType? = null,
    @ColumnInfo(name = "spacing_mm") val spacingMm: Float? = null,
)

/** Halaman tanpa goresannya. */
data class PageRef(
    val id: Long,
    val idx: Int,
    val bookmarked: Boolean = false,
    @ColumnInfo(name = "pdf_page") val pdfPage: Int? = null,
    val ratio: Float? = null,
    @ColumnInfo(name = "page_type") val pageType: PageType? = null,
    @ColumnInfo(name = "spacing_mm") val spacingMm: Float? = null,
)

/** [ids] dengan [id] ditaruh di posisi [to] (dipindah kalau sudah ada, disisipkan kalau belum). */
fun placed(ids: List<Long>, id: Long, to: Int): List<Long> =
    (ids - id).toMutableList().apply { add(to.coerceIn(0, size), id) }

/** [Page.idx] halaman cover: satu per notebook, tidak ikut [NulisDao.pages]. */
const val COVER_IDX = -1

/** Potongan baca blob; harus jauh di bawah batas CursorWindow Android (~2 MB per baris). */
const val STROKE_CHUNK = 512 * 1024

// Urutan daftar: nama (tanpa beda huruf besar/kecil) atau tanggal ubah terbaru.
private const val ORDER = "ORDER BY CASE WHEN :byName THEN n.name END COLLATE NOCASE, n.updated_at DESC"

// Notebook yang tampil: tidak di sampah dan foldernya (kalau ada) juga tidak.
private const val VISIBLE = "FROM notebook n LEFT JOIN folder f ON f.id = n.folder_id WHERE n.deleted_at IS NULL AND f.deleted_at IS NULL"

@Dao
interface NulisDao {
    /** Notebook aktif langsung di [folderId] (null = Dokumen). */
    @Query("SELECT * FROM notebook n WHERE n.deleted_at IS NULL AND n.folder_id IS :folderId $ORDER")
    fun notebooks(folderId: Long?, byName: Boolean): Flow<List<Notebook>>

    @Query("SELECT * FROM folder WHERE deleted_at IS NULL ORDER BY CASE WHEN :byName THEN name END COLLATE NOCASE, updated_at DESC")
    fun folders(byName: Boolean): Flow<List<Folder>>

    @Query("SELECT n.* $VISIBLE AND n.favorite $ORDER")
    fun favorites(byName: Boolean): Flow<List<Notebook>>

    /** Cari judul di semua folder; [query] dicocokkan apa adanya (bukan pola LIKE). */
    @Query("SELECT n.* $VISIBLE AND instr(lower(n.name), lower(:query)) > 0 $ORDER")
    fun search(query: String, byName: Boolean): Flow<List<Notebook>>

    @Query("SELECT * FROM notebook WHERE id = :id")
    suspend fun notebook(id: Long): Notebook?

    /** Semua baris, termasuk sampah dan halaman cover: untuk cadangan. */
    @Query("SELECT * FROM folder")
    suspend fun allFolders(): List<Folder>

    @Query("SELECT * FROM notebook")
    suspend fun allNotebooks(): List<Notebook>

    @Query("SELECT id, idx, bookmarked, pdf_page, ratio, page_type, spacing_mm FROM page WHERE notebook_id = :notebookId ORDER BY idx")
    suspend fun allPages(notebookId: Long): List<PageRef>

    @Query("SELECT * FROM notebook WHERE id = :id")
    fun watchNotebook(id: Long): Flow<Notebook?>

    @Insert
    suspend fun insert(notebook: Notebook): Long

    @Insert
    suspend fun insert(page: Page): Long

    @Insert
    suspend fun insert(folder: Folder): Long

    /** Notebook baru selalu punya cover dan halaman pertama. */
    @Transaction
    suspend fun createNotebook(notebook: Notebook): Long {
        val id = insert(notebook)
        insert(Page(notebookId = id, idx = COVER_IDX, strokes = encodePage(emptyList())))
        insert(Page(notebookId = id, idx = 0, strokes = encodePage(emptyList())))
        return id
    }

    /** Notebook hasil impor PDF: satu halaman per halaman PDF, tanpa halaman cover. */
    @Transaction
    suspend fun createPdfNotebook(notebook: Notebook, ratios: List<Float>): Long {
        val id = insert(notebook)
        ratios.forEachIndexed { i, ratio ->
            insert(Page(notebookId = id, idx = i, strokes = encodePage(emptyList()), pdfPage = i, ratio = ratio))
        }
        return id
    }

    @Query("UPDATE folder SET name = :name, updated_at = :now WHERE id = :id")
    suspend fun renameFolder(id: Long, name: String, now: Long)

    @Query("UPDATE notebook SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    /** [folderId] null = keluarkan ke Dokumen. */
    @Query("UPDATE notebook SET folder_id = :folderId WHERE id IN (:ids)")
    suspend fun moveNotebooks(ids: List<Long>, folderId: Long?)

    @Transaction
    suspend fun createFolderWith(name: String, ids: List<Long>, now: Long): Long {
        val folder = insert(Folder(name = name, updatedAt = now))
        moveNotebooks(ids, folder)
        return folder
    }

    @Query("UPDATE notebook SET deleted_at = :now WHERE id IN (:ids)")
    suspend fun trashNotebooks(ids: List<Long>, now: Long)

    @Query("UPDATE notebook SET deleted_at = NULL WHERE id IN (:ids)")
    suspend fun restoreNotebooks(ids: List<Long>)

    @Query("UPDATE folder SET deleted_at = :now WHERE id IN (:ids)")
    suspend fun trashFolders(ids: List<Long>, now: Long)

    @Query("UPDATE folder SET deleted_at = NULL WHERE id IN (:ids)")
    suspend fun restoreFolders(ids: List<Long>)

    @Query("SELECT * FROM folder WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun trashedFolders(): Flow<List<Folder>>

    /** Notebook yang dibuang sendiri; isi folder di sampah tampil lewat foldernya. */
    @Query("SELECT n.* FROM notebook n LEFT JOIN folder f ON f.id = n.folder_id WHERE n.deleted_at IS NOT NULL AND f.deleted_at IS NULL ORDER BY n.deleted_at DESC")
    fun trashedNotebooks(): Flow<List<Notebook>>

    /** Semua notebook di folder, termasuk yang di sampah: untuk konfirmasi hapus permanen. */
    @Query("SELECT COUNT(*) FROM notebook WHERE folder_id = :folderId")
    suspend fun notebookCount(folderId: Long): Int

    @Query("SELECT cover FROM notebook WHERE folder_id = :folderId")
    suspend fun folderCovers(folderId: Long): List<String>

    @Query("DELETE FROM notebook WHERE folder_id = :folderId")
    suspend fun deleteFolderNotebooks(folderId: Long)

    @Query("DELETE FROM folder WHERE id = :folderId")
    suspend fun deleteFolderRow(folderId: Long)

    /** Hapus permanen folder beserta semua notebook dan halamannya. Mengembalikan cover notebooknya (file foto urusan pemanggil). */
    @Transaction
    suspend fun deleteFolder(folderId: Long): List<String> {
        val covers = folderCovers(folderId)
        deleteFolderNotebooks(folderId)
        deleteFolderRow(folderId)
        return covers
    }

    @Query("SELECT id FROM page WHERE notebook_id = :notebookId AND idx = $COVER_IDX")
    suspend fun coverPage(notebookId: Long): Long?

    @Query("UPDATE notebook SET name = :name, updated_at = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE notebook SET paper_color = :color, updated_at = :now WHERE id = :id")
    suspend fun setPaperColor(id: Long, color: PaperColor, now: Long)

    @Query("UPDATE notebook SET cover = :cover, updated_at = :now WHERE id = :id")
    suspend fun setCover(id: Long, cover: String, now: Long)

    @Query("UPDATE notebook SET page_type = :type, spacing_mm = :spacingMm, updated_at = :now WHERE id = :id")
    suspend fun updateTemplate(id: Long, type: PageType, spacingMm: Float, now: Long)

    @Query("UPDATE page SET page_type = NULL, spacing_mm = NULL WHERE notebook_id = :notebookId")
    suspend fun clearPageTemplates(notebookId: Long)

    @Query("UPDATE page SET spacing_mm = NULL WHERE notebook_id = :notebookId")
    suspend fun clearPageSpacings(notebookId: Long)

    /** Tipe kertas seluruh notebook: pilihan per halaman ikut dihapus. */
    @Transaction
    suspend fun setTemplate(id: Long, type: PageType, spacingMm: Float, now: Long) {
        updateTemplate(id, type, spacingMm, now)
        clearPageTemplates(id)
    }

    /** Jarak garis seluruh notebook: jarak per halaman dihapus, tipe per halaman tetap. */
    @Transaction
    suspend fun setSpacing(id: Long, spacingMm: Float, now: Long) {
        updateTemplate(id, notebook(id)?.pageType ?: return, spacingMm, now)
        clearPageSpacings(id)
    }

    @Query("UPDATE page SET page_type = :type, spacing_mm = :spacingMm WHERE id = :pageId")
    suspend fun updatePageTemplate(pageId: Long, type: PageType?, spacingMm: Float?)

    @Transaction
    suspend fun setPageTemplate(pageId: Long, type: PageType?, spacingMm: Float?, now: Long) {
        updatePageTemplate(pageId, type, spacingMm)
        touchByPage(pageId, now)
    }

    /** Halamannya ikut terhapus (cascade). File foto cover urusan pemanggil. */
    @Query("DELETE FROM notebook WHERE id = :id")
    suspend fun delete(id: Long)

    /** Halaman isi berurutan, tanpa cover ([coverPage]). */
    @Query("SELECT id, idx, bookmarked, pdf_page, ratio, page_type, spacing_mm FROM page WHERE notebook_id = :notebookId AND idx >= 0 ORDER BY idx")
    suspend fun pages(notebookId: Long): List<PageRef>

    @Query("UPDATE page SET bookmarked = :bookmarked WHERE id = :pageId")
    suspend fun setBookmark(pageId: Long, bookmarked: Boolean)

    @Query("DELETE FROM page WHERE id = :pageId AND notebook_id = :notebookId AND idx >= 0")
    suspend fun deletePageRow(notebookId: Long, pageId: Long)

    @Query("UPDATE page SET idx = :idx WHERE id = :pageId")
    suspend fun setIdx(pageId: Long, idx: Int)

    /**
     * Hapus halaman isi (cover tidak pernah) lalu rapatkan nomornya. Pakai [PageStore.delete] supaya berurutan dengan autosave.
     * false = tidak ada yang diubah karena tidak akan tersisa satu halaman isi pun.
     */
    @Transaction
    suspend fun deletePages(notebookId: Long, ids: Set<Long>, now: Long): Boolean {
        val keep = pages(notebookId).filter { it.id !in ids }
        if (keep.isEmpty()) return false
        for (id in ids) deletePageRow(notebookId, id)
        // Menaik: nomor baru <= nomor lama, jadi tidak pernah menabrak indeks unik.
        keep.forEachIndexed { i, p -> if (p.idx != i) setIdx(p.id, i) }
        touch(notebookId, now)
        return true
    }

    /**
     * [ids] = semua halaman isi dalam urutan baru. Dua fase karena idx unik per notebook:
     * digeser dulu ke angka negatif di bawah cover, baru diberi 0..n-1.
     */
    @Transaction
    suspend fun setOrder(notebookId: Long, ids: List<Long>) {
        require(ids.sorted() == pages(notebookId).map { it.id }.sorted())
        ids.forEachIndexed { i, id -> setIdx(id, COVER_IDX - 1 - i) }
        ids.forEachIndexed { i, id -> setIdx(id, i) }
    }

    /** Pindahkan halaman isi ke posisi [to] (mulai 0, cover tidak dihitung). */
    @Transaction
    suspend fun movePage(notebookId: Long, pageId: Long, to: Int, now: Long) {
        val ids = pages(notebookId).map { it.id }
        if (pageId !in ids) return
        setOrder(notebookId, placed(ids, pageId, to))
        touch(notebookId, now)
    }

    /** Halaman kosong sesudah [afterId]; id cover = jadi halaman isi pertama. */
    @Transaction
    suspend fun insertPageAfter(notebookId: Long, afterId: Long, now: Long): Long {
        val ids = pages(notebookId).map { it.id }
        val id = addPage(notebookId, now)
        setOrder(notebookId, placed(ids, id, ids.indexOf(afterId) + 1))
        return id
    }

    /** Salinan tepat sesudah aslinya (tanpa bookmark). Pakai lewat [PageStore.saved] supaya autosave masuk dulu. */
    @Transaction
    suspend fun duplicatePage(notebookId: Long, pageId: Long, now: Long): Long {
        val source = pages(notebookId).first { it.id == pageId }
        val id = insertPageAfter(notebookId, pageId, now)
        updateStrokes(id, strokes(pageId)!!)
        updateObjects(id, objects(pageId)!!)
        setPdf(id, source.pdfPage, source.ratio)
        updatePageTemplate(id, source.pageType, source.spacingMm)
        return id
    }

    @Query("UPDATE page SET pdf_page = :pdfPage, ratio = :ratio WHERE id = :pageId")
    suspend fun setPdf(pageId: Long, pdfPage: Int?, ratio: Float?)

    @Query("SELECT COALESCE(MAX(idx) + 1, 0) FROM page WHERE notebook_id = :notebookId")
    suspend fun nextIdx(notebookId: Long): Int

    @Query("UPDATE notebook SET updated_at = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Transaction
    suspend fun addPage(notebookId: Long, now: Long): Long {
        val id = insert(Page(notebookId = notebookId, idx = nextIdx(notebookId), strokes = encodePage(emptyList())))
        touch(notebookId, now)
        return id
    }

    @Query("UPDATE page SET strokes = :strokes WHERE id = :pageId")
    suspend fun updateStrokes(pageId: Long, strokes: ByteArray): Int

    @Query("UPDATE notebook SET updated_at = :now WHERE id = (SELECT notebook_id FROM page WHERE id = :pageId)")
    suspend fun touchByPage(pageId: Long, now: Long)

    /** Mengembalikan 0 kalau halamannya sudah tidak ada (tidak tersimpan). */
    @Transaction
    suspend fun savePage(pageId: Long, strokes: ByteArray, now: Long): Int {
        touchByPage(pageId, now)
        return updateStrokes(pageId, strokes)
    }

    @Query("SELECT objects FROM page WHERE id = :pageId")
    suspend fun objects(pageId: Long): ByteArray?

    @Query("UPDATE page SET objects = :objects WHERE id = :pageId")
    suspend fun updateObjects(pageId: Long, objects: ByteArray): Int

    @Transaction
    suspend fun saveObjects(pageId: Long, objects: ByteArray, now: Long): Int {
        touchByPage(pageId, now)
        return updateObjects(pageId, objects)
    }

    @Query("SELECT length(strokes) FROM page WHERE id = :pageId")
    suspend fun strokesLength(pageId: Long): Int?

    @Query("SELECT substr(strokes, :start, $STROKE_CHUNK) FROM page WHERE id = :pageId")
    suspend fun strokesChunk(pageId: Long, start: Int): ByteArray

    /** Blob utuh satu halaman, atau null kalau halamannya tidak ada. */
    @Transaction
    suspend fun strokes(pageId: Long): ByteArray? {
        val length = strokesLength(pageId) ?: return null
        val out = ByteArrayOutputStream(length)
        // substr SQLite mulai dari 1.
        for (start in 1..length step STROKE_CHUNK) out.write(strokesChunk(pageId, start))
        return out.toByteArray()
    }
}

/**
 * v1 -> v2: hanya menambah (tabel folder, kolom notebook, satu halaman cover kosong per notebook); baris lama tidak diubah.
 * Tidak bisa turun versi: aplikasi v1 menolak database v2. Kembali ke v1 = pulihkan backup.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `folder` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `deleted_at` INTEGER)")
        db.execSQL("ALTER TABLE `notebook` ADD COLUMN `folder_id` INTEGER REFERENCES `folder`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT")
        db.execSQL("ALTER TABLE `notebook` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `notebook` ADD COLUMN `deleted_at` INTEGER")
        db.execSQL("ALTER TABLE `notebook` ADD COLUMN `page_size` TEXT NOT NULL DEFAULT 'A4'")
        db.execSQL("ALTER TABLE `notebook` ADD COLUMN `landscape` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_notebook_folder_id` ON `notebook` (`folder_id`)")
        db.execSQL(
            "INSERT INTO page (notebook_id, idx, strokes) SELECT id, $COVER_IDX, ? FROM notebook",
            arrayOf(encodePage(emptyList())),
        )
    }
}

/** v2 -> v3: hanya menambah kolom bookmark halaman. Tidak bisa turun versi. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `page` ADD COLUMN `bookmarked` INTEGER NOT NULL DEFAULT 0")
    }
}

/** v3 -> v4: hanya menambah dua kolom kosong untuk latar PDF. Tidak bisa turun versi. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `page` ADD COLUMN `pdf_page` INTEGER")
        db.execSQL("ALTER TABLE `page` ADD COLUMN `ratio` REAL")
    }
}

/** v4 -> v5: hanya menambah kolom teks/foto, kosong di halaman lama. Tidak bisa turun versi. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `page` ADD COLUMN `objects` BLOB NOT NULL DEFAULT X''")
    }
}

/** v5 -> v6: hanya menambah tipe kertas per halaman; kosong = ikut notebook. Tidak bisa turun versi. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `page` ADD COLUMN `page_type` TEXT")
        db.execSQL("ALTER TABLE `page` ADD COLUMN `spacing_mm` REAL")
    }
}

// Menaikkan version wajib disertai Migration. Jangan pernah pakai fallbackToDestructiveMigration: catatan hilang.
@Database(entities = [Notebook::class, Page::class, Folder::class], version = 6, exportSchema = true)
abstract class NulisDb : RoomDatabase() {
    abstract fun dao(): NulisDao

    companion object {
        @Volatile
        private var instance: NulisDb? = null

        fun get(context: Context): NulisDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, NulisDb::class.java, "nulis.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build().also { instance = it }
        }
    }
}

/** Ganti cover; foto lama dihapus setelah baris tersimpan. Cover notebook PDF adalah file PDF-nya: tidak pernah diganti. */
suspend fun changeCover(dao: NulisDao, filesDir: File, id: Long, cover: String) {
    val old = dao.notebook(id)?.cover ?: return
    if (old == cover || old.startsWith(PDF_DIR)) return
    dao.setCover(id, cover, System.currentTimeMillis())
    if (old.startsWith("covers/")) File(filesDir, old).delete()
}

/** Salin foto cover ke [filesDir]/covers; hasilnya disimpan di [Notebook.cover]. */
fun saveCover(filesDir: File, photo: InputStream): String {
    val path = "covers/${UUID.randomUUID()}"
    val file = File(filesDir, path)
    file.parentFile!!.mkdirs()
    photo.use { input -> file.outputStream().use { input.copyTo(it) } }
    return path
}
