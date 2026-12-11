package id.nulis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.ui.geometry.Offset
import androidx.core.widget.doAfterTextChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap
import kotlin.math.roundToInt

// Kotak teks dan foto di halaman. Digambar di bawah goresan.

/**
 * Satu objek, dalam satuan halaman. Foto: [image] = path relatif ke filesDir. Selain itu kotak teks selebar [width];
 * [height] hasil ukur saat disimpan, dipakai untuk kena-sentuh.
 */
data class PageObject(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val text: String = "",
    val textSize: Float = 0f,
    val color: Int = 0,
    val image: String = "",
) {
    val isPhoto get() = image.isNotEmpty()
}

const val IMAGE_DIR = "images/"
const val MAX_OBJECTS = 100
const val MAX_TEXT = 5000

/** Batas blob satu halaman: harus muat di satu CursorWindow. [MAX_OBJECTS] kotak penuh pun di bawah ini. */
const val MAX_OBJECT_BYTES = 1_900_000L
private const val MAX_IMAGE_SIDE = 2048
private const val MIN_PHOTO_SIDE = 200f // sisi panjang minimal 2 cm
const val MIN_TEXT_WIDTH = 150f // 15 mm
private const val MAGIC = 0x4E554C4F // "NULO"
private const val VERSION = 1

/** Nama file foto satu-satunya yang diterima: data dari cadangan tidak boleh menunjuk ke file lain. */
val IMAGE_NAME = Regex("images/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

/** MAGIC, VERSION, jumlah, [x, y, width, height, image (UTF), lalu untuk teks: textSize, color, panjang + UTF-8]. Kosong = 0 byte. */
fun encodeObjects(objects: List<PageObject>): ByteArray {
    if (objects.isEmpty()) return ByteArray(0)
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        out.writeInt(MAGIC)
        out.writeInt(VERSION)
        out.writeInt(objects.size)
        for (o in objects) {
            for (f in listOf(o.x, o.y, o.width, o.height)) out.writeFloat(f)
            out.writeUTF(o.image)
            if (!o.isPhoto) {
                out.writeFloat(o.textSize)
                out.writeInt(o.color)
                val text = o.text.toByteArray()
                out.writeInt(text.size)
                out.write(text)
            }
        }
    }
    return bytes.toByteArray()
}

/** Kebalikan [encodeObjects]; data rusak, di luar batas, atau versi asing = IOException. */
@Throws(IOException::class)
fun decodeObjects(bytes: ByteArray): List<PageObject> {
    if (bytes.isEmpty()) return emptyList()
    fun check(ok: Boolean) {
        if (!ok) throw IOException("data objek halaman rusak")
    }
    val input = DataInputStream(ByteArrayInputStream(bytes))
    check(bytes.size <= MAX_OBJECT_BYTES && input.readInt() == MAGIC && input.readInt() == VERSION)
    val count = input.readInt()
    check(count in 0..MAX_OBJECTS)
    val objects = List(count) {
        val x = input.readFloat()
        val y = input.readFloat()
        val w = input.readFloat()
        val h = input.readFloat()
        check(x.isFinite() && y.isFinite() && w > 0f && w.isFinite() && h > 0f && h.isFinite())
        val image = input.readUTF()
        if (image.isNotEmpty()) {
            check(IMAGE_NAME.matches(image))
            PageObject(x, y, w, h, image = image)
        } else {
            val size = input.readFloat()
            val color = input.readInt()
            val length = input.readInt()
            check(size > 0f && size <= 1000f && length >= 0 && length <= input.available())
            val text = String(ByteArray(length).also { input.readFully(it) })
            check(text.isNotBlank() && text.length <= MAX_TEXT)
            PageObject(x, y, w, h, text, size, color)
        }
    }
    check(input.available() == 0)
    return objects
}

/** Objek teratas sejenis [photos] di titik [at]. */
fun objectAt(objects: List<PageObject>, at: Offset, photos: Boolean): PageObject? = objects.lastOrNull {
    it.isPhoto == photos && at.x >= it.x && at.x <= it.x + it.width && at.y >= it.y && at.y <= it.y + it.height
}

fun PageObject.movedWithin(by: Offset, pageWidth: Float, pageHeight: Float) = copy(
    x = (x + by.x).coerceIn(0f, maxOf(0f, pageWidth - width)),
    y = (y + by.y).coerceIn(0f, maxOf(0f, pageHeight - height)),
)

