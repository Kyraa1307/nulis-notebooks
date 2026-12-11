package id.nulis

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.clipRect
import android.graphics.ImageDecoder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class BuiltInCover(
    val name: String,
    val category: String,
    val base: Long,
    val accent: Long,
    val motif: DrawScope.(Color) -> Unit = {},
)

private fun polygon(p: List<Offset>) = Path().apply {
    moveTo(p[0].x, p[0].y)
    for (i in 1 until p.size) lineTo(p[i].x, p[i].y)
    close()
}

private fun star(c: Offset, r: Float) = polygon(
    List(10) { i ->
        val rad = if (i % 2 == 0) r else r * 0.45f
        val a = -PI / 2 + i * PI / 5
        Offset(c.x + rad * cos(a).toFloat(), c.y + rad * sin(a).toFloat())
    },
)

private val FESTIVE = listOf(0xFFFFD166, 0xFFEF476F, 0xFF06D6A0, 0xFF118AB2, 0xFFFFFFFF, 0xFFF78C6B).map { Color(it) }

// Indeks tersimpan di Notebook.cover ("0", "1", ...): hanya boleh ditambah di belakang, jangan diurut ulang atau diubah gambarnya.
private val COVERS = listOf(
    BuiltInCover("Biru bergaris", "Motif", 0xFF1E3A5F, 0xFF8FB3DE) { c ->
        for (i in 1..9) drawLine(c, Offset(0f, size.height * i / 10), Offset(size.width, size.height * i / 10), size.width / 60)
    },
    BuiltInCover("Merah berpita", "Simpel", 0xFF9B2C2C, 0xFFF2C14E) { c ->
        drawRect(c, Offset(size.width * 0.72f, 0f), Size(size.width * 0.09f, size.height))
    },
    BuiltInCover("Hijau bertitik", "Motif", 0xFF2F6B4F, 0xFFCDE8D5) { c ->
        for (x in 0..5) for (y in 0..8) drawCircle(c, size.width / 40, Offset(size.width * (x + 0.5f) / 6, size.height * (y + 0.5f) / 9))
    },
    BuiltInCover("Kuning kotak", "Motif", 0xFFE0A526, 0xFF7A5200) { c ->
        for (i in 1..5) drawLine(c, Offset(size.width * i / 6, 0f), Offset(size.width * i / 6, size.height), size.width / 90)
        for (i in 1..8) drawLine(c, Offset(0f, size.height * i / 9), Offset(size.width, size.height * i / 9), size.width / 90)
    },
    BuiltInCover("Ungu bergelombang", "Cerah", 0xFF5B3A8E, 0xFFC9B3EC) { c ->
        for (i in 0..5) drawCircle(c, size.width * (0.25f + i * 0.2f), Offset(0f, size.height), style = Stroke(size.width / 40))
    },
    BuiltInCover("Hitam polos berlabel", "Simpel", 0xFF222222, 0xFFEDE6D6) { c ->
        drawRect(c, Offset(size.width * 0.15f, size.height * 0.18f), Size(size.width * 0.7f, size.height * 0.2f))
    },
    BuiltInCover("Toska diagonal", "Motif", 0xFF127C82, 0xFF9FE0DE) { c ->
        for (i in -8..8) {
            val y = size.height * i / 8
            drawLine(c, Offset(0f, y), Offset(size.width, y + size.width), size.width / 25)
        }
    },
    BuiltInCover("Merah muda bulat", "Cerah", 0xFFD9688A, 0xFFFFE3EA) { c ->
        drawCircle(c, size.width * 0.32f, Offset(size.width * 0.75f, size.height * 0.25f))
        drawCircle(c, size.width * 0.2f, Offset(size.width * 0.25f, size.height * 0.75f))
    },
    // --- U2: cover tambahan ---
    BuiltInCover("Hitam", "Polos", 0xFF1F1F1F, 0),
    BuiltInCover("Abu-abu", "Polos", 0xFF6B7280, 0),
    BuiltInCover("Biru laut", "Polos", 0xFF1F4E79, 0),
    BuiltInCover("Hijau hutan", "Polos", 0xFF2E5E3E, 0),
    BuiltInCover("Marun", "Polos", 0xFF7A1F2B, 0),
    BuiltInCover("Krem", "Polos", 0xFFE8DCC4, 0),
    BuiltInCover("Cokelat", "Polos", 0xFF6B4423, 0),
    BuiltInCover("Putih", "Polos", 0xFFF4F4F2, 0),
    BuiltInCover("Biru berlabel", "Simpel", 0xFF2B4C7E, 0xFFF5F0E6) { c ->
        drawRoundRect(c, Offset(size.width * 0.18f, size.height * 0.14f), Size(size.width * 0.64f, size.height * 0.16f), CornerRadius(size.width * 0.04f))
    },
    BuiltInCover("Hijau bersabuk", "Simpel", 0xFF3D6B5A, 0xFFE9C46A) { c ->
        drawRect(c, Offset(0f, size.height * 0.62f), Size(size.width, size.height * 0.08f))
    },
    BuiltInCover("Abu bersudut", "Simpel", 0xFF4A4E57, 0xFFE76F51) { c ->
        drawPath(polygon(listOf(Offset(size.width, size.height * 0.6f), Offset(size.width, size.height), Offset(size.width * 0.4f, size.height))), c)
    },
    BuiltInCover("Krem berbingkai", "Simpel", 0xFFEFE6D2, 0xFF8C6A43) { c ->
        val m = size.width * 0.08f
        drawRect(c, Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m), style = Stroke(size.width / 50))
    },
    BuiltInCover("Hitam bergaris dua", "Simpel", 0xFF242424, 0xFFD4D4D4) { c ->
        for (x in listOf(0.78f, 0.84f)) drawLine(c, Offset(size.width * x, 0f), Offset(size.width * x, size.height), size.width / 70)
    },
    BuiltInCover("Bata bercincin", "Simpel", 0xFFB5543C, 0xFFF3E3D3) { c ->
        drawCircle(c, size.width * 0.22f, center, style = Stroke(size.width / 30))
    },
    BuiltInCover("Matahari", "Cerah", 0xFFFFC93C, 0xFFFF7A00) { c ->
        drawCircle(c, size.width * 0.55f, Offset(size.width, 0f))
        drawCircle(Color(0xFFFFE08A), size.width * 0.3f, Offset(size.width, 0f))
    },
    BuiltInCover("Jeruk dan ungu", "Cerah", 0xFFFF8C42, 0xFF6C3FC4) { c ->
        drawPath(polygon(listOf(Offset(0f, size.height * 0.35f), Offset(size.width, size.height), Offset(0f, size.height))), c)
    },
    BuiltInCover("Blok warna", "Cerah", 0xFF2EC4B6, 0xFFFFBF69) { c ->
        drawRect(c, Offset.Zero, Size(size.width * 0.55f, size.height * 0.4f))
        drawRect(Color(0xFFFF6B6B), Offset(size.width * 0.55f, size.height * 0.4f), Size(size.width * 0.45f, size.height * 0.35f))
        drawRect(Color(0xFF3D5A80), Offset(0f, size.height * 0.75f), Size(size.width * 0.55f, size.height * 0.25f))
    },
    BuiltInCover("Senja", "Cerah", 0xFFFF6F91, 0) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFFFFC75F), Color(0xFFFF6F91), Color(0xFF845EC2))))
    },
    BuiltInCover("Lengkung biru", "Cerah", 0xFF4CC9F0, 0xFF3A0CA3) { c ->
        drawCircle(c, size.width * 0.9f, Offset(0f, size.height))
        drawCircle(Color(0xFFF72585), size.width * 0.5f, Offset(0f, size.height))
    },
    BuiltInCover("Pelangi", "Cerah", 0xFFFAF3E0, 0) {
        val colors = listOf(0xFFE63946, 0xFFF4A261, 0xFFE9C46A, 0xFF2A9D8F, 0xFF457B9D, 0xFF6D597A)
        colors.forEachIndexed { i, c ->
            drawRect(Color(c), Offset(0f, size.height * (0.55f + i * 0.06f)), Size(size.width, size.height * 0.06f))
        }
    },
    BuiltInCover("Konfeti", "Perayaan", 0xFF1D1E2C, 0) {
        val r = Random(7)
        repeat(70) {
            val p = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height)
            val c = FESTIVE[r.nextInt(FESTIVE.size)]
            if (it % 2 == 0) {
                drawCircle(c, size.width * 0.018f, p)
            } else {
                rotate(r.nextFloat() * 180f, p) { drawRect(c, p, Size(size.width * 0.05f, size.width * 0.02f)) }
            }
        }
    },
    BuiltInCover("Bintang", "Perayaan", 0xFF14213D, 0xFFFCA311) { c ->
        val r = Random(3)
        repeat(14) {
            val s = size.width * (0.03f + r.nextFloat() * 0.07f)
            drawPath(star(Offset(r.nextFloat() * size.width, r.nextFloat() * size.height), s), if (it % 3 == 0) Color.White else c)
        }
    },
    BuiltInCover("Balon", "Perayaan", 0xFFFFF1E6, 0) {
        listOf(Triple(0.3f, 0.35f, 0xFFEF476F), Triple(0.55f, 0.25f, 0xFF118AB2), Triple(0.72f, 0.42f, 0xFFFFD166)).forEach { (x, y, c) ->
            val w = size.width * 0.22f
            val center = Offset(size.width * x, size.height * y)
            drawLine(Color(0xFF8D8D8D), center + Offset(0f, w * 0.6f), Offset(size.width * 0.5f, size.height * 0.85f), size.width / 150)
            drawOval(Color(c), center - Offset(w / 2, w * 0.6f), Size(w, w * 1.2f))
        }
    },
    BuiltInCover("Bendera segitiga", "Perayaan", 0xFF2A9D8F, 0) {
        for (row in 0..1) {
            val y = size.height * (0.12f + row * 0.18f)
            drawLine(Color.White, Offset(0f, y), Offset(size.width, y), size.width / 150)
            for (i in 0 until 7) {
                val x = size.width * i / 7
                drawPath(polygon(listOf(Offset(x + size.width * 0.02f, y), Offset(x + size.width / 7 - size.width * 0.02f, y), Offset(x + size.width / 14, y + size.height * 0.09f))), FESTIVE[(i + row * 2) % FESTIVE.size])
            }
        }
    },
    BuiltInCover("Pita pesta", "Perayaan", 0xFF6A4C93, 0) {
        for (k in 0..4) {
            val path = Path()
            val step = size.width / 8
            for (i in 0..12) {
                val x = -step + i * step
                val y = size.height * (0.1f + k * 0.2f) + (if (i % 2 == 0) 0f else step) + i * step * 0.4f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, FESTIVE[k], style = Stroke(size.width / 40))
        }
    },
    BuiltInCover("Polkadot", "Motif", 0xFFF7D6E0, 0xFFE0607E) { c ->
        val step = size.width / 5
        var row = 0
        var y = step / 2
        while (y < size.height + step) {
            var x = if (row % 2 == 0) step / 2 else 0f
            while (x < size.width + step) { drawCircle(c, step * 0.22f, Offset(x, y)); x += step }
            y += step * 0.87f
            row++
        }
    },
    BuiltInCover("Garis acak", "Motif", 0xFFF2F2F2, 0xFF333333) { c ->
        val r = Random(11)
        repeat(60) {
            val p = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height)
            val a = r.nextFloat() * PI.toFloat()
            val l = size.width * (0.04f + r.nextFloat() * 0.06f)
            drawLine(c, p, p + Offset(cos(a) * l, sin(a) * l), size.width / 90)
        }
    },
    BuiltInCover("Gelombang", "Motif", 0xFF0B3954, 0xFF7FC8F8) { c ->
        val amp = size.width * 0.04f
        var y = size.height * 0.05f
        while (y < size.height) {
            val path = Path().apply { moveTo(0f, y) }
            for (i in 1..40) {
                val x = size.width * i / 40
                path.lineTo(x, y + amp * sin(x / size.width * 4 * PI).toFloat())
            }
            drawPath(path, c, style = Stroke(size.width / 60))
            y += size.height / 10
        }
    },
    BuiltInCover("Kotak-garis", "Motif", 0xFFB23A48, 0) {
        val band = Color(0x40000000)
        for (i in 0..3) {
            drawRect(band, Offset(size.width * (0.1f + i * 0.25f), 0f), Size(size.width * 0.1f, size.height))
            drawRect(band, Offset(0f, size.height * (0.06f + i * 0.25f)), Size(size.width, size.width * 0.1f))
            val x = size.width * (0.15f + i * 0.25f)
            drawLine(Color(0x99FFFFFF), Offset(x, 0f), Offset(x, size.height), size.width / 150)
            val y = size.height * (0.06f + i * 0.25f) + size.width * 0.05f
            drawLine(Color(0x99FFFFFF), Offset(0f, y), Offset(size.width, y), size.width / 150)
        }
    },
    BuiltInCover("Lingkaran bertumpuk", "Motif", 0xFF264653, 0xFFE9C46A) { c ->
        val r = size.width / 6
        var row = 0
        var y = 0f
        while (y < size.height + r) {
            var x = if (row % 2 == 0) 0f else r
            while (x < size.width + r) {
                drawCircle(Color(0xFF264653), r, Offset(x, y))
                for (k in 1..3) drawCircle(c, r * k / 3.3f, Offset(x, y), style = Stroke(size.width / 90))
                x += 2 * r
            }
            y += r * 0.6f
            row++
        }
    },
    BuiltInCover("Zigzag", "Motif", 0xFFFFFFFF, 0xFF2A9D8F) { c ->
        val step = size.width / 8
        var y = step
        while (y < size.height) {
            val path = Path().apply { moveTo(0f, y) }
            for (i in 1..8) path.lineTo(i * step, if (i % 2 == 1) y - step * 0.6f else y)
            drawPath(path, c, style = Stroke(size.width / 50))
            y += step * 1.2f
        }
    },
    BuiltInCover("Terazo", "Motif", 0xFFEDE7E3, 0) {
        val r = Random(5)
        val chips = listOf(0xFFE07A5F, 0xFF3D405B, 0xFF81B29A, 0xFFF2CC8F).map { Color(it) }
        repeat(80) {
            val p = Offset(r.nextFloat() * size.width, r.nextFloat() * size.height)
            val s = size.width * (0.01f + r.nextFloat() * 0.025f)
            drawPath(polygon(listOf(p, p + Offset(s * 2, s * 0.4f), p + Offset(s, s * 1.8f))), chips[r.nextInt(chips.size)])
        }
    },
)

