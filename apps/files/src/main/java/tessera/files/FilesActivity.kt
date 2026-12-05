package tessera.files

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraButton
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraMenuItem
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraOption
import tessera.controls.TesseraPage
import tessera.controls.TesseraPivot
import tessera.controls.TesseraTextField
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

@Composable
fun appTitle() = stringResource(R.string.app_title)

class FilesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                FilesApp()
            }
        }
    }
}

/** Files waiting to be pasted, kept while the app runs so they can be carried between folders. */
private data class Clipboard(val files: List<File>, val move: Boolean)

private sealed interface Overlay {
    data object Sort : Overlay
    data object NewFolder : Overlay
    data class Rename(val file: File) : Overlay
    data class Details(val entry: FileEntry) : Overlay
    data class Delete(val files: List<File>) : Overlay
}

private fun hasAccess(context: Context): Boolean = if (Build.VERSION.SDK_INT >= 30) {
    Environment.isExternalStorageManager()
} else {
    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
}

@Composable
private fun FilesApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("files", Context.MODE_PRIVATE) }
    var resumed by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumed++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val access = remember(resumed) { hasAccess(context) }
    if (!access) {
        AccessPage()
        return
    }

    var path by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by remember {
        mutableStateOf(
            SortOrder(
                FileSort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: FileSort.Name,
                prefs.getBoolean("sort_reversed", false),
            ),
        )
    }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var clipboard by remember { mutableStateOf<Clipboard?>(null) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    /** The pictures open in the viewer, and the one shown first. */
    var viewer by remember { mutableStateOf<Pair<List<File>, Int>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val roots = remember(resumed, context) { FileStore.roots(context) }

    fun open(dir: File?) {
        path = dir?.absolutePath
        selecting = false
        selected = emptySet()
        menuFor = null
    }

    // Pictures open in Tessera's viewer with the rest of their folder; anything else in its own app.
    fun openEntry(file: File) {
        if (FileEntry(file).kind != FileKind.Image) {
            openFile(context, file)
            return
        }
        scope.launch {
            val images = withContext(Dispatchers.IO) {
                file.parentFile?.let { FileStore.list(it, sort) }.orEmpty().filter { it.kind == FileKind.Image }.map { it.file }
            }.ifEmpty { listOf(file) }
            viewer = images to images.indexOfFirst { it.absolutePath == file.absolutePath }.coerceAtLeast(0)
        }
    }

    fun parentOf(dir: File): File? = if (roots.any { it.dir.absolutePath == dir.absolutePath }) null else dir.parentFile

    fun run(label: String, done: String?, work: () -> Int) {
        busy = label
        selecting = false
        selected = emptySet()
        scope.launch {
            val failed = withContext(Dispatchers.IO) { work() }
            busy = null
            revision++
            val message = if (failed > 0) context.getString(R.string.n_failed, failed) else done
            if (message != null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(enabled = overlay == null && viewer == null && (menuFor != null || selecting || path != null)) {
        when {
            menuFor != null -> menuFor = null
            selecting -> { selecting = false; selected = emptySet() }
            else -> open(path?.let { parentOf(File(it)) })
        }
    }

    // Full-screen pages over the list.
    when (val o = overlay) {
        Overlay.Sort -> {
            BackHandler { overlay = null }
            TesseraListPickerPage(
                appTitle = appTitle(),
                title = stringResource(R.string.sort_by),
                options = SortOrder.all.map { TesseraOption(stringResource(it.label), it) },
                selected = sort,
                onSelect = {
                    sort = it
                    prefs.edit().putString("sort", it.sort.name).putBoolean("sort_reversed", it.reversed).apply()
                    overlay = null
                },
            )
            return
        }
        Overlay.NewFolder -> {
            val dir = File(path ?: return)
            NamePage(stringResource(R.string.new_folder), FileStore.freeName(dir, stringResource(R.string.new_folder)), onCancel = { overlay = null }) { name ->
                when {
                    !validName(context, name) -> Unit
                    File(dir, name).exists() -> Toast.makeText(context, context.getString(R.string.name_taken), Toast.LENGTH_SHORT).show()
                    FileStore.newFolder(dir, name) -> { overlay = null; revision++ }
                    else -> Toast.makeText(context, context.getString(R.string.folder_failed), Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        is Overlay.Rename -> {
            NamePage(stringResource(R.string.rename), o.file.name, onCancel = { overlay = null }) { name ->
                when {
                    name == o.file.name -> overlay = null
                    !validName(context, name) -> Unit
                    File(o.file.parentFile, name).exists() -> Toast.makeText(context, context.getString(R.string.name_taken), Toast.LENGTH_SHORT).show()
                    FileStore.rename(context, o.file, name) != null -> { overlay = null; revision++ }
                    else -> Toast.makeText(context, context.getString(R.string.rename_failed), Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        is Overlay.Details -> {
            DetailsPage(o.entry, roots) { overlay = null }
            return
        }
        else -> Unit
    }

    viewer?.let { (images, start) ->
        ImageViewer(
            images = images,
            start = start,
            onClose = { viewer = null },
            onShare = { share(context, listOf(it)) },
            onDelete = { overlay = Overlay.Delete(listOf(it)) },
            onOpenWith = { openFile(context, it) },
            onDetails = { overlay = Overlay.Details(FileEntry(it)) },
        )
        (overlay as? Overlay.Delete)?.let { o ->
            TesseraMessageBox(
                title = stringResource(R.string.delete_q),
                message = stringResource(R.string.delete_named, o.files[0].name),
                confirmLabel = stringResource(R.string.delete),
                onConfirm = {
                    overlay = null
                    val gone = o.files.map { it.absolutePath }.toSet()
                    val left = images.filter { it.absolutePath !in gone }
                    viewer = if (left.isEmpty()) null else left to images.indexOfFirst { it.absolutePath in gone }.coerceIn(0, left.size - 1)
                    run(context.getString(R.string.deleting), null) { FileStore.delete(context, o.files) }
                },
                onCancel = { overlay = null },
            )
        }
        return
    }

    val current = path?.let(::File)
    if (current == null) {
        RootPivot(
            roots = roots,
            revision = revision,
            menuFor = menuFor,
            onMenu = { menuFor = it },
            onOpenFolder = { open(it) },
            onOpenFile = { openEntry(it) },
            onShare = { share(context, listOf(it)) },
            onDetails = { menuFor = null; overlay = Overlay.Details(it) },
        )
    } else {
        FolderPage(
            dir = current,
            title = roots.firstOrNull { it.dir.absolutePath == current.absolutePath }?.name ?: current.name,
            location = locationText(current, roots),
            sort = sort,
            revision = revision,
            selecting = selecting,
            selected = selected,
            menuFor = menuFor,
            busy = busy,
            clipboard = clipboard,
            onOpen = { entry ->
                when {
                    menuFor != null -> menuFor = null
                    selecting -> selected = if (entry.path in selected) selected - entry.path else selected + entry.path
                    entry.isFolder -> open(entry.file)
                    else -> openEntry(entry.file)
                }
            },
            onMenu = { entry -> if (!selecting) menuFor = if (menuFor == entry.path) null else entry.path },
            menu = { entry ->
                listOf(
                    TesseraMenuItem(context.getString(R.string.share), enabled = !entry.isFolder) { menuFor = null; share(context, listOf(entry.file)) },
                    TesseraMenuItem(context.getString(R.string.copy)) { menuFor = null; clipboard = Clipboard(listOf(entry.file), move = false) },
                    TesseraMenuItem(context.getString(R.string.move)) { menuFor = null; clipboard = Clipboard(listOf(entry.file), move = true) },
                    TesseraMenuItem(context.getString(R.string.rename)) { menuFor = null; overlay = Overlay.Rename(entry.file) },
                    TesseraMenuItem(context.getString(R.string.delete)) { menuFor = null; overlay = Overlay.Delete(listOf(entry.file)) },
                    TesseraMenuItem(context.getString(R.string.details)) { menuFor = null; overlay = Overlay.Details(entry) },
                )
            },
            appBarMenu = { entries ->
                listOf(
                    TesseraMenuItem(context.getString(R.string.select_all), enabled = entries.isNotEmpty()) {
                        menuFor = null; selecting = true; selected = entries.map { it.path }.toSet()
                    },
                    TesseraMenuItem(context.getString(R.string.select_none), enabled = selecting && selected.isNotEmpty()) { selected = emptySet() },
                )
            },
            appBar = {
                if (selecting) {
                    val files = selected.map(::File)
                    val any = files.isNotEmpty()
                    TesseraAppBarButton(TesseraIcons.Share, stringResource(R.string.share), enabled = any && files.none { it.isDirectory }) { share(context, files) }
                    TesseraAppBarButton(TesseraIcons.Copy, stringResource(R.string.copy), enabled = any) {
                        clipboard = Clipboard(files, move = false); selecting = false; selected = emptySet()
                    }
                    TesseraAppBarButton(TesseraIcons.Cut, stringResource(R.string.move), enabled = any) {
                        clipboard = Clipboard(files, move = true); selecting = false; selected = emptySet()
                    }
                    TesseraAppBarButton(TesseraIcons.Delete, stringResource(R.string.delete), enabled = any) { overlay = Overlay.Delete(files) }
                } else {
                    val clip = clipboard
                    if (clip != null) {
                        TesseraAppBarButton(TesseraIcons.Paste, if (clip.move) stringResource(R.string.move_here) else stringResource(R.string.paste)) {
                            clipboard = null
                            run(context.getString(if (clip.move) R.string.moving else R.string.copying), null) { FileStore.paste(context, clip.files, current, clip.move) }
                        }
                    }
                    TesseraAppBarButton(TesseraIcons.FolderAdd, stringResource(R.string.new_folder)) { overlay = Overlay.NewFolder }
                    TesseraAppBarButton(TesseraIcons.Select, stringResource(R.string.select)) { menuFor = null; selecting = true }
                    TesseraAppBarButton(TesseraIcons.Sort, stringResource(R.string.sort)) { overlay = Overlay.Sort }
                }
            },
        )
    }

    (overlay as? Overlay.Delete)?.let { o ->
        val what = if (o.files.size == 1) "\"${o.files[0].name}\"" else stringResource(R.string.these_n_items, o.files.size)
        TesseraMessageBox(
            title = stringResource(R.string.delete_q),
            message = stringResource(R.string.delete_what, what),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                overlay = null
                run(context.getString(R.string.deleting), null) { FileStore.delete(context, o.files) }
            },
            onCancel = { overlay = null },
        )
    }
}

@Composable
private fun RootPivot(
    roots: List<StorageRoot>,
    revision: Int,
    menuFor: String?,
    onMenu: (String?) -> Unit,
    onOpenFolder: (File) -> Unit,
    onOpenFile: (File) -> Unit,
    onShare: (File) -> Unit,
    onDetails: (FileEntry) -> Unit,
) {
    val context = LocalContext.current
    val recent by produceState<List<FileEntry>?>(null, revision) {
        value = withContext(Dispatchers.IO) { FileStore.recent(context) }
    }
    val shortcuts = remember(revision, context) { FileStore.shortcuts(context) }
    TesseraPivot(appTitle = appTitle(), titles = listOf(stringResource(R.string.this_device), stringResource(R.string.recent))) { page ->
        when (page) {
            0 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                SectionLabel(stringResource(R.string.storage))
                roots.forEach { root ->
                    PlaceRow(TesseraIcons.Storage, root.name, freeText(context, root.dir)) { onOpenFolder(root.dir) }
                }
                if (shortcuts.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.folders))
                    shortcuts.forEach { (label, dir) -> PlaceRow(TesseraIcons.Files, label, null) { onOpenFolder(dir) } }
                }
            }
            else -> {
                val list = recent
                when {
                    list == null -> Unit
                    list.isEmpty() -> Note(stringResource(R.string.no_recent))
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.path }) { entry ->
                            FileRow(
                                entry = entry,
                                selecting = false,
                                checked = false,
                                menuOpen = menuFor == entry.path,
                                menu = listOf(
                                    TesseraMenuItem(stringResource(R.string.open_folder)) { onMenu(null); entry.file.parentFile?.let(onOpenFolder) },
                                    TesseraMenuItem(stringResource(R.string.share)) { onMenu(null); onShare(entry.file) },
                                    TesseraMenuItem(stringResource(R.string.details)) { onDetails(entry) },
                                ),
                                onClick = { if (menuFor != null) onMenu(null) else onOpenFile(entry.file) },
                                onLongClick = { onMenu(if (menuFor == entry.path) null else entry.path) },
                                detail = "${date(context, entry.modified)}, ${locationText(entry.file.parentFile, roots)}",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderPage(
    dir: File,
    title: String,
    location: String,
    sort: SortOrder,
    revision: Int,
    selecting: Boolean,
    selected: Set<String>,
    menuFor: String?,
    busy: String?,
    clipboard: Clipboard?,
    onOpen: (FileEntry) -> Unit,
    onMenu: (FileEntry) -> Unit,
    menu: (FileEntry) -> List<TesseraMenuItem>,
    appBarMenu: (List<FileEntry>) -> List<TesseraMenuItem>,
    appBar: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val listing by produceState<Listing>(Listing.Loading, dir, sort, revision) {
        value = withContext(Dispatchers.IO) { FileStore.list(dir, sort)?.let(Listing::Ready) ?: Listing.Unreadable }
    }
    // Each folder rises into place as it opens, like Windows Phone's page turns.
    val appear = remember(dir) { Animatable(0f) }
    LaunchedEffect(dir) { appear.animateTo(1f, tween(220)) }

    val shown = (listing as? Listing.Ready)?.entries.orEmpty()
    TesseraPage(appTitle = appTitle(), title = title, appBar = appBar, appBarMenu = appBarMenu(shown)) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = appear.value
                    translationY = (1f - appear.value) * 32.dp.toPx()
                },
        ) {
            Note(
                text = busy ?: clipboard?.let { c ->
                    val n = if (c.files.size == 1) c.files[0].name else stringResource(R.string.n_items, c.files.size)
                    if (c.move) stringResource(R.string.moving_n, n) else stringResource(R.string.copying_n, n)
                } ?: location,
                modifier = Modifier.padding(bottom = 0.dp),
            )
            when (val l = listing) {
                Listing.Loading -> Unit
                Listing.Unreadable -> Note(stringResource(R.string.cant_open))
                is Listing.Ready -> if (l.entries.isEmpty()) {
                    Note(stringResource(R.string.folder_empty))
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(l.entries, key = { it.path }) { entry ->
                            FileRow(
                                entry = entry,
                                selecting = selecting,
                                checked = entry.path in selected,
                                menuOpen = menuFor == entry.path,
                                menu = menu(entry),
                                onClick = { onOpen(entry) },
                                onLongClick = { onMenu(entry) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface Listing {
    data object Loading : Listing
    data object Unreadable : Listing
    data class Ready(val entries: List<FileEntry>) : Listing
}

/** A name to type, for new folders and renaming. */
@Composable
private fun NamePage(title: String, initial: String, onCancel: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    BackHandler { onCancel() }
    TesseraPage(
        appTitle = appTitle(),
        title = title,
        appBar = {
            TesseraAppBarButton(TesseraIcons.Check, stringResource(R.string.done)) { onDone(name.trim()) }
            TesseraAppBarButton(TesseraIcons.Close, stringResource(R.string.cancel)) { onCancel() }
        },
    ) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            SectionLabelInline(stringResource(R.string.name))
            TesseraTextField(name, { name = it })
        }
    }
}

@Composable
private fun SectionLabelInline(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 14.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun DetailsPage(entry: FileEntry, roots: List<StorageRoot>, onClose: () -> Unit) {
    val context = LocalContext.current
    BackHandler { onClose() }
    val folderSize by produceState<Long?>(null, entry.path) {
        if (entry.isFolder) value = withContext(Dispatchers.IO) { entry.file.walk().filter { it.isFile }.sumOf { it.length() } }
    }
    TesseraPage(appTitle = appTitle(), title = stringResource(R.string.details)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Detail(stringResource(R.string.name), entry.name)
            Detail(stringResource(R.string.type), if (entry.isFolder) stringResource(R.string.folder) else entry.mime ?: entry.name.substringAfterLast('.', stringResource(R.string.file)))
            Detail(stringResource(R.string.size), if (entry.isFolder) folderSize?.let { size(context, it) } ?: "…" else size(context, entry.size))
            if (entry.isFolder) Detail(stringResource(R.string.contains), describe(context, entry))
            Detail(stringResource(R.string.modified), date(context, entry.modified))
            Detail(stringResource(R.string.location), locationText(entry.file.parentFile, roots))
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    SectionLabel(label)
    Text(
        text = value,
        fontFamily = TesseraFontFamily,
        fontSize = 20.sp,
        color = TesseraTheme.colors.textPrimary,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

/** Shown until the user lets Tessera Files see the phone's files. */
@Composable
private fun AccessPage() {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    TesseraPage(appTitle = appTitle(), title = stringResource(R.string.files)) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Note(
                stringResource(R.string.access_note),
                Modifier.padding(start = 0.dp),
            )
            TesseraButton(stringResource(R.string.allow_access), {
                if (Build.VERSION.SDK_INT >= 30) {
                    val own = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                    runCatching { context.startActivity(own) }
                        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
                } else {
                    ask.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
            }, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private fun validName(context: Context, name: String): Boolean {
    val ok = name.isNotBlank() && '/' !in name && name != "." && name != ".."
    if (!ok) Toast.makeText(context, context.getString(R.string.bad_name), Toast.LENGTH_SHORT).show()
    return ok
}

/** "phone › Download › Telegram", the folder's place from its storage's root. */
fun locationText(dir: File?, roots: List<StorageRoot>): String {
    if (dir == null) return ""
    val root = roots.firstOrNull { dir.absolutePath == it.dir.absolutePath || dir.absolutePath.startsWith(it.dir.absolutePath + File.separator) }
        ?: return dir.absolutePath
    val rest = dir.absolutePath.removePrefix(root.dir.absolutePath).split(File.separator).filter { it.isNotEmpty() }
    return (listOf(root.name) + rest).joinToString(" › ")
}

private fun freeText(context: Context, dir: File): String? = runCatching {
    val stat = StatFs(dir.path)
    context.getString(R.string.free_of, size(context, stat.availableBytes), size(context, stat.totalBytes))
}.getOrNull()

private fun uriOf(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)

private fun openFile(context: Context, file: File) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uriOf(context, file), mimeOf(file.name) ?: "*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.no_opener), Toast.LENGTH_SHORT).show()
    }
}

private fun share(context: Context, files: List<File>) {
    if (files.isEmpty()) return
    val uris = ArrayList(files.map { uriOf(context, it) })
    val mimes = files.map { mimeOf(it.name) ?: "*/*" }.distinct()
    val type = mimes.singleOrNull() ?: mimes.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
