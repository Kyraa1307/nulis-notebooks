package id.nulis

import androidx.compose.material3.Surface
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class Section(val title: String, val icon: ImageVector) {
    DOCS("Dokumen", NulisIcons.Document),
    FAVORITES("Favorit", NulisIcons.Star),
    TRASH("Sampah", NulisIcons.Delete),
}

private val dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("id"))
private fun date(millis: Long) = dateFormat.format(Date(millis))

private const val CARD_ASPECT = 0.72f
private val BLUE_BUTTON = Color(0xFF2563EB) // putih di atasnya kontras 5,2:1
private val ROOT_ZONE = 72.dp

/** Buku yang sedang diangkat; posisi relatif ke area grid, [grab] = titik pegang di dalam kartu. */
private data class Drag(val book: Notebook, val pos: Offset, val grab: Offset, val width: Float, val moved: Boolean = false)

private fun LazyGridState.itemAt(pos: Offset) = layoutInfo.visibleItemsInfo.firstOrNull {
    val x = pos.x - it.offset.x
    val y = pos.y - (it.offset.y - layoutInfo.viewportStartOffset)
    x >= 0 && x < it.size.width && y >= 0 && y < it.size.height
}

@Composable
fun HomeScreen(dao: NulisDao, filesDir: File, dark: Boolean, onDarkChange: (Boolean) -> Unit, onOpen: (Long) -> Unit) {
    var section by rememberSaveable { mutableStateOf(Section.DOCS) }
    var folderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var folderName by rememberSaveable { mutableStateOf("") }
    var byName by rememberSaveable { mutableStateOf(false) }
    var reversed by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf<String?>(null) } // null = kolom cari tertutup
    var selecting by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<Long>()) }
    var pickedFolders by remember { mutableStateOf(setOf<Long>()) }
    var loadFailed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    // Yang terakhir disusun menang: mode pilih, lalu cari, lalu folder, lalu bagian.
    BackHandler(enabled = section != Section.DOCS) { section = Section.DOCS }
    BackHandler(enabled = folderId != null) { folderId = null }
    BackHandler(enabled = query != null) { query = null }
    BackHandler(enabled = selecting) { selecting = false; picked = emptySet(); pickedFolders = emptySet() }

    val search = query?.trim().orEmpty()
    val trash = section == Section.TRASH && search.isEmpty()
    fun <T> Flow<List<T>>.safe() = catch { Log.e("Nulis", "gagal memuat beranda", it); loadFailed = true }
    val notebooks by remember(section, folderId, byName, search, attempt) {
        when {
            search.isNotEmpty() -> dao.search(search, byName)
            section == Section.FAVORITES -> dao.favorites(byName)
            section == Section.TRASH -> dao.trashedNotebooks()
            else -> dao.notebooks(folderId, byName)
        }.safe()
    }.collectAsState(initial = null)
    val folders by remember(section, folderId, byName, search, attempt) {
        when {
            search.isNotEmpty() || section == Section.FAVORITES || folderId != null -> flowOf(emptyList())
            section == Section.TRASH -> dao.trashedFolders()
            else -> dao.folders(byName)
        }.safe()
    }.collectAsState(initial = null)

    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var creatingFolder by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Notebook?>(null) }
    var renamingFolder by remember { mutableStateOf<Folder?>(null) }
    var recoloring by remember { mutableStateOf<Notebook?>(null) }
    var moving by remember { mutableStateOf<List<Long>?>(null) }
    var deleting by remember { mutableStateOf<Notebook?>(null) }
    var deletingFolder by remember { mutableStateOf<Pair<Folder, Int>?>(null) }
    var grouping by remember { mutableStateOf<List<Long>?>(null) } // dua buku menunggu nama folder
    var menuKey by remember { mutableStateOf<String?>(null) } // kartu yang menunya terbuka
    var drag by remember { mutableStateOf<Drag?>(null) }
    val gridState = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    val rootZonePx = with(LocalDensity.current) { ROOT_ZONE.toPx() }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val canDrag = section == Section.DOCS && search.isEmpty() && !selecting

    fun targetAt(pos: Offset): String? = when {
        pos.x < 0 || pos.y < 0 || pos.x >= area.width || pos.y >= area.height -> null // di luar grid = tempat lain
        folderId != null && pos.y >= area.height - rootZonePx -> DROP_ROOT
        else -> gridState.itemAt(pos)?.key as? String
    }

    val over by remember(folderId) {
        derivedStateOf { drag?.takeIf { it.moved }?.let { d -> targetAt(d.pos)?.takeIf { dropAction(d.book.id, it, folderId != null) != null } } }
    }

    // NonCancellable: tulisan yang sudah dimulai tidak boleh terpotong saat layar ditutup.
    fun write(error: String, onDone: (Boolean) -> Unit = {}, block: suspend () -> Unit) {
        scope.launch {
            val ok = try {
                withContext(NonCancellable + Dispatchers.IO) { block() }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Nulis", error, e)
                false
            }
            onDone(ok)
            if (!ok) snackbar.showSnackbar(error)
        }
    }

    fun throwAway(notebookIds: List<Long>, folderIds: List<Long>) {
        write("Gagal dibuang.", { ok ->
            if (ok) {
                scope.launch {
                    if (snackbar.showSnackbar("Dipindahkan ke Sampah", "Urungkan") == SnackbarResult.ActionPerformed) {
                        write("Gagal dipulihkan.") {
                            if (notebookIds.isNotEmpty()) dao.restoreNotebooks(notebookIds)
                            if (folderIds.isNotEmpty()) dao.restoreFolders(folderIds)
                        }
                    }
                }
            }
        }) {
            val now = System.currentTimeMillis()
            if (notebookIds.isNotEmpty()) dao.trashNotebooks(notebookIds, now)
            if (folderIds.isNotEmpty()) dao.trashFolders(folderIds, now)
        }
    }

    fun drop(d: Drag) {
        when (val action = dropAction(d.book.id, targetAt(d.pos), folderId != null)) {
            is Drop.Move -> write("Gagal dipindahkan.") { dao.moveNotebooks(listOf(d.book.id), action.folderId) }
            is Drop.Group -> grouping = listOf(d.book.id, action.otherId)
            null -> {}
        }
    }

    // Di area grid, bukan di kartu: kartu asal boleh tergulir keluar layar saat diseret.
    // Sesudah tahan, event diambil di pass Initial supaya grid tidak bergulir dan kartu tidak terbuka.
    val dragBooks = Modifier.pointerInput(canDrag) {
        if (!canDrag) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val item = gridState.itemAt(press.position) ?: return@awaitEachGesture
            val key = item.key as? String
            val book = notebooks?.firstOrNull { "n${it.id}" == key } ?: return@awaitEachGesture
            val corner = Offset(item.offset.x.toFloat(), (item.offset.y - gridState.layoutInfo.viewportStartOffset).toFloat())
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            var current = Drag(book, press.position, press.position - corner, item.size.toSize().width)
            drag = current
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val moved = current.moved || (change.position - press.position).getDistance() > viewConfiguration.touchSlop
                    current = current.copy(pos = change.position, moved = moved)
                    drag = current
                    val up = change.changedToUpIgnoreConsumed()
                    change.consume()
                    if (up) {
                        if (moved) drop(current) else menuKey = key // tahan tanpa seret = menu, seperti sebelumnya
                        break
                    }
                }
            } finally {
                drag = null
            }
        }
    }

    // Gulir otomatis selama kartu ditahan dekat tepi atas/bawah.
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    LaunchedEffect(drag != null) {
        while (drag != null) {
            withFrameNanos {}
            val d = drag?.takeIf { it.moved } ?: continue
            val bottom = area.height - if (folderId != null) rootZonePx else 0f
            val step = when {
                d.pos.y < edge -> -edge / 5
                d.pos.y > bottom - edge && d.pos.y < bottom -> edge / 5
                else -> continue
            }
            gridState.scrollBy(step)
        }
    }

    val context = LocalContext.current
    var importing by remember { mutableStateOf(false) }
    // Pemilih file sistem: tidak butuh izin penyimpanan.
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val folder = folderId.takeIf { section == Section.DOCS }
        importing = true
        scope.launch {
            val error = withContext(NonCancellable + Dispatchers.IO) {
                try {
                    importPdf(
                        dao, filesDir, context.cacheDir,
                        { context.contentResolver.openInputStream(uri) ?: throw IOException("file tidak bisa dibuka") },
                        pdfName(context.contentResolver, uri), folder,
                    )
                    null
                } catch (e: Exception) {
                    Log.e("Nulis", "impor PDF gagal", e)
                    (e as? PdfImportException)?.message ?: "PDF gagal diimpor."
                }
            }
            importing = false
            if (error != null) snackbar.showSnackbar(error)
        }
    }

    val exportPdf = rememberPdfExport(dao)
    val (createBackup, restoreFromBackup) = rememberBackup()
    val prefs = remember { context.getSharedPreferences("nulis", Context.MODE_PRIVATE) }
    var autoTree by remember { mutableStateOf(prefs.getString(AUTO_TREE, null)) }
    fun setAutoFolder(tree: Uri?) {
        try {
            setAutoBackupFolder(context, tree)
            autoTree = tree?.toString()
        } catch (e: SecurityException) {
            Log.e("Nulis", "folder cadangan ditolak", e)
            scope.launch { snackbar.showSnackbar("Folder itu tidak bisa dipakai.") }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) setAutoFolder(uri)
    }

    fun endSelection() { selecting = false; picked = emptySet(); pickedFolders = emptySet() }

    fun go(to: Section) { section = to; folderId = null; query = null; endSelection() }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            NavigationRail(
                Modifier.fillMaxHeight().padding(8.dp).glass(RoundedCornerShape(20.dp)),
                containerColor = Color.Transparent,
            ) {
                Spacer(Modifier.size(8.dp))
                for (s in Section.entries) {
                    if (s == Section.TRASH) HorizontalDivider(Modifier.width(48.dp).padding(vertical = 8.dp))
                    NavigationRailItem(
                        selected = section == s && search.isEmpty(),
                        onClick = { go(s) },
                        icon = { Icon(s.icon, null) },
                        label = { Text(s.title) },
                    )
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 24.dp)) {
                // Baris atas: kembali (di folder), judul, cari, pengaturan.
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (folderId != null && search.isEmpty()) {
                        IconButton(onClick = { folderId = null; endSelection() }) { Icon(NulisIcons.Back, "Kembali ke Dokumen") }
                    }
                    val title = when {
                        search.isNotEmpty() -> "Hasil pencarian"
                        folderId != null -> folderName
                        else -> section.title
                    }
                    Text(
                        title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val q = query
                    if (q == null) {
                        IconButton(onClick = { query = ""; endSelection() }) { Icon(NulisIcons.Search, "Cari judul") }
                    } else {
                        OutlinedTextField(
                            value = q,
                            onValueChange = { query = it.take(MAX_NAME) },
                            placeholder = { Text("Cari judul") },
                            singleLine = true,
                            leadingIcon = { Icon(NulisIcons.Search, null) },
                            trailingIcon = { IconButton(onClick = { query = null }) { Icon(NulisIcons.Close, "Tutup pencarian") } },
                            modifier = Modifier.width(280.dp),
                        )
                    }
                    IconButton(onClick = { settings = true }) { Icon(NulisIcons.Settings, "Pengaturan") }
                }

                // Baris aksi: baru, urutkan, pilih; atau aksi pilihan.
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).fadeInOn(selecting),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selecting) {
                        val count = picked.size + pickedFolders.size
                        Text("$count dipilih", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        val notebookList = notebooks.orEmpty().filter { it.id in picked }
                        TextButton(enabled = picked.isNotEmpty() && pickedFolders.isEmpty(), onClick = { moving = picked.toList() }) { Text("Pindahkan") }
                        val allFav = notebookList.isNotEmpty() && notebookList.all { it.favorite }
                        TextButton(enabled = picked.isNotEmpty(), onClick = {
                            val ids = picked.toList()
                            write("Favorit gagal diubah.") { ids.forEach { dao.setFavorite(it, !allFav) } }
                            endSelection()
                        }) { Text(if (allFav) "Hapus favorit" else "Favorit") }
                        TextButton(enabled = count > 0, onClick = { throwAway(picked.toList(), pickedFolders.toList()); endSelection() }) {
                            Text("Buang", color = if (count > 0) MaterialTheme.colorScheme.error else Color.Unspecified)
                        }
                        OutlinedButton(onClick = ::endSelection) { Text("Selesai") }
                    } else {
                        if (section == Section.DOCS && search.isEmpty()) {
                            Box {
                                var menu by remember { mutableStateOf(false) }
                                Button(
                                    onClick = { menu = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = BLUE_BUTTON, contentColor = Color.White),
                                ) {
                                    Icon(NulisIcons.Add, null, Modifier.size(18.dp))
                                    Text(" Baru")
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Notebook") }, onClick = { menu = false; creating = true })
                                    DropdownMenuItem(text = { Text("Impor PDF") }, onClick = { menu = false; pickPdf.launch(arrayOf("application/pdf")) })
                                    if (folderId == null) DropdownMenuItem(text = { Text("Folder") }, onClick = { menu = false; creatingFolder = true })
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (!trash) {
                            for ((name, label) in listOf(false to "Tanggal", true to "Nama")) {
                                FilterChip(
                                    selected = byName == name,
                                    onClick = { Sort(byName, reversed).tap(name).let { byName = it.byName; reversed = it.reversed } },
                                    label = { Text(if (byName == name) "$label ${Sort(byName, reversed).arrow}" else label) },
                                )
                            }
                            TextButton(onClick = { selecting = true }) { Text("Pilih") }
                        }
                    }
                }

                // Sampah selalu urut waktu dibuang.
                val sort = if (trash) Sort() else Sort(byName, reversed)
                val list = notebooks?.let { sort.apply(it) }
                val folderList = folders?.let { sort.apply(it) }
                val center = Modifier.fillMaxSize().padding(32.dp)
                Box(Modifier.fillMaxSize().fadeInOn(section to folderId)) {
                when {
                    loadFailed -> Message(center, "Daftar gagal dimuat.", "Coba lagi") { loadFailed = false; attempt++ }
                    list == null || folderList == null -> Box(center, Alignment.Center) { CircularProgressIndicator() }
                    list.isEmpty() && folderList.isEmpty() -> when {
                        search.isNotEmpty() -> Message(center, "Tidak ada judul yang cocok.")
                        section == Section.FAVORITES -> Message(center, "Belum ada favorit. Ketuk bintang di notebook.")
                        section == Section.TRASH -> Message(center, "Sampah kosong.")
                        folderId != null -> Message(center, "Folder ini kosong.", "+ Notebook baru") { creating = true }
                        else -> Message(center, "Belum ada notebook.", "+ Notebook baru") { creating = true }
                    }
                    else -> Box(Modifier.fillMaxSize().onSizeChanged { area = it }.then(dragBooks)) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(150.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        if (folderList.isNotEmpty()) heading(HEADING_FOLDERS, "Folder")
                        items(folderList, key = { "f${it.id}" }) { f ->
                            val menu = if (trash) {
                                listOf(
                                    "Pulihkan" to { write("Gagal dipulihkan.") { dao.restoreFolders(listOf(f.id)) } },
                                    "Hapus permanen" to {
                                        write("Folder gagal dihapus.") {
                                            val count = dao.notebookCount(f.id)
                                            withContext(Dispatchers.Main) { deletingFolder = f to count }
                                        }
                                    },
                                )
                            } else {
                                listOf(
                                    "Ganti nama" to { renamingFolder = f },
                                    "Buang ke Sampah" to { throwAway(emptyList(), listOf(f.id)) },
                                )
                            }
                            Card(
                                name = f.name,
                                date = if (trash) "Dibuang ${date(f.deletedAt ?: 0)}" else date(f.updatedAt),
                                selecting = selecting,
                                selected = f.id in pickedFolders,
                                favorite = null,
                                menu = menu,
                                menuOpen = menuKey == "f${f.id}",
                                onMenu = { menuKey = if (it) "f${f.id}" else null },
                                target = over == "f${f.id}",
                                onToggleFavorite = {},
                                onOpen = when {
                                    selecting -> { { pickedFolders = pickedFolders.toggle(f.id) } }
                                    trash -> null
                                    else -> { { folderId = f.id; folderName = f.name } }
                                },
                            ) { FolderShape(Modifier.fillMaxSize()) }
                        }
                        if (list.isNotEmpty()) heading(HEADING_NOTEBOOKS, "Notebook")
                        items(list, key = { "n${it.id}" }) { n ->
                            val menu = if (trash) {
                                listOf(
                                    "Pulihkan" to { write("Gagal dipulihkan.") { dao.restoreNotebooks(listOf(n.id)) } },
                                    "Hapus permanen" to { deleting = n },
                                )
                            } else {
                                listOf(
                                    "Ganti nama" to { renaming = n },
                                    "Warna kertas" to { recoloring = n },
                                    "Pindahkan ke folder" to { moving = listOf(n.id) },
                                    "Ekspor PDF" to { exportPdf(n, null) },
                                    "Buang ke Sampah" to { throwAway(listOf(n.id), emptyList()) },
                                )
                            }
                            Card(
                                name = n.name,
                                date = if (trash) "Dibuang ${date(n.deletedAt ?: 0)}" else date(n.updatedAt),
                                selecting = selecting,
                                selected = n.id in picked,
                                favorite = if (trash) null else n.favorite,
                                menu = menu,
                                menuOpen = menuKey == "n${n.id}",
                                onMenu = { menuKey = if (it) "n${n.id}" else null },
                                target = over == "n${n.id}",
                                draggable = canDrag,
                                dragged = drag?.book?.id == n.id,
                                onToggleFavorite = { write("Favorit gagal diubah.") { dao.setFavorite(n.id, !n.favorite) } },
                                onOpen = when {
                                    selecting -> { { picked = picked.toggle(n.id) } }
                                    trash -> null
                                    else -> { { onOpen(n.id) } }
                                },
                            ) { BookFrame(Modifier.fillMaxSize()) { Cover(n.cover, Modifier.fillMaxSize()) } }
                        }
                    }
                    drag?.let { d ->
                        if (folderId != null) {
                            val on = over == DROP_ROOT
                            val colors = MaterialTheme.colorScheme
                            Box(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(ROOT_ZONE)
                                    .background(if (on) colors.primary else colors.surfaceVariant, RoundedCornerShape(12.dp)),
                                Alignment.Center,
                            ) { Text("Keluarkan ke Dokumen", color = if (on) colors.onPrimary else colors.onSurfaceVariant) }
                        }
                        // Kartu bayangan di bawah jari.
                        Box(
                            Modifier.offset { IntOffset((d.pos.x - d.grab.x).roundToInt(), (d.pos.y - d.grab.y).roundToInt()) }
                                .width(with(LocalDensity.current) { d.width.toDp() }).aspectRatio(CARD_ASPECT).alpha(0.8f),
                        ) { BookFrame(Modifier.fillMaxSize()) { Cover(d.book.cover, Modifier.fillMaxSize()) } }
                    }
                    }
                }
                }
            }
        }
    }

    if (importing) {
        // Tidak bisa ditutup: menahan impor ganda dan pindah layar sampai selesai.
        AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text("Mengimpor PDF...")
                }
            },
            confirmButton = {},
        )
    }

    if (creating) {
        NewNotebookDialog(
            onDismiss = { creating = false },
            onCreate = { notebook, photo, context, onDone ->
                val folder = folderId.takeIf { section == Section.DOCS }
                write("Notebook gagal dibuat. Coba lagi, atau pilih foto lain.", { ok -> onDone(); if (ok) creating = false }) {
                    val cover = if (photo == null) {
                        notebook.cover
                    } else {
                        saveCover(filesDir, context.contentResolver.openInputStream(photo) ?: throw IOException("foto tidak bisa dibuka"))
                    }
                    try {
                        val title = notebook.name.ifBlank { defaultName(dao.allNotebooks().map { it.name }) }
                        dao.createNotebook(notebook.copy(name = title, cover = cover, folderId = folder))
                    } catch (e: Exception) {
                        if (photo != null) File(filesDir, cover).delete()
                        throw e
                    }
                }
            },
        )
    }

    if (creatingFolder) {
        NameDialog("Folder baru", "", "Nama folder", "Buat", onDismiss = { creatingFolder = false }) { name ->
            write("Folder gagal dibuat.") { dao.insert(Folder(name = name, updatedAt = System.currentTimeMillis())) }
        }
    }

    grouping?.let { ids ->
        NameDialog("Folder baru", "Folder baru", "Nama folder", "Buat", onDismiss = { grouping = null }) { name ->
            write("Folder gagal dibuat.") { dao.createFolderWith(name, ids, System.currentTimeMillis()) }
        }
    }

    renaming?.let { n ->
        NameDialog("Ganti nama", n.name, "Judul", "Simpan", onDismiss = { renaming = null }) { name ->
            write("Nama gagal diganti.") { dao.rename(n.id, name, System.currentTimeMillis()) }
        }
    }

    renamingFolder?.let { f ->
        NameDialog("Ganti nama folder", f.name, "Nama folder", "Simpan", onDismiss = { renamingFolder = null }) { name ->
            write("Nama gagal diganti.") { dao.renameFolder(f.id, name, System.currentTimeMillis()) }
        }
    }

    recoloring?.let { n ->
        PaperDialog(n.paperColor, onDismiss = { recoloring = null }) { picked ->
            write("Warna kertas gagal diganti.") { dao.setPaperColor(n.id, picked, System.currentTimeMillis()) }
        }
    }

    moving?.let { ids ->
        val all by remember { dao.folders(byName = true).safe() }.collectAsState(initial = emptyList())
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text("Pindahkan ke folder") },
            text = {
                Column {
                    (listOf<Folder?>(null) + all).forEach { f ->
                        TextButton(
                            onClick = {
                                moving = null
                                endSelection()
                                write("Gagal dipindahkan.") { dao.moveNotebooks(ids, f?.id) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(f?.name ?: "Dokumen (tanpa folder)", Modifier.fillMaxWidth()) }
                    }
                    if (all.isEmpty()) Text("Belum ada folder. Buat lewat + Baru > Folder.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moving = null }) { Text("Batal") } },
        )
    }

    deleting?.let { n ->
        ConfirmDelete(
            "\"${n.name}\" dan semua halamannya akan dihapus permanen. Tidak bisa dibatalkan.",
            onDismiss = { deleting = null },
        ) { write("Notebook gagal dihapus.") { deleteNotebook(dao, filesDir, n) } }
    }

    deletingFolder?.let { (f, count) ->
        ConfirmDelete(
            "Folder \"${f.name}\" dan $count notebook di dalamnya akan dihapus permanen. Tidak bisa dibatalkan.",
            onDismiss = { deletingFolder = null },
        ) { write("Folder gagal dihapus.") { deleteFolder(dao, filesDir, f.id) } }
    }

    // Sidebar pengaturan dari kanan (sisi tombol gir).
    BackHandler(enabled = settings) { settings = false }
    AnimatedVisibility(settings, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(Color(0x66000000))
                .semantics { contentDescription = "Tutup pengaturan" }
                .pointerInput(Unit) { detectTapGestures { settings = false } },
        )
    }
    AnimatedVisibility(
        settings, Modifier.align(Alignment.CenterEnd),
        enter = slideInHorizontally { it }, exit = slideOutHorizontally { it },
    ) {
        Surface(
            Modifier.width(320.dp).fillMaxHeight(),
            shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
                Text("Pengaturan", style = MaterialTheme.typography.headlineSmall)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Tema gelap", Modifier.weight(1f))
                    Switch(checked = dark, onCheckedChange = onDarkChange, modifier = Modifier.semantics { contentDescription = "Tema gelap" })
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = { settings = false; createBackup() }) { Text("Buat cadangan") }
                TextButton(onClick = { settings = false; restoreFromBackup() }) { Text("Pulihkan") }
                Text(
                    "Pulihkan menambahkan isi cadangan; catatan yang sudah ada tidak diubah.",
                    style = MaterialTheme.typography.bodySmall,
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Cadangan otomatis", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (autoTree == null) {
                        "Mati. Pilih folder untuk mencadangkan sekali sehari saat aplikasi ditinggalkan."
                    } else {
                        // Dibaca ulang tiap dialog dibuka: cadangan berjalan di latar dan menulis prefs kapan saja.
                        val at = remember(settings) { prefs.getLong(AUTO_AT, 0) }
                        remember(settings) { prefs.getString(AUTO_ERROR, null) }?.let { "Gagal: $it" }
                            ?: if (at == 0L) "Belum ada. Dibuat saat aplikasi ditinggalkan." else "Terakhir: ${date(at)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row {
                    TextButton(onClick = { pickFolder.launch(null) }) { Text("Pilih folder") }
                    if (autoTree != null) TextButton(onClick = { setAutoFolder(null) }) { Text("Matikan") }
                }
                TextButton(onClick = { settings = false }, Modifier.align(Alignment.End)) { Text("Tutup") }
            }
        }
    }
    }
}

