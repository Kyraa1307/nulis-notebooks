package id.nulis

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NotebookRulesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun spacingAcceptsSensibleMillimetersWithCommaOrDot() {
        assertEquals(7f, parseSpacing("7"))
        assertEquals(6.5f, parseSpacing(" 6,5 "))
        assertEquals(3f, parseSpacing("3"))
        assertEquals(20f, parseSpacing("20.0"))
        for (bad in listOf("", "abc", "0", "2.9", "20.1", "-7", "NaN", "Infinity")) assertNull(bad, parseSpacing(bad))
    }

    @Test
    fun deleteRemovesPhotoCoverButNothingElse() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, NulisDb::class.java).build()
        val dir = File(context.cacheDir, "delete-test").apply { deleteRecursively() }
        try {
            val dao = db.dao()
            suspend fun create(cover: String): Notebook {
                val n = Notebook(
                    name = "x", cover = cover, pageType = PageType.RULED, spacingMm = 7f,
                    paperColor = PaperColor.WHITE, updatedAt = 1,
                )
                return n.copy(id = dao.createNotebook(n))
            }
            val photo = create(saveCover(dir, byteArrayOf(1).inputStream()))
            val other = create(saveCover(dir, byteArrayOf(2).inputStream()))
            val builtIn = create("0")
            File(dir, "0").writeText("bukan cover foto")

            deleteNotebook(dao, dir, photo)
            deleteNotebook(dao, dir, builtIn)

            assertNull(dao.notebook(photo.id))
            assertNull(dao.notebook(builtIn.id))
            assertFalse(File(dir, photo.cover).exists())
            assertTrue(File(dir, other.cover).exists())
            assertTrue(File(dir, "0").exists())
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun deletingFolderRemovesItsNotebooksAndPhotosButNeverSilently() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, NulisDb::class.java).build()
        val dir = File(context.cacheDir, "folder-test").apply { deleteRecursively() }
        try {
            val dao = db.dao()
            val folder = dao.insert(Folder(name = "F", updatedAt = 1))
            suspend fun create(cover: String, inFolder: Boolean): Notebook {
                val n = Notebook(
                    name = "x", cover = cover, pageType = PageType.RULED, spacingMm = 7f,
                    paperColor = PaperColor.WHITE, updatedAt = 1, folderId = if (inFolder) folder else null,
                )
                return n.copy(id = dao.createNotebook(n))
            }
            val photo = create(saveCover(dir, byteArrayOf(1).inputStream()), inFolder = true)
            val trashedInside = create("2", inFolder = true)
            dao.trashNotebooks(listOf(trashedInside.id), now = 5)
            val outside = create(saveCover(dir, byteArrayOf(2).inputStream()), inFolder = false)

            // Menghapus baris folder langsung (tanpa isinya) ditolak database.
            try {
                db.openHelper.writableDatabase.execSQL("DELETE FROM folder WHERE id = $folder")
                fail("folder berisi tidak boleh bisa dihapus diam-diam")
            } catch (_: SQLiteConstraintException) {
            }

            dao.trashFolders(listOf(folder), now = 6)
            assertEquals(2, dao.notebookCount(folder)) // untuk dialog konfirmasi
            deleteFolder(dao, dir, folder)

            assertTrue(dao.trashedFolders().first().isEmpty())
            assertNull(dao.notebook(photo.id))
            assertNull(dao.notebook(trashedInside.id))
            assertTrue(dao.pages(photo.id).isEmpty())
            assertFalse(File(dir, photo.cover).exists())
            assertEquals(outside, dao.notebook(outside.id))
            assertTrue(File(dir, outside.cover).exists())
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
