package tessera.music

import android.content.Context
import android.database.ContentObserver
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tessera.core.TesseraTheme

class MusicActivity : ComponentActivity() {
    private lateinit var player: MusicPlayer
    /** Counts requests to show now playing (the notification, tapped). */
    private val openNow = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        player = MusicPlayer(applicationContext)
        val artwork = DeviceArtwork(applicationContext)
        if (intent?.getBooleanExtra(EXTRA_NOW_PLAYING, false) == true) openNow.intValue++
        setContent {
            TesseraTheme {
                CompositionLocalProvider(LocalArtwork provides artwork) { MusicApp(player, openNow.intValue) }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_NOW_PLAYING, false)) openNow.intValue++
    }

    override fun onStart() {
        super.onStart()
        player.connect()
    }

    override fun onStop() {
        player.release()
        super.onStop()
    }

    companion object {
        const val EXTRA_NOW_PLAYING = "tessera.music.NOW_PLAYING"
    }
}

/** Covers from the media store, station logos from the web; both kept while the app runs. */
private class DeviceArtwork(private val context: Context) : Artwork {
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val missing = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    override fun album(albumId: Long, px: Int): ImageBitmap? = cached("a$albumId@$px") {
        context.contentResolver.loadThumbnail(albumArtUri(albumId), Size(px, px), null)
    }

    override fun station(url: String, px: Int): ImageBitmap? = cached("s$url@$px") {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.setRequestProperty("User-Agent", "TesseraMusic/0.1")
        try {
            val bytes = connection.inputStream.use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } finally {
            connection.disconnect()
        }
    }

    // A cover that isn't there isn't asked for again.
    private fun cached(key: String, load: () -> android.graphics.Bitmap?): ImageBitmap? {
        cache.get(key)?.let { return it }
        if (key in missing) return null
        val bitmap = runCatching { load() }.getOrNull()
        if (bitmap == null) {
            missing += key
            return null
        }
        return bitmap.asImageBitmap().also { cache.put(key, it) }
    }
}

@Composable
private fun MusicApp(player: MusicPlayer, openNowPlaying: Int) {
    val context = LocalContext.current
    val folders = remember { MusicFolders(context) }
    val favouriteStore = remember { RadioFavourites(context) }
    var access by remember { mutableStateOf(MusicStore.access(context)) }
    var all by remember { mutableStateOf<List<Song>?>(null) }
    var folderChanges by remember { mutableIntStateOf(0) }
    var changes by remember { mutableIntStateOf(0) }
    var radio by remember { mutableStateOf(RadioLists(favourites = favouriteStore.all(), loading = true)) }
    var radioTries by remember { mutableIntStateOf(0) }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        access = MusicStore.access(context)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) access = MusicStore.access(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { changes++ }
        }
        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    LaunchedEffect(access, changes) {
        if (access == MusicAccess.None) return@LaunchedEffect
        if (changes > 0) delay(500)
        all = withContext(Dispatchers.IO) { MusicStore.load(context) }
    }
    val library = remember(all, folderChanges) { all?.let { songs -> Library(songs.filter { folders.included(it.folder) }) } }

    LaunchedEffect(radioTries) {
        radio = radio.copy(loading = true, failed = false)
        val country = Locale.getDefault().country
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val near = if (country.isNotEmpty()) RadioBrowser.inCountry(country).take(25) else emptyList()
                val popular = RadioBrowser.popular().filter { s -> near.none { it.uuid == s.uuid } }.take(25)
                near to popular
            }.getOrNull()
        }
        radio = if (loaded == null) {
            radio.copy(loading = false, failed = true)
        } else {
            radio.copy(
                near = loaded.first,
                popular = loaded.second,
                country = if (country.isEmpty()) "" else Locale("", country).getDisplayCountry(Locale.getDefault()),
                loading = false,
            )
        }
    }

    val actions = remember {
        MusicActions(
            askAccess = { ask.launch(MusicStore.permission) },
            search = { name -> withContext(Dispatchers.IO) { RadioBrowser.search(name) } },
            setFavourite = { station, on -> radio = radio.copy(favourites = favouriteStore.set(station, on)) },
            reloadRadio = { radioTries++ },
            folders = {
                all.orEmpty().map { it.folder }.distinct().sortedBy { it.lowercase(Locale.ROOT) }.map { it to folders.included(it) }
            },
            setFolder = { folder, on -> folders.set(folder, on); folderChanges++ },
        )
    }

    MusicScreen(library, access, radio, player.now, player, actions, openNowPlaying)
}
