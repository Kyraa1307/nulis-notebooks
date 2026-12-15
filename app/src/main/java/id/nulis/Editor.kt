package id.nulis

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.key
import androidx.compose.ui.input.pointer.PointerId
import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import android.graphics.Paint
import kotlin.math.roundToInt
import java.util.Collections
import java.util.WeakHashMap
import java.io.File
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ImageBitmap
import android.graphics.ImageDecoder
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.Brush
import androidx.core.content.edit
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import android.content.Context
import android.util.Log
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke as LineStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.setFrom
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.ink.authoring.compose.InProgressStrokes
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Jari diabaikan selama ini sesudah pena terakhir terlihat (menempel atau melayang): telapak tangan tidak menggeser halaman. */
private const val PALM_GUARD_MS = 500L

private val PANEL_WIDTH = 200.dp
private const val SCROLL_MS = 250
private const val PDF_SETTLE_MS = 150L
private const val NO_ID = -1L // halaman yang barisnya belum selesai dibuat

private class Clip(val page: Long, val items: List<PageStroke>)

// shortcut: papan klip lasso hanya di memori (hilang saat aplikasi dimatikan sistem); simpan ke disk kalau perlu bertahan.
private var clipboard by mutableStateOf<Clip?>(null)

/** Tombol Focus Pen. Activity yang memegang editor meneruskan ke sini; editor yang sedang tampil menanggapinya. */
val penButtonPresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

// shortcut: dikenali dari nama device di log HyperOS (tombol Focus Pen = PAGE_UP/PAGE_DOWN); ganti ke vendor/product id kalau pena lain perlu didukung.
fun isPenButton(event: KeyEvent) = event.device?.name == "Xiaomi Focus Pen Mouse" &&
    (event.keyCode == KeyEvent.KEYCODE_PAGE_DOWN || event.keyCode == KeyEvent.KEYCODE_PAGE_UP)

/** Goresan yang sama, digeser [dy] ke atas (dunia -> koordinat halaman). */
fun Stroke.movedUp(dy: Float): Stroke = movedBy(0f, -dy)

/** Sentuhan di mode teks/foto: [target] null = di tempat kosong. */
private class Grab(val pointer: PointerId, val page: Long, val target: PageObject?, val start: Offset, val resize: Boolean) {
    var moved = false
}

/**
 * Satu sesi ketik. [old] null = kotak baru; [base] = objek halaman sebelum sesi. [box] memegang posisi yang diminta,
 * lebar, gaya, dan isi; [live] = yang sudah tersimpan di halaman untuk sesi ini (null = masih kosong).
 */
private class Typing(val page: Long, val old: PageObject?, val base: List<PageObject>, box: PageObject) {
    var box by mutableStateOf(box)
    var live by mutableStateOf(old)
    var caret by mutableStateOf(0f to box.textSize)
}

/** [box] setinggi isinya, digeser naik kalau melewati bawah halaman. */
private fun fitted(box: PageObject, pageWidth: Float, pageHeight: Float) =
    box.copy(height = textLayout(box).height.toFloat()).movedWithin(Offset.Zero, pageWidth, pageHeight)

/** Satu halaman. [strokes] null = belum dimuat atau rusak: tidak boleh diubah, apalagi disimpan. */
class PageState(
    var id: Long,
    val isCover: Boolean = false,
    bookmarked: Boolean = false,
    /** Latar: halaman ke berapa di PDF notebook. */
    val pdfPage: Int? = null,
    /** Tinggi halaman dalam satuan halaman; null = tinggi kertas biasa. */
    val height: Float? = null,
    pageType: PageType? = null,
    spacingMm: Float? = null,
) {
    /** Kertas halaman ini saja; null = ikut notebook. */
    var pageType by mutableStateOf(pageType)
    var spacingMm by mutableStateOf(spacingMm)
    var bookmarked by mutableStateOf(bookmarked)
    var strokes by mutableStateOf<List<PageStroke>?>(null)
    var objects by mutableStateOf(emptyList<PageObject>()) // sah hanya kalau [strokes] tidak null
    var broken by mutableStateOf(false)
}

/** Halaman notebook berurutan: cover ([coverId] null untuk notebook PDF, yang tanpa cover) lalu [refs]. */
fun pageStates(coverId: Long?, refs: List<PageRef>, paperWidth: Float): List<PageState> =
    listOfNotNull(coverId?.let { PageState(it, isCover = true) }) + refs.map { r ->
        PageState(
            r.id, bookmarked = r.bookmarked, pdfPage = r.pdfPage, height = r.ratio?.let { it * paperWidth },
            pageType = r.pageType, spacingMm = r.spacingMm,
        )
    }

/** Tinta hitam di halaman gelap digambar terang. Latar PDF selalu putih. */
fun isDarkPage(n: Notebook, p: PageState) =
    p.pdfPage == null && if (p.isCover) isDarkCover(n.cover) else n.paperColor == PaperColor.DARK

private val ViewportSaver = listSaver<Viewport, Float>({ listOf(it.zoom, it.x, it.y) }, { Viewport(it[0], it[1], it[2]) })

private val families by lazy {
    val own = spikeBrushes(size = 1f).map { it.second.family }
    mapOf(
        Tool.PEN to own[0], Tool.PENCIL to own[1], Tool.CALLIGRAPHY to own[2],
        Tool.HIGHLIGHTER to StockBrushes.highlighter(),
    )
}

/** Brush alat tulis yang sedang dipilih, dengan warna aslinya (sebelum penyesuaian kertas gelap). */
fun penBrush(tools: ToolSettings): Brush {
    val setting = tools.of(tools.pen)
    val alpha = when (tools.pen) {
        Tool.PENCIL -> (tools.pencilOpacity * 255).toInt()
        Tool.HIGHLIGHTER -> 0x66
        else -> 0xFF
    }
    return Brush.createWithColorIntArgb(families.getValue(tools.pen), (setting.color and 0xFFFFFF) or (alpha shl 24), setting.size, 0.1f)
}

/**
 * Editor satu notebook: halaman bersusun ke bawah, pena menulis, jari geser/cubit-zoom.
 * Setiap perubahan langsung masuk antrean [PageStore]; keluar dari komposisi (pindah tab) tidak menghilangkan apa pun.
 */
