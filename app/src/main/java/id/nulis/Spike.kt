package id.nulis

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushTip
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.TextureBitmapStore
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import androidx.ink.geometry.AffineTransform
import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableVec
import androidx.ink.geometry.Intersection
import androidx.ink.storage.encode
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.ExperimentalInkEraserApi
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import kotlin.math.abs
import kotlin.random.Random

private const val GRAIN = "nulis-grain"

/** Ukuran satu tile tekstur pensil dalam koordinat goresan. */
const val GRAIN_TILE = 96f

/** Tekstur butir pensil: putih dengan alfa acak, dimodulasi warna brush. */
val grainTextures = object : TextureBitmapStore {
    private val grain: Bitmap by lazy {
        val rnd = Random(7)
        // ~35% piksel bolong supaya kertas "tembus" seperti grafit.
        val px = IntArray(64 * 64) { Color.argb(if (rnd.nextFloat() < 0.35f) 0 else rnd.nextInt(120, 256), 255, 255, 255) }
        Bitmap.createBitmap(px, 64, 64, Bitmap.Config.ARGB_8888)
    }

    override fun get(clientTextureId: String): Bitmap? = if (clientTextureId == GRAIN) grain else null
}

/** Tekanan 0..1 dipetakan ke pengali [start, end] pada target. */
@OptIn(ExperimentalInkCustomBrushApi::class)
private fun pressureTo(target: TargetNode.Target, start: Float, end: Float) =
    BrushBehavior(TargetNode(target, start, end, SourceNode(SourceNode.Source.NORMALIZED_PRESSURE, 0f, 1f)))

@OptIn(ExperimentalInkCustomBrushApi::class)
/** [size] dalam satuan halaman (0,1 mm). */
fun spikeBrushes(size: Float): List<Pair<String, Brush>> {
    val pen = StockBrushes.pressurePen()
    // Grafit: butir kasar, tekan pelan = tipis dan lebih pudar (tapi tidak hilang di kertas putih).
    val pencil = BrushFamily(
        tip = BrushTip(
            behaviors = listOf(
                pressureTo(TargetNode.Target.SIZE_MULTIPLIER, 0.6f, 1.2f),
                pressureTo(TargetNode.Target.OPACITY_MULTIPLIER, 0.5f, 1f),
            ),
        ),
        paint = BrushPaint(
            listOf(
                BrushPaint.TilingTexture(
                    clientTextureId = GRAIN,
                    sizeX = GRAIN_TILE,
                    sizeY = GRAIN_TILE,
                    sizeUnit = BrushPaint.TextureLayer.SizeUnit.STROKE_COORDINATES,
                    blendMode = BrushPaint.TextureLayer.BlendMode.MODULATE,
                ),
            ),
        ),
        clientBrushFamilyId = "nulis-pensil",
    )
    // Ujung pipih bersudut tetap; tekan keras sampai ~13x lebih tebal dari tekan pelan.
    val calligraphy = BrushFamily(
        tip = BrushTip(
            scaleX = 1f,
            scaleY = 0.2f,
            cornerRounding = 0f,
            rotationDegrees = 30f,
            behaviors = listOf(pressureTo(TargetNode.Target.SIZE_MULTIPLIER, 0.15f, 2f)),
        ),
        clientBrushFamilyId = "nulis-kaligrafi",
    )
    return listOf(
        "Pena" to Brush.createWithColorIntArgb(pen, 0xFF111111.toInt(), size, 0.1f),
        "Pensil" to Brush.createWithColorIntArgb(pencil, 0xFF333333.toInt(), size, 0.1f),
        "Kaligrafi" to Brush.createWithColorIntArgb(calligraphy, 0xFF111111.toInt(), size * 5f, 0.1f),
    )
}

/** Goresan yang tersentuh penghapus bergerak dari a ke b (kotak pembungkus selebar radius). */
fun strokesHitBy(strokes: List<Stroke>, a: Offset, b: Offset, radius: Float): List<Stroke> {
    // shortcut: kotak pembungkus, bukan kapsul; langkah antar event pena cuma beberapa px jadi bedanya tak terasa. Ganti ke Parallelogram kalau penghapus terasa "melebar" saat digosok cepat.
    val box = ImmutableBox.fromTwoPoints(
        ImmutableVec(minOf(a.x, b.x) - radius, minOf(a.y, b.y) - radius),
        ImmutableVec(maxOf(a.x, b.x) + radius, maxOf(a.y, b.y) + radius),
    )
    return with(Intersection) { strokes.filter { it.shape.intersects(box, AffineTransform.IDENTITY) } }
}

