package id.nulis

/** Isi halaman yang bisa dibatalkan. */
class PageContent(val strokes: List<PageStroke>, val objects: List<PageObject>)

/** Riwayat ubah halaman. Satu langkah = semua halaman yang berubah dalam satu gerakan pena ([commit]). */
class History<T>(private val limit: Int = 100) {
    private val done = ArrayDeque<Map<Long, Pair<T, T>>>()
    private val undone = ArrayDeque<Map<Long, Pair<T, T>>>()
    private var open = LinkedHashMap<Long, Pair<T, T>>()

    val canUndo get() = done.isNotEmpty() || open.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()

    fun record(page: Long, before: T, after: T) {
        open[page] = (open[page]?.first ?: before) to after
        undone.clear()
    }

    fun commit() {
        if (open.isEmpty()) return
        done.addLast(open)
        if (done.size > limit) done.removeFirst()
        open = LinkedHashMap()
    }

    /** Buang langkah yang masih terbuka (sesi ketik yang ujungnya tidak mengubah apa pun). */
    fun discard() = open.clear()

    /** Halaman dihapus: bagiannya dibuang dari riwayat supaya undo/redo tidak jadi langkah kosong. */
    fun forget(pages: Set<Long>) {
        commit()
        for (steps in listOf(done, undone)) {
            val kept = steps.map { it - pages }.filter { it.isNotEmpty() }
            steps.clear()
            steps.addAll(kept)
        }
    }

    /** Isi halaman yang harus dipasang kembali; null = tidak ada yang bisa dibatalkan. */
    fun undo(): Map<Long, T>? {
        commit()
        val step = done.removeLastOrNull() ?: return null
        undone.addLast(step)
        return step.mapValues { it.value.first }
    }

    fun redo(): Map<Long, T>? {
        val step = undone.removeLastOrNull() ?: return null
        done.addLast(step)
        return step.mapValues { it.value.second }
    }
}
