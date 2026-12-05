package tessera.gallery

import androidx.compose.ui.res.stringResource
import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraButton
import tessera.controls.TesseraMenuItem
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraPage
import tessera.controls.TesseraPhotoViewer
import tessera.controls.TesseraPicture
import tessera.controls.TesseraPivot
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

/** Where pictures come from: the phone's media store, or made-up ones in renders. */
interface MediaImages {
    /** A thumbnail about [px] across. Slow: called off the main thread. */
    fun thumbnail(item: MediaItem, px: Int): ImageBitmap?

    /** The picture no larger than [target] on its long side. Slow: called off the main thread. */
    fun picture(item: MediaItem, target: Int): Bitmap?
}

val LocalMediaImages = staticCompositionLocalOf<MediaImages> { error("No MediaImages provided") }

/** What the screens ask the activity to do. */
class GalleryActions(
    val askAccess: () -> Unit = {},
    val setFavourite: (MediaItem, Boolean) -> Unit = { _, _ -> },
    val share: (MediaItem) -> Unit = {},
    val play: (MediaItem) -> Unit = {},
    val delete: (MediaItem) -> Unit = {},
    /** Asks before deleting (Android 10); newer Android asks itself. */
    val confirmDelete: Boolean = false,
    val useAsBackground: (MediaItem, which: String) -> Unit = { _, _ -> },
)

/** Which pictures a page or the viewer shows. */
private sealed interface Shelf {
    data object Collection : Shelf
    data class InAlbum(val id: String) : Shelf
    data object Favourites : Shelf
}

private fun List<MediaItem>.on(shelf: Shelf, favourites: Set<Long>): List<MediaItem> = when (shelf) {
    Shelf.Collection -> this
    is Shelf.InAlbum -> filter { it.albumId == shelf.id }
    Shelf.Favourites -> filter { it.id in favourites }
}

/**
 * Gallery, laid out like Windows Phone's photos hub: a pivot of the whole collection by month,
 * the albums, and favourites; any picture opens full screen, where you swipe through the rest.
 */
@Composable
fun GalleryScreen(
    items: List<MediaItem>,
    favourites: Set<Long>,
    access: MediaAccess,
    actions: GalleryActions,
    loading: Boolean = false,
) {
    val albums = remember(items) { MediaLibrary.albums(items) }
    var openAlbum by rememberSaveable { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<Pair<Shelf, Long>?>(null) }

    val album = albums.firstOrNull { it.id == openAlbum }
    val open: (Shelf, MediaItem) -> Unit = { shelf, item -> viewer = shelf to item.id }

    if (album != null) {
        BackHandler { openAlbum = null }
        TesseraPage(appTitle = appTitle(), title = album.name.lowercase(Locale.getDefault())) {
            MediaGrid(Modifier.weight(1f)) {
                thumbnails(album.items) { open(Shelf.InAlbum(album.id), it) }
            }
        }
    } else {
        TesseraPivot(appTitle = appTitle(), titles = listOf(stringResource(R.string.collection), stringResource(R.string.albums), stringResource(R.string.favourites))) { page ->
            when {
                access == MediaAccess.None -> AskAccess(actions.askAccess)
                page == 0 -> CollectionPage(items, access, loading, actions) { open(Shelf.Collection, it) }
                page == 1 -> AlbumsPage(albums, loading) { openAlbum = it.id }
                else -> {
                    val favs = items.filter { it.id in favourites }
                    if (favs.isEmpty()) {
                        Note(stringResource(R.string.no_favourites))
                    } else {
                        MediaGrid(Modifier.fillMaxSize()) { thumbnails(favs) { open(Shelf.Favourites, it) } }
                    }
                }
            }
        }
    }

    viewer?.let { (shelf, startId) ->
        val list = items.on(shelf, favourites)
        if (list.isEmpty()) {
            viewer = null
        } else {
            val start = remember(shelf, startId) { list.indexOfFirst { it.id == startId }.coerceAtLeast(0) }
            Viewer(list, start, favourites, actions) { viewer = null }
        }
    }
}

@Composable
private fun appTitle() = stringResource(R.string.app_title)

