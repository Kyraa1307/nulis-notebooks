package id.nulis

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Geometri murni untuk bentuk otomatis dan lasso, supaya bisa diuji di JVM.

const val HOLD_MS = 500L
private const val MIN_SHAPE = 60f // diagonal, satuan halaman (6 mm): di bawah ini dianggap tulisan
private const val SAMPLES = 64
// shortcut: ambang hasil setelan pada gambar sintetis; naikkan/turunkan sesudah dicoba dengan pena asli.
private const val MAX_ERROR = 0.03f // rata-rata simpangan / diagonal

/** Ujung pena diam (tidak keluar dari [slop]) selama [HOLD_MS] sebelum diangkat. */
fun heldStill(points: List<Offset>, times: LongArray, slop: Float): Boolean {
    val end = points.lastOrNull() ?: return false
    val since = points.indexOfLast { (it - end).getDistance() > slop } + 1
    return times.last() - times[since] >= HOLD_MS
}

/** Garis (2 titik) atau bentuk tertutup (titik awal diulang di akhir); null = tidak yakin, biarkan aslinya. */
fun recognizeShape(points: List<Offset>): List<Offset>? {
    if (points.size < 2) return null
    val p = resample(points)
    val diagonal = Offset(p.maxOf { it.x } - p.minOf { it.x }, p.maxOf { it.y } - p.minOf { it.y }).getDistance()
    if (diagonal < MIN_SHAPE) return null
    val length = length(p)
    val a = p.first()
    val b = p.last()
    val chord = (b - a).getDistance()
    if (length <= 1.15f * chord && p.all { distance(it, a, b) <= 0.05f * chord }) return listOf(points.first(), points.last())
    if (chord > 0.2f * length) return null

    // Kotak pembungkus terkecil memberi arah persegi sekaligus sumbu elips.
    var angle = (0 until 90).minBy { deg ->
        val r = p.map { rotate(it, -radians(deg)) }
        (r.maxOf { it.x } - r.minOf { it.x }) * (r.maxOf { it.y } - r.minOf { it.y })
    }
    if (angle < 5 || angle > 85) angle = 0 // hampir tegak: tegakkan
    val r = p.map { rotate(it, -radians(angle)) }
    val left = r.minOf { it.x }
    val right = r.maxOf { it.x }
    val top = r.minOf { it.y }
    val bottom = r.maxOf { it.y }
    val w = right - left
    val h = bottom - top
    if (minOf(w, h) < 0.12f * maxOf(w, h)) return null // pipih: coretan bolak-balik

    val rectangle = listOf(Offset(left, top), Offset(right, top), Offset(right, bottom), Offset(left, bottom))
    val ellipse = List(72) {
        val t = radians(it * 5)
        Offset((left + right) / 2 + w / 2 * cos(t), (top + bottom) / 2 + h / 2 * sin(t))
    }
    val candidates = listOf(rectangle, ellipse).map { c -> c.map { rotate(it, radians(angle)) } } + listOf(largestTriangle(p))
    val (best, error) = candidates.map { c ->
        val outline = c + c.first()
        val ratio = length / length(outline)
        // Dua arah: goresan harus menempel di bentuk, dan seluruh bentuk harus terlewati goresan.
        val error = if (ratio < 0.75f || ratio > 1.3f) Float.MAX_VALUE
        else maxOf(meanDistance(p, outline), meanDistance(resample(outline), p)) / diagonal
        outline to error
    }.minBy { it.second }
    return best.takeIf { error <= MAX_ERROR }
}

/** Lasso: lebih dari separuh titik ada di dalam [polygon] (even-odd). */
fun mostlyInside(points: List<Offset>, polygon: List<Offset>): Boolean {
    if (polygon.size < 3) return false
    return points.count { p ->
        var inside = false
        var a = polygon.last()
        for (b in polygon) {
            if ((a.y > p.y) != (b.y > p.y) && p.x < a.x + (p.y - a.y) / (b.y - a.y) * (b.x - a.x)) inside = !inside
            a = b
        }
        inside
    } * 2 > points.size
}

private fun radians(deg: Int) = (deg * PI / 180).toFloat()

private fun rotate(p: Offset, a: Float) = Offset(p.x * cos(a) - p.y * sin(a), p.x * sin(a) + p.y * cos(a))

private fun length(p: List<Offset>) = p.zipWithNext { a, b -> (b - a).getDistance() }.sum()

/** [SAMPLES] titik berjarak sama sepanjang garis. */
private fun resample(p: List<Offset>): List<Offset> {
    val step = length(p) / (SAMPLES - 1)
    if (step <= 0f) return p
    var i = 1
    var before = 0f // panjang sampai p[i - 1]
    return List(SAMPLES) { k ->
        val at = k * step
        while (i < p.size - 1 && before + (p[i] - p[i - 1]).getDistance() < at) {
            before += (p[i] - p[i - 1]).getDistance()
            i++
        }
        val segment = (p[i] - p[i - 1]).getDistance()
        if (segment == 0f) p[i] else p[i - 1] + (p[i] - p[i - 1]) * ((at - before) / segment).coerceIn(0f, 1f)
    }
}

private fun distance(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val len = ab.getDistanceSquared()
    val t = if (len == 0f) 0f else (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / len).coerceIn(0f, 1f)
    return (p - (a + ab * t)).getDistance()
}

private fun meanDistance(points: List<Offset>, line: List<Offset>) =
    points.sumOf { p -> (1 until line.size).minOf { distance(p, line[it - 1], line[it]) }.toDouble() }.toFloat() / points.size

private fun largestTriangle(p: List<Offset>): List<Offset> {
    var best = listOf(p[0], p[0], p[0])
    var area = 0f
    for (i in p.indices) for (j in i + 1 until p.size) for (k in j + 1 until p.size) {
        val s = abs((p[j].x - p[i].x) * (p[k].y - p[i].y) - (p[k].x - p[i].x) * (p[j].y - p[i].y))
        if (s > area) {
            area = s
            best = listOf(p[i], p[j], p[k])
        }
    }
    return best
}
