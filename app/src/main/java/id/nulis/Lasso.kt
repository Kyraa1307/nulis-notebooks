package id.nulis

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.ink.brush.Brush
import androidx.ink.brush.ExperimentalInkAnimationApi
import androidx.ink.brush.ExperimentalInkBarrelTwistApi
import androidx.ink.geometry.MutableVec
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import kotlin.math.ceil

// Operasi goresan untuk lasso dan bentuk otomatis.

const val DUPLICATE_SHIFT = 60f // 6 mm
private const val MIN_SCALED_BRUSH = 1f // 0,1 mm; jauh di atas epsilon brush, jadi tetap sah untuk Ink

/**
 * Skala saat pegangan di pojok kanan bawah [frame] diseret sejauh [drag], jangkarnya pojok kiri atas.
 * [smallestBrush]: ukuran brush terkecil di pilihan. Hasilnya tidak melewati tepi kanan/bawah halaman.
 */
fun resizeFactor(frame: Rect, drag: Offset, smallestBrush: Float, width: Float, height: Float): Float {
    val diagonal = frame.width * frame.width + frame.height * frame.height
    if (diagonal <= 0f) return 1f
    val min = (MIN_SCALED_BRUSH / smallestBrush).coerceAtMost(1f)
    val max = minOf((width - frame.left) / frame.width, (height - frame.top) / frame.height).coerceAtLeast(1f)
    return (1f + (drag.x * frame.width + drag.y * frame.height) / diagonal).coerceIn(min, max)
}

