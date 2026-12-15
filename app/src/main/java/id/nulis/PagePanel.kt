package id.nulis

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/**
 * Panel halaman: miniatur atau bookmark saja, plus mode pilih untuk hapus.
 * Nomor = urutan di [pages] (cover = 1), sama dengan indikator di kanvas. [thumbnail] menggambar satu halaman.
 */
@Composable
fun PagePanel(
    pages: List<PageState>,
    current: Int,
    modifier: Modifier,
    onOpen: (Int) -> Unit,
    onBookmark: (PageState) -> Unit,
    onDelete: (Set<Long>) -> Unit,
    onExport: (Set<Long>) -> Unit,
    onShare: (Set<Long>) -> Unit,
    onStyle: (PageState) -> Unit,
    onCover: () -> Unit,
    onInsert: (PageState) -> Unit,
    onDuplicate: (PageState) -> Unit,
    onMove: (PageState, Int) -> Unit, // posisi baru di antara halaman isi, mulai 0
    look: (@Composable ColumnScope.() -> Unit)?, // setelan cover/kertas; null = tidak ada yang berlaku
    thumbnail: @Composable (PageState, Modifier) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var bookmarksOnly by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<Long>?>(null) } // null = bukan mode pilih
    var confirming by remember { mutableStateOf(false) }
    var styling by rememberSaveable { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var moving by remember { mutableStateOf<PageState?>(null) }
    val content = pages.count { !it.isCover }
    val shown = pages.withIndex().filter { !bookmarksOnly || it.value.bookmarked }

    Column(modifier.glass()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (!styling || look == null) TextButton({ picked = if (picked == null) emptySet() else null }) { Text(if (picked == null) "Pilih" else "Batal") }
            FilterChip(!bookmarksOnly && (!styling || look == null), { styling = false; bookmarksOnly = false; picked = picked?.let { emptySet() } }, { Text("Miniatur") })
            FilterChip(bookmarksOnly && (!styling || look == null), { styling = false; bookmarksOnly = true; picked = picked?.let { emptySet() } }, { Text("Bookmark") })
            if (look != null) FilterChip(styling, { styling = true; bookmarksOnly = false; picked = null }, { Text("Tampilan") })
        }
        if (styling && look != null) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                Arrangement.spacedBy(12.dp), content = look,
            )
            return@Column
        }
        picked?.let { ids ->
            // Cover boleh diekspor tetapi tidak boleh dihapus.
            val cover = pages.any { it.isCover && it.id in ids }
            val all = !cover && ids.size >= content
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Text(
                    when {
                        cover -> "${ids.size} dipilih; cover tidak bisa dihapus"
                        all -> "Minimal satu halaman harus tersisa"
                        else -> "${ids.size} dipilih"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow {
                    TextButton({ onExport(ids) }, enabled = ids.isNotEmpty()) { Text("Ekspor PDF") }
                    TextButton({ onShare(ids) }, enabled = ids.isNotEmpty()) { Text("Bagikan") }
                    TextButton({ confirming = true }, enabled = ids.isNotEmpty() && !cover && !all) { Text("Hapus") }
                }
            }
        }
        if (shown.isEmpty()) {
            Text("Belum ada halaman yang dibookmark.", Modifier.padding(16.dp), color = colors.onSurfaceVariant)
        }
        LazyVerticalGrid(
            GridCells.Fixed(1),
            Modifier.weight(1f).fillMaxWidth(),
            rememberLazyGridState(current),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shown) { (i, p) ->
                val ids = picked
                val chosen = ids != null && p.id in ids
                val selectable = p.id >= 0
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        val edge = chosen || i == current
                        thumbnail(
                            p,
                            Modifier.fillMaxWidth()
                                .border(if (edge) 3.dp else 1.dp, if (edge) colors.primary else colors.outlineVariant)
                                .combinedClickable(
                                    enabled = ids == null || selectable,
                                    onClickLabel = if (ids == null) "Buka halaman" else "Pilih",
                                    onLongClickLabel = "Menu halaman",
                                    onLongClick = if (ids == null && p.id >= 0) ({ menuFor = p.id }) else null,
                                ) {
                                    if (ids == null) onOpen(i) else picked = if (chosen) ids - p.id else ids + p.id
                                }
                                .semantics {
                                    contentDescription = "Halaman ${i + 1}"
                                    selected = i == current
                                    if (ids != null) stateDescription = if (chosen) "Dipilih" else "Tidak dipilih"
                                },
                        )
                        if (ids == null && p.id >= 0) {
                            Box(Modifier.align(Alignment.TopStart)) {
                                IconButton({ menuFor = p.id }) {
                                    Icon(
                                        NulisIcons.MoreVert, "Menu halaman ${i + 1}",
                                        Modifier.background(Color(0x66000000), CircleShape).padding(4.dp), tint = Color.White,
                                    )
                                }
                                DropdownMenu(menuFor == p.id, { menuFor = null }) {
                                    @Composable
                                    fun item(label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { menuFor = null; action() })
                                    if (p.isCover) item("Ganti cover", onCover) else if (p.pdfPage == null) item("Ganti tipe kertas") { onStyle(p) }
                                    item("Sisipkan halaman sesudahnya") { onInsert(p) }
                                    if (!p.isCover) {
                                        item("Duplikat") { onDuplicate(p) }
                                        item("Pindahkan ke nomor…") { moving = p }
                                    }
                                }
                            }
                        }
                        if (ids == null && !p.isCover && selectable) {
                            IconButton({ onBookmark(p) }, Modifier.align(Alignment.TopEnd)) {
                                Icon(
                                    if (p.bookmarked) NulisIcons.Bookmark else NulisIcons.BookmarkBorder,
                                    if (p.bookmarked) "Hapus bookmark halaman ${i + 1}" else "Bookmark halaman ${i + 1}",
                                    Modifier.background(Color(0x66000000), CircleShape).padding(4.dp),
                                    tint = if (p.bookmarked) Color(0xFFFF6B6B) else Color.White,
                                )
                            }
                        } else if (ids != null && selectable) {
                            Icon(
                                NulisIcons.Check, null,
                                Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp).background(Color.White, CircleShape),
                                tint = if (chosen) colors.primary else Color(0xFFBDBDBD),
                            )
                        }
                    }
                    Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = colors.onSurface)
                }
            }
        }
    }

    moving?.let { p ->
        val first = pages.size - content + 1 // nomor halaman isi pertama (sesudah cover)
        var text by remember(p.id) { mutableStateOf("") }
        val number = text.toIntOrNull()?.takeIf { it in first..pages.size }
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text("Pindahkan ke nomor") },
            text = {
                OutlinedTextField(
                    text, { text = it.filter(Char::isDigit).take(6) },
                    label = { Text("Nomor $first sampai ${pages.size}") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = { TextButton({ moving = null; onMove(p, number!! - first) }, enabled = number != null) { Text("Pindahkan") } },
            dismissButton = { TextButton({ moving = null }) { Text("Batal") } },
        )
    }

    val ids = picked
    if (confirming && ids != null) {
        ConfirmDelete(
            "${ids.size} halaman beserta tulisannya akan dihapus permanen. Tidak bisa dibatalkan.",
            onDismiss = { confirming = false },
        ) { picked = null; onDelete(ids) }
    }
}