val coverCount = COVERS.size

fun coverName(index: Int) = COVERS[index].name

/** Kategori cover bawaan berurutan, masing-masing dengan indeks covernya. */
val coverCategories: List<Pair<String, List<Int>>> = listOf("Polos", "Simpel", "Cerah", "Perayaan", "Motif")
    .map { cat -> cat to COVERS.indices.filter { COVERS[it].category == cat } }

/** [source] decode foto diperkecil (EXIF diputar otomatis oleh ImageDecoder); null = gagal dibaca. */
@Composable
fun photoBitmap(key: Any, minSide: Int = 600, source: (android.content.Context) -> ImageDecoder.Source): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, key) {
        value = withContext(Dispatchers.IO) {
            try {
                ImageDecoder.decodeBitmap(source(context)) { decoder, info, _ ->
                    decoder.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / minSide))
                }.asImageBitmap()
            } catch (e: Exception) {
                android.util.Log.w("Nulis", "cover tidak bisa dibaca", e)
                null
            }
        }
    }
    return bitmap
}

@Composable
fun PhotoCover(bitmap: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xFFBDBDBD))) {
        if (bitmap != null) Image(bitmap, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

private fun builtIn(cover: String) = COVERS.getOrElse(cover.toIntOrNull() ?: 0) { COVERS[0] }

/** Cover gelap: tinta hitam di atasnya digambar terang. */
fun isDarkCover(cover: String) = !cover.startsWith("covers/") && !cover.startsWith(PDF_DIR) && Color(builtIn(cover).base).luminance() < 0.2f

/** Cover seukuran [DrawScope.size] (halaman pertama editor). [photo] hanya dipakai untuk cover foto: dipotong tengah. */
fun DrawScope.drawCover(cover: String, photo: ImageBitmap?) = clipRect {
    if (!cover.startsWith("covers/")) {
        val design = builtIn(cover)
        drawRect(Color(design.base))
        design.motif(this, Color(design.accent))
        return@clipRect
    }
    drawRect(Color(0xFFBDBDBD))
    if (photo == null) return@clipRect
    val scale = maxOf(size.width / photo.width, size.height / photo.height)
    val w = (size.width / scale).toInt().coerceIn(1, photo.width)
    val h = (size.height / scale).toInt().coerceIn(1, photo.height)
    drawImage(
        photo,
        srcOffset = IntOffset((photo.width - w) / 2, (photo.height - h) / 2), srcSize = IntSize(w, h),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
    )
}

/** [cover] = nilai [Notebook.cover]. */
@Composable
fun Cover(cover: String, modifier: Modifier = Modifier) {
    if (cover.startsWith(PDF_DIR)) {
        val first = pdfPageBitmap(cover, 0)
        Box(modifier.background(Color.White)) {
            if (first != null) Image(first, null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
        }
    } else if (cover.startsWith("covers/")) {
        PhotoCover(photoBitmap(cover) { ImageDecoder.createSource(File(it.filesDir, cover)) }, modifier)
    } else {
        val design = builtIn(cover)
        Canvas(modifier.clipToBounds().background(Color(design.base))) { design.motif(this, Color(design.accent)) }
    }
}
