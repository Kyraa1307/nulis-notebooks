package id.nulis

import androidx.ink.brush.Brush
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.InputToolType
import androidx.ink.geometry.AffineTransform
import androidx.ink.geometry.PartitionedMesh
import androidx.ink.storage.decode
import androidx.ink.storage.encode
import androidx.ink.strokes.ExperimentalInkEraserApi
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInputBatch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Satu goresan di halaman.
 * [shapeBytes] hanya ada untuk goresan hasil hapus-sebagian: shape-nya tidak bisa dibangun ulang dari brush + titik.
 * Bytes ini ditulis ulang apa adanya saat simpan; JANGAN encode ulang shape yang sudah dimuat
 * (ink-storage 1.1.0-alpha13 menggeser satu parameter unpacking ~1 ULP setiap encode ulang, menumpuk).
 * [dx], [dy]: geseran lasso untuk potongan itu (goresan utuh digeser lewat titiknya). Semua pemakai [stroke] harus menambahkannya.
 */
class PageStroke(val stroke: Stroke, val shapeBytes: ByteArray? = null, val dx: Float = 0f, val dy: Float = 0f)

private const val MAGIC = 0x4E554C53 // "NULS"
private const val VERSION = 1
private const val VERSION_MOVED = 2 // v1 + dx, dy per goresan

/** Masker kecil jauh di luar halaman, tidak menyentuh goresan mana pun. */
private val farMask by lazy {
    val path = MutableStrokeInputBatch()
        .add(InputToolType.STYLUS, -100_000f, -100_000f, 0)
        .add(InputToolType.STYLUS, -100_001f, -100_000f, 1)
    Stroke(Brush.createWithColorIntArgb(BrushFamily(), 0, 1f, 0.1f), path).shape
}

/**
 * Format v1 (DataOutputStream, big-endian):
 * MAGIC, VERSION, jumlah family, [panjang + BrushFamily ink-storage (id tekstur saja, tanpa PNG)]...,
 * jumlah goresan, [index family, colorLong, size, epsilon, panjang + titik ink-storage, panjang shape (0 = tidak ada) + shape]...
 * v2 sama, ditambah dx, dy (float) sesudah shape; hanya ditulis kalau ada potongan yang digeser, selebihnya tetap v1.
 */
fun encodePage(strokes: List<PageStroke>): ByteArray {
    val families = strokes.map { it.stroke.brush.family }.distinct()
    val moved = strokes.any { it.dx != 0f || it.dy != 0f }
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        out.writeInt(MAGIC)
        out.writeInt(if (moved) VERSION_MOVED else VERSION)
        out.writeInt(families.size)
        for (f in families) out.writeBlock(ByteArrayOutputStream().also { f.encode(it) }.toByteArray())
        out.writeInt(strokes.size)
        for (s in strokes) {
            val brush = s.stroke.brush
            out.writeInt(families.indexOf(brush.family))
            out.writeLong(brush.colorLong)
            out.writeFloat(brush.size)
            out.writeFloat(brush.epsilon)
            out.writeBlock(s.stroke.inputs.encode())
            out.writeBlock(s.shapeBytes ?: ByteArray(0))
            if (moved) {
                out.writeFloat(s.dx)
                out.writeFloat(s.dy)
            }
        }
    }
    return bytes.toByteArray()
}

/** Kebalikan [encodePage]. Data rusak atau versi asing: IOException, tidak pernah crash native. */
@OptIn(ExperimentalInkEraserApi::class)
@Throws(IOException::class)
fun decodePage(bytes: ByteArray): List<PageStroke> {
    try {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        if (input.readInt() != MAGIC) throw IOException("bukan data halaman Nulis")
        val version = input.readInt()
        if (version != VERSION && version != VERSION_MOVED) throw IOException("versi format $version tidak dikenal")
        val families = List(input.readCount(minBytesEach = 4)) { BrushFamily.decode(ByteArrayInputStream(input.readBlock())) }
        val strokes = List(input.readCount(minBytesEach = 28)) {
            val familyIndex = input.readInt()
            val family = families.getOrNull(familyIndex) ?: throw IOException("index family $familyIndex di luar batas")
            val brush = Brush.createWithColorLong(family, input.readLong(), input.readFloat(), input.readFloat())
            val inputs = StrokeInputBatch.decode(input.readBlock())
            val shapeBytes = input.readBlock().takeIf { it.isNotEmpty() }
            val stroke = if (shapeBytes == null) {
                Stroke(brush, inputs)
            } else {
                val shape = PartitionedMesh.decode(shapeBytes)
                // Native CHECK-fail (crash) kalau jumlah render group != jumlah coat: cek dulu di sini.
                if (shape.getRenderGroupCount() != family.coats.size) throw IOException("shape tidak cocok dengan brush")
                // Shape hasil decode tidak bisa digambar renderer (ink 1.1.0-alpha13); subtract yang tidak
                // mengenai apa pun membangunnya ulang. Yang disimpan tetap shapeBytes asli.
                Stroke(brush, inputs, shape).subtract(farMask, AffineTransform.IDENTITY, AffineTransform.IDENTITY)
            }
            val dx = if (version == VERSION_MOVED) input.readFloat() else 0f
            val dy = if (version == VERSION_MOVED) input.readFloat() else 0f
            if (!dx.isFinite() || !dy.isFinite()) throw IOException("geseran tidak valid")
            PageStroke(stroke, shapeBytes, dx, dy)
        }
        if (input.available() != 0) throw IOException("ada ${input.available()} byte sisa")
        return strokes
    } catch (e: IOException) {
        throw e
    } catch (e: RuntimeException) {
        // Validasi Ink (ukuran brush tidak valid, proto rusak, dll.) melempar IllegalArgumentException dan sejenisnya.
        throw IOException("data halaman rusak: ${e.message}", e)
    }
}

private fun DataOutputStream.writeBlock(b: ByteArray) {
    writeInt(b.size)
    write(b)
}

private fun DataInputStream.readCount(minBytesEach: Int): Int {
    val n = readInt()
    if (n < 0 || n.toLong() * minBytesEach > available()) throw IOException("jumlah $n tidak masuk akal")
    return n
}

private fun DataInputStream.readBlock(): ByteArray {
    val n = readInt()
    if (n < 0 || n > available()) throw IOException("panjang blok $n tidak masuk akal")
    return ByteArray(n).also { readFully(it) }
}
