package tessera.music

import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tessera.controls.TesseraAppBar
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraButton
import tessera.controls.TesseraLetterHeader
import tessera.controls.TesseraLetterPicker
import tessera.controls.TesseraLatinLetters
import tessera.controls.TesseraPage
import tessera.controls.TesseraPivot
import tessera.controls.TesseraTextField
import tessera.controls.TesseraToggleSwitch
import tessera.controls.rememberTesseraPivotState
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme


/** Album covers and station logos: the phone's and the web's in the app, painted ones in renders. */
interface Artwork {
    fun album(albumId: Long, px: Int): ImageBitmap?
    fun station(url: String, px: Int): ImageBitmap?
}

val LocalArtwork = staticCompositionLocalOf<Artwork> {
    object : Artwork {
        override fun album(albumId: Long, px: Int): ImageBitmap? = null
        override fun station(url: String, px: Int): ImageBitmap? = null
    }
}

/** The radio pivot's lists. */
data class RadioLists(
    val favourites: List<Station> = emptyList(),
    val near: List<Station> = emptyList(),
    /** The phone's country, for "popular in …". */
    val country: String = "",
    val popular: List<Station> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
)

/** What the app does beyond playing. */
class MusicActions(
    val askAccess: () -> Unit = {},
    val search: suspend (String) -> List<Station> = { emptyList() },
    val setFavourite: (Station, Boolean) -> Unit = { _, _ -> },
    val reloadRadio: () -> Unit = {},
    /** Every folder with music in it, and whether Music plays from it. */
    val folders: () -> List<Pair<String, Boolean>> = { emptyList() },
    val setFolder: (String, Boolean) -> Unit = { _, _ -> },
)

private sealed interface Page {
    data class OfArtist(val name: String) : Page
    data class OfAlbum(val id: Long) : Page
    data object Playing : Page
    data object Settings : Page
}

/**
 * Windows Phone's Music: a pivot of artists, albums, songs and radio, artist and album pages, and
 * now playing with the cover big. What's playing shows in a strip under every list.
 */
@Composable
fun MusicScreen(
    library: Library?,
    access: MusicAccess,
    radio: RadioLists,
    now: NowPlaying?,
    player: PlayerActions,
    actions: MusicActions,
    /** Shows now playing each time it goes up. */
    openNowPlaying: Int = 0,
) {
    val stack = remember { mutableStateListOf<Page>() }
    LaunchedEffect(openNowPlaying) {
        if (openNowPlaying > 0 && stack.lastOrNull() != Page.Playing) stack.add(Page.Playing)
    }
    BackHandler(stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    val open: (Page) -> Unit = { stack.add(it) }

    when (val page = stack.lastOrNull()) {
        null -> Home(library, access, radio, now, player, actions, open)
        is Page.OfArtist -> library?.artist(page.name)?.let { ArtistPage(it, now, player, open) } ?: SideEffectPop(stack)
        is Page.OfAlbum -> library?.album(page.id)?.let { AlbumPage(it, now, player, open) } ?: SideEffectPop(stack)
        Page.Playing -> if (now != null) NowPlayingPage(now, player, radio.favourites, actions) else SideEffectPop(stack)
        Page.Settings -> SettingsPage(actions)
    }
}

@Composable
private fun SideEffectPop(stack: MutableList<Page>) {
    LaunchedEffect(stack.size) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
}

@Composable
private fun Home(
    library: Library?,
    access: MusicAccess,
    radio: RadioLists,
    now: NowPlaying?,
    player: PlayerActions,
    actions: MusicActions,
    open: (Page) -> Unit,
) {
    val titles = listOf(stringResource(R.string.artists), stringResource(R.string.albums), stringResource(R.string.songs), stringResource(R.string.radio))
    val state = rememberTesseraPivotState(titles.size)
    TesseraPivot(
        appTitle = stringResource(R.string.app_title),
        titles = titles,
        state = state,
        appBar = {
            if (library != null && library.songs.isNotEmpty()) {
                TesseraAppBarButton(TesseraIcons.Shuffle, stringResource(R.string.shuffle_all)) { player.playSongs(library.songs, shuffle = true) }
            }
            TesseraAppBarButton(TesseraIcons.Settings, stringResource(R.string.settings)) { open(Page.Settings) }
        },
    ) { index ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when {
                    index == 3 -> RadioPage(radio, player, actions, open)
                    access == MusicAccess.None -> AskAccess(actions.askAccess)
                    library == null -> Unit
                    library.songs.isEmpty() -> Note(stringResource(R.string.no_music))
                    index == 0 -> ArtistsList(library, open)
                    index == 1 -> AlbumsList(library.albums, open)
                    else -> SongsList(library.songs, player)
                }
            }
            now?.let { NowPlayingStrip(it, player) { open(Page.Playing) } }
        }
    }
}

