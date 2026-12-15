package id.nulis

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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // In-memory dan folder sendiri: data user tidak pernah disentuh.
    private val dbs = mutableListOf<NulisDb>()
    private val root = File(context.cacheDir, "backup-test").apply { deleteRecursively() }

    private inner class App(name: String) {
        val db = Room.inMemoryDatabaseBuilder(context, NulisDb::class.java).build().also { dbs += it }
        val dao = db.dao()
        val store = PageStore(dao)
        val files = File(root, "$name/files").apply { mkdirs() }
        val cache = File(root, "$name/cache").apply { mkdirs() }

        suspend fun backup() = ByteArrayOutputStream().also { writeBackup(db, store, files, it) }.toByteArray()
        suspend fun restore(zip: ByteArray) = restoreBackup(db, files, cache) { ByteArrayInputStream(zip) }

        /** Semua isi (tanpa id dan path acak) plus byte goresan dan file. */
        suspend fun snapshot(): List<String> {
            val folders = dao.allFolders().associateBy { it.id }
            val books = dao.allNotebooks().map { n ->
                val file = File(files, n.cover).takeIf { it.isFile }
                // Nama foto diacak saat pulihkan: bandingkan isinya.
                suspend fun objects(page: Long) = decodeObjects(dao.objects(page)!!).map {
                    if (it.isPhoto) it.copy(image = File(files, it.image).readBytes().contentToString()) else it
                }
                val shown = n.copy(id = 0, folderId = null, cover = if (file == null) n.cover else n.cover.substringBefore('/'))
                val pages = dao.allPages(n.id).map { "${it.copy(id = 0)} ${dao.strokes(it.id)!!.contentHashCode()} ${objects(it.id)}" }
                "$shown ${folders[n.folderId]?.copy(id = 0)} ${file?.readBytes()?.contentHashCode()} $pages"
            }
            return (books + folders.values.map { it.copy(id = 0).toString() }).sorted()
        }

        fun leftovers() = files.walk().plus(cache.walk()).filter { it.isFile }.map { it.path }.toSet()
    }

    @After
    fun close() {
        dbs.forEach { it.close() }
        root.deleteRecursively()
    }

    private fun stroke(): PageStroke {
        val inputs = MutableStrokeInputBatch()
        for (i in 0..10) inputs.add(InputToolType.STYLUS, 50f + i * 10f, 100f, i * 4L, pressure = 0.5f)
        return PageStroke(Stroke(spikeBrushes(size = 5f)[0].second, inputs))
    }

    private val big = ByteArray(5 * 1024 * 1024) { (it * 31).toByte() } // lebih besar dari satu CursorWindow

    private suspend fun App.seed() {
        val folder = dao.insert(Folder(name = "Kuliah", updatedAt = 5))
        dao.insert(Folder(name = "Buang", updatedAt = 6, deletedAt = 7))
        val photo = saveCover(files, ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        val a = dao.createNotebook(
            Notebook(
                name = "A \"kutip\" é", cover = photo, pageType = PageType.CORNELL, spacingMm = 6.5f,
                paperColor = PaperColor.DARK, updatedAt = 10, folderId = folder, favorite = true,
                pageSize = PageSize.A5, landscape = true,
            ),
        )
        val first = dao.pages(a).single()
        dao.setBookmark(first.id, true)
        dao.setPageTemplate(first.id, PageType.TODO, 8.5f, now = 10)
        dao.updateStrokes(first.id, big) // blob apa adanya: tidak boleh di-decode
        val image = IMAGE_DIR + UUID.randomUUID()
        File(files, "images").mkdirs()
        File(files, image).writeBytes(byteArrayOf(4, 5, 6))
        val note = PageObject(1f, 2f, 300f, 60f, text = "catatan é", textSize = 50f, color = -1)
        dao.updateObjects(first.id, encodeObjects(listOf(note, PageObject(5f, 6f, 70f, 80f, image = image))))
        File(files, "pdf").mkdirs()
        File(files, "pdf/x.pdf").writeBytes(byteArrayOf(9, 8, 7))
        dao.createPdfNotebook(
            Notebook(
                name = "B", cover = "pdf/x.pdf", pageType = PageType.PLAIN, spacingMm = 7f,
                paperColor = PaperColor.WHITE, updatedAt = 11, deletedAt = 12,
            ),
            listOf(1.4142135f, 0.5f),
        )
    }

    @Test
    fun roundTripKeepsEverythingIncludingQueuedStrokes() = runBlocking<Unit> {
        val old = App("old").apply { seed() }
        val pdfBook = old.dao.allNotebooks().first { it.name == "B" }
        val queued = old.dao.pages(pdfBook.id)[1].id
        old.store.save(queued, listOf(stroke()))
        val zip = old.backup()

        val new = App("new")
        assertEquals(2, new.restore(zip))
        assertEquals(old.snapshot(), new.snapshot())
        val restored = new.dao.allNotebooks().first { it.name == "B" }
        assertArrayEquals(old.dao.strokes(queued), new.dao.strokes(new.dao.pages(restored.id)[1].id))
        assertEquals(1, decodePage(new.dao.strokes(new.dao.pages(restored.id)[1].id)!!).size)
        assertTrue(new.cache.walk().none { it.isFile })
    }

    @Test
    fun restoreOnlyAddsAndNeverTouchesExistingData() = runBlocking<Unit> {
        val app = App("a").apply { seed() }
        val zip = app.backup()
        val books = app.dao.allNotebooks()
        val folders = app.dao.allFolders()
        val before = app.snapshot()
        val files = app.leftovers()

        app.restore(zip)

        assertEquals(books, app.dao.allNotebooks().filter { n -> books.any { it.id == n.id } })
        assertEquals(folders, app.dao.allFolders().filter { f -> folders.any { it.id == f.id } })
        assertEquals((before + before).sorted(), app.snapshot())
        assertTrue(app.leftovers().containsAll(files))
        assertEquals(files.size * 2, app.leftovers().size)
        assertEquals(app.dao.allNotebooks().size, app.dao.allNotebooks().map { it.cover }.toSet().size)
    }

    private fun entries(zip: ByteArray): List<Pair<String, ByteArray>> = ZipInputStream(ByteArrayInputStream(zip)).use { input ->
        generateSequence { input.nextEntry }.map { it.name to input.readBytes() }.toList()
    }

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> for ((name, bytes) in entries) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
    }.toByteArray()

    @Test
    fun badBackupsAreRejectedWithoutLeavingAnything() = runBlocking<Unit> {
        val source = App("source").apply { seed() }
        val good = source.backup()
        val parts = entries(good)
        val json = String(parts[0].second)
        fun manifest(from: String, to: String) = zip(listOf("data.json" to json.replace(from, to).toByteArray()) + parts.drop(1))
        assertTrue(json.contains("\"CORNELL\"") && json.contains("\"version\":3"))

        val bomb = ByteArray(65 * 1024 * 1024)
        val firstPage = parts[1].first
        val bad = mapOf(
            "bukan zip" to "halo".toByteArray(),
            "zip asing" to zip(listOf("foto.jpg" to byteArrayOf(1))),
            "terpotong" to good.copyOf(good.size / 2),
            "entri hilang" to zip(parts.dropLast(1)),
            "path traversal" to zip(parts + ("../../files/jahat" to byteArrayOf(1))),
            "entri tak dikenal" to zip(parts + ("jahat" to byteArrayOf(1))),
            "versi baru" to manifest("\"version\":3", "\"version\":4"),
            "enum asing" to manifest("\"CORNELL\"", "\"HOLOGRAM\""),
            "folder tak ada" to manifest("\"folderId\":", "\"folderId\":999"),
            "manifes raksasa" to zip(listOf("data.json" to ByteArray(17 * 1024 * 1024) { ' '.code.toByte() })),
            "bom halaman" to zip(parts.map { (name, bytes) -> name to if (name == firstPage) bomb else bytes }),
        )
        val target = App("target").apply { seed() }
        val before = target.snapshot()
        val files = target.leftovers()
        for ((what, bytes) in bad) {
            try {
                target.restore(bytes)
                fail("$what harus ditolak")
            } catch (e: BackupException) {
                assertTrue(what, e.message!!.isNotBlank())
                if (what == "versi baru") assertTrue(e.message!!.contains("lebih baru"))
            }
            assertEquals(what, before, target.snapshot())
            assertEquals(what, files, target.leftovers())
        }
        assertEquals(false, File(root, "target/files/jahat").exists())
    }

    @Test
    fun versionOneBackupStillRestores() = runBlocking<Unit> {
        val old = App("old")
        old.dao.createNotebook(
            Notebook(name = "Lama", cover = "1", pageType = PageType.RULED, spacingMm = 7f, paperColor = PaperColor.WHITE, updatedAt = 1),
        )
        // Bentuk versi 1: tanpa "images" dan tanpa "objects" per halaman.
        val parts = entries(old.backup())
        val json = String(parts[0].second).replace("\"version\":3", "\"version\":1")
            .replace("\"images\":[],", "").replace(",\"objects\":false", "")
        assertTrue(!json.contains("images") && !json.contains("objects"))
        val new = App("new")
        assertEquals(1, new.restore(zip(listOf("data.json" to json.toByteArray()) + parts.drop(1))))
        assertEquals(old.snapshot(), new.snapshot())
    }

    @Test
    fun sweepDeletesOnlyUnusedPhotos() = runBlocking<Unit> {
        val app = App("a").apply { seed() }
        val used = File(app.files, "images").listFiles()!!.single()
        val orphan = File(app.files, IMAGE_DIR + UUID.randomUUID()).apply { writeBytes(byteArrayOf(1)) }
        sweepImages(app.dao, listOf(used, orphan))
        assertTrue(used.exists())
        assertTrue(!orphan.exists())
    }

    @Test
    fun missingFileFailsTheBackup() = runBlocking<Unit> {
        val app = App("a").apply { seed() }
        File(app.files, "pdf/x.pdf").delete()
        try {
            app.backup()
            fail("cadangan tidak lengkap tidak boleh sukses")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("B"))
        }
        assertEquals(2, app.dao.search("", byName = false).first().size + app.dao.trashedNotebooks().first().size)
    }
}
