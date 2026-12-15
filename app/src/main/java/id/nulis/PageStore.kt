package id.nulis

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

private const val RETRY_MS = 2000L

/**
 * Simpan dan muat goresan halaman, satu per satu (Mutex) di luar main thread.
 * Antrean memegang snapshot terakhir goresan dan objek tiap halaman; muat menunggu antrean kosong dulu supaya tidak membaca blob basi.
 * Hidup sepanjang proses: simpanan tetap jalan walau editor ditutup atau tabnya pindah.
 */
class PageStore(private val dao: NulisDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    // Kunci: (halaman, true = objek / false = goresan). Nilai di-encode di luar main thread saat ditulis.
    private val pending = LinkedHashMap<Pair<Long, Boolean>, () -> ByteArray>()

    /** true selama ada halaman yang gagal disimpan (dicoba ulang otomatis). */
    val failing = MutableStateFlow(false)

    fun save(pageId: Long, strokes: List<PageStroke>) = queue(pageId to false) { encodePage(strokes) }

    fun saveObjects(pageId: Long, objects: List<PageObject>) = queue(pageId to true) { encodeObjects(objects) }

    private fun queue(key: Pair<Long, Boolean>, bytes: () -> ByteArray) {
        synchronized(pending) { pending[key] = bytes }
        scope.launch { flush() }
    }

    suspend fun flush() {
        withContext(Dispatchers.IO) { mutex.withLock { drain() } }
    }

    /**
     * Hapus halaman di antrean yang sama dengan simpanan: tidak ada tulisan yang berjalan bersamaan,
     * dan snapshot halaman yang terhapus dibuang. false = ditolak, lihat [NulisDao.deletePages].
     */
    suspend fun delete(notebookId: Long, ids: Set<Long>): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        mutex.withLock {
            drain()
            dao.deletePages(notebookId, ids, System.currentTimeMillis()).also { done ->
                // Sesudah berhasil saja: kalau hapus gagal, snapshot yang belum tersimpan tidak boleh hilang.
                if (done) synchronized(pending) { pending.keys.removeAll { it.first in ids } }
            }
        }
    }

    /** null = halamannya tidak ada. IOException = blob rusak atau simpanan sebelumnya belum masuk: jangan ditimpa. */
    @Throws(IOException::class)
    suspend fun load(pageId: Long): List<PageStroke>? = saved { dao.strokes(pageId)?.let { decodePage(it) } }

    /** Kosong kalau halamannya tidak punya objek (atau tidak ada). IOException seperti [load]. */
    @Throws(IOException::class)
    suspend fun loadObjects(pageId: Long): List<PageObject> = saved { dao.objects(pageId)?.let { decodeObjects(it) }.orEmpty() }

    /** Isi [p] dari database. Gagal = ditandai rusak dan tetap tidak bisa ditulisi. */
    suspend fun fill(p: PageState) {
        try {
            p.objects = loadObjects(p.id)
            p.strokes = load(p.id) ?: throw IOException("halaman ${p.id} tidak ada")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Nulis", "halaman ${p.id} gagal dimuat", e)
            p.broken = true
        }
    }

    /** Jalankan [block] sesudah antrean tersimpan, tanpa simpanan baru berjalan bersamaan. IOException = antrean gagal disimpan. */
    suspend fun <T> saved(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!drain()) throw IOException("simpanan sebelumnya belum berhasil")
            block()
        }
    }

    /** Dipanggil dengan [mutex] terpegang. false = ada yang gagal (sudah dijadwalkan ulang). */
    private suspend fun drain(): Boolean {
        while (true) {
            val (key, bytes) = synchronized(pending) {
                val first = pending.entries.firstOrNull() ?: return@synchronized null
                pending.remove(first.key)
                first.key to first.value
            } ?: break
            val (id, objects) = key
            try {
                val now = System.currentTimeMillis()
                if (objects) dao.saveObjects(id, bytes(), now) else dao.savePage(id, bytes(), now)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nulis", "halaman $id gagal disimpan", e)
                // Snapshot yang lebih baru (kalau sudah masuk antrean) menang.
                synchronized(pending) { pending.putIfAbsent(key, bytes) }
                failing.value = true
                scope.launch { delay(RETRY_MS); flush() }
                return false
            }
        }
        failing.value = false
        return true
    }

    companion object {
        @Volatile
        private var instance: PageStore? = null

        fun get(context: Context): PageStore = instance ?: synchronized(this) {
            instance ?: PageStore(NulisDb.get(context).dao()).also { instance = it }
        }
    }
}