// ——— Lists ———

private sealed interface Row<T> {
    data class Header<T>(val letter: String) : Row<T>
    data class Item<T>(val value: T, val index: Int) : Row<T>
}

private fun <T> lettered(items: List<T>, name: (T) -> String): List<Row<T>> {
    val rows = mutableListOf<Row<T>>()
    var last: String? = null
    items.forEachIndexed { i, item ->
        val letter = Library.letter(name(item))
        if (letter != last) {
            rows += Row.Header(letter)
            last = letter
        }
        rows += Row.Item(item, i)
    }
    return rows
}

/** A lettered list with Windows Phone's jump grid. */
@Composable
private fun <T> LetteredList(items: List<T>, name: (T) -> String, key: (T) -> Any, row: @Composable (T, Int) -> Unit) {
    val rows = remember(items) { lettered(items, name) }
    val headers = remember(rows) {
        rows.withIndex().filter { it.value is Row.Header }.associate { (it.value as Row.Header).letter to it.index }
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val locale = Locale.getDefault()
    var picking by remember { mutableStateOf(false) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(rows.size, key = { i ->
            when (val r = rows[i]) {
                is Row.Header -> "h_${r.letter}"
                is Row.Item -> key(r.value)
            }
        }) { i ->
            when (val r = rows[i]) {
                is Row.Header -> TesseraLetterHeader(r.letter, { picking = true }, locale)
                is Row.Item -> row(r.value, r.index)
            }
        }
    }
    if (picking) {
        val letters = (TesseraLatinLetters + headers.keys).distinct()
        TesseraLetterPicker(
            activeLetters = headers.keys,
            letters = letters,
            locale = locale,
            onLetterSelected = { letter ->
                picking = false
                headers[letter]?.let { scope.launch { list.animateScrollToItem(it) } }
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun ArtistsList(library: Library, open: (Page) -> Unit) {
    LetteredList(library.artists, { it.name }, { "a_${it.name}" }) { artist, _ ->
        TwoLines(
            title = artist.name,
            subtitle = counts(artist.albums.size, artist.songs.size),
            big = true,
            modifier = Modifier.clickable { open(Page.OfArtist(artist.name)) },
        )
    }
}

@Composable
internal fun counts(albums: Int, songs: Int): String = "${albumCount(albums)}, ${songCount(songs)}"

@Composable
private fun albumCount(n: Int) = if (n == 1) stringResource(R.string.album_1) else stringResource(R.string.albums_n, n)

@Composable
private fun songCount(n: Int) = if (n == 1) stringResource(R.string.song_1) else stringResource(R.string.songs_n, n)

@Composable
private fun AlbumsList(albums: List<Album>, open: (Page) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp)) {
        items(albums, key = { "al_${it.id}" }) { album -> AlbumRow(album) { open(Page.OfAlbum(album.id)) } }
    }
}

@Composable
private fun AlbumRow(album: Album, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(album.id, 64.dp)
        TwoLines(album.title, album.artist, Modifier.padding(start = 12.dp), padded = false)
    }
}

@Composable
private fun SongsList(songs: List<Song>, player: PlayerActions) {
    LetteredList(songs, { it.title }, { "s_${it.id}" }) { song, index ->
        TwoLines(
            title = song.title,
            subtitle = "${song.artist} · ${duration(song.durationMs)}",
            modifier = Modifier.clickable { player.playSongs(songs, index) },
        )
    }
}

internal fun duration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun TwoLines(title: String, subtitle: String, modifier: Modifier = Modifier, big: Boolean = false, padded: Boolean = true) {
    Column(modifier.fillMaxWidth().then(if (padded) Modifier.padding(horizontal = 16.dp, vertical = 6.dp) else Modifier)) {
        Text(
            text = title,
            fontFamily = TesseraFontFamily,
            fontWeight = if (big) FontWeight.Light else FontWeight.Normal,
            fontSize = if (big) 28.sp else 20.sp,
            color = TesseraTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                fontFamily = TesseraFontFamily,
                fontSize = 14.sp,
                color = TesseraTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ——— Artwork ———

@Composable
private fun Cover(albumId: Long, size: Dp) {
    val art = LocalArtwork.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val image by produceState<ImageBitmap?>(null, albumId, px) {
        value = withContext(Dispatchers.IO) { runCatching { art.album(albumId, px) }.getOrNull() }
    }
    ArtBox(image, size)
}

@Composable
private fun StationLogo(url: String, size: Dp) {
    val art = LocalArtwork.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val image by produceState<ImageBitmap?>(null, url, px) {
        value = if (url.isEmpty()) null else withContext(Dispatchers.IO) { runCatching { art.station(url, px) }.getOrNull() }
    }
    ArtBox(image, size)
}

/** A square cover, or the music glyph on the accent while there's none (as Windows Phone did). */
@Composable
private fun ArtBox(image: ImageBitmap?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .background(TesseraTheme.colors.accent),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(painterResource(TesseraIcons.Music), null, tint = TesseraTheme.colors.textOnAccent, modifier = Modifier.size(size * 0.4f))
        }
    }
}

// ——— Artist and album ———

@Composable
private fun ArtistPage(artist: Artist, now: NowPlaying?, player: PlayerActions, open: (Page) -> Unit) {
    TesseraPage(
        appTitle = stringResource(R.string.app_title),
        title = artist.name.lowercase(Locale.getDefault()),
        appBar = {
            TesseraAppBarButton(TesseraIcons.Play, stringResource(R.string.play)) { player.playSongs(artist.songs) }
            TesseraAppBarButton(TesseraIcons.Shuffle, stringResource(R.string.shuffle)) { player.playSongs(artist.songs, shuffle = true) }
        },
    ) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
            section(R.string.albums)
            items(artist.albums, key = { "al_${it.id}" }) { album -> AlbumRow(album) { open(Page.OfAlbum(album.id)) } }
            section(R.string.songs)
            items(artist.songs.size, key = { "s_${artist.songs[it].id}" }) { i ->
                val song = artist.songs[i]
                TwoLines(song.title, "${song.album} · ${duration(song.durationMs)}", Modifier.clickable { player.playSongs(artist.songs, i) })
            }
        }
        now?.let { NowPlayingStrip(it, player) { open(Page.Playing) } }
    }
}

private fun LazyListScope.section(@StringRes title: Int, vararg args: Any) {
    item(key = "section_$title") {
        Text(
            text = stringResource(title, *args),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = TesseraTheme.colors.accent,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun AlbumPage(album: Album, now: NowPlaying?, player: PlayerActions, open: (Page) -> Unit) {
    TesseraPage(
        appTitle = stringResource(R.string.app_title),
        title = album.title.lowercase(Locale.getDefault()),
        appBar = {
            TesseraAppBarButton(TesseraIcons.Play, stringResource(R.string.play)) { player.playSongs(album.songs) }
            TesseraAppBarButton(TesseraIcons.Shuffle, stringResource(R.string.shuffle)) { player.playSongs(album.songs, shuffle = true) }
        },
    ) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
            item(key = "head") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                    Cover(album.id, 140.dp)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(album.artist, fontFamily = TesseraFontFamily, fontSize = 20.sp, color = TesseraTheme.colors.textPrimary, maxLines = 2)
                        Text(
                            "${songCount(album.songs.size)} · ${duration(album.songs.sumOf { it.durationMs })}",
                            fontFamily = TesseraFontFamily, fontSize = 14.sp, color = TesseraTheme.colors.textSecondary,
                        )
                    }
                }
            }
            items(album.songs.size, key = { "s_${album.songs[it].id}" }) { i ->
                val song = album.songs[i]
                Row(
                    Modifier.fillMaxWidth().clickable { player.playSongs(album.songs, i) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = (i + 1).toString(),
                        fontFamily = TesseraFontFamily, fontSize = 20.sp, color = TesseraTheme.colors.textTertiary,
                        modifier = Modifier.width(36.dp),
                    )
                    Text(
                        text = song.title,
                        fontFamily = TesseraFontFamily, fontSize = 20.sp, color = TesseraTheme.colors.textPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(duration(song.durationMs), fontFamily = TesseraFontFamily, fontSize = 14.sp, color = TesseraTheme.colors.textSecondary)
                }
            }
        }
        now?.let { NowPlayingStrip(it, player) { open(Page.Playing) } }
    }
}

