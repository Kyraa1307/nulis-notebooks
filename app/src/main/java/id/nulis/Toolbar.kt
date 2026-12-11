package id.nulis

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.graphics.Color as AndroidColor

val BAR_COLOR = Color(0xFF1E3A5F)
// Kaca gelap: cukup pekat supaya ikon putih tetap kontras di atas kertas putih (~7:1).
private val PILL_COLOR = Color(0xD62A2D33)
private val PILL_EDGE = Brush.verticalGradient(listOf(Color(0x73FFFFFF), Color(0x1FFFFFFF)))
private val ACTIVE_COLOR = Color(0xFFE3ECFA)
val SELECT_BLUE = Color(0xFF7FB2FF)

/** Tombol ikon di bar/pil gelap; [selected] = berlatar terang. */
@Composable
fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit, selected: Boolean = false, enabled: Boolean = true) {
    IconButton(onClick, Modifier.size(44.dp), enabled = enabled) {
        // Sorotan lebih kecil dari area sentuh supaya tidak terpotong lengkung ujung pil.
        Box(Modifier.size(34.dp).background(if (selected) ACTIVE_COLOR else Color.Transparent, CircleShape), Alignment.Center) {
            Icon(icon, label, Modifier.size(20.dp), tint = if (selected) BAR_COLOR else Color.White.copy(alpha = if (enabled) 1f else 0.35f))
        }
    }
}