/** Pojok kanan bawah ditarik ke [corner]; rasio tetap, tidak keluar halaman. */
fun PageObject.resizedTo(corner: Offset, pageWidth: Float, pageHeight: Float): PageObject {
    val max = minOf((pageWidth - x) / width, (pageHeight - y) / height)
    val k = maxOf((corner.x - x) / width, (corner.y - y) / height).coerceAtMost(max).coerceAtLeast(MIN_PHOTO_SIDE / maxOf(width, height))
    return copy(width = width * k, height = height * k)
}

/** Lebar baru kotak teks: tidak lebih sempit dari [MIN_TEXT_WIDTH], tidak keluar tepi kanan halaman. */
fun PageObject.rewrapped(width: Float, pageWidth: Float) =
    copy(width = width.coerceAtMost(pageWidth - x).coerceAtLeast(MIN_TEXT_WIDTH))

/** [old] null = tambah [new]; [new] null = hapus [old]. */
fun List<PageObject>.replaced(old: PageObject?, new: PageObject?): List<PageObject> =
    if (old == null) this + listOfNotNull(new) else mapNotNull { if (it === old) new else it }

/** Foto baru: paling besar 60% halaman, berpusat di [center]. */
fun placePhoto(image: String, pixelWidth: Int, pixelHeight: Int, pageWidth: Float, pageHeight: Float, center: Offset): PageObject {
    val k = minOf(pageWidth * 0.6f / pixelWidth, pageHeight * 0.6f / pixelHeight)
    val w = pixelWidth * k
    val h = pixelHeight * k
    return PageObject(0f, 0f, w, h, image = image).movedWithin(Offset(center.x - w / 2, center.y - h / 2), pageWidth, pageHeight)
}

/** Salin foto ke [filesDir]/images, diperkecil. Gagal = exception tanpa file tersisa. Mengembalikan nama, lebar, tinggi. */
fun saveImage(filesDir: File, source: ImageDecoder.Source): Triple<String, Int, Int> {
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val side = maxOf(info.size.width, info.size.height)
        if (side > MAX_IMAGE_SIDE) {
            val k = MAX_IMAGE_SIDE.toFloat() / side
            decoder.setTargetSize(maxOf(1, (info.size.width * k).roundToInt()), maxOf(1, (info.size.height * k).roundToInt()))
        }
    }
    // Ke memori dulu: Bitmap.compress menelan IOException, jadi "penyimpanan penuh" tidak akan terbaca.
    val out = ByteArrayOutputStream()
    val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    if (!bitmap.compress(format, 90, out)) throw IOException("kompresi gagal")
    val name = IMAGE_DIR + UUID.randomUUID()
    val file = File(filesDir, name)
    file.parentFile!!.mkdirs()
    var done = false
    try {
        file.writeBytes(out.toByteArray())
        done = true
    } finally {
        if (!done) file.delete()
    }
    return Triple(name, bitmap.width, bitmap.height).also { bitmap.recycle() }
}

private val layouts = Collections.synchronizedMap(WeakHashMap<PageObject, StaticLayout>())

private const val TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG

fun textLayout(o: PageObject): StaticLayout = layouts.getOrPut(o) {
    val paint = TextPaint(TEXT_FLAGS).apply { textSize = o.textSize }
    StaticLayout.Builder.obtain(o.text, 0, o.text.length, paint, o.width.toInt().coerceAtLeast(1)).build()
}

/**
 * Kolom ketik di atas halaman. EditText diukur dalam satuan halaman (1 px = 1 satuan) lalu diperbesar [zoom] kali,
 * jadi baris dan ukuran hurufnya sama dengan [textLayout]. Setelan di bawah menyamakan EditText dengan StaticLayout.
 */
class TextBoxView(context: Context) : ViewGroup(context) {
    /** Baris kursor (atas, bawah), satuan halaman dari atas kotak. */
    var onCaret: (Float, Float) -> Unit = { _, _ -> }
    var onText: (String) -> Unit = {}
    /** Pena terlihat di kolom: telapak yang menempel di kanvas harus tetap diabaikan. */
    var onPen: (Long) -> Unit = {}
    private var boxWidth = 1

    val edit: EditText = object : EditText(context) {
        override fun onSelectionChanged(selStart: Int, selEnd: Int) {
            super.onSelectionChanged(selStart, selEnd)
            post { reportCaret() }
        }
    }

    init {
        edit.apply {
            background = null
            setPadding(0, 0, 0, 0)
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            filters = arrayOf(InputFilter.LengthFilter(MAX_TEXT))
            paintFlags = TEXT_FLAGS
            typeface = Typeface.DEFAULT
            letterSpacing = 0f
            includeFontPadding = true
            setLineSpacing(0f, 1f)
            breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
            hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            isFallbackLineSpacing = false
            isElegantTextHeight = TextPaint().isElegantTextHeight
            if (Build.VERSION.SDK_INT >= 35) {
                useBoundsForWidth = false
                setShiftDrawingOffsetForStartOverhang(false)
                isLocalePreferredLineHeightForMinimumUsed = false
            }
            contentDescription = "Isi kotak teks"
            doAfterTextChanged {
                onText(it.toString())
                post { reportCaret() }
            }
        }
        addView(edit)
    }

