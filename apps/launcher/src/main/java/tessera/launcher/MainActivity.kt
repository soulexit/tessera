package tessera.launcher

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import java.time.format.DateTimeFormatter
import java.time.LocalTime
import android.text.format.DateFormat
import android.app.AlarmManager
import androidx.compose.runtime.DisposableEffect
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import tessera.tiles.TileBackdrop
import tessera.tiles.LocalTileBackdrop
import tessera.core.TesseraBackgrounds
import tessera.core.StartBackground
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import tessera.core.TesseraFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import tessera.core.LockScreen
import tessera.core.TesseraAccents
import tessera.core.TesseraIcons
import tessera.core.TesseraSystemBars
import tessera.core.TesseraTheme
import tessera.core.TesseraSettings
import tessera.controls.TesseraMessageBox
import tessera.contacts.Contacts
import tessera.core.NotificationItem
import tessera.tiles.TileData
import tessera.tiles.TileGrid
import tessera.tiles.TileSize

class MainActivity : ComponentActivity() {

    // Counts Home presses that reach the launcher (start button, from any app or the app list).
    private val homePresses = kotlinx.coroutines.flow.MutableStateFlow(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePresses.value++
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val cn = ComponentName(this, TesseraNotificationService::class.java)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(cn.flattenToString())
    }

