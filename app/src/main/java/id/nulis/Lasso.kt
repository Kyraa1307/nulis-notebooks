package id.nulis

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.ink.brush.ExperimentalInkAnimationApi
import androidx.ink.brush.ExperimentalInkBarrelTwistApi
import androidx.ink.geometry.MutableVec
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import kotlin.math.ceil

// Operasi goresan untuk lasso dan bentuk otomatis.

/** Goresan terpilih di satu halaman. */
class Selection(val page: Long, val items: Set<PageStroke>) {
    val frame: Rect = items.mapNotNull { it.bounds() }
        .reduceOrNull { a, b -> Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
        ?: Rect.Zero
}

/** Kotak goresan dalam koordinat halaman. */
fun PageStroke.bounds(): Rect? = stroke.shape.computeBoundingBox()?.let { Rect(it.xMin + dx, it.yMin + dy, it.xMax + dx, it.yMax + dy) }

/** Goresan utuh dibangun ulang dari titik; potongan hapus-sebagian hanya bertambah geserannya (shape-nya tidak bisa dibangun ulang). */
fun PageStroke.moved(x: Float, y: Float): PageStroke =
    if (shapeBytes == null) PageStroke(stroke.movedBy(x, y)) else PageStroke(stroke, shapeBytes, dx + x, dy + y)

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
private fun Stroke.sameSeed(points: MutableStrokeInputBatch): Stroke {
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