    private fun reportCaret() {
        val layout = edit.layout ?: return
        val line = layout.getLineForOffset(edit.selectionEnd.coerceAtLeast(0))
        onCaret(layout.getLineTop(line).toFloat(), layout.getLineBottom(line).toFloat())
    }

    /** [o] memberi lebar dan ukuran huruf; [color] sudah disesuaikan dengan kertas; [zoom] = px layar per satuan halaman. */
    fun show(o: PageObject, color: Int, zoom: Float) {
        if (edit.textSize != o.textSize) {
            edit.setTextSize(TypedValue.COMPLEX_UNIT_PX, o.textSize)
            post { reportCaret() }
        }
        if (edit.currentTextColor != color || edit.textCursorDrawable !is GradientDrawable) {
            edit.setTextColor(color)
            edit.textCursorDrawable = GradientDrawable().apply { setColor(color); setSize(3, 0) }
        }
        if (boxWidth != o.width.toInt()) {
            boxWidth = o.width.toInt().coerceAtLeast(1)
            requestLayout()
            post { reportCaret() }
        }
        edit.pivotX = 0f
        edit.pivotY = 0f
        edit.scaleX = zoom
        edit.scaleY = zoom
    }

    private fun seen(e: MotionEvent) {
        val type = e.getToolType(0)
        if (type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER) onPen(e.eventTime)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        seen(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        seen(event)
        return super.dispatchHoverEvent(event)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        edit.measure(
            MeasureSpec.makeMeasureSpec(boxWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) =
        edit.layout(0, 0, edit.measuredWidth, edit.measuredHeight)
}

private val imagePaint by lazy { Paint(Paint.FILTER_BITMAP_FLAG) }
private val missingPaint by lazy { Paint().apply { color = 0xFFBDBDBD.toInt() } }

/** Objek satu halaman (foto dulu, lalu teks) yang mulai di dunia y = [top]; parameter lain sama dengan [drawPageStrokes]. */
fun drawPageObjects(
    canvas: android.graphics.Canvas,
    objects: List<PageObject>,
    v: Viewport,
    top: Float,
    s: Float,
    dark: Boolean,
    image: (String) -> Bitmap?,
) {
    if (objects.isEmpty()) return
    canvas.save()
    canvas.scale(s, s)
    canvas.translate(-v.x, top - v.y)
    for (o in objects.sortedBy { !it.isPhoto }) {
        if (o.isPhoto) {
            val box = RectF(o.x, o.y, o.x + o.width, o.y + o.height)
            val bitmap = image(o.image)
            if (bitmap == null) canvas.drawRect(box, missingPaint) else canvas.drawBitmap(bitmap, null, box, imagePaint)
        } else {
            val layout = textLayout(o)
            layout.paint.color = inkColor(o.color, dark)
            canvas.save()
            canvas.translate(o.x, o.y)
            layout.draw(canvas)
            canvas.restore()
        }
    }
    canvas.restore()
}

/** Hapus file di [candidates] yang tidak dipakai halaman mana pun (termasuk di sampah). Blob rusak = lempar, tidak ada yang dihapus. */
suspend fun sweepImages(dao: NulisDao, candidates: List<File>) {
    if (candidates.isEmpty()) return
    val used = HashSet<String>()
    for (n in dao.allNotebooks()) for (p in dao.allPages(n.id)) {
        decodeObjects(dao.objects(p.id) ?: continue).forEach { if (it.isPhoto) used += it.image }
    }
    candidates.filter { IMAGE_DIR + it.name !in used }.forEach { it.delete() }
}

private var swept = false

/**
 * Sekali per proses, saat riwayat undo belum ada: foto sisa objek/halaman/notebook yang sudah dihapus dibuang.
 * Daftar file diambil sebelum apa pun bisa membuat yang baru, jadi impor dan pulihkan yang berjalan tidak tersentuh.
 */
fun sweepImagesAtStart(context: Context) {
    if (swept) return
    swept = true
    val candidates = File(context.filesDir, IMAGE_DIR).listFiles()?.toList().orEmpty()
    val app = context.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
        try {
            PageStore.get(app).saved { sweepImages(NulisDb.get(app).dao(), candidates) }
        } catch (e: Exception) {
            Log.w("Nulis", "foto tak terpakai belum dibersihkan", e)
        }
    }
}
