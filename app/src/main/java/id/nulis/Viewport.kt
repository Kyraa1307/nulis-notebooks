package id.nulis

import androidx.compose.ui.geometry.Offset
import kotlin.math.ceil
import kotlin.math.sqrt

/** Satuan halaman = 0,1 mm. Goresan disimpan dalam satuan ini, relatif ke pojok kiri atas halamannya. */
const val UNITS_PER_MM = 10f

private const val MIN_GAP = 60f
private const val PDF_STEP = 512
private const val PDF_MAX_SIDE = 4096
// shortcut: satu bitmap per halaman maks. 8 juta piksel (~32 MB), agak lunak di zoom tinggi; render per petak kalau kurang tajam.
private const val PDF_MAX_PIXELS = 8_000_000f
private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 5f

/** Seberapa jauh (bagian dari tinggi layar) halaman terakhir boleh ditarik lewat, dan batas untuk menambah halaman. */
private const val MAX_PULL = 0.5f
const val ADD_PAGE_PULL = 0.2f

/**
 * Ukuran halaman dan susunannya ke bawah dalam "dunia": halaman i mulai di y = [top] (i).
 * Satu-satunya tempat ukuran halaman ditentukan.
 */
data class PageLayout(
    val width: Float,
    /** Tinggi halaman biasa. */
    val height: Float,
    /** Tinggi tiap halaman berurutan (halaman PDF beda-beda); null atau tidak ada = [height]. */
    val heights: List<Float?> = emptyList(),
) {
    val pitch = pitchOf(height)
    val gap get() = pitch - height

    private val tops = heights.runningFold(0f) { y, h -> y + pitchOf(h ?: height) }.toFloatArray()

    // Pitch dibulatkan ke kelipatan tile tekstur pensil: butirnya tidak bergeser saat goresan dipindah ke koordinat halaman.
    private fun pitchOf(h: Float) = ceil((h + MIN_GAP) / GRAIN_TILE) * GRAIN_TILE

    fun height(i: Int) = heights.getOrNull(i) ?: height

    fun top(i: Int) = if (i < tops.size) tops[i] else tops.last() + (i - heights.size) * pitch

    /** Halaman tempat titik dunia [worldY] berada; celah ikut halaman di atasnya; di luar tumpukan dijepit ke halaman pertama/terakhir. */
    fun indexAt(worldY: Float, count: Int): Int {
        var low = 0
        var high = count - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (top(mid) <= worldY) low = mid else high = mid - 1
        }
        return low
    }

    fun toPage(world: Offset, i: Int) = Offset(world.x, world.y - top(i))

    companion object {
        val A4 = of(PageSize.A4, landscape = false)

        fun of(size: PageSize, landscape: Boolean): PageLayout {
            val w = size.widthMm * UNITS_PER_MM
            val h = size.heightMm * UNITS_PER_MM
            return if (landscape) PageLayout(h, w) else PageLayout(w, h)
        }
    }
}

/** Posisi layar: ([x], [y]) = titik dunia di pojok kiri atas layar. Zoom 1 = lebar halaman pas selebar layar. */
data class Viewport(val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f) {
    /** Titik antara posisi ini (t = 0) dan [to] (t = 1), untuk animasi. */
    fun towards(to: Viewport, t: Float) =
        Viewport(zoom + (to.zoom - zoom) * t, x + (to.x - x) * t, y + (to.y - y) * t)

    /** Piksel layar per satuan halaman. */
    fun scale(layout: PageLayout, widthPx: Float) = widthPx / layout.width * zoom

    fun toWorld(screen: Offset, scale: Float) = Offset(screen.x / scale + x, screen.y / scale + y)

    /** Titik dunia di bawah [from] pindah ke bawah [to], zoom dikali [factor]. */
    fun panZoom(from: Offset, to: Offset, factor: Float, layout: PageLayout, widthPx: Float): Viewport {
        val s = scale(layout, widthPx)
        val z = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val s2 = s * z / zoom
        return Viewport(z, x + from.x / s - to.x / s2, y + from.y / s - to.y / s2)
    }

    /** Jepit supaya halaman tetap terlihat; [pulling] = boleh ditarik lewat halaman terakhir (selama jari menempel). */
    fun clamped(layout: PageLayout, widthPx: Float, heightPx: Float, pages: Int, pulling: Boolean): Viewport {
        val s = scale(layout, widthPx)
        val w = widthPx / s
        val h = heightPx / s
        val nx = if (w >= layout.width) (layout.width - w) / 2 else x.coerceIn(0f, layout.width - w)
        val bottom = maxBottom(layout, h, pages)
        return copy(x = nx, y = y.coerceIn(-layout.gap, bottom + if (pulling) MAX_PULL * h else 0f))
    }

    /** Seberapa jauh halaman terakhir ditarik lewat, sebagai bagian dari tinggi layar (0 = tidak). */
    fun pull(layout: PageLayout, widthPx: Float, heightPx: Float, pages: Int): Float {
        val h = heightPx / scale(layout, widthPx)
        return ((y - maxBottom(layout, h, pages)) / h).coerceAtLeast(0f)
    }

    private fun maxBottom(layout: PageLayout, visibleH: Float, pages: Int) =
        maxOf(-layout.gap, layout.top(pages) - visibleH)
}

/** Lebar bitmap untuk halaman PDF yang tampil selebar [shownPx] dengan tinggi/lebar [ratio]: berjenjang dan berbatas. */
fun pdfWidth(shownPx: Float, ratio: Float): Int {
    val stepped = ceil(shownPx / PDF_STEP).toInt().coerceAtLeast(1) * PDF_STEP
    return pdfExportWidth(stepped.toFloat(), ratio)
}

/** [wantPx] dijepit ke batas ukuran bitmap, tanpa jenjang. */
fun pdfExportWidth(wantPx: Float, ratio: Float): Int {
    val cap = minOf(sqrt(PDF_MAX_PIXELS / ratio), PDF_MAX_SIDE / ratio, PDF_MAX_SIDE.toFloat())
    return minOf(wantPx, cap).toInt().coerceAtLeast(1)
}