/** [strokesHitBy] untuk goresan yang mungkin digeser: penghapusnya yang dibawa ke koordinat goresan. */
fun PageStroke.hitBy(a: Offset, b: Offset, radius: Float): Boolean {
    val shift = Offset(dx, dy)
    return strokesHitBy(listOf(stroke), a - shift, b - shift, radius).isNotEmpty()
}

private val eraserBrushes = HashMap<Float, Brush>()

/**
 * Penghapus sebagian: shape setiap goresan yang tersentuh dikurangi jejak penghapus a->b
 * (lingkaran selebar 2*radius), lalu dipecah jadi potongan yang terpisah. Yang tidak tersentuh dikembalikan apa adanya.
 * Shape potongan di-encode sekali di sini dan bytes itulah yang disimpan (lihat [PageStroke]).
 */
@OptIn(ExperimentalInkCustomBrushApi::class, ExperimentalInkEraserApi::class)
fun partialErase(strokes: List<PageStroke>, a: Offset, b: Offset, radius: Float): List<PageStroke> {
    val hit = strokes.filter { it.hitBy(a, b, radius) }.toSet()
    if (hit.isEmpty()) return strokes
    val eraser = eraserBrushes.getOrPut(radius) { Brush.createWithColorIntArgb(BrushFamily(), 0xFF000000.toInt(), radius * 2, 0.1f) }
    val id = AffineTransform.IDENTITY
    return strokes.flatMap { s ->
        if (s !in hit) return@flatMap listOf(s)
        val path = MutableStrokeInputBatch()
            .add(type = InputToolType.STYLUS, x = a.x - s.dx, y = a.y - s.dy, elapsedTimeMillis = 0)
            .add(type = InputToolType.STYLUS, x = b.x - s.dx, y = b.y - s.dy, elapsedTimeMillis = 1)
        s.stroke.subtract(Stroke(eraser, path).shape, id, id).split(id, 0f)
            .filter { it.shape.computeBoundingBox() != null }
            .map { PageStroke(it, it.shape.encode(), s.dx, s.dy) }
    }
}

/**
 * Simpan satu goresan lewat [encodePage], muat, simpan lagi.
 * Lulus kalau: simpan ulang byte-identik (tidak ada drift), brush sama, titik bergeser sub-piksel saja, bentuk bergeser <= 1px.
 * null = lulus; selain itu deskripsi masalah pertama.
 */
fun roundTripProblem(s: PageStroke): String? {
    val bytes = encodePage(listOf(s))
    val back = decodePage(bytes).single()
    if (!encodePage(listOf(back)).contentEquals(bytes)) return "tidak stabil: simpan ulang mengubah bytes"
    val (x, y) = s.stroke to back.stroke
    if (s.dx != back.dx || s.dy != back.dy) return "geseran beda"
    if (x.brush != y.brush) return "brush beda: ${x.brush} -> ${y.brush}"
    if (x.inputs.size != y.inputs.size) return "jumlah titik ${x.inputs.size} -> ${y.inputs.size}"
    for (i in 0 until x.inputs.size) {
        val a = x.inputs.get(i)
        val b = y.inputs.get(i)
        val ok = a.toolType == b.toolType &&
            abs(a.x - b.x) <= 0.5f && abs(a.y - b.y) <= 0.5f &&
            abs(a.elapsedTimeMillis - b.elapsedTimeMillis) <= 1 &&
            abs(a.pressure - b.pressure) <= 1e-3f &&
            abs(a.tiltRadians - b.tiltRadians) <= 1e-3f &&
            abs(a.orientationRadians - b.orientationRadians) <= 1e-3f
        if (!ok) return "titik $i: $a -> $b"
    }
    val orig = x.shape.computeBoundingBox()
    val again = y.shape.computeBoundingBox()
    if ((orig == null) != (again == null)) return "bentuk beda: $orig -> $again"
    if (orig != null && again != null) {
        val d = maxOf(abs(orig.xMin - again.xMin), abs(orig.yMin - again.yMin), abs(orig.xMax - again.xMax), abs(orig.yMax - again.yMax))
        if (d > 1f) return "bentuk beda ${d}px: $orig -> $again"
    }
    return null
}
