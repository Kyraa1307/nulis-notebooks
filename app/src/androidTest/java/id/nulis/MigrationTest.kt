package id.nulis

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // File sendiri di cacheDir: nulis.db milik user tidak pernah dibuka.
    private val file = File(context.cacheDir, "migration-test.db")

    private fun clean() = listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }

    @Before
    fun before() = clean()

    @After
    fun after() = clean()

    /** Database persis seperti dibuat aplikasi v1 (createSql disalin dari app/schemas/id.nulis.NulisDb/1.json). */
    private fun createV1(fill: SQLiteDatabase.() -> Unit) {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `notebook` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `cover` TEXT NOT NULL, `page_type` TEXT NOT NULL, `spacing_mm` REAL NOT NULL, `paper_color` TEXT NOT NULL, `updated_at` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `page` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `notebook_id` INTEGER NOT NULL, `idx` INTEGER NOT NULL, `strokes` BLOB NOT NULL, FOREIGN KEY(`notebook_id`) REFERENCES `notebook`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_page_notebook_id_idx` ON `page` (`notebook_id`, `idx`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '83fb8d0abdfe960fc5d2217ae199ac68')")
            db.fill()
            db.version = 1
        }
    }

    private fun SQLiteDatabase.notebook(n: Notebook) = insertOrThrow("notebook", null, ContentValues().apply {
        put("id", n.id); put("name", n.name); put("cover", n.cover); put("page_type", n.pageType.name)
        put("spacing_mm", n.spacingMm); put("paper_color", n.paperColor.name); put("updated_at", n.updatedAt)
    })

    private fun SQLiteDatabase.page(id: Long, notebookId: Long, idx: Int, strokes: ByteArray) =
        insertOrThrow("page", null, ContentValues().apply {
            put("id", id); put("notebook_id", notebookId); put("idx", idx); put("strokes", strokes)
        })

    @Test
    fun v3PagesSurviveWithoutPdfBackground() = runBlocking<Unit> {
        val blob = Random(4).nextBytes(2 * 1024 * 1024 + 9)
        // createSql disalin dari app/schemas/id.nulis.NulisDb/3.json.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `notebook` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `cover` TEXT NOT NULL, `page_type` TEXT NOT NULL, `spacing_mm` REAL NOT NULL, `paper_color` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `folder_id` INTEGER, `favorite` INTEGER NOT NULL DEFAULT 0, `deleted_at` INTEGER, `page_size` TEXT NOT NULL DEFAULT 'A4', `landscape` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`folder_id`) REFERENCES `folder`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_notebook_folder_id` ON `notebook` (`folder_id`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `page` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `notebook_id` INTEGER NOT NULL, `idx` INTEGER NOT NULL, `strokes` BLOB NOT NULL, `bookmarked` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`notebook_id`) REFERENCES `notebook`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_page_notebook_id_idx` ON `page` (`notebook_id`, `idx`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `folder` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `deleted_at` INTEGER)")
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'd2e247f07a11d7999d1c43ee3eb09257')")
            db.notebook(Notebook(1, "Miaw", "2", PageType.DOT, 5f, PaperColor.BLUE, 100))
            db.page(3, 1, COVER_IDX, encodePage(emptyList()))
            db.page(4, 1, 0, blob)
            db.execSQL("UPDATE page SET bookmarked = 1 WHERE id = 4")
            db.version = 3
        }

        val db = Room.databaseBuilder(context, NulisDb::class.java, file.absolutePath).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            val dao = db.dao()
            assertEquals("Miaw", dao.notebook(1)!!.name)
            assertEquals(3L, dao.coverPage(1))
            assertEquals(listOf(PageRef(4, 0, bookmarked = true, pdfPage = null, ratio = null)), dao.pages(1))
            assertArrayEquals(blob, dao.strokes(4))
        } finally {
            db.close()
        }
    }

    @Test
    fun v2PagesSurviveAndGainBookmarkOff() = runBlocking {
        val blob = Random(3).nextBytes(2 * 1024 * 1024 + 5)
        // createSql disalin dari app/schemas/id.nulis.NulisDb/2.json.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `notebook` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `cover` TEXT NOT NULL, `page_type` TEXT NOT NULL, `spacing_mm` REAL NOT NULL, `paper_color` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `folder_id` INTEGER, `favorite` INTEGER NOT NULL DEFAULT 0, `deleted_at` INTEGER, `page_size` TEXT NOT NULL DEFAULT 'A4', `landscape` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`folder_id`) REFERENCES `folder`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_notebook_folder_id` ON `notebook` (`folder_id`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `page` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `notebook_id` INTEGER NOT NULL, `idx` INTEGER NOT NULL, `strokes` BLOB NOT NULL, FOREIGN KEY(`notebook_id`) REFERENCES `notebook`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_page_notebook_id_idx` ON `page` (`notebook_id`, `idx`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `folder` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `deleted_at` INTEGER)")
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '50c643520adf4d0834179dfff4a65e86')")
            db.notebook(Notebook(1, "Miaw", "2", PageType.DOT, 5f, PaperColor.BLUE, 100))
            db.page(3, 1, COVER_IDX, encodePage(emptyList()))
            db.page(4, 1, 0, blob)
            db.version = 2
        }

        val db = Room.databaseBuilder(context, NulisDb::class.java, file.absolutePath).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            val dao = db.dao()
            assertEquals("Miaw", dao.notebook(1)!!.name)
            assertEquals(3L, dao.coverPage(1))
            assertEquals(listOf(PageRef(4, 0, bookmarked = false)), dao.pages(1))
            assertArrayEquals(blob, dao.strokes(4))
            dao.setBookmark(4, true)
            assertTrue(dao.pages(1).single().bookmarked)
        } finally {
            db.close()
        }
    }

    @Test
    fun v4PagesGetEmptyObjectsAndKeepTheirStrokes() = runBlocking {
        val blob = Random(3).nextBytes(2000)
        // Skema v4 persis seperti yang diekspor di app/schemas/id.nulis.NulisDb/4.json.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE `notebook` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `cover` TEXT NOT NULL, `page_type` TEXT NOT NULL, `spacing_mm` REAL NOT NULL, `paper_color` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `folder_id` INTEGER, `favorite` INTEGER NOT NULL DEFAULT 0, `deleted_at` INTEGER, `page_size` TEXT NOT NULL DEFAULT 'A4', `landscape` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`folder_id`) REFERENCES `folder`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
            db.execSQL("CREATE INDEX `index_notebook_folder_id` ON `notebook` (`folder_id`)")
            db.execSQL("CREATE TABLE `page` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `notebook_id` INTEGER NOT NULL, `idx` INTEGER NOT NULL, `strokes` BLOB NOT NULL, `bookmarked` INTEGER NOT NULL DEFAULT 0, `pdf_page` INTEGER, `ratio` REAL, FOREIGN KEY(`notebook_id`) REFERENCES `notebook`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX `index_page_notebook_id_idx` ON `page` (`notebook_id`, `idx`)")
            db.execSQL("CREATE TABLE `folder` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `deleted_at` INTEGER)")
            db.execSQL("INSERT INTO notebook (id, name, cover, page_type, spacing_mm, paper_color, updated_at) VALUES (1, 'Lama', '2', 'DOT', 5, 'BLUE', 100)")
            db.execSQL("INSERT INTO page (id, notebook_id, idx, strokes, bookmarked) VALUES (4, 1, 0, ?, 1)", arrayOf(blob))
            db.version = 4
        }

        val db = Room.databaseBuilder(context, NulisDb::class.java, file.absolutePath).addMigrations(MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            val dao = db.dao()
            assertEquals(listOf(PageRef(4, 0, bookmarked = true)), dao.pages(1))
            assertArrayEquals(blob, dao.strokes(4))
            assertArrayEquals(ByteArray(0), dao.objects(4))
            val objects = encodeObjects(listOf(PageObject(1f, 2f, 3f, 4f, text = "a", textSize = 50f)))
            assertEquals(1, dao.saveObjects(4, objects, now = 200))
            assertArrayEquals(objects, dao.objects(4))
            assertArrayEquals(blob, dao.strokes(4))
        } finally {
            db.close()
        }
    }

    @Test
    fun v5PagesFollowTheNotebookPaperAndCanBeReordered() = runBlocking {
        val blob = Random(5).nextBytes(2000)
        // Skema v5 persis seperti yang diekspor di app/schemas/id.nulis.NulisDb/5.json.
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE `notebook` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `cover` TEXT NOT NULL, `page_type` TEXT NOT NULL, `spacing_mm` REAL NOT NULL, `paper_color` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `folder_id` INTEGER, `favorite` INTEGER NOT NULL DEFAULT 0, `deleted_at` INTEGER, `page_size` TEXT NOT NULL DEFAULT 'A4', `landscape` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`folder_id`) REFERENCES `folder`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
            db.execSQL("CREATE INDEX `index_notebook_folder_id` ON `notebook` (`folder_id`)")
            db.execSQL("CREATE TABLE `page` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `notebook_id` INTEGER NOT NULL, `idx` INTEGER NOT NULL, `strokes` BLOB NOT NULL, `bookmarked` INTEGER NOT NULL DEFAULT 0, `pdf_page` INTEGER, `ratio` REAL, `objects` BLOB NOT NULL DEFAULT X'', FOREIGN KEY(`notebook_id`) REFERENCES `notebook`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX `index_page_notebook_id_idx` ON `page` (`notebook_id`, `idx`)")
            db.execSQL("CREATE TABLE `folder` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, `deleted_at` INTEGER)")
            db.execSQL("INSERT INTO notebook (id, name, cover, page_type, spacing_mm, paper_color, updated_at) VALUES (1, 'Lama', '2', 'DOT', 5, 'BLUE', 100)")
            db.execSQL("INSERT INTO page (id, notebook_id, idx, strokes) VALUES (4, 1, 0, ?)", arrayOf(blob))
            db.execSQL("INSERT INTO page (id, notebook_id, idx, strokes) VALUES (5, 1, 1, ?)", arrayOf(blob))
            db.version = 5
        }

        val db = Room.databaseBuilder(context, NulisDb::class.java, file.absolutePath).addMigrations(MIGRATION_5_6).build()
        try {
            val dao = db.dao()
            assertEquals(listOf(PageRef(4, 0), PageRef(5, 1)), dao.pages(1))
            assertArrayEquals(blob, dao.strokes(4))
            dao.setPageTemplate(4, PageType.TODO, 8f, now = 200)
            dao.movePage(1, 4, 1, now = 201)
            assertEquals(listOf(PageRef(5, 0), PageRef(4, 1, pageType = PageType.TODO, spacingMm = 8f)), dao.pages(1))
        } finally {
            db.close()
        }
    }

    @Test
    fun v1DataSurvivesUnchangedAndOldNotebooksAreA4Portrait() = runBlocking {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..30) inputs.add(InputToolType.STYLUS, 50f + i * 7, 80f + i, i * 5L, pressure = 0.03f * i)
        val written = encodePage(listOf(PageStroke(Stroke(spikeBrushes(size = 5f)[1].second, inputs))))
        val huge = Random(7).nextBytes(3 * 1024 * 1024 + 11) // lewat batas CursorWindow
        val notebooks = listOf(
            Notebook(1, "Fisika ✏️ 'kutip'", "3", PageType.RULED, 7f, PaperColor.WHITE, 100),
            Notebook(4, "Kalkulus", "covers/abc-123", PageType.GRID, 5.5f, PaperColor.PINK, 300),
            Notebook(9, "Kosong", "7", PageType.PLAIN, 7f, PaperColor.GREEN, 200),
        )
        val pages = mapOf(
            1L to listOf(Triple(10L, 0, written), Triple(11L, 1, encodePage(emptyList())), Triple(15L, 2, huge)),
            4L to listOf(Triple(12L, 0, Random(1).nextBytes(999))), // blob rusak pun harus utuh, bukan "diperbaiki"
            9L to emptyList(),
        )
        createV1 {
            notebooks.forEach { notebook(it) }
            pages.forEach { (nb, list) -> list.forEach { (id, idx, blob) -> page(id, nb, idx, blob) } }
        }

        val db = Room.databaseBuilder(context, NulisDb::class.java, file.absolutePath).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            val dao = db.dao()
            for (n in notebooks) {
                // Kolom baru berisi default: A4 tegak, akar, bukan favorit, tidak di sampah.
                assertEquals(n, dao.notebook(n.id))
                val v2 = dao.notebook(n.id)!!
                assertEquals(PageSize.A4, v2.pageSize)
                assertEquals(false, v2.landscape)

                val expected = pages.getValue(n.id)
                assertEquals(expected.map { PageRef(it.first, it.second) }, dao.pages(n.id))
                for ((id, _, blob) in expected) assertArrayEquals("halaman $id", blob, dao.strokes(id))

                val cover = dao.coverPage(n.id)
                assertNotNull("cover ${n.id}", cover)
                assertTrue(decodePage(dao.strokes(cover!!)!!).isEmpty())
            }
            assertEquals(notebooks.sortedByDescending { it.updatedAt }, dao.notebooks(folderId = null, byName = false).first())

            val sql = db.openHelper.writableDatabase
            sql.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
            sql.query("PRAGMA integrity_check").use { it.moveToFirst(); assertEquals("ok", it.getString(0)) }

            // Tetap bisa ditulisi: halaman baru melanjutkan urutan lama, cover tidak mengganggu.
            dao.addPage(1, now = 400)
            assertEquals(listOf(0, 1, 2, 3), dao.pages(1).map { it.idx })
            assertEquals(1, dao.savePage(dao.coverPage(1)!!, written, now = 401))
            assertArrayEquals(written, dao.strokes(dao.coverPage(1)!!))
        } finally {
            db.close()
        }
    }
}