@Composable
private fun CollectionPage(items: List<MediaItem>, access: MediaAccess, loading: Boolean, actions: GalleryActions, onOpen: (MediaItem) -> Unit) {
    if (items.isEmpty()) {
        if (!loading) Note(stringResource(R.string.no_photos))
        return
    }
    val locale = Locale.getDefault()
    val months = remember(items) { items.groupBy { it.month } }
    val monthFormat = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    MediaGrid(Modifier.fillMaxSize()) {
        if (access == MediaAccess.Some) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.partial_access),
                    fontFamily = TesseraFontFamily,
                    fontSize = 15.sp,
                    color = TesseraTheme.colors.textSecondary,
                    modifier = Modifier.clickable { actions.askAccess() }.padding(vertical = 8.dp),
                )
            }
        }
        months.forEach { (month, inMonth) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "month-$month") {
                Text(
                    text = month.format(monthFormat).lowercase(locale),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 20.sp,
                    color = TesseraTheme.colors.textPrimary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
            }
            thumbnails(inMonth, onOpen)
        }
    }
}

@Composable
private fun AlbumsPage(albums: List<Album>, loading: Boolean, onOpen: (Album) -> Unit) {
    if (albums.isEmpty()) {
        if (!loading) Note(stringResource(R.string.no_albums))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            Column(Modifier.clickable { onOpen(album) }) {
                Thumbnail(album.cover, Modifier.fillMaxWidth().aspectRatio(1f), px = ALBUM_PX)
                Text(
                    text = album.name.lowercase(Locale.getDefault()),
                    fontFamily = TesseraFontFamily,
                    fontSize = 18.sp,
                    color = TesseraTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = countLabel(album.items),
                    fontFamily = TesseraFontFamily,
                    fontSize = 14.sp,
                    color = TesseraTheme.colors.textSecondary,
                )
            }
        }
    }
}

private fun countLabel(items: List<MediaItem>): String {
    val videos = items.count { it.isVideo }
    val photos = items.size - videos
    return listOfNotNull(
        photos.takeIf { it > 0 }?.let { if (it == 1) "1 photo" else "$it photos" },
        videos.takeIf { it > 0 }?.let { if (it == 1) "1 video" else "$it videos" },
    ).joinToString(", ")
}

@Composable
private fun MediaGrid(modifier: Modifier, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(84.dp),
        modifier = modifier,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

private fun LazyGridScope.thumbnails(items: List<MediaItem>, onOpen: (MediaItem) -> Unit) {
    items(items, key = { it.id }) { item ->
        Thumbnail(item, Modifier.aspectRatio(1f).clickable { onOpen(item) }, px = CELL_PX)
    }
}

private const val CELL_PX = 256
private const val ALBUM_PX = 512

@OptIn(ExperimentalCoroutinesApi::class)
private val thumbnailLoading = Dispatchers.IO.limitedParallelism(4)

/** A square, cropped thumbnail; a video's length sits in its corner. */
@Composable
private fun Thumbnail(item: MediaItem, modifier: Modifier, px: Int) {
    val images = LocalMediaImages.current
    val image by produceState(MediaLibrary.cachedThumbnail(item, px), item.id, px) {
        if (value == null) value = withContext(thumbnailLoading) { images.thumbnail(item, px) }
    }
    Box(modifier.background(TesseraTheme.colors.control)) {
        image?.let { Image(it, item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        if (item.isVideo) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(TesseraTheme.colors.scrim)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(TesseraIcons.Play), null, tint = TesseraTheme.colors.textOnAccent, modifier = Modifier.size(12.dp))
                Text(
                    text = duration(item.durationMs),
                    fontFamily = TesseraFontFamily,
                    fontSize = 12.sp,
                    color = TesseraTheme.colors.textOnAccent,
                    modifier = Modifier.padding(start = 3.dp),
                )
            }
        }
    }
}