@Composable
fun Editor(notebookId: Long, modifier: Modifier = Modifier, onMissing: () -> Unit = {}) {
    val context = LocalContext.current
    val dao = remember { NulisDb.get(context).dao() }
    val store = remember { PageStore.get(context) }
    val scope = rememberCoroutineScope()
    var paperLayout by remember(notebookId) { mutableStateOf(PageLayout.A4) } // diisi dari notebook saat dimuat
    val prefs = remember { context.getSharedPreferences("nulis", Context.MODE_PRIVATE) }
    var tools by remember { mutableStateOf(ToolSettings.decode(prefs.getString("tools", null))) }
    var pickingPaper by remember { mutableStateOf(false) }
    var pickingColor by remember { mutableStateOf(false) }
    val ink = remember { WetInk() }
    val renderer = remember { CanvasStrokeRenderer.create(grainTextures) }

    var notebook by remember(notebookId) { mutableStateOf<Notebook?>(null) }
    val pages = remember(notebookId) { mutableStateListOf<PageState>() }
    val layout by remember(notebookId) { derivedStateOf { paperLayout.copy(heights = pages.map { it.height }) } }
    var view by rememberSaveable(notebookId, stateSaver = ViewportSaver) { mutableStateOf(Viewport()) }
    var erasing by rememberSaveable { mutableStateOf(false) }
    var lassoing by rememberSaveable { mutableStateOf(false) }
    var texting by rememberSaveable { mutableStateOf(false) }
    var photoing by rememberSaveable { mutableStateOf(false) }
    var grab by remember(notebookId) { mutableStateOf<Grab?>(null) }
    var preview by remember(notebookId) { mutableStateOf<PageObject?>(null) } // [Grab.target] selagi diseret
    var chosen by remember(notebookId) { mutableStateOf<Pair<Long, PageObject>?>(null) } // foto terpilih
    var typing by remember(notebookId) { mutableStateOf<Typing?>(null) }
    var textSize by remember { mutableFloatStateOf(prefs.getFloat("textSize", 50f)) } // setelan kotak teks berikutnya
    var textColor by remember { mutableIntStateOf(prefs.getInt("textColor", 0xFF111111.toInt())) }
    var selection by remember(notebookId) { mutableStateOf<Selection?>(null) }
    // Gerakan lasso yang sedang berjalan: lingkaran (koordinat halaman [lassoPage]) atau geseran pilihan dari [grabbed].
    var lassoPath by remember(notebookId) { mutableStateOf(emptyList<Offset>()) }
    var lassoPage by remember(notebookId) { mutableStateOf(NO_ID) }
    var grabbed by remember(notebookId) { mutableStateOf<Offset?>(null) }
    var dragged by remember(notebookId) { mutableStateOf(Offset.Zero) }
    var resizing by remember(notebookId) { mutableStateOf(false) } // [grabbed] memegang pegangan ukuran
    var grown by remember(notebookId) { mutableFloatStateOf(1f) } // skala pratinjau pilihan
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var styled by remember(notebookId) { mutableStateOf<PageState?>(null) } // dialog tipe kertas satu halaman
    var pickingCover by remember { mutableStateOf(false) }
    BackHandler(enabled = panelOpen) { panelOpen = false }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var adding by remember { mutableStateOf(false) }
    val saveFailing by store.failing.collectAsState()
    // shortcut: riwayat hilang saat pindah tab (editor keluar dari komposisi); pindahkan ke objek per notebook kalau terasa mengganggu.
    val history = remember(notebookId) { History<PageContent>() }
    var historyVersion by remember { mutableIntStateOf(0) } // History bukan state Compose
    var scrolling by remember { mutableStateOf<Job?>(null) }
    val density = LocalDensity.current

    fun setTools(t: ToolSettings) {
        tools = t
        prefs.edit { putString("tools", t.encode()) }
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun width() = size.width.toFloat()
    fun clamp(v: Viewport, pulling: Boolean = false) =
        if (pages.isEmpty() || size.width == 0) v else v.clamped(layout, width(), size.height.toFloat(), pages.size, pulling)

    LaunchedEffect(notebookId) {
        try {
            val n = withContext(Dispatchers.IO) { dao.notebook(notebookId) } ?: return@LaunchedEffect onMissing()
            val (cover, refs) = withContext(Dispatchers.IO) {
                var refs = dao.pages(notebookId)
                if (refs.isEmpty()) {
                    dao.addPage(notebookId, System.currentTimeMillis())
                    refs = dao.pages(notebookId)
                }
                // Notebook PDF tidak punya halaman cover: halaman 1 PDF sudah jadi sampulnya.
                val cover = if (n.cover.startsWith(PDF_DIR)) null else dao.coverPage(notebookId)
                    ?: dao.insert(Page(notebookId = notebookId, idx = COVER_IDX, strokes = encodePage(emptyList())))
                cover to refs
            }
            val paperSize = PageLayout.of(n.pageSize, n.landscape)
            paperLayout = paperSize
            notebook = n
            pages.clear()
            pages.addAll(pageStates(cover, refs, paperSize.width))
            // Baru dibuka: cover di paling atas, dengan sedikit celah.
            view = clamp(if (view == Viewport()) view.copy(y = -layout.gap) else view)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Nulis", "notebook $notebookId gagal dibuka", e)
            toast("Notebook gagal dibuka.")
            return@LaunchedEffect onMissing()
        }
        // Halaman dimuat berurutan dari atas; yang gagal tetap null (tidak bisa ditulisi, blob tidak ditimpa).
        for (p in pages.toList()) store.fill(p)
    }

    // Ganti nama/warna kertas/favorit bisa datang dari menu tab. Sebelum pemuatan selesai diabaikan.
    LaunchedEffect(notebookId) {
        dao.watchNotebook(notebookId)
            .catch { Log.e("Nulis", "notebook $notebookId tidak bisa dipantau", it) }
            .collect { if (it != null && notebook != null) notebook = it }
    }

    fun cancelGrab() {
        grab = null
        preview = null
    }

    /** Isinya sudah tersimpan tiap ketikan; di sini hanya menutup langkah undo-nya. */
    fun finishText() {
        val t = typing ?: return
        typing = null
        if (pages.find { it.id == t.page }?.objects == t.base) history.discard() else history.commit()
        historyVersion++
    }

    fun pick(erase: Boolean, lasso: Boolean = false, text: Boolean = false, photo: Boolean = false) {
        pickingColor = false
        erasing = erase
        lassoing = lasso
        texting = text
        photoing = photo
        finishText()
        cancelGrab()
        chosen = null
        selection = null
        grabbed = null
        dragged = Offset.Zero
        grown = 1f
        lassoPath = emptyList()
    }

    LaunchedEffect(Unit) { penButtonPresses.collect { pick(erase = !erasing) } }

    fun change(p: PageState, strokes: List<PageStroke>) {
        p.strokes = strokes
        store.save(p.id, strokes)
    }

    fun changeObjects(p: PageState, objects: List<PageObject>) {
        p.objects = objects
        store.saveObjects(p.id, objects)
    }

    /** Perubahan dari pena: tercatat di riwayat. */
    fun edit(p: PageState, strokes: List<PageStroke>) {
        history.record(p.id, PageContent(p.strokes ?: return, p.objects), PageContent(strokes, p.objects))
        historyVersion++
        change(p, strokes)
    }

    /**
     * [new] null = hapus [old]; [old] null = tambah [new]. Satu aksi teks/foto = satu langkah undo.
     * false = tidak ada yang diubah.
     */
    fun replaceObject(pageId: Long, old: PageObject?, new: PageObject?): Boolean {
        finishText()
        val p = pages.find { it.id == pageId } ?: return false
        val strokes = p.strokes ?: return false
        val before = p.objects
        if (old == null && before.size >= MAX_OBJECTS) {
            toast("Halaman ini sudah penuh teks/foto.")
            return false
        }
        val after = before.replaced(old, new)
        history.commit()
        history.record(p.id, PageContent(strokes, before), PageContent(strokes, after))
        history.commit()
        historyVersion++
        changeObjects(p, after)
        return true
    }

    fun restore(step: Map<Long, PageContent>?) {
        selection = null
        grown = 1f
        chosen = null
        cancelGrab()
        for ((id, content) in step ?: return) pages.find { it.id == id }?.let {
            if (content.strokes !== it.strokes) change(it, content.strokes)
            if (content.objects !== it.objects) changeObjects(it, content.objects)
        }
        historyVersion++
    }

    fun scrollTo(target: Viewport) {
        scrolling?.cancel()
        val from = view
        scrolling = scope.launch {
            animate(0f, 1f, animationSpec = tween(SCROLL_MS)) { t, _ -> view = from.towards(target, t) }
        }
    }

    fun isDark(p: PageState) = notebook?.let { isDarkPage(it, p) } ?: false

    fun onFinished(done: List<Stroke>) {
        for (wet in done) {
            // Yang disimpan warna asli; warna terang di kertas gelap hanya untuk tampilan.
            val s = if (wet.brush.colorIntArgb == ink.real) wet else wet.copy(wet.brush.copyWithColorIntArgb(ink.real))
            if (pages.isEmpty()) return
            val i = layout.indexAt(s.inputs.get(0).y, pages.size)
            val p = pages[i]
            val list = p.strokes
            if (list == null) {
                toast(if (p.broken) "Halaman ini gagal dimuat, jadi tidak bisa ditulisi." else "Halaman masih dimuat. Coba lagi.")
                continue
            }
            val top = layout.top(i)
            fun local(stroke: Stroke) = PageStroke(if (top == 0f) stroke else stroke.movedUp(top))
            edit(p, list + local(s))
            history.commit()
            // Bentuk rapi = langkah undo tersendiri: undo pertama mengembalikan goresan asli.
            val slop = with(density) { 6.dp.toPx() } / view.scale(layout, width())
            s.tidied(slop)?.let {
                edit(p, list + local(it))
                history.commit()
            }
        }
    }

    /** Ganti isi halaman pilihan; [change] mengembalikan daftar baru dan goresan yang terpilih sesudahnya. */
    fun editSelection(change: (List<PageStroke>, Set<PageStroke>) -> Pair<List<PageStroke>, Set<PageStroke>>) {
        val sel = selection ?: return
        val p = pages.find { it.id == sel.page } ?: return
        val (list, selected) = change(p.strokes ?: return, sel.items)
        history.commit()
        edit(p, list)
        history.commit()
        selection = if (selected.isEmpty()) null else Selection(sel.page, selected)
    }

    fun replaceSelected(transform: (PageStroke) -> PageStroke) = editSelection { list, items ->
        val new = LinkedHashSet<PageStroke>()
        list.map { if (it in items) transform(it).also(new::add) else it } to new
    }

    fun deleteSelected() = editSelection { list, items -> list.filter { it !in items } to emptySet() }

    /** Geseran yang masih menyisakan pilihan di dalam halamannya. */
    fun withinPage(sel: Selection, by: Offset): Offset {
        val i = pages.indexOfFirst { it.id == sel.page }
        if (i < 0) return Offset.Zero
        val f = sel.frame
        return Offset(
            by.x.coerceIn(minOf(-f.left, 0f), maxOf(layout.width - f.right, 0f)),
            by.y.coerceIn(minOf(-f.top, 0f), maxOf(layout.height(i) - f.bottom, 0f)),
        )
    }

    // shortcut: pilihan tidak bisa diseret ke halaman lain atau diputar; tambahkan kalau diminta.
    fun duplicateSelected() {
        val sel = selection ?: return
        var by = withinPage(sel, Offset(DUPLICATE_SHIFT, DUPLICATE_SHIFT))
        if (by == Offset.Zero) by = withinPage(sel, Offset(-DUPLICATE_SHIFT, -DUPLICATE_SHIFT))
        editSelection { list, items ->
            val copies = list.filter { it in items }.map { it.moved(by.x, by.y) }
            (list + copies) to copies.toSet()
        }
    }

    fun currentIndex() =
        if (size.width > 0 && pages.isNotEmpty()) layout.indexAt(view.y + size.height / view.scale(layout, width()) / 2, pages.size) else 0

    fun copySelected() {
        val sel = selection ?: return
        val list = pages.find { it.id == sel.page }?.strokes ?: return
        clipboard = Clip(sel.page, list.filter { it in sel.items }) // urutan tumpukan asli
    }

    /** Tempel ke halaman yang sedang dilihat; hasilnya langsung terpilih. */
    fun paste() {
        val clip = clipboard ?: return
        if (pages.isEmpty() || size.width == 0) return
        val i = currentIndex()
        val p = pages[i]
        val list = p.strokes
            ?: return toast(if (p.broken) "Halaman ini gagal dimuat, jadi tidak bisa ditulisi." else "Halaman masih dimuat. Coba lagi.")
        val frame = Selection(p.id, clip.items.toSet()).frame
        val by = pasteShift(frame, layout.width, layout.height(i), p.id == clip.page)
        val copies = clip.items.map { it.moved(by.x, by.y) }
        history.commit()
        edit(p, list + copies)
        history.commit()
        selection = Selection(p.id, copies.toSet())
    }

    /** Pena di pegangan ukuran: 24dp dari pojok kanan bawah, asal tidak lebih dekat ke tengah (pilihan kecil tetap bisa digeser). */
    fun onHandle(sel: Selection, world: Offset, s: Float): Boolean {
        val i = pages.indexOfFirst { it.id == sel.page }
        if (i < 0 || !sel.resizable) return false
        val point = layout.toPage(world, i)
        val corner = (point - sel.frame.bottomRight).getDistance()
        return corner <= with(density) { 24.dp.toPx() } / s && corner < (point - sel.frame.center).getDistance()
    }

    /** Pena dalam mode lasso: pegangan pojok = ubah ukuran, di dalam bingkai = geser, di luar = batal lalu melingkari yang baru. */
    fun lasso(c: PointerInputChange) {
        if (pages.isEmpty() || size.width == 0) return
        val s = view.scale(layout, width())
        val world = view.toWorld(c.position, s)
        val slop = with(density) { 6.dp.toPx() } / s
        if (c.pressed && !c.previousPressed) {
            history.commit()
            val i = layout.indexAt(world.y, pages.size)
            val sel = selection
            resizing = sel != null && onHandle(sel, world, s)
            val inside = resizing || sel != null && sel.page == pages[i].id && sel.frame.inflate(slop).contains(layout.toPage(world, i))
            grabbed = if (inside) world else null
            dragged = Offset.Zero
            grown = 1f
            if (!inside) {
                selection = null
                lassoPage = pages[i].id
                lassoPath = listOf(layout.toPage(world, i))
            }
            return
        }
        val from = grabbed
        if (from != null) {
            val sel = selection ?: return
            if (resizing) {
                val j = pages.indexOfFirst { it.id == sel.page }
                if (j < 0) return
                grown = resizeFactor(sel.frame, world - from, sel.items.minOf { it.stroke.brush.size }, layout.width, layout.height(j))
                if (!c.pressed) {
                    val factor = grown
                    grabbed = null
                    grown = 1f
                    val anchor = sel.frame.topLeft
                    if (kotlin.math.abs(factor - 1f) * maxOf(sel.frame.width, sel.frame.height) > slop) {
                        replaceSelected { it.scaledBy(factor, anchor) }
                    }
                }
                return
            }
            dragged = withinPage(sel, world - from)
            if (!c.pressed) {
                val by = dragged
                grabbed = null
                dragged = Offset.Zero
                if (by.getDistance() > slop) replaceSelected { it.moved(by.x, by.y) }
            }
            return
        }
        val i = pages.indexOfFirst { it.id == lassoPage }
        if (i < 0 || lassoPath.isEmpty()) return
        lassoPath = lassoPath + layout.toPage(world, i)
        if (!c.pressed) {
            val hit = pages[i].strokes?.let { lassoHit(it, lassoPath) }.orEmpty()
            selection = if (hit.isEmpty()) null else Selection(lassoPage, hit.toSet())
            lassoPath = emptyList()
        }
    }

    /** Tulis perubahan sesi ketik ke halaman, semuanya dalam satu langkah undo. Kotak kosong tidak disimpan. */
    fun type(t: Typing, box: PageObject) {
        if (typing !== t) return
        val i = pages.indexOfFirst { it.id == t.page }
        if (i < 0) return
        val p = pages[i]
        val strokes = p.strokes ?: return
        t.box = box
        var new = if (box.text.isBlank()) null else fitted(box, layout.width, layout.height(i))
        if (new == t.old) new = t.old
        if (new == t.live) return
        val after = if (new === t.old) t.base else t.base.replaced(t.old, new)
        t.live = new
        history.record(p.id, PageContent(strokes, p.objects), PageContent(strokes, after))
        historyVersion++
        changeObjects(p, after)
    }

    /** Mulai mengetik di kotak [target], atau di kotak baru di [at]. */
    fun startText(pageId: Long, target: PageObject?, at: Offset) {
        finishText()
        val p = pages.find { it.id == pageId } ?: return
        if (p.strokes == null) return
        if (target == null && p.objects.size >= MAX_OBJECTS) return toast("Halaman ini sudah penuh teks/foto.")
        val box = target ?: run {
            val width = minOf(layout.width * 0.6f, maxOf(layout.width - at.x, layout.width * 0.3f))
            PageObject(at.x.coerceIn(0f, layout.width - width), at.y, width, 1f, "", textSize, textColor)
        }
        history.commit()
        typing = Typing(p.id, target, p.objects, box)
    }

    fun setTextStyle(size: Float, color: Int) {
        textSize = size
        textColor = color
        prefs.edit { putFloat("textSize", size); putInt("textColor", color) }
    }

    fun deleteText() {
        val t = typing ?: return
        type(t, t.box.copy(text = ""))
        finishText()
    }

    /**
     * Sentuhan di mode teks/foto: ketuk = tulis/pilih, seret objek = pindah, seret pojok foto terpilih = ubah ukuran.
     * true = pointer ini memegang objek, jangan dipakai menggeser halaman.
     */
    fun touchObject(c: PointerInputChange): Boolean {
        if (pages.isEmpty() || size.width == 0) return false
        val s = view.scale(layout, width())
        val world = view.toWorld(c.position, s)
        if (c.pressed && !c.previousPressed) {
            val sel = chosen
            val selPage = if (sel == null) -1 else pages.indexOfFirst { it.id == sel.first }
            val resize = sel != null && selPage >= 0 && with(density) { 24.dp.toPx() } / s >=
                (layout.toPage(world, selPage) - Offset(sel.second.x + sel.second.width, sel.second.y + sel.second.height)).getDistance()
            val i = if (resize) selPage else layout.indexAt(world.y, pages.size)
            val point = layout.toPage(world, i)
            val p = pages[i]
            // Celah antar halaman bukan tempat menulis.
            if (p.strokes == null || !resize && (point.y < 0f || point.y > layout.height(i))) {
                finishText()
                return false
            }
            val target = if (resize) sel?.second else objectAt(p.objects, point, photos = photoing)
            grab = Grab(c.id, p.id, target, c.position, resize)
            preview = null
            return target != null
        }
        val g = grab?.takeIf { it.pointer == c.id } ?: return false
        val i = pages.indexOfFirst { it.id == g.page }
        if (i < 0) {
            cancelGrab()
            return false
        }
        val delta = c.position - g.start
        if (delta.getDistance() > with(density) { 8.dp.toPx() }) g.moved = true
        val target = g.target
        if (g.moved && target != null) {
            preview = if (g.resize) {
                target.resizedTo(layout.toPage(world, i), layout.width, layout.height(i))
            } else {
                target.movedWithin(delta / s, layout.width, layout.height(i))
            }
        }
        if (!c.pressed) {
            val new = preview
            cancelGrab()
            if (g.moved) {
                if (target != null && new != null && new != target && replaceObject(g.page, target, new) && new.isPhoto) {
                    chosen = g.page to new
                }
            } else if (photoing) {
                chosen = target?.let { g.page to it }
            } else if (typing != null) {
                // Ketuk di luar = selesai; ketuk kotak lain = pindah mengetik ke sana.
                finishText()
                if (target != null) startText(g.page, target, layout.toPage(world, i))
            } else {
                startText(g.page, target, layout.toPage(world, i))
            }
        }
        return target != null
    }

    var tapStart by remember(notebookId) { mutableStateOf<PointerInputChange?>(null) }

    /** Ketukan jari pada foto di mode lain: langsung masuk mode foto dengan foto itu terpilih. Stylus tetap menulis di atasnya. */
    fun tapPhoto(c: PointerInputChange, alone: Boolean) {
        val palm = c.uptimeMillis - ink.lastPen <= PALM_GUARD_MS
        if (!c.previousPressed) tapStart = c.takeIf { alone && !palm }
        val start = tapStart?.takeIf { it.id == c.id } ?: return
        if (!alone || palm || (c.position - start.position).getDistance() > with(density) { 8.dp.toPx() }) {
            tapStart = null
        } else if (!c.pressed) {
            tapStart = null
            if (c.uptimeMillis - start.uptimeMillis > 300 || pages.isEmpty() || size.width == 0) return
            val world = view.toWorld(c.position, view.scale(layout, width()))
            val i = layout.indexAt(world.y, pages.size)
            val p = pages[i].takeIf { it.strokes != null } ?: return
            val photo = objectAt(p.objects, layout.toPage(world, i), photos = true) ?: return
            pick(erase = false, photo = true)
            chosen = p.id to photo
        }
    }

    val exportPages = rememberPdfExport(dao)
    val sharePages = rememberPdfShare(dao)

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Halaman yang sedang dilihat saat foto dipilih.
        val page = pages.getOrNull(currentIndex())?.takeIf { it.strokes != null }
        if (page == null) {
            toast("Halaman belum siap. Coba lagi.")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val (name, w, h) = withContext(Dispatchers.IO) {
                    saveImage(context.filesDir, ImageDecoder.createSource(context.contentResolver, uri))
                }
                val i = pages.indexOf(page)
                if (i < 0) return@launch // halamannya dihapus; file sisa dibuang saat aplikasi dibuka lagi
                val center = layout.toPage(view.toWorld(Offset(size.width / 2f, size.height / 2f), view.scale(layout, width())), i)
                val photo = placePhoto(name, w, h, layout.width, layout.height(i), center)
                if (!replaceObject(page.id, null, photo)) File(context.filesDir, name).delete()
                else if (photoing) chosen = page.id to photo
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) { // termasuk OutOfMemoryError
                Log.e("Nulis", "foto gagal ditempel", e)
                toast(if (e.isFull()) FULL else "Foto tidak bisa dibaca.")
            }
        }
    }

    BackHandler(enabled = typing != null) { finishText() }

    fun pickPhoto() = photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    fun erase(from: Offset, to: Offset) {
        if (pages.isEmpty()) return
        finishText()
        val s = view.scale(layout, width())
        val a = view.toWorld(from, s)
        val b = view.toWorld(to, s)
        val r = with(density) { tools.of(Tool.ERASER).size.dp.toPx() } / s
        selection = null
        // Satu halaman ke atas dan ke bawah ikut dicek: goresan boleh keluar dari halamannya.
        val first = (layout.indexAt(minOf(a.y, b.y), pages.size) - 1).coerceAtLeast(0)
        val last = (layout.indexAt(maxOf(a.y, b.y), pages.size) + 1).coerceAtMost(pages.size - 1)
        for (i in first..last) {
            val p = pages[i]
            val list = p.strokes ?: continue
            val la = layout.toPage(a, i)
            val lb = layout.toPage(b, i)
            val after = if (tools.wholeStroke) {
                val kept = list.filter { !it.hitBy(la, lb, r) }
                if (kept.size == list.size) list else kept
            } else {
                partialErase(list, la, lb, r)
            }
            if (after !== list) edit(p, after)
        }
    }

    fun addPage() {
        if (adding || pages.isEmpty()) return
        adding = true
        // Kertasnya muncul sekarang juga (belum bisa ditulisi sampai barisnya ada), baru digeser ke sana.
        val page = PageState(NO_ID)
        pages.add(page)
        scrollTo(clamp(view.copy(y = layout.top(pages.size - 1) - layout.gap)))
        scope.launch {
            try {
                page.id = withContext(Dispatchers.IO) { dao.addPage(notebookId, System.currentTimeMillis()) }
                page.strokes = emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nulis", "halaman gagal ditambah", e)
                toast("Halaman gagal ditambah.")
                pages.remove(page)
                view = clamp(view)
            } finally {
                adding = false
            }
        }
    }

    fun deletePages(ids: Set<Long>) {
        if (adding) return // halaman baru belum punya id
        finishText()
        adding = true
        scrolling?.cancel()
        scope.launch {
            try {
                if (!store.delete(notebookId, ids)) return@launch toast("Minimal satu halaman harus tersisa.")
                selection = null
                chosen = null
                history.forget(ids)
                historyVersion++
                // Halaman yang sedang dilihat tetap di tempat walau halaman di atasnya hilang.
                val old = layout
                var above = 0f
                for (i in 0 until currentIndex()) if (pages[i].id in ids) above += old.top(i + 1) - old.top(i)
                pages.removeAll { it.id in ids }
                view = clamp(view.copy(y = view.y - above))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nulis", "halaman gagal dihapus", e)
                toast("Halaman gagal dihapus.")
            } finally {
                adding = false
            }
        }
    }

    /** Sisip, duplikat, pindah: [write] mengembalikan id halaman yang lalu ditampilkan. */
    fun arrange(write: suspend () -> Long) {
        if (adding) return // halaman baru belum punya id
        finishText()
        adding = true
        scrolling?.cancel()
        scope.launch {
            try {
                // Antrean autosave masuk dulu, supaya salinan berisi tulisan terakhir.
                val (target, refs) = withContext(NonCancellable) { store.saved { write() to dao.pages(notebookId) } }
                val known = pages.associateBy { it.id }
                val next = pages.filter { it.isCover } + refs.map { r ->
                    known[r.id] ?: pageStates(null, listOf(r), paperLayout.width).single().also { store.fill(it) }
                }
                selection = null
                chosen = null
                pages.clear()
                pages.addAll(next)
                val i = next.indexOfFirst { it.id == target }
                scrollTo(clamp(view.copy(y = layout.top(i) - layout.gap)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nulis", "susunan halaman gagal diubah", e)
                toast("Halaman gagal diubah.")
            } finally {
                adding = false
            }
        }
    }

    fun setPageStyle(p: PageState, type: PageType?, mm: Float?) {
        val old = p.pageType to p.spacingMm
        p.pageType = type
        p.spacingMm = mm
        scope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) { dao.setPageTemplate(p.id, type, mm, System.currentTimeMillis()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nulis", "tipe kertas halaman ${p.id} gagal disimpan", e)
                p.pageType = old.first
                p.spacingMm = old.second
                toast("Tipe kertas gagal diganti.")
            }
        }
    }

    fun toggleBookmark(p: PageState) {
        val on = !p.bookmarked
        p.bookmarked = on
        scope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) { dao.setBookmark(p.id, on) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nulis", "bookmark halaman ${p.id} gagal disimpan", e)
                p.bookmarked = !on
                toast("Bookmark gagal disimpan.")
            }
        }
    }

    val nextBrush = remember {
        {
            val brush = penBrush(tools)
            ink.real = brush.colorIntArgb
            brush.copyWithColorIntArgb(inkColor(ink.real, ink.onDark))
        }
    }
    val toWorld = remember(view, size) {
        val s = view.scale(layout, width()).takeIf { it > 0f } ?: 1f
        Matrix().apply { setFrom(android.graphics.Matrix().apply { setScale(1 / s, 1 / s); postTranslate(view.x, view.y) }) }
    }
    val colors = MaterialTheme.colorScheme
    val hintPaint = remember(colors.onSurfaceVariant) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.onSurfaceVariant.toArgb(); textAlign = Paint.Align.CENTER }
    }
    val textSizePx = with(LocalDensity.current) { 16.sp.toPx() }

    // Latar PDF untuk halaman yang tampil (plus tetangganya); dirender di luar main thread.
    val wantedPdf by remember(notebookId) {
        derivedStateOf {
            if (size.width == 0 || pages.isEmpty()) return@derivedStateOf emptyList()
            val s = view.scale(layout, size.width.toFloat())
            val first = layout.indexAt(view.y, pages.size)
            val last = layout.indexAt(view.y + size.height / s, pages.size)
            // Yang tampil dirender duluan, baru tetangganya.
            ((first..last) + listOf(last + 1, first - 1)).mapNotNull { i ->
                val pdfPage = pages.getOrNull(i)?.pdfPage ?: return@mapNotNull null
                pdfPage to pdfWidth(layout.width * s, layout.height(i) / layout.width)
            }
        }
    }
    // Nilai null = gagal dirender. Dipegang di sini supaya yang sedang tampil tidak tergusur dari cache.
    var pdfShots by remember(notebookId) { mutableStateOf(emptyMap<Int, Bitmap?>()) }
    LaunchedEffect(wantedPdf) {
        val file = notebook?.cover?.let { File(context.filesDir, it) } ?: return@LaunchedEffect
        pdfShots = pdfShots.filterKeys { k -> wantedPdf.any { it.first == k } }
        // Gambarnya sudah ada semua: berarti hanya ganti ketajaman, tunggu cubitan tenang.
        if (wantedPdf.all { it.first in pdfShots }) delay(PDF_SETTLE_MS)
        for ((page, width) in wantedPdf) {
            val shot = PdfPages.render(file, page, width) ?: pdfShots[page]
            pdfShots = pdfShots + (page to shot)
        }
    }

    // Foto di halaman yang tampil.
    val wantedImages by remember(notebookId) {
        derivedStateOf {
            if (size.width == 0 || pages.isEmpty()) return@derivedStateOf emptyList()
            val s = view.scale(layout, size.width.toFloat())
            (layout.indexAt(view.y, pages.size)..layout.indexAt(view.y + size.height / s, pages.size))
                .flatMap { pages[it].objects }.filter { it.isPhoto }.map { it.image }.distinct()
        }
    }
    val images = wantedImages.associateWith { key(it) { objectBitmap(it, 1200) } }

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(BAR_COLOR).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f)) {
                BarButton(NulisIcons.PagePanel, "Panel halaman", { panelOpen = !panelOpen }, selected = panelOpen)
            }
            AnimatedVisibility(!panelOpen, enter = fadeIn(), exit = fadeOut()) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                BarButton(NulisIcons.Edit, "Pena", { pick(erase = false) }, selected = !erasing && !lassoing && !texting && !photoing)
                BarButton(NulisIcons.Eraser, "Penghapus", { pick(erase = true) }, selected = erasing)
                BarButton(NulisIcons.Lasso, "Lasso", { pick(erase = false, lasso = true) }, selected = lassoing)
                BarButton(NulisIcons.Text, "Teks", { pick(erase = false, text = true) }, selected = texting)
                BarButton(NulisIcons.Photo, "Foto", { pick(erase = false, photo = true); pickPhoto() }, selected = photoing)
            } }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                AnimatedVisibility(!panelOpen, enter = fadeIn(), exit = fadeOut()) {
                    BarButton(NulisIcons.AddPage, "Tambah halaman", ::addPage)
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    BarButton(NulisIcons.MoreVert, "Menu", { menu = true })
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Warna kertas") }, { menu = false; pickingPaper = true })
                        // Tombol di bar disembunyikan saat panel terbuka.
                        if (panelOpen) DropdownMenuItem({ Text("Tambah halaman") }, { menu = false; addPage() })
                        DropdownMenuItem({ Text("Pas lebar layar") }, { menu = false; view = clamp(view.copy(zoom = 1f)) })
                    }
                }
            }
        }

        // Dibaca di sini juga untuk miniatur.
        val coverPhoto = coverPhoto(notebook)
        Box(Modifier.weight(1f).fillMaxWidth()) {
        Row(Modifier.fillMaxSize()) {
            if (panelOpen && notebook != null && pages.isNotEmpty()) Spacer(Modifier.width(PANEL_WIDTH))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Box(
                    Modifier.fillMaxSize().clipToBounds().background(colors.surfaceContainerHighest)
                        .onSizeChanged { size = it; view = clamp(view) }
                        .pointerInput(notebookId) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    var penDown = false
                                    val fingers = ArrayList<PointerInputChange>()
                                    for (c in event.changes) {
                                        if (c.type == PointerType.Stylus || c.type == PointerType.Eraser) {
                                            ink.lastPen = c.uptimeMillis
                                            // Kanvas tidak boleh bergerak di bawah pena.
                                            if (c.pressed && !c.previousPressed) scrolling?.cancel()
                                            // Sebelum Ink melihatnya (pass Initial): warna tinta mengikuti halaman yang disentuh.
                                            if (c.pressed && !c.previousPressed && pages.isNotEmpty() && size.width > 0) {
                                                val y = view.toWorld(c.position, view.scale(layout, width())).y
                                                ink.onDark = isDark(pages[layout.indexAt(y, pages.size)])
                                            }
                                            penDown = penDown || c.pressed
                                            // Mode hapus: pena dikonsumsi di sini supaya Ink tidak menggores.
                                            if (erasing || c.type == PointerType.Eraser) {
                                                // Satu gosokan (turun sampai angkat) = satu langkah undo.
                                                if (!c.previousPressed || !c.pressed) history.commit()
                                                if (c.pressed) erase(if (c.previousPressed) c.previousPosition else c.position, c.position)
                                                c.consume()
                                            } else if (lassoing) {
                                                lasso(c)
                                                c.consume()
                                            } else if (texting || photoing) {
                                                touchObject(c)
                                                c.consume()
                                            }
                                        } else {
                                            // Jari (dan mouse) tidak pernah sampai ke Ink: tidak bisa mencoret.
                                            c.consume()
                                            if (texting || photoing) {
                                                // Dua jari = geser/cubit, bukan ketukan. Telapak sesudah pena diabaikan.
                                                if (event.changes.count { it.pressed && it.type == PointerType.Touch } > 1) {
                                                    cancelGrab()
                                                } else if (c.previousPressed || c.uptimeMillis - ink.lastPen > PALM_GUARD_MS) {
                                                    if (touchObject(c)) continue
                                                }
                                            } else {
                                                tapPhoto(c, event.changes.count { it.type == PointerType.Touch } == 1)
                                            }
                                            fingers += c
                                        }
                                    }
                                    if (fingers.any { it.pressed && !it.previousPressed }) scrolling?.cancel()
                                    val fingersUp = fingers.isNotEmpty() && fingers.none { it.pressed }
                                    val now = event.changes.maxOf { it.uptimeMillis }
                                    val moving = fingers.filter { it.pressed && it.previousPressed }
                                    if (!penDown && now - ink.lastPen > PALM_GUARD_MS && moving.isNotEmpty() && size.width > 0) {
                                        val before = moving.fold(Offset.Zero) { acc, c -> acc + c.previousPosition } / moving.size.toFloat()
                                        val after = moving.fold(Offset.Zero) { acc, c -> acc + c.position } / moving.size.toFloat()
                                        val spreadBefore = moving.sumOf { (it.previousPosition - before).getDistance().toDouble() }
                                        val spreadAfter = moving.sumOf { (it.position - after).getDistance().toDouble() }
                                        val factor = if (moving.size > 1 && spreadBefore > 0) (spreadAfter / spreadBefore).toFloat() else 1f
                                        view = clamp(view.panZoom(before, after, factor, layout, width()), pulling = true)
                                    }
                                    if (fingersUp && size.width > 0 && pages.isNotEmpty()) {
                                        // Tanpa lompatan: tambah halaman meneruskan dari posisi tarikan, selain itu meluncur balik.
                                        val pull = view.pull(layout, width(), size.height.toFloat(), pages.size)
                                        if (pull >= ADD_PAGE_PULL) addPage() else if (pull > 0f) scrollTo(clamp(view))
                                    }
                                }
                            }
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val paper = notebook ?: return@Canvas
                        if (pages.isEmpty()) return@Canvas
                        val v = view
                        val s = v.scale(layout, this.size.width)
                        val first = layout.indexAt(v.y, pages.size)
                        val last = layout.indexAt(v.y + this.size.height / s, pages.size)
                        for (i in first..last) {
                            val p = pages[i]
                            val shot = p.pdfPage?.let { pdfShots[it] }
                            val failed = shot == null && p.pdfPage?.let { it in pdfShots } == true
                            val origin = Offset(-v.x * s, (layout.top(i) - v.y) * s)
                            drawPage(paper, layout.width, layout.height(i), p, origin, s, coverPhoto, shot, failed)
                        }
                        // Teks dan foto di bawah semua goresan.
                        drawIntoCanvas { c ->
                            val held = grab?.target
                            val dragging = preview
                            for (i in first..last) {
                                val objects = typing?.live?.let { live -> pages[i].objects.filter { it !== live } } ?: pages[i].objects
                                val shown = if (dragging == null) objects else objects.map { if (it === held) dragging else it }
                                drawPageObjects(c.nativeCanvas, shown, v, layout.top(i), s, isDark(pages[i]), images::get)
                            }
                        }
                        // Satu halaman di atasnya ikut: goresannya boleh menjulur ke bawah.
                        drawIntoCanvas { c ->
                            for (i in (first - 1).coerceAtLeast(0)..last) {
                                val strokes = pages[i].strokes ?: continue
                                val lifted = selection?.takeIf { it.page == pages[i].id }?.items.orEmpty()
                                drawPageStrokes(c.nativeCanvas, renderer, strokes, v, layout.top(i), s, isDark(pages[i]), lifted, dragged, grown, selection?.frame?.topLeft ?: Offset.Zero)
                            }
                        }
                        fun screen(p: Offset, i: Int) = Offset((p.x - v.x) * s, (p.y + layout.top(i) - v.y) * s)
                        val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                        selection?.let { sel ->
                            val i = pages.indexOfFirst { it.id == sel.page }
                            if (i < 0) return@let
                            val box = Size(sel.frame.width * s * grown, sel.frame.height * s * grown)
                            val corner = screen(sel.frame.topLeft + dragged, i)
                            drawRect(SELECT_BLUE, corner, box, style = LineStyle(2.dp.toPx(), pathEffect = dash))
                            if (sel.resizable) drawCircle(SELECT_BLUE, 9.dp.toPx(), corner + Offset(box.width, box.height))
                        }
                        chosen?.let { (page, o) ->
                            val i = pages.indexOfFirst { it.id == page }
                            if (i < 0) return@let
                            val box = preview?.takeIf { grab?.target === o } ?: o
                            drawRect(SELECT_BLUE, screen(Offset(box.x, box.y), i), Size(box.width * s, box.height * s), style = LineStyle(2.dp.toPx()))
                            drawCircle(SELECT_BLUE, 9.dp.toPx(), screen(Offset(box.x + box.width, box.y + box.height), i))
                        }
                        val circling = pages.indexOfFirst { it.id == lassoPage }
                        if (circling >= 0) lassoPath.zipWithNext { a, b ->
                            drawLine(SELECT_BLUE, screen(a, circling), screen(b, circling), 2.dp.toPx())
                        }
                        val pull = v.pull(layout, this.size.width, this.size.height, pages.size)
                        if (pull > 0f) {
                            hintPaint.textSize = textSizePx
                            drawIntoCanvas {
                                it.nativeCanvas.drawText(
                                    if (pull >= ADD_PAGE_PULL) "Lepas untuk menambah halaman" else "Tarik terus untuk menambah halaman",
                                    this.size.width / 2, (layout.top(pages.size) - v.y) * s + textSizePx * 2, hintPaint,
                                )
                            }
                        }
                    }
                    InProgressStrokes(
                        defaultBrush = penBrush(tools),
                        nextBrush = nextBrush,
                        pointerEventToWorldTransform = toWorld,
                        textureBitmapStore = grainTextures,
                        onStrokesFinished = ::onFinished,
                    )
                }
                // Saudara kanvas: sentuhan di kolom ketik tidak ditelan penangan sentuh kanvas.
                val t = typing
                val ti = if (t == null) -1 else pages.indexOfFirst { it.id == t.page }
                if (t != null && ti >= 0 && size.width > 0) key(t) {
                    val s = view.scale(layout, width())
                    val shown = fitted(t.box, layout.width, layout.height(ti))
                    val left = (shown.x - view.x) * s
                    val top = (shown.y + layout.top(ti) - view.y) * s
                    val host = LocalView.current
                    val keyboard = remember { context.getSystemService(InputMethodManager::class.java) }
                    DisposableEffect(Unit) {
                        // Pindah ke kotak lain: keyboard dibiarkan terbuka.
                        onDispose { if (typing == null || typing === t) keyboard.hideSoftInputFromWindow(host.windowToken, 0) }
                    }
                    // Keyboard ditutup (tombol back saat keyboard terbuka) = selesai mengetik.
                    val keyboardUp = WindowInsets.ime.getBottom(density) > 0
                    var keyboardShown by remember { mutableStateOf(false) }
                    LaunchedEffect(keyboardUp) {
                        if (keyboardUp) keyboardShown = true else if (keyboardShown) finishText()
                    }
                    // Baris kursor tetap di atas keyboard (area kanvas sudah menyusut setinggi keyboard).
                    LaunchedEffect(size, t.caret) {
                        val scale = view.scale(layout, width())
                        val origin = layout.top(ti) + fitted(t.box, layout.width, layout.height(ti)).y
                        val margin = with(density) { 16.dp.toPx() } / scale
                        val visible = size.height / scale
                        val lineTop = origin + t.caret.first
                        val lineBottom = origin + t.caret.second
                        val y = when {
                            lineBottom + margin > view.y + visible -> lineBottom + margin - visible
                            lineTop < view.y -> lineTop - margin
                            else -> return@LaunchedEffect
                        }
                        view = clamp(view.copy(y = y))
                    }
                    Box(Modifier.fillMaxSize().clipToBounds()) {
                        AndroidView(
                            factory = { c ->
                                TextBoxView(c).apply {
                                    edit.setText(t.box.text)
                                    edit.setSelection(edit.length())
                                    onText = { type(t, t.box.copy(text = it)) }
                                    onCaret = { a, b -> t.caret = a to b }
                                    onPen = { ink.lastPen = it }
                                    edit.post {
                                        edit.requestFocus()
                                        keyboard.showSoftInput(edit, 0)
                                    }
                                }
                            },
                            modifier = Modifier.layout { measurable, constraints ->
                                val placeable = measurable.measure(
                                    Constraints.fixed((shown.width * s).roundToInt().coerceAtLeast(1), (shown.height * s).roundToInt().coerceAtLeast(1)),
                                )
                                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(left.roundToInt(), top.roundToInt()) }
                            },
                            update = { it.show(t.box, inkColor(t.box.color, isDark(pages[ti])), s) },
                        )
                        // Bingkai dan pegangan lebar (pojok kanan bawah); tinggi mengikuti isi.
                        Canvas(Modifier.fillMaxSize()) {
                            drawRect(SELECT_BLUE, Offset(left, top), Size(shown.width * s, shown.height * s), style = LineStyle(2.dp.toPx()))
                        }
                        val half = with(density) { 22.dp.toPx() }
                        Box(
                            Modifier.offset { IntOffset((left + shown.width * s - half).roundToInt(), (top + shown.height * s - half / 2).roundToInt()) }
                                .size(44.dp)
                                .semantics { contentDescription = "Ubah lebar kotak teks" }
                                .pointerInput(t) {
                                    var wanted = 0f
                                    detectDragGestures(onDragStart = { wanted = t.box.width }) { change, drag ->
                                        change.consume()
                                        wanted += drag.x / view.scale(layout, width())
                                        type(t, t.box.rewrapped(wanted, layout.width))
                                    }
                                },
                            Alignment.Center,
                        ) { Box(Modifier.size(18.dp).background(SELECT_BLUE, CircleShape)) }
                    }
                }
                if (pages.isNotEmpty() && size.width > 0) {
                    val s = view.scale(layout, width())
                    val current = currentIndex()
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    fun zoomBy(factor: Float) = scrollTo(clamp(view.panZoom(middle, middle, factor, layout, width())))
                    Pill(Modifier.align(Alignment.BottomCenter).padding(8.dp)) {
                        Text("${current + 1} dari ${pages.size}", Modifier.padding(horizontal = 10.dp))
                        BarButton(NulisIcons.Remove, "Perkecil", { zoomBy(0.8f) })
                        Text("${(view.zoom * 100).roundToInt()}%")
                        BarButton(NulisIcons.Add, "Perbesar", { zoomBy(1.25f) })
                    }
                }
                // Tap di luar panel warna menutupnya; kanvas tidak menerima sentuhan itu.
                if (pickingColor) {
                    BackHandler { pickingColor = false }
                    Box(
                        Modifier.fillMaxSize().semantics { contentDescription = "Tutup panel warna" }
                            .pointerInput(Unit) { detectTapGestures { pickingColor = false } },
                    )
                }
                // Saudara kanvas (bukan anaknya): sentuhan di pil tidak sampai ke kanvas.
                Column(
                    Modifier.align(Alignment.TopCenter).padding(8.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                ) {
                    CenteredPills(side = {
                        historyVersion // dibaca supaya tombol ikut berubah
                        UndoPill(history.canUndo, history.canRedo, { finishText(); restore(history.undo()) }, { finishText(); restore(history.redo()) })
                    }) {
                        val mode = when { erasing -> 1; texting -> 2; photoing -> 3; lassoing -> 4; else -> 0 }
                        AnimatedContent(
                            mode, contentAlignment = Alignment.TopCenter, label = "pil alat",
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) },
                        ) { m -> when (m) {
                            1 -> EraserPill(tools, ::setTools)
                            2 -> {
                                val open = typing
                                TextPill(
                                    open?.box?.textSize ?: textSize, open?.box?.color ?: textColor, tools.favorites,
                                    onSize = {
                                        setTextStyle(it, open?.box?.color ?: textColor)
                                        if (open != null) type(open, open.box.copy(textSize = it))
                                    },
                                    onColor = {
                                        setTextStyle(open?.box?.textSize ?: textSize, it)
                                        if (open != null) type(open, open.box.copy(color = it))
                                    },
                                    onDelete = open?.let { ::deleteText },
                                )
                            }
                            3 -> PhotoPill(chosen != null, ::pickPhoto) {
                                chosen?.let { (page, o) -> replaceObject(page, o, null) }
                                chosen = null
                            }
                            4 -> SelectionPill(
                                selection != null, tools.favorites,
                                onColor = { color -> replaceSelected { it.recolored(color) } },
                                onDuplicate = ::duplicateSelected, onDelete = ::deleteSelected,
                                onCopy = ::copySelected, onPaste = if (clipboard == null) null else ::paste,
                            )
                            else -> PenPill(tools, ::setTools, pickingColor) { pickingColor = it }
                        } }
                    }
                    if (saveFailing) {
                        Surface(color = colors.errorContainer, shape = RoundedCornerShape(8.dp)) {
                            Text("Gagal menyimpan, mencoba lagi...", Modifier.padding(8.dp), color = colors.onErrorContainer)
                        }
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            panelOpen && notebook != null && pages.isNotEmpty(),
            enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it },
        ) {
            val paper = notebook ?: return@AnimatedVisibility
            val isPdf = paper.cover.startsWith(PDF_DIR)
            val blank = pages.any { !it.isCover && it.pdfPage == null }
            // Latar pekat dan pointerInput: saat bergeser keluar, sentuhan tidak tembus ke kanvas.
            PagePanel(
                    pages, currentIndex(),
                    Modifier.width(PANEL_WIDTH).fillMaxHeight().background(colors.surface).pointerInput(Unit) {},
                    onOpen = { scrollTo(clamp(view.copy(y = layout.top(it) - layout.gap))) },
                    onBookmark = ::toggleBookmark,
                    onDelete = ::deletePages,
                    onExport = { finishText(); exportPages(paper, it) },
                    onShare = { finishText(); sharePages(paper, it) },
                    onStyle = { styled = it },
                    onCover = { pickingCover = true },
                    onInsert = { p ->
                        arrange {
                            val after = if (p.isCover) dao.coverPage(notebookId)!! else p.id
                            dao.insertPageAfter(notebookId, after, System.currentTimeMillis())
                        }
                    },
                    onDuplicate = { p -> arrange { dao.duplicatePage(notebookId, p.id, System.currentTimeMillis()) } },
                    onMove = { p, to -> arrange { dao.movePage(notebookId, p.id, to, System.currentTimeMillis()); p.id } },
                    look = if (isPdf && !blank) null else {
                        {
                            NotebookLook(paper, isPdf, blank) { typeToo ->
                                pages.forEach { if (typeToo) it.pageType = null; it.spacingMm = null }
                            }
                        }
                    },
                ) { p, frame ->
                    val height = p.height ?: layout.height
                    val small = p.pdfPage?.let { pdfPageBitmap(paper.cover, it, height / layout.width) }
                    val thumbs = p.objects.filter { it.isPhoto }.associate { it.image to key(it.image) { objectBitmap(it.image, 200) } }
                    Canvas(frame.aspectRatio(layout.width / height).clipToBounds()) {
                        val s = this.size.width / layout.width
                        drawPage(paper, layout.width, height, p, Offset.Zero, s, coverPhoto, small?.asAndroidBitmap())
                        val strokes = p.strokes ?: return@Canvas
                        drawIntoCanvas { c -> drawPageObjects(c.nativeCanvas, p.objects, Viewport(), 0f, s, isDark(p), thumbs::get) }
                        drawIntoCanvas { c -> drawPageStrokes(c.nativeCanvas, renderer, strokes, Viewport(), 0f, s, isDark(p)) }
                    }
                }
        }
        }
    }

    val current = notebook
    styled?.let { p -> if (current != null) PageStyleDialog(current, p, { styled = null }) { type, mm -> setPageStyle(p, type, mm) } }
    if (pickingCover && current != null) {
        AlertDialog(
            onDismissRequest = { pickingCover = false },
            confirmButton = { TextButton({ pickingCover = false }) { Text("Selesai") } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                    NotebookLook(current, isPdf = false, blank = false)
                }
            },
        )
    }
    if (pickingPaper && current != null) {
        PaperDialog(current.paperColor, onDismiss = { pickingPaper = false }) { picked ->
            scope.launch {
                try {
                    withContext(NonCancellable + Dispatchers.IO) { dao.setPaperColor(notebookId, picked, System.currentTimeMillis()) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("Nulis", "warna kertas gagal diganti", e)
                    toast("Warna kertas gagal diganti.")
                }
            }
        }
    }
}

