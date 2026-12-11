package id.nulis

// Pilihan alat editor dan penyimpanannya. Logika murni (tanpa Android/Ink) supaya bisa diuji di JVM.

// Nama enum tersimpan di SharedPreferences. Ukuran: satuan halaman (0,1 mm); penghapus: radius dalam dp layar.
enum class Tool(
    val label: String,
    val minSize: Float,
    val maxSize: Float,
    private val presets: List<Float>,
    private val color: Int,
) {
    PEN("Pena", 1f, 30f, listOf(3f, 5f, 8f), 0xFF111111.toInt()),
    PENCIL("Pensil", 2f, 40f, listOf(3f, 5f, 9f), 0xFF1A1A1A.toInt()),
    HIGHLIGHTER("Stabilo", 15f, 150f, listOf(40f, 60f, 90f), 0xFFFFD600.toInt()),
    CALLIGRAPHY("Kaligrafi", 8f, 90f, listOf(15f, 25f, 40f), 0xFF111111.toInt()),
    ERASER("Penghapus", 2f, 60f, listOf(6f, 12f, 24f), 0);

    val default get() = ToolSetting(presets, if (name == "ERASER") 0 else 1, color)
}

data class ToolSetting(val presets: List<Float>, val selected: Int, val color: Int) {
    val size get() = presets[selected]

    /** Slider mengubah preset yang sedang dipilih. */
    fun withSize(size: Float) = copy(presets = presets.mapIndexed { i, old -> if (i == selected) size else old })
}

const val MAX_FAVORITES = 8

data class ToolSettings(
    val pen: Tool = Tool.PEN,
    val wholeStroke: Boolean = true,
    val pencilOpacity: Float = 1f,
    val favorites: List<Int> = listOf(0xFF111111, 0xFF1565C0, 0xFFC62828, 0xFF2E7D32, 0xFFFFD600).map { it.toInt() },
    private val changed: Map<Tool, ToolSetting> = emptyMap(),
) {
    fun of(tool: Tool) = changed[tool] ?: tool.default

    fun update(tool: Tool, change: (ToolSetting) -> ToolSetting) = copy(changed = changed + (tool to change(of(tool))))

    fun encode() = buildString {
        appendLine("pen=${pen.name}")
        appendLine("whole=$wholeStroke")
        appendLine("opacity=$pencilOpacity")
        appendLine("fav=${favorites.joinToString(",")}")
        for ((t, s) in changed) appendLine("${t.name}=${s.presets.joinToString(",")};${s.selected};${s.color}")
    }

    companion object {
        /** Isian yang rusak atau tidak ada kembali ke bawaan, satu per satu. */
        fun decode(text: String?): ToolSettings {
            val map = text.orEmpty().lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val d = ToolSettings()
            return ToolSettings(
                pen = Tool.entries.find { it.name == map["pen"] && it != Tool.ERASER } ?: d.pen,
                wholeStroke = map["whole"]?.toBooleanStrictOrNull() ?: d.wholeStroke,
                pencilOpacity = map["opacity"]?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(MIN_OPACITY, 1f) ?: d.pencilOpacity,
                favorites = map["fav"]?.let { f -> f.split(',').mapNotNull { it.toIntOrNull() }.takeIf { it.isNotEmpty() || f.isEmpty() } }
                    ?.take(MAX_FAVORITES) ?: d.favorites,
                changed = Tool.entries.mapNotNull { t -> map[t.name]?.let { setting(t, it) }?.let { t to it } }.toMap(),
            )
        }

        private fun setting(tool: Tool, text: String): ToolSetting? {
            val parts = text.split(';')
            if (parts.size != 3) return null
            val presets = parts[0].split(',').map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
            if (presets.size != 3) return null
            val selected = parts[1].toIntOrNull()?.takeIf { it in 0..2 } ?: return null
            val color = parts[2].toIntOrNull() ?: return null
            return ToolSetting(presets.map { it.coerceIn(tool.minSize, tool.maxSize) }, selected, color)
        }
    }
}

const val MIN_OPACITY = 0.2f

/** "#RRGGBB" (pagar boleh tidak ada) -> warna pekat; null kalau bukan itu. */
fun parseHex(text: String): Int? {
    val h = text.trim().removePrefix("#")
    return if (h.length == 6 && h.all { it.digitToIntOrNull(16) != null }) h.toInt(16) or (0xFF shl 24) else null
}

fun hex(color: Int) = "#" + (color and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

/**
 * Warna tinta yang digambar: hitam/abu gelap menjadi terang di kertas (atau cover) gelap. Yang disimpan tetap warna asli,
 * jadi mengganti warna kertas tidak mengubah data.
 */
fun inkColor(argb: Int, dark: Boolean): Int {
    val r = argb shr 16 and 0xFF
    val g = argb shr 8 and 0xFF
    val b = argb and 0xFF
    return if (dark && maxOf(r, g, b) < 0x50) (argb and (0xFF shl 24)) or 0xF2F2F2 else argb
}