internal fun duration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
private fun Viewer(list: List<MediaItem>, start: Int, favourites: Set<Long>, actions: GalleryActions, onClose: () -> Unit) {
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", locale) }
    var details by remember { mutableStateOf<MediaItem?>(null) }
    var deleting by remember { mutableStateOf<MediaItem?>(null) }
    val images = LocalMediaImages.current

    TesseraPhotoViewer(
        count = list.size,
        start = start,
        key = { list[it].id },
        title = { Instant.ofEpochMilli(list[it].takenMs).atZone(ZoneId.systemDefault()).format(dateFormat).lowercase(locale) },
        onClose = onClose,
        buttons = { index ->
            val item = list[index]
            val favourite = item.id in favourites
            if (item.isVideo) TesseraAppBarButton(TesseraIcons.Play, stringResource(R.string.play)) { actions.play(item) }
            TesseraAppBarButton(TesseraIcons.Share, stringResource(R.string.share)) { actions.share(item) }
            TesseraAppBarButton(if (favourite) TesseraIcons.StarFilled else TesseraIcons.Star, if (favourite) stringResource(R.string.unfavourite) else stringResource(R.string.favourite)) {
                actions.setFavourite(item, !favourite)
            }
            TesseraAppBarButton(TesseraIcons.Delete, stringResource(R.string.delete)) {
                if (actions.confirmDelete) deleting = item else actions.delete(item)
            }
        },
        menu = { index ->
            val item = list[index]
            listOfNotNull(
                if (item.isVideo) null else TesseraMenuItem(context.getString(R.string.use_start)) { actions.useAsBackground(item, tessera.core.TesseraBackgrounds.START) },
                if (item.isVideo) null else TesseraMenuItem(context.getString(R.string.use_lock)) { actions.useAsBackground(item, tessera.core.TesseraBackgrounds.LOCK) },
                TesseraMenuItem(context.getString(R.string.details)) { details = item },
            )
        },
    ) { index ->
        val item = list[index]
        Box(Modifier.fillMaxSize()) {
            TesseraPicture(item.id, item.name) { target -> images.picture(item, target) }
            if (item.isVideo) {
                // A Metro round button over the video's first frame.
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(72.dp)
                        // Round like the app bar's buttons. tessera-check: allow rounded-corners
                        .border(2.dp, TesseraTheme.colors.textPrimary, CircleShape)
                        .clickable { actions.play(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(TesseraIcons.Play), stringResource(R.string.play), tint = TesseraTheme.colors.textPrimary, modifier = Modifier.size(32.dp))
                }
            }
        }
    }

    deleting?.let { item ->
        TesseraTheme(darkTheme = true) {
            TesseraMessageBox(
                title = if (item.isVideo) stringResource(R.string.delete_video) else stringResource(R.string.delete_photo),
                message = stringResource(R.string.removed),
                confirmLabel = stringResource(R.string.delete),
                onConfirm = { deleting = null; actions.delete(item) },
                onCancel = { deleting = null },
            )
        }
    }
    details?.let { item -> Details(item) { details = null } }
}

@Composable
private fun Details(item: MediaItem, onClose: () -> Unit) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val taken = Instant.ofEpochMilli(item.takenMs).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", locale)).lowercase(locale)
    TesseraPage(appTitle = appTitle(), title = stringResource(R.string.details)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Detail(stringResource(R.string.name), item.name)
            Detail(stringResource(R.string.taken), taken)
            if (item.width > 0 && item.height > 0) Detail(stringResource(R.string.size), "${item.width} × ${item.height}")
            if (item.isVideo) Detail(stringResource(R.string.length), duration(item.durationMs))
            Detail(stringResource(R.string.file_size), Formatter.formatShortFileSize(context, item.sizeBytes))
            Detail(stringResource(R.string.album), item.album)
            if (item.folder.isNotEmpty()) Detail(stringResource(R.string.folder), item.folder.trimEnd('/'))
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Text(
        text = label,
        fontFamily = TesseraFontFamily,
        fontSize = 14.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 12.dp),
    )
    Text(text = value, fontFamily = TesseraFontFamily, fontSize = 18.sp, color = TesseraTheme.colors.textPrimary)
}

@Composable
private fun AskAccess(onAsk: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Note(stringResource(R.string.ask_access))
        TesseraButton(stringResource(R.string.allow_access), onAsk, Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 18.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}
