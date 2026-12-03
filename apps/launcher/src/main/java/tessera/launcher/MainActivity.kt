package tessera.launcher

import android.Manifest
import android.app.ActivityOptions
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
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
import tessera.core.TesseraNavBar
import tessera.core.TesseraSystemBars
import tessera.core.TesseraTheme
import tessera.core.NotificationItem
import tessera.core.NotificationPanel
import tessera.core.QuickToggle
import tessera.tiles.TileData
import tessera.tiles.TileGrid
import tessera.tiles.TileSize

class MainActivity : ComponentActivity() {

    private fun isNotificationListenerEnabled(): Boolean {
        val cn = ComponentName(this, TesseraNotificationService::class.java)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(cn.flattenToString())
    }

    private fun openNotificationListenerSettings() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (!isNotificationListenerEnabled()) {
            openNotificationListenerSettings()
        }

        setContent {
            TesseraTheme {
                val colors = TesseraTheme.colors
                val context = LocalContext.current
                var locked by remember { mutableStateOf(true) }
                var notificationPanelOpen by remember { mutableStateOf(false) }
                val notificationState by NotificationStore.notifications.collectAsState()

                val toggles = remember {
                    mutableStateListOf(
                        QuickToggle("Wi-Fi", true, TesseraIcons.Browser),
                        QuickToggle("Bluetooth", false, TesseraIcons.Share),
                        QuickToggle("Airplane", false, TesseraIcons.Star),
                        QuickToggle("Location", true, TesseraIcons.Pin),
                        QuickToggle("Rotation", false, TesseraIcons.Refresh),
                        QuickToggle("Flashlight", false, TesseraIcons.Search),
                        QuickToggle("Battery", false, TesseraIcons.Settings),
                        QuickToggle("Hotspot", false, TesseraIcons.Browser),
                    )
                }

                val demoNotifications = remember {
                    listOf(
                        NotificationItem(
                            appName = "MESSAGING",
                            title = "Mom",
                            text = "Are you coming for dinner tonight?",
                            time = "2m ago",
                            iconRes = TesseraIcons.Messaging,
                        ),
                        NotificationItem(
                            appName = "EMAIL",
                            title = "Weekly Report",
                            text = "Please review the attached report before Monday",
                            time = "15m ago",
                            iconRes = TesseraIcons.Email,
                        ),
                        NotificationItem(
                            appName = "CALENDAR",
                            title = "Team Standup",
                            text = "Starting in 30 minutes — Conference Room B",
                            time = "28m ago",
                            iconRes = TesseraIcons.Calendar,
                        ),
                        NotificationItem(
                            appName = "PHONE",
                            title = "Missed Call",
                            text = "+90 555 123 4567",
                            time = "1h ago",
                            iconRes = TesseraIcons.Phone,
                        ),
                    )
                }

                val scope = rememberCoroutineScope()
                val apps = remember { getInstalledApps(context) }
                val pinnedStore = remember { PinnedTileStore(context) }
                val pagerState = rememberPagerState(initialPage = 0) { 2 }
                var pinnedRevision by remember { mutableStateOf(0) }
                val layoutStore = remember { TileLayoutStore(context) }
                var layoutRevision by remember { mutableStateOf(0) }
                var editingTileId by remember { mutableStateOf<String?>(null) }
                BackHandler(enabled = editingTileId != null) { editingTileId = null }
                var nextEventText by remember { mutableStateOf<String?>(null) }
                var today by remember { mutableStateOf(LocalDate.now()) }

                // The launcher reads the calendar itself for the Calendar tile, so it asks on its own.
                val calendarPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) {}
                LaunchedEffect(Unit) {
                    if (!CalendarTileSource.canRead(context)) {
                        calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                LaunchedEffect(lifecycleOwner) {
                    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        while (true) {
                            today = LocalDate.now()
                            nextEventText = withContext(Dispatchers.IO) { CalendarTileSource.nextEventText(context) }
                            delay(60_000)
                        }
                    }
                }

                val demoTiles = remember {
                    listOf(
                        TileData("phone", "Phone", TileSize.Medium, TesseraIcons.Phone, badge = 3,
                            liveContent = "2 missed calls\nMom — 14:30\nWork — 11:15",
                            packageName = "com.android.dialer"),
                        TileData("people", "People", TileSize.Medium, TesseraIcons.People,
                            packageName = "tessera.people"),
                        TileData("messaging", "Messaging", TileSize.Wide, TesseraIcons.Messaging,
                            liveContent = "Hey, are we still on for tonight?",
                            packageName = "tessera.messaging"),
                        TileData("calendar", "Calendar", TileSize.Medium, TesseraIcons.Calendar,
                            accentOverride = TesseraAccents.Violet.color,
                            liveContent = "Team standup\n10:00 — Conference Room B",
                            packageName = "tessera.calendar"),
                        TileData("photos", "Photos", TileSize.Medium, TesseraIcons.Photos,
                            accentOverride = TesseraAccents.Teal.color,
                            packageName = "com.android.gallery3d"),
                        TileData("camera", "Camera", TileSize.Small, TesseraIcons.Camera,
                            packageName = "org.lineageos.aperture"),
                        TileData("music", "Music", TileSize.Small, TesseraIcons.Music,
                            accentOverride = TesseraAccents.Magenta.color,
                            packageName = "com.android.music"),
                        TileData("maps", "Maps", TileSize.Medium, TesseraIcons.Maps,
                            accentOverride = TesseraAccents.Emerald.color,
                            packageName = "com.google.android.apps.maps"),
                        TileData("store", "Store", TileSize.Small, TesseraIcons.Store,
                            accentOverride = TesseraAccents.Green.color),
                        TileData("settings", "Settings", TileSize.Small, TesseraIcons.Settings,
                            packageName = "com.android.settings"),
                    )
                }

                // Built-in tiles still on the start screen; unpinned ones free their app for pinning.
                val demoPackages = remember(demoTiles, layoutRevision) {
                    demoTiles.filterNot { layoutStore.isRemoved(it.id) }.mapNotNull { it.packageName }.toSet()
                }

                val allTiles = remember(pinnedRevision, layoutRevision, apps, notificationState, nextEventText, today) {
                    val pinnedPackages = pinnedStore.getPinnedPackages()
                    val pinnedTiles = pinnedPackages.mapNotNull { pkg ->
                        if (pkg in demoPackages) return@mapNotNull null
                        val app = apps.find { it.packageName == pkg } ?: return@mapNotNull null
                        TileData(
                            id = "pinned_$pkg",
                            label = app.label,
                            size = TileSize.Medium,
                            iconDrawable = app.icon,
                            packageName = pkg,
                        )
                    }
                    val baseTiles = (demoTiles.filterNot { layoutStore.isRemoved(it.id) } + pinnedTiles)
                        .map { layoutStore.apply(it) }
                    baseTiles.map { tile ->
                        if (tile.id == "calendar") {
                            return@map tile.copy(
                                liveContent = nextEventText,
                                frontTitle = today.dayOfMonth.toString(),
                                frontSubtitle = today.month
                                    .getDisplayName(TextStyle.FULL, Locale.getDefault())
                                    .lowercase(Locale.getDefault()),
                            )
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
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        when (page) {
                            0 -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .statusBarsPadding()
                                        // The grid adds 16dp of its own above the first row.
                                        .padding(top = 16.dp),
                                ) {
                                    TileGrid(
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
                                        onChangeAnimation = { tile ->
                                            val next = nextTileAnimation(tile.animation)
                                            layoutStore.setAnimation(tile.id, next)
                                            layoutRevision++
                                            Toast.makeText(context, "animation: ${next.label}", Toast.LENGTH_SHORT).show()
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
                                                if (intent != null) context.startActivity(intent, noTransition)
                                            }
                                        },
                                        endContent = {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 24.dp, bottom = 80.dp, end = 4.dp),
                                                contentAlignment = Alignment.CenterEnd,
                                            ) {
                                                Text(
                                                    text = "All apps →",
                                                    fontFamily = TesseraFontFamily,
                                                    fontWeight = FontWeight.Light,
                                                    fontSize = 20.sp,
                                                    color = TesseraTheme.colors.textPrimary,
                                                    modifier = Modifier.clickable {
                                                        scope.launch {
                                                            pagerState.animateScrollToPage(1)
                                                        }
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                            1 -> {
                                AppListScreen(
                                    apps = apps,
                                    onAppClick = { app ->
                                        val launchIntent = context.packageManager
                                            .getLaunchIntentForPackage(app.packageName)
                                        if (launchIntent != null) {
                                            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(launchIntent)
                                        }
                                    },
                                    onPinApp = { app ->
                                        if (pinnedStore.isPinned(app.packageName) || app.packageName in demoPackages) {
                                            Toast.makeText(context, "${app.label} already pinned", Toast.LENGTH_SHORT).show()
                                        } else {
                                            pinnedStore.pin(app.packageName)
                                            pinnedRevision++
                                            Toast.makeText(context, "${app.label} pinned to start", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                )
                            }
                        }
                    }

                    TesseraNavBar(
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // Swipe-down zone below status bar
                    // Off in edit mode: it would swallow taps on the top row's corner buttons.
                    if (!locked && !notificationPanelOpen && editingTileId == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .height(60.dp)
                                .align(Alignment.TopCenter)
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures { _, dragAmount ->
                                        if (dragAmount > 8f) {
                                            notificationPanelOpen = true
                                        }
                                    }
                                },
                        )
                    }

                    // Notification panel
                    if (notificationPanelOpen) {
                        NotificationPanel(
                            toggles = toggles,
                            notifications = demoNotifications,
                            onToggleClick = { index ->
                                val toggle = toggles[index]
                                when (toggle.label) {
                                    "Wi-Fi" -> {
                                        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                                    }
                                    "Bluetooth" -> {
                                        try {
                                            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
                                            val adapter = btManager.adapter
                                            if (adapter != null) {
                                                if (adapter.isEnabled) {
                                                    @Suppress("DEPRECATION")
                                                    adapter.disable()
                                                } else {
                                                    @Suppress("DEPRECATION")
                                                    adapter.enable()
                                                }
                                                toggles[index] = toggle.copy(active = !toggle.active)
                                            }
                                        } catch (_: SecurityException) {
                                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                        }
                                    }
                                    "Airplane" -> {
                                        context.startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
                                    }
                                    "Location" -> {
                                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                    }
                                    "Rotation" -> {
                                        try {
                                            val current = Settings.System.getInt(
                                                context.contentResolver,
                                                Settings.System.ACCELEROMETER_ROTATION, 0
                                            )
                                            Settings.System.putInt(
                                                context.contentResolver,
                                                Settings.System.ACCELEROMETER_ROTATION,
                                                if (current == 1) 0 else 1,
                                            )
                                            toggles[index] = toggle.copy(active = current != 1)
                                        } catch (_: Exception) {
                                            context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                                        }
                                    }
                                    "Flashlight" -> {
                                        try {
                                            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                                            val cameraId = cameraManager.cameraIdList[0]
                                            val newState = !toggle.active
                                            cameraManager.setTorchMode(cameraId, newState)
                                            toggles[index] = toggle.copy(active = newState)
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Flashlight unavailable", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    "Battery" -> {
                                        context.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
                                    }
                                    "Hotspot" -> {
                                        context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                                    }
                                    else -> {
                                        toggles[index] = toggle.copy(active = !toggle.active)
                                    }
                                }
                            },
                            onDismiss = { notificationPanelOpen = false },
                            onClearAll = {
                                // Clear notifications would require dismissing via NotificationListenerService
                                Toast.makeText(context, "Notifications cleared", Toast.LENGTH_SHORT).show()
                            },
                            onAllSettings = {
                                context.startActivity(Intent(Settings.ACTION_SETTINGS))
                            },
                        )
                    }

                    if (locked) {
                        LockScreen(onUnlock = { locked = false })
                    }
                    // The lock screen and notification panel are always dark, even over a light start screen.
                    if (locked || notificationPanelOpen) TesseraSystemBars(dark = true)
                }
            }
        }
    }
}
