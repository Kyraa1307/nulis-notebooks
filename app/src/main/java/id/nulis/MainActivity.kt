package id.nulis

import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.activity.compose.BackHandler
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import kotlinx.coroutines.flow.catch

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AB4FF), onPrimary = Color(0xFF0B1F44),
    secondaryContainer = Color(0xFF2F3B52), onSecondaryContainer = Color(0xFFDCE6FF),
    background = Color(0xFF1C1C1E), onBackground = Color(0xFFECECEC),
    surface = Color(0xFF1C1C1E), onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFFB0B0B5),
    surfaceContainerLowest = Color(0xFF111113), surfaceContainerLow = Color(0xFF18181A),
    surfaceContainer = Color(0xFF242426), surfaceContainerHigh = Color(0xFF2C2C2E), surfaceContainerHighest = Color(0xFF363638),
    outline = Color(0xFF7C7C82), outlineVariant = Color(0xFF3A3A3C),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF2563EB), onPrimary = Color.White,
    background = Color(0xFFF5F5F7), surface = Color(0xFFF5F5F7),
    surfaceContainerLowest = Color(0xFFE4E4E8),
)

class MainActivity : ComponentActivity() {
    private fun bars(dark: Boolean) {
        val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(style, style)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("nulis", MODE_PRIVATE)
        bars(prefs.getBoolean("dark", true))
        super.onCreate(savedInstanceState)
        sweepImagesAtStart(this)
        val dao = NulisDb.get(this).dao()
        setContent {
            var dark by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
            var tabs by remember { mutableStateOf(Tabs.decode(prefs.getString("tabs", null))) }
            var books by remember { mutableStateOf(emptyMap<Long, Notebook>()) }
            val holder = rememberSaveableStateHolder()

            // Semua notebook yang tampil (search "" = semua folder): nama tab, dan tab yang notebooknya dibuang/dihapus ditutup.
            LaunchedEffect(Unit) {
                dao.search("", byName = false)
                    .catch { Log.e("Nulis", "daftar tab gagal dimuat", it) }
                    .collect { list ->
                        books = list.associateBy { it.id }
                        tabs = tabs.keepOnly(books.keys)
                    }
            }
            LaunchedEffect(tabs) { prefs.edit { putString("tabs", tabs.encode()) } }

            MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
                Surface(Modifier.fillMaxSize().backdrop(), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        TabBar(dao, tabs, books) { next ->
                            // Buku yang ditutup lalu dibuka lagi mulai dari cover, bukan posisi lama.
                            (tabs.open - next.open.toSet()).forEach { holder.removeState(it) }
                            tabs = next
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            val active = tabs.active
                            // Disusun sebelum isi tab, jadi penangan back di dalamnya (panel, folder) menang.
                            BackHandler(enabled = active != null) { tabs = tabs.copy(active = null) }
                            // Selama memudar, layar lama dan baru tersusun bersamaan sebentar.
                            Crossfade(active, animationSpec = tween(180), label = "layar") { active ->
                            if (active == null) {
                                holder.SaveableStateProvider("home") {
                                    HomeScreen(
                                        dao, filesDir, dark,
                                        onDarkChange = { dark = it; bars(it); prefs.edit { putBoolean("dark", it) } },
                                        onOpen = { tabs = tabs.open(it) },
                                    )
                                }
                            } else {
                                // Hanya tab aktif yang tersusun: tombol Focus Pen sampai ke editor ini saja. Goresan sudah di PageStore.
                                holder.SaveableStateProvider(active) {
                                    Editor(active, Modifier.fillMaxSize(), onMissing = { tabs = tabs.close(active) })
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        autoBackupIfDue(this)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!isPenButton(event)) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) penButtonPresses.tryEmit(Unit)
        return true
    }
}

@Composable
private fun TabBar(dao: NulisDao, tabs: Tabs, books: Map<Long, Notebook>, onChange: (Tabs) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Notebook?>(null) }
    var recoloring by remember { mutableStateOf<Notebook?>(null) }
    val exportPdf = rememberPdfExport(dao)

    // NonCancellable: tulisan yang sudah dimulai tidak boleh terpotong.
    fun write(error: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) { block() }
            } catch (e: Exception) {
                Log.e("Nulis", error, e)
                Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    renaming?.let { n ->
        NameDialog("Ganti nama", n.name, "Judul", "Simpan", onDismiss = { renaming = null }) { name ->
            write("Nama gagal diganti.") { dao.rename(n.id, name, System.currentTimeMillis()) }
        }
    }
    recoloring?.let { n ->
        PaperDialog(n.paperColor, onDismiss = { recoloring = null }) { picked ->
            write("Warna kertas gagal diganti.") { dao.setPaperColor(n.id, picked, System.currentTimeMillis()) }
        }
    }

    Row(
        Modifier.fillMaxWidth().height(48.dp).glass().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab(tabs.active == null, { onChange(tabs.copy(active = null)) }) { Icon(NulisIcons.Home, "Beranda", Modifier.padding(end = 8.dp)) }
        Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            for (id in tabs.open) {
                val book = books[id]
                val name = book?.name.orEmpty()
                Tab(tabs.active == id, { onChange(tabs.open(id)) }) {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                    if (tabs.active == id && book != null) {
                        Box {
                            IconButton(onClick = { menu = true }, Modifier.size(40.dp)) {
                                Icon(NulisIcons.ExpandMore, "Menu $name", Modifier.size(20.dp))
                            }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Ganti nama") }, { menu = false; renaming = book })
                                DropdownMenuItem({ Text("Warna kertas") }, { menu = false; recoloring = book })
                                DropdownMenuItem({ Text("Ekspor PDF") }, { menu = false; exportPdf(book, null) })
                                DropdownMenuItem(
                                    { Text(if (book.favorite) "Hapus dari favorit" else "Jadikan favorit") },
                                    { menu = false; write("Favorit gagal diubah.") { dao.setFavorite(id, !book.favorite) } },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { onChange(tabs.close(id)) }, Modifier.size(40.dp)) {
                        Icon(NulisIcons.Close, "Tutup tab $name", Modifier.size(18.dp))
                    }
                }
            }
        }
        IconButton(onClick = { onChange(tabs.copy(active = null)) }) { Icon(NulisIcons.Add, "Buka beranda") }
    }
}

@Composable
private fun Tab(selected: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 2.dp).height(40.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.surfaceContainerHighest else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