/** Goresan terpilih di satu halaman. */
class Selection(val page: Long, val items: Set<PageStroke>) {
    val frame: Rect = items.mapNotNull { it.bounds() }
        .reduceOrNull { a, b -> Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
        ?: Rect.Zero

    // Potongan hapus-sebagian tidak bisa diskalakan: shape tersimpannya tidak bisa dibangun ulang dari titik.
    val resizable = items.all { it.shapeBytes == null }
}

/**
 * Geseran saat menempel goresan yang menempati [frame] ke halaman [width] x [height]: seperlunya agar di dalam halaman,
 * dan di halaman asal digeser [DUPLICATE_SHIFT] supaya salinan tidak menutupi aslinya.
 */
fun pasteShift(frame: Rect, width: Float, height: Float, samePage: Boolean): Offset {
    // coerceAtLeast terakhir: yang lebih besar dari halaman jadi rata kiri-atas.
    fun inside(x: Float, y: Float) = Offset(
        x.coerceAtMost(width - frame.right).coerceAtLeast(-frame.left),
        y.coerceAtMost(height - frame.bottom).coerceAtLeast(-frame.top),
    )
    if (!samePage) return inside(0f, 0f)
    return inside(DUPLICATE_SHIFT, DUPLICATE_SHIFT).takeIf { it != Offset.Zero } ?: inside(-DUPLICATE_SHIFT, -DUPLICATE_SHIFT)
}

/** Kotak goresan dalam koordinat halaman. */
fun PageStroke.bounds(): Rect? = stroke.shape.computeBoundingBox()?.let { Rect(it.xMin + dx, it.yMin + dy, it.xMax + dx, it.yMax + dy) }

/** Goresan utuh dibangun ulang dari titik; potongan hapus-sebagian hanya bertambah geserannya (shape-nya tidak bisa dibangun ulang). */
fun PageStroke.moved(x: Float, y: Float): PageStroke =
    if (shapeBytes == null) PageStroke(stroke.movedBy(x, y)) else PageStroke(stroke, shapeBytes, dx + x, dy + y)

/** Diskalakan seragam terhadap [anchor], ketebalan ikut. Hanya goresan utuh. */
fun PageStroke.scaledBy(factor: Float, anchor: Offset): PageStroke {
    require(shapeBytes == null) { "potongan hapus-sebagian tidak bisa diskalakan" }
    return PageStroke(stroke.scaledBy(factor, anchor.x, anchor.y))
}

/** Warna baru, kepekatan lama. Beda warna saja: Ink memakai shape yang sama. */
fun PageStroke.recolored(argb: Int): PageStroke {
    val color = (argb and 0xFFFFFF) or (stroke.brush.colorIntArgb and (0xFF shl 24))
    return PageStroke(stroke.copy(stroke.brush.copyWithColorIntArgb(color)), shapeBytes, dx, dy)
}

private fun PageStroke.outline(): List<Offset> {
    val mesh = stroke.shape
    val v = MutableVec()
    val points = ArrayList<Offset>()
    for (g in 0 until mesh.getRenderGroupCount()) for (o in 0 until mesh.getOutlineCount(g)) {
        for (i in 0 until mesh.getOutlineVertexCount(g, o)) {
            mesh.populateOutlinePosition(g, o, i, v)
            points.add(Offset(v.x + dx, v.y + dy))
        }
    }
    return points.ifEmpty { listOfNotNull(bounds()?.center) }
}

fun lassoHit(strokes: List<PageStroke>, polygon: List<Offset>) = strokes.filter { mostlyInside(it.outline(), polygon) }

@OptIn(ExperimentalInkBarrelTwistApi::class)
private fun StrokeInput.moveTo(x: Float, y: Float, time: Long, pressure: Float = this.pressure) =
    update(x, y, time, toolType, strokeUnitLengthCm, pressure, tiltRadians, orientationRadians, getBarrelTwistRadians())

@OptIn(ExperimentalInkAnimationApi::class)
private fun Stroke.sameSeed(points: MutableStrokeInputBatch, brush: Brush = this.brush): Stroke {
    points.setNoiseSeed(inputs.getNoiseSeed())
    points.setBasePaintAnimationPhase(inputs.getBasePaintAnimationPhase())
    return Stroke(brush, points)
}

/** Goresan yang sama, digeser. Shape dibangun ulang dari titik. */
fun Stroke.movedBy(x: Float, y: Float): Stroke {
    val moved = MutableStrokeInputBatch()
    for (i in 0 until inputs.size) {
        val p = inputs.get(i)
        p.moveTo(p.x + x, p.y + y, p.elapsedTimeMillis)
        moved.add(p)
    }
    return sameSeed(moved)
}

/** Titik dan ukuran brush diskalakan terhadap ([x], [y]). Shape dibangun ulang dari titik. */
fun Stroke.scaledBy(factor: Float, x: Float, y: Float): Stroke {
    val scaled = MutableStrokeInputBatch()
    for (i in 0 until inputs.size) {
        val p = inputs.get(i)
        p.moveTo(x + (p.x - x) * factor, y + (p.y - y) * factor, p.elapsedTimeMillis)
        scaled.add(p)
    }
    return sameSeed(scaled, brush.copy(size = brush.size * factor))
}

/** Bentuk rapi pengganti goresan yang ditahan diam sebelum diangkat; null = biarkan aslinya. [slop] = goyang yang masih dianggap diam. */
fun Stroke.tidied(slop: Float): Stroke? {
    val raw = List(inputs.size) { inputs.get(it) }
    val points = raw.map { Offset(it.x, it.y) }
    if (!heldStill(points, LongArray(raw.size) { raw[it].elapsedTimeMillis }, slop)) return null
    val corners = recognizeShape(points) ?: return null
    // Tekanan tengah supaya tebalnya rata seperti rata-rata goresan asli.
    val pressure = raw.map { it.pressure }.sorted()[raw.size / 2]
    val sample = raw[raw.size / 2]
    val path = listOf(corners.first()) + corners.zipWithNext().flatMap { (a, b) ->
        val n = ceil((b - a).getDistance() / 20f).toInt().coerceAtLeast(1)
        (1..n).map { a + (b - a) * (it / n.toFloat()) }
    }
    val out = MutableStrokeInputBatch()
    path.forEachIndexed { i, p ->
        // Jarak waktu lebar supaya penghalusan input Ink tidak membulatkan sudut.
        sample.moveTo(p.x, p.y, i * 50L, pressure)
        out.add(sample)
    }
    return sameSeed(out)
}
