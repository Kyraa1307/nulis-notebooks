package id.nulis

import java.io.File

/** Jarak garis/kotak dalam mm; null kalau bukan angka 3..20. */
fun parseSpacing(text: String): Float? = text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it in 3f..20f }

/** Urutan beranda. Tanpa [reversed] = urutan DAO: Tanggal terbaru dulu, Nama A-Z. */
data class Sort(val byName: Boolean = false, val reversed: Boolean = false) {
    /** Ketuk chip: yang aktif membalik arah, yang lain mulai dari arah bawaannya. */
    fun tap(byName: Boolean) = if (byName == this.byName) copy(reversed = !reversed) else Sort(byName)

    /** ↑ = naik (A-Z, terlama dulu), ↓ = turun. */
    val arrow get() = if (byName != reversed) "↑" else "↓"

    fun <T> apply(items: List<T>) = if (reversed) items.asReversed() else items
}

// Kunci judul bagian di grid: sengaja tidak berbentuk "f<id>" / "n<id>".
const val HEADING_FOLDERS = "judul-folder"
const val HEADING_NOTEBOOKS = "judul-notebook"

/** Target jatuh selain kartu: area "Keluarkan ke Dokumen". Kartu memakai kunci grid "f<id>" / "n<id>". */
const val DROP_ROOT = "root"

sealed interface Drop {
    /** [folderId] null = keluarkan ke Dokumen. */
    data class Move(val folderId: Long?) : Drop

    /** Folder baru berisi buku yang diseret dan [otherId]. */
    data class Group(val otherId: Long) : Drop
}

/** Akibat menjatuhkan buku [dragged] di [target]; null = tidak ada. Folder hanya satu tingkat. */
fun dropAction(dragged: Long, target: String?, inFolder: Boolean): Drop? {
    if (target == null) return null
    if (inFolder) return if (target == DROP_ROOT) Drop.Move(null) else null
    val id = target.drop(1).toLongOrNull() ?: return null
    return when {
        target.startsWith("f") -> Drop.Move(id)
        target.startsWith("n") && id != dragged -> Drop.Group(id)
        else -> null
    }
}

/** Baris dulu, baru file: kalau gagal di tengah, yang tersisa file yatim, bukan notebook tanpa cover. */
suspend fun deleteNotebook(dao: NulisDao, filesDir: File, notebook: Notebook) {
    dao.delete(notebook.id)
    deleteCoverPhoto(filesDir, notebook.cover)
}

/** Hapus permanen folder, semua notebook di dalamnya, dan foto covernya. Tanyakan dulu ke user dengan [NulisDao.notebookCount]. */
suspend fun deleteFolder(dao: NulisDao, filesDir: File, folderId: Long) {
    dao.deleteFolder(folderId).forEach { deleteCoverPhoto(filesDir, it) }
}

private fun deleteCoverPhoto(filesDir: File, cover: String) {
    // Tiap impor menyalin PDF dengan nama acak sendiri, jadi file ini hanya milik satu notebook.
    if (cover.startsWith("covers/") || cover.startsWith(PDF_DIR)) File(filesDir, cover).delete()
}

private val DEFAULT_NAME = Regex("My Notebook (\\d{1,9})")

/** Judul untuk notebook tanpa judul: satu di atas nomor "My Notebook N" terbesar yang sudah ada. */
fun defaultName(existing: Collection<String>): String =
    "My Notebook ${(existing.maxOfOrNull { DEFAULT_NAME.matchEntire(it)?.groupValues?.get(1)?.toInt() ?: 0 } ?: 0) + 1}"