/** Judul bagian selebar grid. */
private fun LazyGridScope.heading(key: String, title: String) = item(key = key, span = { GridItemSpan(maxLineSpan) }) {
    Text(title, style = MaterialTheme.typography.titleMedium)
}

private fun Set<Long>.toggle(id: Long) = if (id in this) this - id else this + id

@Composable
private fun Message(modifier: Modifier, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier, Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (action != null) Button(onClick = onAction) { Text(action) }
    }
}

/** [onPick] hanya dipanggil kalau warnanya berubah; dialog selalu tertutup. */
@Composable
fun PaperDialog(current: PaperColor, onDismiss: () -> Unit, onPick: (PaperColor) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Warna kertas") },
        text = { PaperPicker(current) { onDismiss(); if (it != current) onPick(it) } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
fun NameDialog(title: String, initial: String, label: String, confirm: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { NameField(name, label) { name = it } },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onDismiss(); onSave(name.trim()) }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
fun ConfirmDelete(text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hapus permanen?") },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) { Text("Hapus permanen", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

/** Map biru. */
@Composable
private fun FolderShape(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = w * 0.78f
        val top = size.height - h
        val r = CornerRadius(w * 0.06f)
        drawRoundRect(Color(0xFF2F6FD6), Offset(0f, top), Size(w * 0.42f, h * 0.3f), r)
        drawRoundRect(Color(0xFF2F6FD6), Offset(0f, top + h * 0.1f), Size(w, h * 0.9f), r)
        drawRoundRect(Color(0xFF4A8BF0), Offset(0f, top + h * 0.2f), Size(w, h * 0.8f), r)
    }
}

/**
 * Kartu notebook/folder: gambar, bintang ([favorite] null = tanpa bintang), nama dengan chevron menu, tanggal.
 * [onOpen] null = ketuk gambar membuka menu (isi sampah tidak bisa dibuka).
 */
@Composable
private fun Card(
    name: String,
    date: String,
    selecting: Boolean,
    selected: Boolean,
    favorite: Boolean?,
    menu: List<Pair<String, () -> Unit>>,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    target: Boolean,
    draggable: Boolean = false, // tahan ditangani area grid (seret), bukan kartu
    dragged: Boolean = false,
    onToggleFavorite: () -> Unit,
    onOpen: (() -> Unit)?,
    picture: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.alpha(if (dragged) 0.4f else 1f).then(
            if (target) Modifier.background(colors.primaryContainer, RoundedCornerShape(10.dp)).border(3.dp, colors.primary, RoundedCornerShape(10.dp)) else Modifier,
        ),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(CARD_ASPECT)
                .combinedClickable(
                    onClickLabel = if (selecting) "Pilih" else "Buka",
                    role = if (selecting) Role.Checkbox else Role.Button,
                    onLongClick = if (selecting || draggable) null else ({ onMenu(true) }),
                    onClick = onOpen ?: { onMenu(true) },
                )
                .semantics {
                    contentDescription = name
                    if (draggable) onLongClick("Menu $name") { onMenu(true); true }
                    if (selecting) stateDescription = if (selected) "Dipilih" else "Tidak dipilih"
                },
        ) {
            picture()
            if (favorite != null && !selecting) {
                IconButton(onClick = onToggleFavorite, Modifier.align(Alignment.TopEnd)) {
                    Icon(
                        if (favorite) NulisIcons.Star else NulisIcons.StarBorder,
                        if (favorite) "Hapus $name dari favorit" else "Jadikan $name favorit",
                        Modifier.background(Color(0x66000000), CircleShape).padding(4.dp),
                        tint = if (favorite) Color(0xFFFFC83D) else Color.White,
                    )
                }
            }
            if (selecting) {
                Box(
                    Modifier.matchParentSize().then(
                        if (selected) Modifier.border(3.dp, colors.primary, RoundedCornerShape(10.dp)).background(Color(0x33000000)) else Modifier,
                    ),
                )
                Icon(
                    NulisIcons.Check, null,
                    Modifier.align(Alignment.TopStart).padding(8.dp).size(28.dp).background(Color.White, CircleShape),
                    tint = if (selected) colors.primary else Color(0xFFBDBDBD),
                )
            }
        }
        Box {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(6.dp))
                    .combinedClickable(enabled = !selecting, onClickLabel = "Menu $name", role = Role.Button, onClick = { onMenu(true) }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (!selecting) Icon(NulisIcons.ExpandMore, null, Modifier.size(20.dp))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenu(false) }) {
                menu.forEach { (label, action) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { onMenu(false); action() })
                }
            }
        }
        Text(
            date, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}
