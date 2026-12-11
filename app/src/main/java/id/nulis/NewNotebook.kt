package id.nulis

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val PaperColor.color: Color
    get() = when (this) {
        PaperColor.WHITE -> Color(0xFFFFFFFF)
        PaperColor.YELLOW -> Color(0xFFFFF4B8)
        PaperColor.BLUE -> Color(0xFFDCEBFA)
        PaperColor.PINK -> Color(0xFFFBE0E8)
        PaperColor.GREEN -> Color(0xFFDFF2DC)
        PaperColor.DARK -> Color(0xFF2B2B2B)
    }

val PaperColor.label
    get() = when (this) {
        PaperColor.WHITE -> "Putih"
        PaperColor.YELLOW -> "Kuning"
        PaperColor.BLUE -> "Biru"
        PaperColor.PINK -> "Merah muda"
        PaperColor.GREEN -> "Hijau"
        PaperColor.DARK -> "Gelap"
    }

val PageType.label
    get() = when (this) {
        PageType.RULED -> "Bergaris"
        PageType.GRID -> "Kotak"
        PageType.PLAIN -> "Polos"
        PageType.DOT -> "Titik"
        PageType.CORNELL -> "Cornell"
        PageType.LEGAL -> "Legal"
        PageType.SINGLE_COLUMN -> "Satu kolom"
        PageType.MONTHLY_PLANNER -> "Planner bulanan"
        PageType.TODO -> "Daftar tugas"
    }

private val PageSize.label get() = if (name.startsWith("A")) name else name.lowercase().replaceFirstChar { it.uppercase() }

private val TEMPLATE_CATEGORIES = listOf(
    "Dasar" to listOf(PageType.PLAIN, PageType.DOT, PageType.RULED, PageType.GRID),
    "Menulis" to listOf(PageType.CORNELL, PageType.LEGAL, PageType.SINGLE_COLUMN),
    "Perencana" to listOf(PageType.MONTHLY_PLANNER, PageType.TODO),
)

private val SPACINGS = listOf("Rapat" to "5", "Sedang" to "7", "Lebar" to "9")
const val MAX_NAME = 60