    private fun openNotificationListenerSettings() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    // Contacts access, asked for when the user agrees to WhatsApp photos (see WhatsAppPhotos).
    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    private fun askForContacts() {
        val missing = arrayOf(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.WRITE_CONTACTS)
            .filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) contactsPermission.launch(missing.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        TesseraNotificationService.rebindIfNeeded(this)
        LauncherWeather.refreshIfOld(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (!isNotificationListenerEnabled()) {
            openNotificationListenerSettings()
        }

        // The start screen is the bottom of everything: Back there does nothing. (Letting it finish
        // would uncover whatever launcher the phone keeps underneath, such as Huawei's.) Registered
        // before the content, so the screens' own back handlers still come first.
        onBackPressedDispatcher.addCallback(this) {}

        setContent {
            TesseraTheme {
                val colors = TesseraTheme.colors
                val context = LocalContext.current
                // Kept by the app, not this screen, so Android recreating the screen doesn't lock again.
                val locked by LauncherLock.locked.collectAsState()
                // With the system bars on, their service shows the lock screen everywhere instead.
                val shellRunning by NavBarService.running.collectAsState()
                val notificationState by NotificationStore.notifications.collectAsState()

                val scope = rememberCoroutineScope()
                // Read again whenever an app is installed, updated (its name may change) or removed.
                var appsRevision by remember { mutableStateOf(0) }
                DisposableEffect(context) {
                    val receiver = object : BroadcastReceiver() {
                        override fun onReceive(c: Context, intent: Intent) { appsRevision++ }
                    }
                    val filter = IntentFilter().apply {
                        addAction(Intent.ACTION_PACKAGE_ADDED)
                        addAction(Intent.ACTION_PACKAGE_REMOVED)
                        addAction(Intent.ACTION_PACKAGE_CHANGED)
                        addAction(Intent.ACTION_PACKAGE_REPLACED)
                        addDataScheme("package")
                    }
                    context.registerReceiver(receiver, filter)
                    onDispose { context.unregisterReceiver(receiver) }
                }
                val apps = remember(appsRevision, TesseraTheme.settings.language, TesseraTheme.settings.region) { getInstalledApps(context) }
                // White glyphs for other apps too (Tessera Settings can turn them off); Tessera's own always.
                val glyphsOn = TesseraTheme.settings.appGlyphs
                val ownGlyphs = remember { TESSERA_GLYPHS.mapValues { AppGlyph.Res(it.value) } }
                val glyphs by produceState<Map<String, AppGlyph>>(ownGlyphs, apps, glyphsOn) {
                    value = if (!glyphsOn) ownGlyphs else withContext(Dispatchers.Default) { AppGlyphs.load(context, apps) }
                }
                val recentStore = remember { RecentAppsStore(context) }
                var recentRevision by remember { mutableStateOf(0) }
                val recentApps = remember(apps, recentRevision) {
                    recentStore.recent().mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }.take(RECENT_APP_COUNT)
                }
                // Real notifications for the lock screen counts (Tessera needs notification access).
                val activeNotifications by NotificationStore.list.collectAsState()
                val weather by LauncherWeather.forecast.collectAsState()
                val lockCounts = remember(activeNotifications) { NotificationStore.lockScreenCounts(context, activeNotifications) }
                val openedApp: (String) -> Unit = { pkg ->
                    recentStore.opened(pkg)
                    recentRevision++
                }
                val pinnedStore = remember { PinnedTileStore(context) }
                val pagerState = rememberPagerState(initialPage = 0) { 2 }
                var pinnedRevision by remember { mutableStateOf(0) }
                val layoutStore = remember { TileLayoutStore(context) }
                var layoutRevision by remember { mutableStateOf(0) }
                var editingTileId by remember { mutableStateOf<String?>(null) }
                // Start always means the start screen, as on Windows Phone: back from the app list,
                // out of tile editing, whatever page the launcher was left on.
                val homes by homePresses.collectAsState()
                LaunchedEffect(homes) {
                    if (homes == 0) return@LaunchedEffect
                    editingTileId = null
                    if (pagerState.currentPage != 0) pagerState.animateScrollToPage(0)
                }
                // Back from the app list returns to the start screen.
                BackHandler(enabled = pagerState.currentPage != 0 && editingTileId == null) {
                    scope.launch { pagerState.animateScrollToPage(0) }
                }
                // The tile whose background dropdown is open (from its edit button), if any.
                var colorTileId by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(editingTileId) { if (colorTileId != editingTileId) colorTileId = null }

                // Live images for tiles set to show them: loaded when needed, again on each return.
                var liveRevision by remember { mutableStateOf(0) }
                var livePhotos by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
                var livePeople by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
                // Which kinds of pictures any tile is set to show: the built-in Photos and People
                // tiles, and pinned gallery or contacts apps.
                val wantsLive = remember(layoutRevision, pinnedRevision) {
                    val candidates = listOf(TileData("photos", ""), TileData("people", "")) +
                        pinnedStore.getPinnedPackages().map { TileData("pinned_$it", "", packageName = it) }
                    LiveImageKind.entries.associateWith { kind ->
                        candidates.any { LiveImageKind.of(it) == kind && layoutStore.background(it.id) == TileBackgroundChoice.LiveImages }
                    }
                }
                LaunchedEffect(wantsLive, liveRevision) {
                    livePhotos = if (wantsLive[LiveImageKind.Photos] == true) withContext(Dispatchers.IO) {
                        LiveImageSources.load(context, LiveImageKind.Photos)
                    } else emptyList()
                    livePeople = if (wantsLive[LiveImageKind.People] == true) withContext(Dispatchers.IO) {
                        LiveImageSources.load(context, LiveImageKind.People)
                    } else emptyList()
                }
                // Asked for the first time a tile is set to live images.
                var pendingLive by remember { mutableStateOf<String?>(null) }
                val livePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    pendingLive?.let { id -> if (granted) { layoutStore.setBackground(id, TileBackgroundChoice.LiveImages); layoutRevision++ } }
                    pendingLive = null
                    liveRevision++
                }
                BackHandler(enabled = editingTileId != null) { editingTileId = null }
                var nextEventText by remember { mutableStateOf<String?>(null) }
                var missedCalls by remember { mutableStateOf<MissedCalls?>(null) }
                var today by remember { mutableStateOf(LocalDate.now()) }
                val use24Hour by rememberUpdatedState(TesseraTheme.settings.use24Hour(context))
                // The Clock & Alarms tile: the time, on the minute, and the next alarm (any clock app's).
                var clockNow by remember { mutableStateOf(LocalTime.now()) }
                var nextAlarm by remember { mutableStateOf(nextAlarmText(context, use24Hour)) }
                LaunchedEffect(use24Hour) {
                    while (true) {
                        clockNow = LocalTime.now()
                        nextAlarm = nextAlarmText(context, use24Hour)
                        delay(60_000 - System.currentTimeMillis() % 60_000)
                    }
                }
                DisposableEffect(context) {
                    val receiver = object : BroadcastReceiver() {
                        override fun onReceive(c: Context, intent: Intent) { nextAlarm = nextAlarmText(context, use24Hour) }
                    }
                    context.registerReceiver(receiver, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED))
                    onDispose { context.unregisterReceiver(receiver) }
                }

                // The launcher reads the calendar and call log itself for the Calendar and Phone tiles,
                // so it asks for them on its own.
                val tilePermissions = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) {}
                LaunchedEffect(Unit) {
                    val missing = buildList {
                        if (!CalendarTileSource.canRead(context)) add(Manifest.permission.READ_CALENDAR)
                        if (!CallLogTileSource.canRead(context)) add(Manifest.permission.READ_CALL_LOG)
                    }
                    if (missing.isNotEmpty()) tilePermissions.launch(missing.toTypedArray())
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                LaunchedEffect(lifecycleOwner) {
                    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        while (true) {
                            today = LocalDate.now()
                            nextEventText = withContext(Dispatchers.IO) { CalendarTileSource.nextEventText(context) }
                            missedCalls = withContext(Dispatchers.IO) { CallLogTileSource.missedCalls(context, use24Hour) }
                            delay(60_000)
                        }
                    }
                }