/** Tipe kertas dan jarak garis satu halaman; warna ikut notebook. */
@Composable
private fun PageStyleDialog(n: Notebook, p: PageState, onDismiss: () -> Unit, onChange: (PageType?, Float?) -> Unit) {
    val type = p.pageType ?: n.pageType
    val mm = p.spacingMm ?: n.spacingMm
    var spacing by remember(p.id) { mutableStateOf(mm.mm()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tipe kertas halaman ini") },
        confirmButton = { TextButton(onDismiss) { Text("Selesai") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                FilterChip(
                    p.pageType == null && p.spacingMm == null,
                    { spacing = n.spacingMm.mm(); onChange(null, null) },
                    { Text("Ikut notebook") },
                )
                if (type != PageType.PLAIN) SpacingChoices(spacing) { text -> spacing = text; parseSpacing(text)?.let { onChange(p.pageType, it) } }
                TemplateChoices(type, n.paperColor, mm, n.pageSize, n.landscape) { onChange(it, p.spacingMm) }
            }
        },
    )
}

/** Cover dan kertas untuk seluruh notebook; goresan tidak disentuh. Layar ikut lewat [NulisDao.watchNotebook]. */
@Composable
private fun NotebookLook(n: Notebook, isPdf: Boolean, blank: Boolean, onPaper: (typeToo: Boolean) -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    val dao = remember { NulisDb.get(context).dao() }
    val scope = rememberCoroutineScope()
    fun save(write: suspend () -> Unit) = scope.launch {
        try {
            withContext(NonCancellable + Dispatchers.IO) { write() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Nulis", "tampilan notebook gagal diganti", e)
            Toast.makeText(context, "Gagal diganti.", Toast.LENGTH_SHORT).show()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) save {
            val path = saveCover(context.filesDir, context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("foto tidak bisa dibuka"))
            try {
                // Foto yang tidak bisa dibaca tidak boleh menggantikan cover lama.
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(File(context.filesDir, path)))
                changeCover(dao, context.filesDir, n.id, path)
            } catch (e: Exception) {
                File(context.filesDir, path).delete()
                throw e
            }
        }
    }
    if (blank) {
        Text(if (isPdf) "Kertas (halaman tambahan)" else "Kertas", style = MaterialTheme.typography.titleMedium)
        var spacing by remember(n.id) { mutableStateOf(n.spacingMm.mm()) }
        if (n.pageType != PageType.PLAIN) {
            SpacingChoices(spacing) { text ->
                spacing = text
                parseSpacing(text)?.let { save { dao.setSpacing(n.id, it, System.currentTimeMillis()); onPaper(false) } }
            }
        }
        TemplateChoices(n.pageType, n.paperColor, n.spacingMm, n.pageSize, n.landscape) {
            save { dao.setTemplate(n.id, it, n.spacingMm, System.currentTimeMillis()); onPaper(true) }
        }
    }
    if (!isPdf) {
        Text("Cover", style = MaterialTheme.typography.titleMedium)
        val photo = n.cover.startsWith("covers/")
        CoverChoices(n.cover.takeIf { !photo }, photo, { save { changeCover(dao, context.filesDir, n.id, it) } }) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
}

/** Warna goresan yang sedang ditulis: aslinya, dan apakah halaman di bawah pena gelap. */
private class WetInk {
    var real = 0
    var onDark = false
    var lastPen = 0L // kapan pena terakhir terlihat, di kanvas atau di kolom ketik
}

/** Salinan terang goresan hitam untuk halaman gelap; ikut hilang bersama goresan aslinya. */
// Disinkronkan: ekspor menggambar di luar main thread.
private val lightened = Collections.synchronizedMap(WeakHashMap<Stroke, Stroke>())

private fun Stroke.onPage(dark: Boolean): Stroke {
    val color = inkColor(brush.colorIntArgb, dark)
    return if (color == brush.colorIntArgb) this else lightened.getOrPut(this) { copy(brush.copyWithColorIntArgb(color)) }
}

/** Goresan satu halaman yang mulai di dunia y = [top], pada posisi layar [v] dengan [s] px per satuan halaman. */
fun drawPageStrokes(
    canvas: android.graphics.Canvas,
    renderer: CanvasStrokeRenderer,
    strokes: List<PageStroke>,
    v: Viewport,
    top: Float,
    s: Float,
    dark: Boolean = false,
    lifted: Set<PageStroke> = emptySet(), // pilihan lasso yang sedang digeser sejauh [by]
    by: Offset = Offset.Zero,
    grow: Float = 1f, // ... dan diskalakan terhadap [anchor] (pratinjau ubah ukuran, tanpa membangun ulang goresan)
    anchor: Offset = Offset.Zero,
) {
    val m = android.graphics.Matrix().apply { setTranslate(-v.x, top - v.y); postScale(s, s) }
    canvas.save()
    // Renderer Ink tidak menerapkan matrix-nya (hanya untuk anti-alias): canvas harus di-transform sendiri.
    canvas.concat(m)
    val grownMatrix = android.graphics.Matrix(m).apply { preScale(grow, grow) } // untuk anti-alias Ink
    for (st in strokes) {
        val up = st in lifted
        val shift = Offset(st.dx, st.dy) + if (up) by else Offset.Zero
        canvas.save()
        if (up && grow != 1f) {
            canvas.translate(anchor.x, anchor.y)
            canvas.scale(grow, grow)
            canvas.translate(-anchor.x, -anchor.y)
        }
        canvas.translate(shift.x, shift.y)
        renderer.draw(canvas, st.stroke.onPage(dark), if (up) grownMatrix else m)
        canvas.restore()
    }
    canvas.restore()
}

private val brokenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB00020.toInt(); textAlign = Paint.Align.CENTER }

@Composable
private fun coverPhoto(n: Notebook?): ImageBitmap? {
    val cover = n?.cover?.takeIf { it.startsWith("covers/") } ?: return null
    return photoBitmap(cover, minSide = 1600) { ImageDecoder.createSource(File(it.filesDir, cover)) }
}

@Composable
private fun objectBitmap(name: String, minSide: Int): Bitmap? =
    photoBitmap(name, minSide) { ImageDecoder.createSource(File(it.filesDir, name)) }?.asAndroidBitmap()

private val pdfPaint = Paint(Paint.FILTER_BITMAP_FLAG)

/** Satu halaman tanpa goresan: cover, latar PDF, atau kertas bertemplate. [origin] = pojok kiri atas di layar, [s] = px per satuan halaman. */
fun DrawScope.drawPage(
    n: Notebook,
    width: Float,
    height: Float,
    page: PageState,
    origin: Offset,
    s: Float,
    coverPhoto: ImageBitmap?,
    pdf: Bitmap?,
    pdfFailed: Boolean = false,
) {
    val w = width * s
    val h = height * s
    inset(origin.x, origin.y, size.width - origin.x - w, size.height - origin.y - h) {
        if (page.isCover) {
            drawCover(n.cover, coverPhoto)
        } else if (page.pdfPage != null) {
            drawRect(Color.White)
            if (pdf != null) drawIntoCanvas { it.nativeCanvas.drawBitmap(pdf, null, RectF(0f, 0f, size.width, size.height), pdfPaint) }
        } else {
            clipRect {
                drawRect(n.paperColor.color)
                drawTemplate(page.pageType ?: n.pageType, n.paperColor, page.spacingMm ?: n.spacingMm, s * UNITS_PER_MM)
            }
        }
    }
    val problem = when {
        page.broken -> "Halaman ini gagal dimuat. Isinya tidak diubah."
        pdfFailed -> "Halaman PDF ini gagal ditampilkan."
        else -> return
    }
    brokenPaint.textSize = w / 50
    drawIntoCanvas { it.nativeCanvas.drawText(problem, origin.x + w / 2, origin.y + h / 2, brokenPaint) }
}