@Composable
fun NameField(name: String, label: String = "Judul", onChange: (String) -> Unit) {
    OutlinedTextField(
        value = name,
        onValueChange = { onChange(it.take(MAX_NAME)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Satu pilihan dalam kelompok: bingkai tebal = terpilih, nama dibacakan TalkBack. */
@Composable
fun Choice(selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(5.dp),
    ) { content() }
}

@Composable
fun PaperPicker(selected: PaperColor, onSelect: (PaperColor) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperColor.entries.forEach { paper ->
            Choice(paper == selected, "Kertas ${paper.label}", { onSelect(paper) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(width = 56.dp, height = 40.dp).background(paper.color)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    )
                    Text(paper.label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Bentuk buku: sudut kanan membulat, punggung gelap di kiri. */
@Composable
fun BookFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 10.dp, bottomEnd = 10.dp)
    Box(modifier.shadow(3.dp, shape).clip(shape)) {
        content()
        Canvas(Modifier.matchParentSize()) {
            val spine = size.width * 0.08f
            drawRect(Brush.horizontalGradient(listOf(Color(0x55000000), Color(0x11000000)), 0f, spine), size = Size(spine, size.height))
            drawLine(Color(0x33FFFFFF), Offset(spine, 0f), Offset(spine, size.height), 1.dp.toPx())
        }
    }
}

/** Pratinjau kertas (bukan gambar editor): cukup untuk membedakan template, ukuran, orientasi, warna. */
@Composable
fun PaperPreview(type: PageType, paper: PaperColor, spacingMm: Float, pageSize: PageSize, landscape: Boolean, modifier: Modifier = Modifier) {
    val wMm = if (landscape) pageSize.heightMm else pageSize.widthMm
    val hMm = if (landscape) pageSize.widthMm else pageSize.heightMm
    Canvas(modifier.aspectRatio(wMm / hMm).background(paper.color).border(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        drawTemplate(type, paper, spacingMm, size.width / wMm)
    }
}

/** Garis template pada kertas seukuran [DrawScope.size]; [mm] = piksel per milimeter. */
fun DrawScope.drawTemplate(type: PageType, paper: PaperColor, spacingMm: Float, mm: Float) {
    val step = maxOf(spacingMm * mm, 2f)
    val line = if (paper == PaperColor.DARK) Color(0x66FFFFFF) else Color(0x80546E7A)
    val dot = if (paper == PaperColor.DARK) Color(0xCCFFFFFF) else Color(0xE6455A64)
    val red = Color(0x99E57373)
    val w = size.width
    val h = size.height
    val stroke = maxOf(0.6f, 0.15f * mm)
    fun rows(from: Float, x0: Float = 0f, x1: Float = w, to: Float = h) {
        var y = from + step
        while (y < to) { drawLine(line, Offset(x0, y), Offset(x1, y), stroke); y += step }
    }
    when (type) {
        PageType.PLAIN -> {}
        PageType.RULED -> rows(0f)
        PageType.DOT -> {
            var y = step
            while (y < h) {
                var x = step
                while (x < w) { drawCircle(dot, maxOf(0.8f, 0.35f * mm), Offset(x, y)); x += step }
                y += step
            }
        }
        PageType.GRID -> {
            rows(0f)
            var x = step
            while (x < w) { drawLine(line, Offset(x, 0f), Offset(x, h), stroke); x += step }
        }
        PageType.CORNELL -> {
            drawLine(line, Offset(0f, h * 0.1f), Offset(w, h * 0.1f), stroke * 2)
            rows(h * 0.1f, to = h * 0.8f)
            drawLine(line, Offset(w * 0.3f, h * 0.1f), Offset(w * 0.3f, h * 0.8f), stroke * 2)
            drawLine(line, Offset(0f, h * 0.8f), Offset(w, h * 0.8f), stroke * 2)
        }
        PageType.LEGAL -> {
            rows(step * 2)
            for (dx in listOf(0f, 1.2f)) drawLine(red, Offset(32 * mm + dx * mm, 0f), Offset(32 * mm + dx * mm, h), stroke)
        }
        PageType.SINGLE_COLUMN -> {
            val m = w * 0.12f
            drawRect(line, Offset(m, h * 0.04f), Size(w - 2 * m, h * 0.08f), style = Stroke(stroke * 1.5f))
            rows(h * 0.14f, m, w - m)
        }
        PageType.MONTHLY_PLANNER -> {
            val top = h * 0.12f
            drawLine(line, Offset(w * 0.06f, top * 0.6f), Offset(w * 0.5f, top * 0.6f), stroke * 3)
            for (c in 0..7) drawLine(line, Offset(w * c / 7, top), Offset(w * c / 7, h), stroke)
            for (r in 0..5) drawLine(line, Offset(0f, top + (h - top) * r / 5), Offset(w, top + (h - top) * r / 5), stroke)
        }
        PageType.TODO -> {
            val gap = step * 1.6f
            val box = gap * 0.45f
            var y = gap
            while (y < h - gap / 2) {
                drawRect(line, Offset(w * 0.08f, y - box), Size(box, box), style = Stroke(stroke))
                drawLine(line, Offset(w * 0.08f + box * 1.8f, y), Offset(w * 0.92f, y), stroke)
                y += gap
            }
        }
    }
}

/** Kelompok yang bisa dilipat, untuk galeri cover dan template. */
@Composable
private fun Category(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(true) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = if (open) "Lipat" else "Buka") { open = !open },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(NulisIcons.ExpandMore, null, Modifier.rotate(if (open) 180f else 0f))
    }
    if (open) content()
}

/** [selected] = indeks cover bawaan terpilih (null kalau cover foto). */
@Composable
fun CoverChoices(selected: String?, hasPhoto: Boolean, onCover: (String) -> Unit, onPhoto: () -> Unit) {
    Choice(hasPhoto, "Cover dari foto sendiri", onPhoto) {
        Text(if (hasPhoto) "Ganti foto" else "+ Foto sendiri", Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
    }
    coverCategories.forEach { (category, indices) ->
        Category(category) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                indices.forEach { i ->
                    Choice(selected == "$i", "Cover ${coverName(i)}", { onCover("$i") }) {
                        BookFrame(Modifier.size(width = 64.dp, height = 88.dp)) { Cover("$i", Modifier.fillMaxSize()) }
                    }
                }
            }
        }
    }
}

@Composable
fun SpacingChoices(spacing: String, onChange: (String) -> Unit) {
    Text("Jarak garis", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SPACINGS.forEach { (label, value) ->
            FilterChip(selected = spacing == value, onClick = { onChange(value) }, label = { Text("$label ($value mm)") })
        }
        OutlinedTextField(
            value = spacing,
            onValueChange = { onChange(it.take(5)) },
            label = { Text("Jarak (mm)") },
            singleLine = true,
            isError = parseSpacing(spacing) == null,
            supportingText = { Text("Isi angka 3 sampai 20") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(160.dp),
        )
    }
}

@Composable
fun TemplateChoices(type: PageType, paper: PaperColor, spacingMm: Float, pageSize: PageSize, landscape: Boolean, onType: (PageType) -> Unit) {
    TEMPLATE_CATEGORIES.forEach { (category, types) ->
        Category(category) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                types.forEach { t ->
                    Choice(type == t, "Template ${t.label}", { onType(t) }) {
                        Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(88.dp), Alignment.Center) {
                                PaperPreview(t, paper, spacingMm, pageSize, landscape, Modifier.wrapAspect(landscape))
                            }
                            Text(t.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NewNotebookDialog(
    onDismiss: () -> Unit,
    onCreate: (Notebook, Uri?, android.content.Context, onDone: () -> Unit) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    var name by rememberSaveable { mutableStateOf("") }
    var cover by rememberSaveable { mutableStateOf("0") }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    var type by rememberSaveable { mutableStateOf(PageType.RULED) }
    var spacing by rememberSaveable { mutableStateOf("7") }
    var paper by rememberSaveable { mutableStateOf(PaperColor.WHITE) }
    var pageSize by rememberSaveable { mutableStateOf(PageSize.A4) }
    var landscape by rememberSaveable { mutableStateOf(false) }
    var editingCover by rememberSaveable { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) photo = it }
    val mm = if (type == PageType.PLAIN) 7f else parseSpacing(spacing)

    val coverThumb: @Composable (Modifier) -> Unit = { m ->
        val uri = photo
        if (uri == null) Cover(cover, m) else PhotoCover(photoBitmap(uri) { ImageDecoder.createSource(it.contentResolver, uri) }, m)
    }

    val left: @Composable ColumnScope.() -> Unit = {
        NameField(name, "Judul (boleh kosong)") { name = it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Choice(editingCover, "Pilih cover", { editingCover = true }) {
                    BookFrame(Modifier.size(width = 96.dp, height = 132.dp)) { coverThumb(Modifier.fillMaxSize()) }
                }
                Text("Cover", style = MaterialTheme.typography.labelLarge)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Choice(!editingCover, "Pilih kertas", { editingCover = false }) {
                    Box(Modifier.size(width = 132.dp, height = 132.dp), Alignment.Center) {
                        PaperPreview(type, paper, mm ?: 7f, pageSize, landscape, Modifier.padding(4.dp).wrapAspect(landscape))
                    }
                }
                Text("Kertas", style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(
            "${type.label} · ${paper.label} · ${pageSize.label} ${if (landscape) "mendatar" else "tegak"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val right: @Composable ColumnScope.() -> Unit = {
        if (editingCover) {
            CoverChoices(cover.takeIf { photo == null }, photo != null, { cover = it; photo = null }) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    var open by remember { mutableStateOf(false) }
                    OutlinedButton(onClick = { open = true }, Modifier.semantics { contentDescription = "Ukuran kertas ${pageSize.label}" }) {
                        Text("Ukuran: ${pageSize.label}")
                        Icon(NulisIcons.ExpandMore, null)
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        PageSize.entries.forEach { s ->
                            DropdownMenuItem(
                                text = { Text("${s.label}  (${s.widthMm.mm()} × ${s.heightMm.mm()} mm)") },
                                onClick = { pageSize = s; open = false },
                            )
                        }
                    }
                }
                FilterChip(selected = !landscape, onClick = { landscape = false }, label = { Text("Tegak") })
                FilterChip(selected = landscape, onClick = { landscape = true }, label = { Text("Mendatar") })
            }
            Text("Warna kertas", style = MaterialTheme.typography.titleSmall)
            PaperPicker(paper) { paper = it }
            if (type != PageType.PLAIN) SpacingChoices(spacing) { spacing = it }
            TemplateChoices(type, paper, mm ?: 7f, pageSize, landscape) { type = it }
        }
    }

    // Ketuk di luar dialog tidak menutup: isian jangan hilang karena telapak tangan.
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(
            Modifier.fillMaxWidth(0.94f).widthIn(max = 1100.dp).fillMaxHeight(0.92f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
                Text("Notebook baru", style = MaterialTheme.typography.headlineSmall)
                BoxWithConstraints(Modifier.weight(1f)) {
                    val gap = Arrangement.spacedBy(12.dp)
                    if (maxWidth >= 640.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Column(Modifier.width(280.dp).verticalScroll(rememberScrollState()), gap, content = left)
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), gap, content = right)
                        }
                    } else {
                        Column(Modifier.verticalScroll(rememberScrollState()), gap) { left(); right() }
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(enabled = !saving, onClick = onDismiss) { Text("Batal") }
                    Button(
                        enabled = !saving && mm != null,
                        onClick = {
                            saving = true
                            val notebook = Notebook(
                                name = name.trim(), cover = cover, pageType = type, spacingMm = mm!!,
                                paperColor = paper, updatedAt = System.currentTimeMillis(),
                                pageSize = pageSize, landscape = landscape,
                            )
                            onCreate(notebook, photo, context) { saving = false }
                        },
                    ) { Text(if (saving) "Menyimpan..." else "Buat") }
                }
            }
        }
    }
}

/** Kertas tegak mengisi tinggi kotak, mendatar mengisi lebarnya. */
private fun Modifier.wrapAspect(landscape: Boolean) = if (landscape) fillMaxWidth() else fillMaxHeight()

fun Float.mm() = toString().removeSuffix(".0").replace('.', ',')