                // The start screen's background photo, chosen in Tessera Settings (start+theme).
                val settings = TesseraTheme.settings
                var startPhoto by remember { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(settings.startBackground, settings.startPhotoVersion) {
                    startPhoto = if (settings.startBackground == StartBackground.Theme) null else withContext(Dispatchers.IO) {
                        val screen = context.resources.displayMetrics
                        TesseraBackgrounds.load(context, TesseraBackgrounds.START, screen.widthPixels, screen.heightPixels)
                            ?.asImageBitmap()
                    }
                }
                val tileBackdrop = startPhoto?.let { photo ->
                    TileBackdrop(
                        photo,
                        throughTiles = settings.startBackground == StartBackground.PhotoThroughTiles,
                        shade = TesseraBackgrounds.shade(settings.darkenStartPhoto),
                    )
                }

                val demoTiles = remember(TesseraTheme.settings.language, TesseraTheme.settings.region) {
                    listOf(
                        TileData("phone", context.tr(R.string.tile_phone), TileSize.Medium, TesseraIcons.Phone,
                            packageName = CallLogTileSource.dialerPackage(context)),
                        TileData("people", context.tr(R.string.tile_people), TileSize.Medium, TesseraIcons.People,
                            packageName = "tessera.people"),
                        // Live text comes only from real notifications and events.
                        TileData("messaging", context.tr(R.string.tile_messaging), TileSize.Wide, TesseraIcons.Messaging,
                            packageName = "tessera.messaging"),
                        TileData("calendar", context.tr(R.string.tile_calendar), TileSize.Medium, TesseraIcons.Calendar,
                            accentOverride = TesseraAccents.Violet.color,
                            packageName = "tessera.calendar"),
                        // The phone's own apps, whichever they are on this phone.
                        TileData("photos", context.tr(R.string.tile_photos), TileSize.Medium, TesseraIcons.Photos,
                            accentOverride = TesseraAccents.Teal.color,
                            packageName = DefaultApps.gallery(context)),
                        TileData("camera", context.tr(R.string.tile_camera), TileSize.Small, TesseraIcons.Camera,
                            packageName = DefaultApps.camera(context)),
                        TileData("music", context.tr(R.string.tile_music), TileSize.Small, TesseraIcons.Music,
                            accentOverride = TesseraAccents.Magenta.color,
                            packageName = DefaultApps.music(context)),
                        TileData("maps", context.tr(R.string.tile_maps), TileSize.Medium, TesseraIcons.Maps,
                            accentOverride = TesseraAccents.Emerald.color,
                            packageName = DefaultApps.maps(context)),
                        TileData("store", context.tr(R.string.tile_store), TileSize.Small, TesseraIcons.Store,
                            accentOverride = TesseraAccents.Green.color,
                            packageName = DefaultApps.store(context)),
                        TileData("settings", context.tr(R.string.tile_settings), TileSize.Small, TesseraIcons.Settings,
                            packageName = DefaultApps.settings(context)),
                    )
                }

                // Built-in tiles still on the start screen; unpinned ones free their app for pinning.
                val demoPackages = remember(demoTiles, layoutRevision) {
                    demoTiles.filterNot { layoutStore.isRemoved(it.id) }.mapNotNull { it.packageName }.toSet()
                }

                val allTiles = remember(pinnedRevision, layoutRevision, apps, glyphs, notificationState, nextEventText, missedCalls, today, clockNow, nextAlarm, livePhotos, livePeople, weather) {
                    val pinnedPackages = pinnedStore.getPinnedPackages()
                    val pinnedTiles = pinnedPackages.mapNotNull { pkg ->
                        if (pkg in demoPackages) return@mapNotNull null
                        val app = apps.find { it.packageName == pkg } ?: return@mapNotNull null
                        TileData(
                            id = "pinned_$pkg",
                            label = app.label,
                            size = TileSize.Medium,
                            // A white glyph where there's one, like the built-in tiles; otherwise the app's icon.
                            iconRes = (glyphs[pkg] as? AppGlyph.Res)?.id ?: 0,
                            iconMask = (glyphs[pkg] as? AppGlyph.Mask)?.image,
                            iconDrawable = if (pkg in glyphs) null else app.icon,
                            packageName = pkg,
                        )
                    }
                    val baseTiles = layoutStore.arrange(demoTiles.filterNot { layoutStore.isRemoved(it.id) } + pinnedTiles)
                        .map { layoutStore.apply(it) }
                    baseTiles.map { tile ->
                        if (layoutStore.background(tile.id) == TileBackgroundChoice.LiveImages) {
                            val kind = LiveImageKind.of(tile)
                            val pictures = when (kind) {
                                LiveImageKind.Photos -> livePhotos
                                LiveImageKind.People -> livePeople
                                null -> emptyList()
                            }
                            if (kind != null && pictures.isNotEmpty()) {
                                return@map tile.copy(images = pictures, imageStyle = kind.style, iconDrawable = null)
                            }
                        }
                        if (tile.id == "calendar") {
                            val locale = Locale.getDefault()
                            // Wide and large tiles have room for the whole date under the day.
                            val wide = tile.size == TileSize.Wide || tile.size == TileSize.Large
                            return@map tile.copy(
                                liveContent = nextEventText,
                                frontTitle = today.dayOfMonth.toString(),
                                // The same number size as the clock tile's time.
                                frontTitleSizeLike = TILE_NUMBER_SIZE,
                                frontSubtitle = if (wide) {
                                    today.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEMMMMy"), locale))
                                        .lowercase(locale)
                                } else {
                                    today.month.getDisplayName(TextStyle.FULL, locale).lowercase(locale)
                                },
                            )
                        }
                        if (tile.packageName == tessera.weather.SharedWeather.PACKAGE) {
                            weather?.let { return@map LauncherWeather.tile(context, tile, it, use24Hour) }
                        }
                        if (tile.packageName == CLOCK_PACKAGE) {
                            // A 1×1 tile only has room for the icon; larger ones show the time, and the
                            // next alarm on the back.
                            return@map if (tile.size == TileSize.Small) {
                                tile.copy(iconRes = TesseraIcons.Alarm, iconDrawable = null)
                            } else {
                                tile.copy(
                                    iconRes = TesseraIcons.Alarm,
                                    iconDrawable = null,
                                    frontTitle = clockNow.format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm")),
                                    frontTitleSizeLike = TILE_NUMBER_SIZE,
                                    // Like the calendar's month under its day: the next alarm under the time.
                                    frontSubtitle = nextAlarmLine(context, use24Hour, wide = tile.size == TileSize.Wide || tile.size == TileSize.Large),
                                    // The back adds the alarm's details; with none set, the line above says it all.
                                    liveContent = nextAlarm.takeIf { it != NO_ALARMS },
                                )
                            }
                        }
                        if (tile.id == "phone") {
                            // Missed calls from the call log; without access, fall back to the phone app's notifications.
                            missedCalls?.let { calls ->
                                return@map tile.copy(badge = calls.count, liveContent = calls.text)
                            }
                        }
                        val pkg = tile.packageName ?: return@map tile
                        val notif = notificationState[pkg] ?: return@map tile
                        tile.copy(
                            badge = notif.count,
                            liveContent = listOfNotNull(notif.lastTitle, notif.lastText)
                                .joinToString("\n")
                                .ifEmpty { null },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.background),
                ) {
                    // Windows 10 Mobile's full-screen photo, behind the start screen (the app list stays plain).
                    if (startPhoto != null && settings.startBackground == StartBackground.FullPhoto && pagerState.currentPage == 0) {
                        Image(
                            bitmap = startPhoto!!,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        val shade = TesseraBackgrounds.shade(settings.darkenStartPhoto)
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade))) // tessera-check: allow hard-coded-color
                    }
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        when (page) {
                            0 -> {
                                // Landscape: tiles the same size as portrait, twice as many columns, on the left;
                                // "All apps" in the narrow strip that's left, at the top. Portrait is unchanged.
                                val configuration = LocalConfiguration.current
                                val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                                // View size (Settings > display) sets the columns; landscape keeps portrait's tile size.
                                val portraitWidth = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp - 24.dp
                                val portraitColumns = TesseraTheme.settings.viewSize.columns(portraitWidth.value)
                                val portraitCell = portraitWidth / portraitColumns
                                val allAppsLink: @Composable () -> Unit = {
                                    Text(
                                        text = stringResource(R.string.all_apps),
                                        fontFamily = TesseraFontFamily,
                                        fontWeight = FontWeight.Light,
                                        fontSize = 20.sp,
                                        color = TesseraTheme.colors.textPrimary,
                                        modifier = Modifier.clickable { scope.launch { pagerState.animateScrollToPage(1) } },
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .statusBarsPadding()
                                        // Clear of a side navigation bar in landscape (the bottom one is overlapped on purpose).
                                        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                                        // The grid adds 16dp of its own above the first row.
                                        .padding(top = 16.dp),
                                ) {
                                    CompositionLocalProvider(LocalTileBackdrop provides tileBackdrop) {
                                        TileGrid(
                                            modifier = if (landscape) Modifier.width(portraitCell * 12 + 24.dp) else Modifier,
                                            columns = if (landscape) portraitColumns * 2 else portraitColumns,
                                            cellSize = if (landscape) portraitCell else null,
                                            tiles = allTiles,
                                            editingTileId = editingTileId,
                                            onTileLongClick = { editingTileId = it.id },
                                            onExitEdit = { editingTileId = null },
                                            onRemoveTile = { tile ->
                                                val pkg = tile.packageName
                                                if (tile.id.startsWith("pinned_") && pkg != null) {
                                                    pinnedStore.unpin(pkg)
                                                    layoutStore.forget(tile.id)
                                                    pinnedRevision++
                                                } else {
                                                    layoutStore.remove(tile.id)
                                                }
                                                layoutRevision++
                                                editingTileId = null
                                            },
                                            onResizeTile = { tile ->
                                                layoutStore.setSize(tile.id, nextTileSize(tile.size))
                                                layoutRevision++
                                            },
                                            onChangeBackground = { tile -> colorTileId = if (colorTileId == tile.id) null else tile.id },
                                            menuTileId = colorTileId,
                                            menu = { tile ->
                                                TileColorMenu(
                                                    current = layoutStore.background(tile.id),
                                                    photoThroughTiles = startPhoto != null &&
                                                        settings.startBackground == StartBackground.PhotoThroughTiles,
                                                    liveImages = LiveImageKind.of(tile),
                                                    onChoose = { choice ->
                                                        val kind = LiveImageKind.of(tile)
                                                        if (choice == TileBackgroundChoice.LiveImages && kind != null && !kind.allowed(context)) {
                                                            pendingLive = tile.id
                                                            livePermission.launch(kind.permission)
                                                        } else {
                                                            layoutStore.setBackground(tile.id, choice)
                                                            layoutRevision++
                                                            if (choice == TileBackgroundChoice.LiveImages) liveRevision++
                                                        }
                                                        colorTileId = null
                                                    },
                                                )
                                            },
                                            onMoveTile = { tile, toIndex ->
                                                val ids = allTiles.map { it.id }.toMutableList()
                                                ids.remove(tile.id)
                                                ids.add(toIndex.coerceIn(0, ids.size), tile.id)
                                                layoutStore.setOrder(ids)
                                                layoutRevision++
                                            },
                                            onChangeAnimation = { tile ->
                                                val next = nextTileAnimation(tile.animation)
                                                layoutStore.setAnimation(tile.id, next)
                                                layoutRevision++
                                                Toast.makeText(context, context.tr(R.string.animation_toast, context.tr(next.label)), Toast.LENGTH_SHORT).show()
                                            },
                                            onTileClick = { tile ->
                                                if (editingTileId != null) {
                                                    // In edit mode a tap picks another tile, or leaves on the chosen one.
                                                    editingTileId = if (tile.id == editingTileId) null else tile.id
                                                } else {
                                                    // The tiles' turnstile is the transition, so skip Android's own.
                                                    val noTransition = ActivityOptions
                                                        .makeCustomAnimation(context, 0, 0).toBundle()
                                                    val intent = tile.packageName
                                                        ?.let { context.packageManager.getLaunchIntentForPackage(it) }
                                                        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    if (intent != null) {
                                                        context.startActivity(intent, noTransition)
                                                        tile.packageName?.let(openedApp)
                                                    }
                                                }
                                            },
                                            endContent = if (landscape) null else {
                                                {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 24.dp, bottom = 80.dp, end = 4.dp),
                                                        contentAlignment = Alignment.CenterEnd,
                                                    ) { allAppsLink() }
                                                }
                                            },
                                        )
                                    }
                                    if (landscape) {
                                        Box(
                                            modifier = Modifier.weight(1f).fillMaxHeight().padding(top = 16.dp, end = 16.dp),
                                            contentAlignment = Alignment.TopEnd,
                                        ) { allAppsLink() }
                                    }
                                }
                            }
                            1 -> Box(
                                // In landscape the camera's notch sits on a side; keep the list clear of it.
                                Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                            ) {
                                AppListScreen(
                                    apps = apps,
                                    glyphs = glyphs,
                                    recentApps = recentApps,
                                    onAppClick = { app ->
                                        val launchIntent = context.packageManager
                                            .getLaunchIntentForPackage(app.packageName)
                                        if (launchIntent != null) {
                                            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(launchIntent)
                                            openedApp(app.packageName)
                                        }
                                    },
                                    onPinApp = { app ->
                                        if (pinnedStore.isPinned(app.packageName) || app.packageName in demoPackages) {
                                            Toast.makeText(context, context.tr(R.string.already_pinned, app.label), Toast.LENGTH_SHORT).show()
                                        } else {
                                            pinnedStore.pin(app.packageName)
                                            pinnedRevision++
                                            Toast.makeText(context, context.tr(R.string.pinned_to_start, app.label), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // Asked once, on the start screen: WhatsApp's pictures for contacts without a photo.
                    val whatsAppPhotos = TesseraTheme.settings.whatsAppPhotos
                    var photosAsked by remember { mutableStateOf(false) }
                    val askPhotos = remember(whatsAppPhotos) {
                        whatsAppPhotos == null && isNotificationListenerEnabled() && Contacts.hasWhatsAppInstalled(context)
                    }
                    if (askPhotos && !photosAsked && !locked && editingTileId == null) {
                        TesseraMessageBox(
                            title = stringResource(R.string.contact_photos),
                            message = "Use the profile pictures from WhatsApp messages for contacts that have no photo? " +
                                "Photos you chose are never replaced, and the pictures stay on this phone. " +
                                "You can change this in Tessera Settings > notifications+actions.",
                            confirmLabel = stringResource(R.string.use_them),
                            cancelLabel = stringResource(R.string.no_thanks),
                            onConfirm = {
                                photosAsked = true
                                if (TesseraSettings.write(context, TesseraSettings.KEY_WHATSAPP_PHOTOS, "true")) {
                                    askForContacts()
                                } else {
                                    Toast.makeText(context, context.tr(R.string.settings_needed), Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCancel = {
                                photosAsked = true
                                TesseraSettings.write(context, TesseraSettings.KEY_WHATSAPP_PHOTOS, "false")
                            },
                        )
                    }

                    if (locked && !shellRunning) {
                        LockScreen(
                            onUnlock = { LauncherLock.locked.value = false },
                            missedCalls = lockCounts.calls,
                            messages = lockCounts.messages,
                            emails = lockCounts.emails,
                        )
                    }
                    // The lock screen is always dark, even over a light start screen.
                    if (locked && !shellRunning) TesseraSystemBars(dark = true)
                }
            }
        }
    }
}



private const val CLOCK_PACKAGE = "tessera.clock"

/** The Clock & Alarms and Calendar tiles size their numbers alike, as if both showed this. */
private const val NO_ALARMS = "No alarms set"
private const val TILE_NUMBER_SIZE = "00:00"

/** The line under the clock tile's time: "alarm 7:00", with the day on wide tiles; "no alarms". */
private fun nextAlarmLine(context: Context, use24Hour: Boolean, wide: Boolean): String {
    val next = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return context.tr(R.string.no_alarms)
    val at = java.time.Instant.ofEpochMilli(next.triggerTime).atZone(java.time.ZoneId.systemDefault())
    val locale = Locale.getDefault()
    val time = at.toLocalTime().format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a")).lowercase(locale)
    if (!wide) return context.tr(R.string.alarm_at, time)
    val day = when (at.toLocalDate()) {
        LocalDate.now() -> context.tr(R.string.today)
        LocalDate.now().plusDays(1) -> context.tr(R.string.tomorrow)
        else -> at.dayOfWeek.getDisplayName(TextStyle.FULL, locale).lowercase(locale)
    }
    return context.tr(R.string.alarm_day_at, day, time)
}


/** The Clock & Alarms tile's back: the next alarm Android knows of (from any clock app), or none. */
private fun nextAlarmText(context: Context, use24Hour: Boolean): String {
    val next = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return NO_ALARMS
    val at = java.time.Instant.ofEpochMilli(next.triggerTime).atZone(java.time.ZoneId.systemDefault())
    val locale = Locale.getDefault()
    val time = at.toLocalTime().format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a")).lowercase(locale)
    val day = when (at.toLocalDate()) {
        LocalDate.now() -> context.tr(R.string.today)
        LocalDate.now().plusDays(1) -> context.tr(R.string.tomorrow)
        else -> at.dayOfWeek.getDisplayName(TextStyle.FULL, locale).lowercase(locale)
    }
    return context.tr(R.string.next_alarm, day, time)
}
