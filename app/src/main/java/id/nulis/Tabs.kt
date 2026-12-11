package id.nulis

/** Tab notebook yang terbuka, berurutan. [active] null = tab beranda. */
data class Tabs(val open: List<Long> = emptyList(), val active: Long? = null) {
    fun open(id: Long) = Tabs(if (id in open) open else open + id, id)

    /** Tab aktif yang ditutup digantikan tetangga kanan, lalu kiri, lalu beranda. */
    fun close(id: Long): Tabs {
        val i = open.indexOf(id)
        if (i < 0) return this
        val rest = open - id
        return Tabs(rest, if (active == id) rest.getOrNull(i) ?: rest.getOrNull(i - 1) else active)
    }

    /** Tutup tab yang notebooknya sudah tidak tampil (dibuang atau dihapus). */
    fun keepOnly(visible: Set<Long>) = open.filter { it !in visible }.fold(this) { t, id -> t.close(id) }

    fun encode() = open.joinToString(",") + "|" + (active ?: "")

    companion object {
        fun decode(saved: String?): Tabs {
            val parts = saved.orEmpty().split("|")
            val open = parts[0].split(",").mapNotNull { it.toLongOrNull() }.distinct()
            return Tabs(open, parts.getOrNull(1)?.toLongOrNull()?.takeIf { it in open })
        }
    }
}
