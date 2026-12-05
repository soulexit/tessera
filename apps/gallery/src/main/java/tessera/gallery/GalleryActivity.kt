package tessera.gallery

import android.app.RecoverableSecurityException
import android.content.ActivityNotFoundException
import android.content.Context
import androidx.annotation.StringRes
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tessera.controls.TesseraPictures
import tessera.core.TesseraSettings
import tessera.core.TesseraTheme

class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val images = DeviceImages(applicationContext)
        setContent {
            TesseraTheme {
                CompositionLocalProvider(LocalMediaImages provides images) { GalleryApp() }
            }
        }
    }
}

/** Pictures from the phone's media store. */
private class DeviceImages(private val context: Context) : MediaImages {
    override fun thumbnail(item: MediaItem, px: Int): ImageBitmap? = MediaLibrary.thumbnail(context, item, px)

    override fun picture(item: MediaItem, target: Int): Bitmap? {
        val resolver = context.contentResolver
        // A video shows its first frame; Android makes it at the size asked for.
        if (item.isVideo) return runCatching { resolver.loadThumbnail(item.uri, Size(target, target), null) }.getOrNull()
        return TesseraPictures.decode(ImageDecoder.createSource(resolver, item.uri), target)
            ?: TesseraPictures.decodeSampled({ resolver.openInputStream(item.uri) }, target)
    }
}

@Composable
private fun GalleryApp() {
    val context = LocalContext.current
    var access by remember { mutableStateOf(MediaLibrary.access(context)) }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var changes by remember { mutableIntStateOf(0) }
    val favouriteStore = remember { Favourites(context) }
    var favourites by remember { mutableStateOf(favouriteStore.all()) }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = MediaLibrary.access(context)
        changes++
    }
    // Android's own confirmation for deleting (or moving to the trash) another app's photo.
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { changes++ }

    // Back from Android's settings (access may have changed), and whenever the photos change.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = MediaLibrary.access(context)
                if (now != access) { access = now; changes++ }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { changes++ }
        }
        context.contentResolver.registerContentObserver(MediaLibrary.filesUri, true, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    LaunchedEffect(access, changes) {
        if (access == MediaAccess.None) { items = emptyList(); loading = false; return@LaunchedEffect }
        // A burst of changes (a camera saving several shots) loads once.
        if (changes > 0) delay(300)
        items = withContext(Dispatchers.IO) { MediaLibrary.load(context) }
        loading = false
    }

    val actions = remember {
        GalleryActions(
            askAccess = { ask.launch(MediaLibrary.permissions) },
            setFavourite = { item, on -> favourites = favouriteStore.set(item.id, on) },
            share = { item ->
                val send = Intent(Intent.ACTION_SEND).setType(item.mime)
                    .putExtra(Intent.EXTRA_STREAM, item.uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, null))
            },
            play = { item -> openWith(context, item) },
            confirmDelete = Build.VERSION.SDK_INT < 30,
            delete = { item ->
                if (Build.VERSION.SDK_INT >= 30) {
                    // To the phone's trash; Android asks first and keeps it for 30 days.
                    val request = MediaStore.createTrashRequest(context.contentResolver, listOf(item.uri), true)
                    confirm.launch(IntentSenderRequest.Builder(request.intentSender).build())
                } else {
                    try {
                        context.contentResolver.delete(item.uri, null, null)
                        changes++
                    } catch (e: RecoverableSecurityException) {
                        confirm.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                    } catch (e: SecurityException) {
                        toast(context, R.string.delete_failed)
                    }
                }
            },
            useAsBackground = { item, which -> useAsBackground(context, item, which) },
        )
    }

    GalleryScreen(items, favourites, access, actions, loading)
}

private fun openWith(context: Context, item: MediaItem) {
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, item.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(view)
    } catch (e: ActivityNotFoundException) {
        toast(context, R.string.no_player)
    }
}

// Tessera Settings saves the photo and switches the background to it.
private fun useAsBackground(context: Context, item: MediaItem, which: String) {
    if (!TesseraSettings.isInstalled(context)) {
        toast(context, R.string.need_settings)
        return
    }
    val set = Intent()
        .setClassName(TesseraSettings.AUTHORITY, "tessera.settings.SetBackgroundActivity")
        .setData(item.uri)
        .putExtra("tessera.extra.WHICH", which)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(set)
    } catch (e: Exception) {
        // Missing, or Gallery was installed before Tessera Settings (no permission yet).
        toast(context, R.string.settings_unreachable)
    }
}

private fun toast(context: Context, @StringRes text: Int) = Toast.makeText(context, context.getString(text), Toast.LENGTH_SHORT).show()