// ——— Radio ———

@Composable
private fun RadioPage(radio: RadioLists, player: PlayerActions, actions: MusicActions, open: (Page) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Station>?>(null) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(500) // Waits for the typing to stop.
        searching = true
        results = runCatching { actions.search(query.trim()) }.getOrNull()
        searching = false
    }
    val play: (Station) -> Unit = { player.playStation(it); open(Page.Playing) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "search") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.search_stations), fontFamily = TesseraFontFamily, fontSize = 14.sp, color = TesseraTheme.colors.textSecondary)
                TesseraTextField(query, { query = it }, Modifier.padding(top = 4.dp, bottom = 4.dp))
            }
        }
        val found = results
        when {
            query.isNotBlank() -> when {
                found == null -> item(key = "wait") { Note(if (searching) stringResource(R.string.searching) else "") }
                found.isEmpty() -> item(key = "none") { Note(stringResource(R.string.no_stations)) }
                else -> items(found, key = { "r_${it.uuid}" }) { StationRow(it, play) }
            }
            radio.failed -> item(key = "failed") {
                Column {
                    Note(stringResource(R.string.no_directory))
                    TesseraButton(stringResource(R.string.try_again), actions.reloadRadio, Modifier.padding(horizontal = 16.dp))
                }
            }
            else -> {
                if (radio.favourites.isNotEmpty()) {
                    section(R.string.favourites)
                    items(radio.favourites, key = { "f_${it.uuid}" }) { StationRow(it, play) }
                }
                if (radio.near.isNotEmpty()) {
                    if (radio.country.isEmpty()) section(R.string.near_you) else section(R.string.popular_in, radio.country.lowercase(Locale.getDefault()))
                    items(radio.near, key = { "n_${it.uuid}" }) { StationRow(it, play) }
                }
                if (radio.popular.isNotEmpty()) {
                    section(R.string.popular_worldwide)
                    items(radio.popular, key = { "p_${it.uuid}" }) { StationRow(it, play) }
                }
                if (radio.loading) item(key = "loading") { Note(stringResource(R.string.finding_stations)) }
            }
        }
        item(key = "credit") {
            Text(
                text = stringResource(R.string.credit),
                fontFamily = TesseraFontFamily, fontSize = 12.sp, color = TesseraTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun StationRow(station: Station, play: (Station) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { play(station) }.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationLogo(station.favicon, 56.dp)
        TwoLines(station.name, station.subtitle, Modifier.padding(start = 12.dp), padded = false)
    }
}

// ——— Now playing ———

@Composable
private fun NowPlayingStrip(now: NowPlaying, player: PlayerActions, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(TesseraTheme.colors.chrome)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NowArt(now, 44.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(now.title, fontFamily = TesseraFontFamily, fontSize = 16.sp, color = TesseraTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                now.onAir ?: now.artist, fontFamily = TesseraFontFamily, fontSize = 13.sp, color = TesseraTheme.colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        RoundButton(if (now.playing) TesseraIcons.Pause else TesseraIcons.Play, if (now.playing) stringResource(R.string.pause) else stringResource(R.string.play), 40.dp, onClick = player::toggle)
    }
}

@Composable
private fun NowArt(now: NowPlaying, size: Dp, modifier: Modifier = Modifier) {
    val art = LocalArtwork.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val uri = now.artwork
    val image by produceState<ImageBitmap?>(null, uri, px) {
        value = when {
            uri == null -> null
            now.radio -> withContext(Dispatchers.IO) { runCatching { art.station(uri.toString(), px) }.getOrNull() }
            else -> withContext(Dispatchers.IO) { runCatching { art.album(uri.lastPathSegment?.toLongOrNull() ?: -1, px) }.getOrNull() }
        }
    }
    ArtBox(image, size, modifier)
}

@Composable
private fun NowPlayingPage(now: NowPlaying, player: PlayerActions, favourites: List<Station>, actions: MusicActions) {
    val colors = TesseraTheme.colors
    var position by remember { mutableLongStateOf(player.position()) }
    LaunchedEffect(now.playing, now.title) {
        while (true) {
            position = player.position()
            if (!now.playing) break
            delay(500)
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Text(
            text = stringResource(R.string.app_title) + if (now.radio) stringResource(R.string.radio_title) else "",
            fontFamily = TesseraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colors.textPrimary,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp),
        )
        // The artist across the top, cut off at the edge like a panorama's title.
        Text(
            text = (if (now.radio) now.title else now.artist).lowercase(Locale.getDefault()),
            fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 56.sp, color = colors.textPrimary,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
            modifier = Modifier.padding(start = 12.dp),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.TopStart) {
            val side = minOf(maxWidth, maxHeight - 120.dp).coerceAtLeast(80.dp)
            Column {
                NowArt(now, side)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (now.radio) now.onAir ?: stringResource(R.string.live) else now.title,
                    fontFamily = TesseraFontFamily, fontSize = 22.sp, color = colors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = side),
                )
                Text(
                    text = if (now.radio) now.artist else now.album,
                    fontFamily = TesseraFontFamily, fontSize = 16.sp, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = side),
                )
                if (!now.radio && now.durationMs > 0) {
                    Progress(position, now.durationMs, Modifier.width(side).padding(top = 12.dp)) { player.seekTo(it); position = it }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(TesseraIcons.Previous, stringResource(R.string.previous), 56.dp, enabled = now.hasPrevious, onClick = player::previous)
            RoundButton(if (now.playing) TesseraIcons.Pause else TesseraIcons.Play, if (now.playing) stringResource(R.string.pause) else stringResource(R.string.play), 72.dp, onClick = player::toggle)
            RoundButton(TesseraIcons.Next, stringResource(R.string.next), 56.dp, enabled = now.hasNext, onClick = player::next)
        }
        TesseraAppBar(buttons = {
            if (now.radio) {
                val station = now.station
                val favourite = station != null && favourites.any { it.uuid == station.uuid }
                TesseraAppBarButton(if (favourite) TesseraIcons.StarFilled else TesseraIcons.Star, if (favourite) stringResource(R.string.unfavourite) else stringResource(R.string.favourite)) {
                    station?.let { actions.setFavourite(it, !favourite) }
                }
            } else {
                TesseraAppBarButton(TesseraIcons.Shuffle, if (now.shuffle) stringResource(R.string.shuffle_on) else stringResource(R.string.shuffle_off)) { player.setShuffle(!now.shuffle) }
                TesseraAppBarButton(
                    if (now.repeat == Repeat.One) TesseraIcons.RepeatOne else TesseraIcons.Repeat,
                    when (now.repeat) { Repeat.Off -> stringResource(R.string.repeat_off); Repeat.All -> stringResource(R.string.repeat_all); Repeat.One -> stringResource(R.string.repeat_one) },
                ) {
                    player.setRepeat(when (now.repeat) { Repeat.Off -> Repeat.All; Repeat.All -> Repeat.One; Repeat.One -> Repeat.Off })
                }
            }
        })
    }
}

@Composable
private fun Progress(position: Long, duration: Long, modifier: Modifier, onSeek: (Long) -> Unit) {
    val colors = TesseraTheme.colors
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .pointerInput(duration) {
                    detectTapGestures { onSeek((it.x / size.width * duration).toLong().coerceIn(0, duration)) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(colors.chrome))
            Box(Modifier.fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f)).height(4.dp).background(colors.accent))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(duration(position), fontFamily = TesseraFontFamily, fontSize = 13.sp, color = colors.textSecondary)
            Text(duration(duration), fontFamily = TesseraFontFamily, fontSize = 13.sp, color = colors.textSecondary)
        }
    }
}