@Composable
fun Pill(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(
        modifier, shape = RoundedCornerShape(28.dp), color = PILL_COLOR, contentColor = Color.White,
        border = BorderStroke(1.dp, PILL_EDGE),
    ) {
        Row(
            // Tinggi tetap: semua pil sama tinggi dan isinya segaris.
            Modifier.horizontalScroll(rememberScrollState()).height(56.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** [main] tepat di tengah (sejajar ikon bar atas); [side] di kirinya. [main] yang terlalu lebar digulir, tidak menimpa. */
@Composable
fun CenteredPills(side: @Composable () -> Unit, main: @Composable () -> Unit) {
    Layout(listOf(side, main)) { (sides, mains), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = 8.dp.roundToPx()
        val left = sides.first().measure(loose)
        // Ruang yang sama disisakan di kanan supaya tetap di tengah.
        val centre = mains.first().measure(loose.copy(maxWidth = (constraints.maxWidth - 2 * (left.width + gap)).coerceAtLeast(0)))
        val x = (constraints.maxWidth - centre.width) / 2
        layout(constraints.maxWidth, maxOf(left.height, centre.height)) {
            centre.place(x, 0)
            left.place(x - gap - left.width, 0)
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(28.dp).background(Color(0x55FFFFFF)))

/** Lingkaran yang bisa dipilih (ukuran atau warna): terpilih berbingkai biru. */
@Composable
private fun Dot(selected: Boolean, label: String, onClick: () -> Unit, diameter: Float, color: Color) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .border(2.dp, if (selected) SELECT_BLUE else Color.Transparent, CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Box(Modifier.size(diameter.dp).background(color, CircleShape).border(1.dp, Color(0x66FFFFFF), CircleShape))
    }
}

/** Tiga preset ukuran milik [tool]; ketuk yang sudah terpilih (atau tombol opsi) membuka slider. */
@Composable
private fun Sizes(tool: Tool, tools: ToolSettings, onChange: (ToolSettings) -> Unit, optionsButton: Boolean) {
    val setting = tools.of(tool)
    var open by remember(tool) { mutableStateOf(false) }
    Box {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (optionsButton) BarButton(NulisIcons.Tune, "Opsi ${tool.label}", { open = true })
            setting.presets.forEachIndexed { i, size ->
                val selected = setting.selected == i
                Dot(
                    selected, "Ukuran ${i + 1} ${tool.label}: ${size.roundToInt()}",
                    { if (selected) open = true else onChange(tools.update(tool) { it.copy(selected = i) }) },
                    diameter = 8f + 8f * i, color = Color.White,
                )
            }
        }
        DropdownMenu(open, { open = false }) {
            Column(Modifier.width(280.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                // "px" = satuan halaman (penghapus: dp layar).
                val shown = "${setting.size.roundToInt()} px"
                Text("Ukuran ${tool.label.lowercase()}: $shown")
                Slider(
                    value = setting.size,
                    onValueChange = { v -> onChange(tools.update(tool) { it.withSize(v) }) },
                    valueRange = tool.minSize..tool.maxSize,
                    modifier = Modifier.semantics { contentDescription = "Ukuran ${tool.label}" },
                )
                if (tool == Tool.PENCIL) {
                    Text("Kepekatan: ${(tools.pencilOpacity * 100).roundToInt()}%")
                    Slider(
                        value = tools.pencilOpacity,
                        onValueChange = { onChange(tools.copy(pencilOpacity = it)) },
                        valueRange = MIN_OPACITY..1f,
                        modifier = Modifier.semantics { contentDescription = "Kepekatan pensil" },
                    )
                }
            }
        }
    }
}


private val PEN_ICONS = mapOf(
    Tool.PEN to NulisIcons.Calligraphy, Tool.PENCIL to NulisIcons.Pencil, Tool.HIGHLIGHTER to NulisIcons.Highlighter,
    Tool.CALLIGRAPHY to NulisIcons.FountainPen,
)

@Composable
fun PenPill(tools: ToolSettings, onChange: (ToolSettings) -> Unit, modifier: Modifier = Modifier) {
    var picking by remember { mutableStateOf(false) }
    val current = tools.of(tools.pen).color
    Pill(modifier) {
        PEN_ICONS.forEach { (tool, icon) ->
            BarButton(icon, tool.label, { onChange(tools.copy(pen = tool)) }, selected = tools.pen == tool)
        }
        Divider()
        Sizes(tools.pen, tools, onChange, optionsButton = false)
        Divider()
        tools.favorites.forEach { c ->
            Dot(c == current, "Warna ${hex(c)}", { onChange(tools.update(tools.pen) { it.copy(color = c) }) }, 24f, Color(c))
        }
        BarButton(NulisIcons.Add, "Pilih warna lain", { picking = true })
    }
    if (picking) {
        ColorDialog(
            current, tools.favorites,
            onFavorites = { onChange(tools.copy(favorites = it)) },
            onPick = { c -> onChange(tools.update(tools.pen) { it.copy(color = c) }); picking = false },
            onDismiss = { picking = false },
        )
    }
}

@Composable
fun UndoPill(canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit) {
    Pill {
        BarButton(NulisIcons.Undo, "Batalkan", onUndo, enabled = canUndo)
        BarButton(NulisIcons.Redo, "Ulangi", onRedo, enabled = canRedo)
    }
}

/** Aksi untuk goresan yang dilingkari lasso. */
@Composable
fun SelectionPill(selected: Boolean, colors: List<Int>, onColor: (Int) -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    Pill {
        if (!selected) {
            Text("Lingkari goresan", Modifier.padding(horizontal = 10.dp, vertical = 12.dp))
        } else {
            BarButton(NulisIcons.Copy, "Duplikat", onDuplicate)
            BarButton(NulisIcons.Delete, "Hapus pilihan", onDelete)
            Divider()
            colors.forEach { c -> Dot(false, "Ganti warna ${hex(c)}", { onColor(c) }, 24f, Color(c)) }
        }
    }
}

/** "Standar" menghapus bagian yang digosok, "Goresan" menghapus goresan utuh. */
@Composable
fun EraserPill(tools: ToolSettings, onChange: (ToolSettings) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Pill(modifier) {
        Box {
            TextButton({ open = true }, Modifier.semantics { contentDescription = "Mode penghapus" }) {
                Text(if (tools.wholeStroke) "Goresan" else "Standar", color = Color.White)
                Icon(NulisIcons.ExpandMore, null, tint = Color.White)
            }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem({ Text("Standar (bagian yang digosok)") }, { onChange(tools.copy(wholeStroke = false)); open = false })
                DropdownMenuItem({ Text("Goresan (satu goresan utuh)") }, { onChange(tools.copy(wholeStroke = true)); open = false })
            }
        }
        Divider()
        Sizes(Tool.ERASER, tools, onChange, optionsButton = true)
    }
}

/** Mode foto: tambah, dan hapus foto yang dipilih. */
@Composable
fun PhotoPill(selected: Boolean, onAdd: () -> Unit, onDelete: () -> Unit) {
    Pill {
        BarButton(NulisIcons.Add, "Tambah foto", onAdd)
        if (selected) BarButton(NulisIcons.Delete, "Hapus foto", onDelete)
    }
}

/** Setelan teks, untuk kotak yang sedang diketik dan kotak berikutnya. [onDelete] null = tidak ada kotak. */
@Composable
fun TextPill(size: Float, color: Int, colors: List<Int>, onSize: (Float) -> Unit, onColor: (Int) -> Unit, onDelete: (() -> Unit)?) {
    Pill {
        Box {
            var open by remember { mutableStateOf(false) }
            TextButton({ open = true }, Modifier.semantics { contentDescription = "Ukuran huruf" }) {
                Text("${size.roundToInt()} px", color = Color.White)
            }
            // Tidak mengambil fokus: keyboard dan sesi ketik tetap hidup.
            DropdownMenu(open, { open = false }, properties = PopupProperties(focusable = false)) {
                Column(Modifier.width(240.dp).padding(horizontal = 16.dp)) {
                    Text("Ukuran huruf: ${size.roundToInt()} px")
                    Slider(size, onSize, valueRange = 25f..200f)
                }
            }
        }
        Divider()
        (colors + color).distinct().forEach { c -> Dot(c == color, "Warna teks ${hex(c)}", { onColor(c) }, 24f, Color(c)) }
        if (onDelete != null) {
            Divider()
            BarButton(NulisIcons.Delete, "Hapus teks", onDelete)
        }
    }
}

/** Roda warna (rona + kejenuhan), terang-gelap, hex, dan favorit. */
@Composable
private fun ColorDialog(
    initial: Int,
    favorites: List<Int>,
    onFavorites: (List<Int>) -> Unit,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    fun hsvOf(c: Int) = FloatArray(3).also { AndroidColor.colorToHSV(c, it) }
    val start = remember { hsvOf(initial) }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    var text by remember { mutableStateOf(hex(initial)) }
    // Warna dari hex dipakai persis; roda dan slider menimpanya.
    var color by remember { mutableStateOf(initial or (0xFF shl 24)) }

    fun fromWheel() {
        color = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
        text = hex(color)
    }

    fun use(c: Int) {
        val h = hsvOf(c)
        hue = h[0]; sat = h[1]; value = h[2]
        color = c
        text = hex(c)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onPick(color) }) { Text("Pakai") } },
        dismissButton = { TextButton(onDismiss) { Text("Batal") } },
        title = { Text("Warna") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Canvas(
                    Modifier.size(200.dp).semantics { contentDescription = "Roda warna" }.pointerInput(Unit) {
                        awaitEachGesture {
                            var change = awaitFirstDown()
                            while (change.pressed) {
                                val r = size.width / 2f
                                val d = change.position - Offset(r, r)
                                hue = ((atan2(d.y, d.x) * 180 / PI).toFloat() + 360) % 360
                                sat = (d.getDistance() / r).coerceAtMost(1f)
                                if (value < 0.05f) value = 1f
                                fromWheel()
                                change.consume()
                                change = awaitPointerEvent().changes.firstOrNull { it.id == change.id } ?: break
                            }
                        }
                    },
                ) {
                    val r = size.minDimension / 2
                    drawCircle(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                    drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), radius = r))
                    drawCircle(Color.Black.copy(alpha = 1f - value))
                    val a = hue * PI.toFloat() / 180
                    val p = center + Offset(cos(a), sin(a)) * (sat * r)
                    drawCircle(Color.White, 8.dp.toPx(), p, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.Black, 10.dp.toPx(), p, style = Stroke(1.dp.toPx()))
                }
                Slider(value, { value = it; fromWheel() }, Modifier.semantics { contentDescription = "Terang warna" })
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(Color(color), CircleShape).border(1.dp, Color.Gray, CircleShape))
                    OutlinedTextField(
                        text,
                        { t ->
                            text = t.take(7)
                            parseHex(text)?.let { c ->
                                val h = hsvOf(c)
                                hue = h[0]; sat = h[1]; value = h[2]
                                color = c
                            }
                        },
                        Modifier.width(140.dp),
                        label = { Text("Hex") },
                        isError = parseHex(text) == null,
                        singleLine = true,
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    favorites.forEach { c -> Dot(c == color, "Favorit ${hex(c)}", { use(c) }, 28f, Color(c)) }
                }
                if (color in favorites) {
                    TextButton({ onFavorites(favorites - color) }) { Text("Hapus dari favorit") }
                } else {
                    TextButton({ onFavorites(favorites + color) }, enabled = favorites.size < MAX_FAVORITES) {
                        Text(if (favorites.size < MAX_FAVORITES) "Simpan ke favorit" else "Favorit penuh ($MAX_FAVORITES)")
                    }
                }
            }
        },
    )
}