/** Windows Phone's round media buttons. */
@Composable
private fun RoundButton(icon: Int, label: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = TesseraTheme.colors.textPrimary
    Box(
        Modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.35f)
            // Round, like the app bar's buttons. tessera-check: allow rounded-corners
            .border(2.dp, ink, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, tint = ink, modifier = Modifier.size(size * 0.4f))
    }
}

// ——— Settings ———

@Composable
private fun SettingsPage(actions: MusicActions) {
    var folders by remember { mutableStateOf(actions.folders()) }
    TesseraPage(appTitle = stringResource(R.string.app_title), title = stringResource(R.string.settings)) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "intro") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.music_folders), fontFamily = TesseraFontFamily, fontSize = 22.sp, color = TesseraTheme.colors.textPrimary)
                    Text(
                        text = stringResource(R.string.folders_intro),
                        fontFamily = TesseraFontFamily, fontSize = 15.sp, color = TesseraTheme.colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                    )
                }
            }
            if (folders.isEmpty()) item(key = "none") { Note(stringResource(R.string.no_folders)) }
            items(folders, key = { "d_${it.first}" }) { (folder, on) ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = folder.trimEnd('/').ifEmpty { stringResource(R.string.phone_storage) },
                        fontFamily = TesseraFontFamily, fontSize = 18.sp,
                        color = if (on) TesseraTheme.colors.textPrimary else TesseraTheme.colors.textTertiary,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    TesseraToggleSwitch(on, { actions.setFolder(folder, it); folders = actions.folders() })
                }
            }
        }
    }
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
