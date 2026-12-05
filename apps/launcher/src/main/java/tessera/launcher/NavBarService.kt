package tessera.launcher

import android.app.Notification
import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tessera.core.LockBackground
import tessera.core.LockScreen
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import tessera.core.TesseraPinPad
import tessera.core.TesseraBackgrounds
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tessera.core.NotificationPanel
import tessera.core.Signal
import tessera.core.SignalKind
import tessera.core.TesseraSettings
import tessera.core.NotificationPanelState
import tessera.core.StatusBarCutout
import tessera.core.StatusBarState
import tessera.core.TesseraNavBar
import tessera.core.TesseraNowPlaying
import tessera.core.TesseraVolumeBar
import tessera.core.TesseraVolumeLevel
import androidx.compose.ui.graphics.graphicsLayer
import tessera.core.TesseraStatusBar
import tessera.core.TesseraTheme
import tessera.core.pullsDownNotificationPanel
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Tessera's system bars for the whole phone, without root: an accessibility service draws a status
 * bar, the action center and a navigation bar over Android's own, and presses back, home and recents.
 * The user turns it on in Android's accessibility settings (Tessera Settings > system bars leads there).
 *
 * Each bar covers Android's matching bar exactly, so apps keep their layout. The service watches
 * the list of windows on screen (not what's in them): when an app goes fullscreen, Android's bars
 * leave that list, and Tessera's step aside with them.
 */
class NavBarService : AccessibilityService() {
    // Compose's UI dispatcher carries a frame clock, which the action center's animations need.
    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val monitor by lazy { StatusMonitor(this) }
    private val quickActions by lazy { QuickActions(this) }
    private val notificationItems by lazy { NotificationItems(this) }
    private val panelState = NotificationPanelState(scope)

    private var statusBar: Overlay? = null
    private var navBar: Overlay? = null
    private var panel: Overlay? = null

    // What Android's own bars are doing, from the window list. Shown until we know otherwise.
    private var systemStatusBarShown = true
    // Which edge Android's navigation bar is on: the bottom in portrait, a side in landscape
    // (with three-button navigation); null while it's hidden (fullscreen apps).
    private var systemNavSide: NavSide? = NavSide.Bottom
    private var shownNavSide: NavSide? = null
    // Tessera Settings can turn Tessera's navigation bar off, leaving Android's.
    private var navBarOn = true
    private var stopWatchingSettings: (() -> Unit)? = null
    private var shadeWasOpen = false
    private var shadeCloser: kotlinx.coroutines.Job? = null

    // The action center must not open over a lock screen (Android's or Tessera's): it would show
    // notifications to anyone.
    private var locked by mutableStateOf(false)
    private var unlockedAt = 0L
    private var rotatedAt = 0L

    // Tessera's lock screen: shown as the screen goes off, so it's already there when it wakes.
    private var lockScreen: Overlay? = null
    private var lockedAppWindow: Int? = null
    private val audio by lazy { getSystemService(android.media.AudioManager::class.java) }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    unlockedAt = System.currentTimeMillis()
                    // Android's own secure lock was unlocked behind ours (a fingerprint, or a PIN):
                    // the user is through, so ours steps aside too. With no secure lock, Android
                    // reports this as soon as the screen turns on, so then ours stays.
                    if (keyguard?.isDeviceSecure == true && !LockPin.isSet(context)) hideLockScreen()
                    // Unlocking can bring another app (or the old home screen) over a ringing alarm;
                    // put its page back once the unlock has settled.
                    android.os.Handler(mainLooper).postDelayed({ reopenRingingAlarm() }, ALARM_REOPEN_DELAY_MS)
                }
                Intent.ACTION_SCREEN_OFF -> if (TesseraSettings.read(context).lockScreen) showLockScreen()
            }
            updateLocked()
        }
    }

    override fun onServiceConnected() {
        // Tessera Settings shows a PIN switch; keep what it knows in step (e.g. after reinstalling it).
        Thread { LockPin.report(this) }.start()
        _running.value = true
        TesseraNotificationService.rebindIfNeeded(this)
        monitor.start()
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        updateLocked()
        navBarOn = TesseraSettings.read(this).navBar
        volumeBarOn = TesseraSettings.read(this).volumeBar
        stopWatchingSettings = TesseraSettings.observe(this) {
            volumeBarOn = TesseraSettings.read(this).volumeBar
            val on = TesseraSettings.read(this).navBar
            if (on != navBarOn) {
                navBarOn = on
                updateBars()
            }
        }
        audio?.registerAudioPlaybackCallback(playbackCallback, android.os.Handler(mainLooper))
        // The action center has its own window, there only while it's pulled down.
        scope.launch {
            snapshotFlow { panelState.isVisible }.collect { visible -> if (visible) showPanel() else removePanel() }
        }
        updateBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rotatedAt = System.currentTimeMillis()
        // Android's bars settle in their new places after the rotation animation; look again then,
        // as no window change may follow to tell us.
        scope.launch {
            delay(ROTATION_SETTLE_MS)
            refreshFromWindows()
            delay(ROTATION_SETTLE_MS)
            refreshFromWindows()
        }
        // Sizes change with rotation; build the bars (and the lock screen) again.
        panelState.close()
        removePanel()
        statusBar?.remove(); statusBar = null
        navBar?.remove(); navBar = null
        if (lockScreen != null) {
            lockScreen?.remove(); lockScreen = null
            showLockScreen()
        }
        updateBars()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = refreshFromWindows()

    // --- The volume bar: the volume keys change the volume here and show Tessera's strip. ---

    private var volumeBarOn = true
    private var volumeBar: Overlay? = null
    /** The stream the keys change, shown first; the other volumes unroll below it. */
    private var volumePrimary = android.media.AudioManager.STREAM_RING
    /** Bumped whenever a volume changes, so the bar reads them again. */
    private val volumeTick = androidx.compose.runtime.mutableIntStateOf(0)
    private val volumeExpanded = androidx.compose.runtime.mutableStateOf(false)
    private val volumeHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val hideVolume = Runnable {
        volumeBar?.remove()
        volumeBar = null
        volumeExpanded.value = false
        detachMedia()
    }

    override fun onKeyEvent(event: android.view.KeyEvent): Boolean {
        val raise = event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP
        val lower = event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        if (!raise && !lower) return false
        val audio = audio ?: return false
        // A ringing call or alarm keeps Android's handling, so the keys can silence it.
        if (!volumeBarOn || audio.mode == android.media.AudioManager.MODE_RINGTONE || alarmSounding()) return false
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            val stream = volumeStream()
            runCatching {
                audio.adjustStreamVolume(stream, if (raise) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, 0)
            }
            showVolumeBar(stream)
        }
        return true
    }

    private fun alarmSounding(): Boolean = audio?.activePlaybackConfigurations.orEmpty()
        .any { it.audioAttributes.usage == android.media.AudioAttributes.USAGE_ALARM }

    // In a call, the call; with something playing, media; otherwise the ringer and notifications.
    private fun volumeStream(): Int {
        val audio = audio ?: return android.media.AudioManager.STREAM_RING
        return when {
            audio.mode == android.media.AudioManager.MODE_IN_CALL || audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION ->
                android.media.AudioManager.STREAM_VOICE_CALL
            audio.isMusicActive -> android.media.AudioManager.STREAM_MUSIC
            else -> android.media.AudioManager.STREAM_RING
        }
    }

    private fun volumeLabel(stream: Int) = when (stream) {
        android.media.AudioManager.STREAM_VOICE_CALL -> tr(R.string.volume_call)
        android.media.AudioManager.STREAM_MUSIC -> tr(R.string.volume_media)
        else -> tr(R.string.volume_ringer)
    }

    private fun volumeLevel(stream: Int): TesseraVolumeLevel {
        val audio = audio!!
        val ring = stream == android.media.AudioManager.STREAM_RING
        return TesseraVolumeLevel(
            label = volumeLabel(stream),
            level = audio.getStreamVolume(stream),
            max = audio.getStreamMaxVolume(stream),
            onLevel = { level ->
                runCatching { audio.setStreamVolume(stream, level, 0) }
                volumeTick.intValue++
            },
            vibrate = if (ring) audio.ringerMode == android.media.AudioManager.RINGER_MODE_VIBRATE else null,
            onVibrate = { on ->
                runCatching {
                    audio.ringerMode = if (on) android.media.AudioManager.RINGER_MODE_VIBRATE else android.media.AudioManager.RINGER_MODE_NORMAL
                }
                volumeTick.intValue++
            },
        )
    }

    private fun showVolumeBar(stream: Int) {
        volumePrimary = stream
        volumeTick.intValue++
        attachMedia()
        if (volumeBar == null) {
            val top = if (statusBar != null) statusBarHeight() else 0
            volumeBar = Overlay(WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START, y = top) { VolumeBarContent() }
        }
        keepVolumeBar()
    }

    private fun keepVolumeBar() {
        volumeHandler.removeCallbacks(hideVolume)
        volumeHandler.postDelayed(hideVolume, VOLUME_BAR_MS)
    }

    @Composable
    private fun VolumeBarContent() {
        volumeTick.intValue
        val primary = volumePrimary
        // The keys' volume first, then ringer and media (whichever aren't first).
        val streams = listOf(primary) + listOf(android.media.AudioManager.STREAM_RING, android.media.AudioManager.STREAM_MUSIC).filter { it != primary }
        val levels = streams.map(::volumeLevel)
        // Slides down from the top, as Windows Phone's did.
        val drop = remember { androidx.compose.animation.core.Animatable(-1f) }
        LaunchedEffect(Unit) { drop.animateTo(0f, androidx.compose.animation.core.tween(160)) }
        TesseraVolumeBar(
            levels = levels,
            expanded = volumeExpanded.value,
            onExpand = { volumeExpanded.value = it },
            nowPlaying = nowPlaying.value,
            onPrevious = { mediaController?.transportControls?.skipToPrevious() },
            onPlayPause = {
                val controls = mediaController?.transportControls
                if (nowPlaying.value?.playing == true) controls?.pause() else controls?.play()
            },
            onNext = { mediaController?.transportControls?.skipToNext() },
            onTouch = { keepVolumeBar() },
            modifier = Modifier.graphicsLayer { translationY = drop.value * size.height },
        )
    }

    // --- What's playing, for the volume bar's media row (read through the notification listener's access). ---

    private val nowPlaying = androidx.compose.runtime.mutableStateOf<TesseraNowPlaying?>(null)
    private var mediaController: android.media.session.MediaController? = null
    private var artSource: android.graphics.Bitmap? = null
    private var artwork: androidx.compose.ui.graphics.ImageBitmap? = null

    private val mediaCallback = object : android.media.session.MediaController.Callback() {
        override fun onMetadataChanged(metadata: android.media.MediaMetadata?) = readMedia()
        override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) = readMedia()
        override fun onSessionDestroyed() = detachMedia()
    }

    // The session that's playing, else the latest one with something loaded.
    private fun attachMedia() {
        val manager = getSystemService(android.media.session.MediaSessionManager::class.java)
        val sessions = runCatching {
            manager?.getActiveSessions(ComponentName(this, TesseraNotificationService::class.java))
        }.getOrNull().orEmpty()
        val pick = sessions.firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.metadata != null }
        if (pick?.sessionToken != mediaController?.sessionToken) {
            mediaController?.unregisterCallback(mediaCallback)
            mediaController = pick
            pick?.registerCallback(mediaCallback, volumeHandler)
        }
        readMedia()
    }

    private fun detachMedia() {
        mediaController?.unregisterCallback(mediaCallback)
        mediaController = null
        nowPlaying.value = null
        artSource = null
        artwork = null
    }

    private fun readMedia() {
        val controller = mediaController
        val m = controller?.metadata
        val title = m?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
            ?: m?.getString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (m == null || title.isNullOrBlank()) {
            nowPlaying.value = null
            return
        }
        val art = m.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
            ?: m.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m.getBitmap(android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        // Scaled down once per picture, not on every state change.
        if (art !== artSource) {
            artSource = art
            artwork = art?.let { runCatching { android.media.ThumbnailUtils.extractThumbnail(it, ART_PX, ART_PX).asImageBitmap() }.getOrNull() }
        }
        nowPlaying.value = TesseraNowPlaying(
            title = title,
            artist = m.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)
                ?: m.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            artwork = artwork,
            playing = controller.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING,
        )
    }

    // Reads Android's windows (its bars, its shade, the app in front) and arranges Tessera's to match.
    private fun refreshFromWindows() {
        checkLockAside()
        val screen = screenSize()
        val systemWindows = runCatching { windows }.getOrDefault(emptyList())
            .filter { it.type == AccessibilityWindowInfo.TYPE_SYSTEM }
        val system = systemWindows.map { Rect().also(it::getBoundsInScreen) }
        updateLocked()
        val shadeOpen = systemWindows.any { isSystemShade(it, screen) }
        val shadeJustOpened = shadeOpen && !shadeWasOpen
        shadeWasOpen = shadeOpen
        if (shadeOpen) {
            // Android catches pulls from the top edge before any overlay can, so its shade opens
            // first. Unlocked, swap it for Tessera's action center. (Just after unlocking, the
            // same window is the lock screen going away, so leave it alone then.)
            // Rotating briefly shows a full-height system window too; that's not the shade either.
            val justUnlocked = System.currentTimeMillis() - unlockedAt < UNLOCK_GRACE_MS ||
                System.currentTimeMillis() - rotatedAt < UNLOCK_GRACE_MS
            // Only when it first appears: if Android keeps it open anyway, don't keep reopening ours.
            if (shadeJustOpened && !locked && !justUnlocked) {
                panelState.open()
                closeSystemShade()
            } else if (shadeJustOpened && lockScreen != null) {
                // Under Tessera's lock, Android's shade must not stay open behind it either.
                closeSystemShade()
            }
            // The shade hides Android's bars from the list; ours keep their place meanwhile.
            return
        }
        // Android's bars are short system windows along the top and bottom edges.
        systemStatusBarShown = system.any { it.top <= 0 && it.height() in 1..screen.height() / 8 }
        systemNavSide = when {
            system.any { it.bottom >= screen.height() && it.height() in 1..screen.height() / 8 } -> NavSide.Bottom
            system.any { it.right >= screen.width() && it.width() in 1..screen.width() / 8 && it.height() > screen.height() / 2 } -> NavSide.Right
            system.any { it.left <= 0 && it.width() in 1..screen.width() / 8 && it.height() > screen.height() / 2 } -> NavSide.Left
            else -> null
        }
        updateBars()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        lockScreen?.remove()
        panelState.close()
        removePanel()
        statusBar?.remove()
        navBar?.remove()
        stopWatchingSettings?.invoke()
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { audio?.unregisterAudioPlaybackCallback(playbackCallback) }
        monitor.stop()
        scope.cancel()
        _running.value = false
        super.onDestroy()
    }

    // Android ignores the close while a finger is still dragging its shade, so keep asking until
    // its window is gone (or give up after a few seconds). Android 12+ has a "close the shade"
    // action; before that, Back closes it too. Back would also go back in the app below, so it's
    // only pressed while the shade is still there.
    private fun closeSystemShade() {
        shadeCloser?.cancel()
        shadeCloser = scope.launch {
            repeat(SHADE_CLOSE_TRIES) {
                if (!systemShadeListed()) return@launch
                if (Build.VERSION.SDK_INT >= 31) {
                    performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                    delay(SHADE_CLOSE_INTERVAL_MS)
                } else {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    // Let the shade finish closing before looking again, so a second Back can't
                    // reach the app underneath.
                    delay(SHADE_BACK_INTERVAL_MS)
                }
            }
        }
    }

    private fun systemShadeListed(): Boolean {
        val screen = screenSize()
        return runCatching { windows }.getOrDefault(emptyList()).any { isSystemShade(it, screen) }
    }

    /**
     * Android's notification shade (and its lock screen): a full-screen, untitled System UI window.
     * (A side navigation bar in landscape is full height too, but narrow.) The power menu is
     * full-screen as well, but it has a title (One UI) or belongs to Android itself (EMUI); it
     * must never be swapped for the action center, or the phone can't be turned off.
     */
    private fun isSystemShade(window: AccessibilityWindowInfo, screen: Rect): Boolean {
        if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM) return false
        val r = Rect().also(window::getBoundsInScreen)
        if (r.top > 0 || r.height() < screen.height() * 8 / 10 || r.width() < screen.width() * 8 / 10) return false
        if (!window.title.isNullOrEmpty()) return false
        val owner = runCatching { window.root?.packageName?.toString() }.getOrNull()
        return owner == null || owner == SYSTEM_UI
    }

    private fun showLockScreen(keepLockedWindow: Boolean = false) {
        if (lockScreen != null) return
        panelState.close()
        if (!keepLockedWindow) lockedAppWindow = activeAppWindow()
        lockScreen = Overlay(screenSize().height(), Gravity.TOP) { LockScreenContent() }
        navBar?.remove(); navBar = null
        // Windows Phone kept its status bar over the lock screen; put ours back on top.
        if (statusBar != null) {
            statusBar?.remove()
            statusBar = Overlay(statusBarHeight(), Gravity.TOP) { StatusBarContent(it) }
        }
        updateLocked()
    }

    private fun hideLockScreen() {
        lockScreen?.remove()
        lockScreen = null
        lockedAppWindow = null
        lockSteppedAside = false
        LauncherLock.locked.value = false
        updateLocked()
        updateBars()
    }

    // Calls and alarms must never be hidden under Tessera's lock screen.
    // Without a PIN it's only a screen, so it steps aside for anything that opens over it (a different
    // app window coming to the front) and stays away. With a PIN it steps aside only while a call is
    // on or an alarm rings, and comes back as soon as that's over, so nothing can be used to get past it.
    private var lockSteppedAside = false

    private fun checkLockAside() {
        val pin = LockPin.isSet(this)
        when {
            lockScreen != null && callOrAlarm() -> {
                if (pin) {
                    lockScreen?.remove(); lockScreen = null
                    lockSteppedAside = true
                    updateLocked()
                    updateBars()
                } else {
                    hideLockScreen()
                }
            }
            lockScreen != null && !pin && otherAppInFront() -> hideLockScreen()
            lockSteppedAside && !callOrAlarm() -> {
                lockSteppedAside = false
                showLockScreen(keepLockedWindow = true)
            }
        }
    }

    private fun relockIfPaused(): Boolean {
        if (!lockSteppedAside) return false
        lockSteppedAside = false
        showLockScreen(keepLockedWindow = true)
        return true
    }

    private fun callOrAlarm(): Boolean {
        val audio = audio ?: return false
        val mode = audio.mode
        if (mode == android.media.AudioManager.MODE_RINGTONE || mode == android.media.AudioManager.MODE_IN_CALL ||
            mode == android.media.AudioManager.MODE_IN_COMMUNICATION
        ) return true
        return audio.activePlaybackConfigurations.any {
            it.audioAttributes.usage == android.media.AudioAttributes.USAGE_ALARM
        }
    }

    /**
     * While an alarm sounds, opens its ringing page again (the alarm notification's full-screen
     * page). The clock app can't do this itself from the background; this service may.
     */
    private fun reopenRingingAlarm() {
        if (!callOrAlarm()) return
        val alarm = runCatching { NotificationStore.service?.activeNotifications }.getOrNull().orEmpty()
            .filter { it.notification.category == Notification.CATEGORY_ALARM && it.isOngoing }
            .maxByOrNull { it.postTime } ?: return
        val page = alarm.notification.fullScreenIntent ?: alarm.notification.contentIntent ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                val options = android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                page.send(this, 0, null, null, null, null, options.toBundle())
            } else {
                page.send()
            }
        }
    }

    private fun otherAppInFront(): Boolean {
        val active = activeAppWindow() ?: return false
        return lockedAppWindow != null && active != lockedAppWindow
    }

    // Alarms start and stop without always changing windows; listen to playback too.
    private val playbackCallback = object : android.media.AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<android.media.AudioPlaybackConfiguration>?) = checkLockAside()
    }

    private fun activeAppWindow(): Int? = runCatching { windows }.getOrDefault(emptyList())
        .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }?.id

    @Composable
    private fun LockScreenContent() {
        val list by NotificationStore.list.collectAsState()
        val counts = remember(list) { NotificationStore.lockScreenCounts(this, list) }
        val settings = TesseraTheme.settings
        val screen = screenSize()
        val background by produceState<ImageBitmap?>(null, settings.lockBackground, settings.lockPhotoVersion) {
            value = withContext(Dispatchers.IO) {
                when (settings.lockBackground) {
                    LockBackground.None -> null
                    LockBackground.Photo ->
                        TesseraBackgrounds.load(this@NavBarService, TesseraBackgrounds.LOCK, screen.width(), screen.height())
                    LockBackground.Bing -> BingImage.today(this@NavBarService)?.let { BitmapFactory.decodeFile(it.path) }
                    LockBackground.Weather -> null
                }?.asImageBitmap()
            }
        }
        // The weather background: the moving sky up top, the temperature under the date.
        val weatherOn = settings.lockBackground == LockBackground.Weather
        val weather by LauncherWeather.forecast.collectAsState()
        LaunchedEffect(weatherOn) { if (weatherOn) LauncherWeather.refreshIfOld(this@NavBarService) }
        val sky = weather?.takeIf { weatherOn }
        // With a PIN the keypad waits underneath, so swiping the lock screen up reveals it (as on
        // Windows Phone) and never the phone behind. Without one, the swipe reveals the phone.
        val pinSet = remember { LockPin.isSet(this) }
        var askingPin by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize()) {
            if (pinSet) PinEntry(background)
            if (!askingPin) {
                LockScreen(
                    background = background,
                    darkenBackground = settings.darkenLockPhoto,
                    onUnlock = { if (pinSet) askingPin = true else hideLockScreen() },
                    missedCalls = counts.calls,
                    messages = counts.messages,
                    emails = counts.emails,
                    backgroundContent = sky?.let { f ->
                        {
                            TesseraTheme(darkTheme = true) {
                                tessera.weather.WeatherScene(
                                    f.current.kind,
                                    f.current.isDay,
                                    Modifier.fillMaxWidth().fillMaxHeight(0.5f).padding(top = 64.dp, start = 32.dp, end = 32.dp),
                                )
                            }
                        }
                    },
                    detail = sky?.let { LauncherWeather.summary(this@NavBarService, it) },
                )
            }
        }
    }

    @Composable
    private fun PinEntry(background: ImageBitmap?) {
        var message by remember { mutableStateOf<String?>(null) }
        var checking by remember { mutableStateOf(false) }
        var pausedUntil by remember { mutableStateOf(LockPin.pausedUntil(this)) }
        // Loads the hashing code now, so the first check is as quick as the rest.
        LaunchedEffect(Unit) { withContext(Dispatchers.Default) { LockPin.warmUp() } }
        // Count down a pause after too many wrong tries.
        LaunchedEffect(pausedUntil) {
            val until = pausedUntil ?: return@LaunchedEffect
            while (System.currentTimeMillis() < until) {
                message = tr(R.string.too_many_wait, ((until - System.currentTimeMillis() + 999) / 1000).toInt())
                delay(1000)
            }
            pausedUntil = null
            message = null
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) { // tessera-check: allow hard-coded-color
            if (background != null) {
                Image(background, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))) // tessera-check: allow hard-coded-color
            }
            TesseraTheme(darkTheme = true) {
                TesseraPinPad(
                    title = tr(R.string.enter_pin),
                    message = message,
                    enabled = !checking && pausedUntil == null,
                    minLength = LockPin.MIN_LENGTH,
                    maxLength = LockPin.MAX_LENGTH,
                    // Checked once the entry is as long as the PIN, and a wrong one counts as a try, so
                    // skipping ok can't be used to guess without the pause after wrong tries.
                    autoSubmitLength = if (TesseraTheme.settings.pinAutoUnlock) LockPin.length(this@NavBarService) else null,
                    // Clear of the bottom edge, where the navigation bar sits once unlocked.
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = with(LocalDensity.current) { navBarHeight().toDp() } + 24.dp),
                    onSubmit = { pin ->
                        checking = true
                        scope.launch {
                            val result = withContext(Dispatchers.Default) { LockPin.check(this@NavBarService, pin) }
                            checking = false
                            when (result) {
                                LockPin.Result.Correct -> hideLockScreen()
                                is LockPin.Result.Wrong -> message =
                                    tr(if (result.triesBeforePause == 1) R.string.wrong_pin_last else R.string.wrong_pin)
                                is LockPin.Result.Paused -> pausedUntil = result.untilMs
                            }
                        }
                    },
                )
            }
        }
    }

    private fun updateLocked() {
        locked = keyguard?.isKeyguardLocked == true || lockScreen != null || lockSteppedAside
        if (locked && panelState.isVisible) panelState.close()
    }

    private fun updateBars() {
        if (systemStatusBarShown && statusBar == null) {
            statusBar = Overlay(statusBarHeight(), Gravity.TOP) { StatusBarContent(it) }
        } else if (!systemStatusBarShown && statusBar != null) {
            panelState.close()
            statusBar?.remove(); statusBar = null
        }
        // No navigation bar on the lock screen, as on Windows Phone (it would also cover the clock).
        // It follows Android's bar: along the bottom, or down a side in landscape.
        val navWanted = systemNavSide.takeIf { lockScreen == null && navBarOn }
        if (navBar != null && navWanted != shownNavSide) {
            navBar?.remove(); navBar = null
            shownNavSide = null
        }
        if (navWanted != null && navBar == null) {
            val thickness = navThickness(navWanted)
            navBar = when (navWanted) {
                // Placed from the top-left corner: some phones (Huawei's EMUI) keep windows anchored
                // to the bottom or right edge out of their own navigation bar, so ours would sit beside it.
                NavSide.Bottom -> Overlay(thickness, Gravity.TOP or Gravity.START, y = screenSize().height() - thickness) {
                    NavBarContent(it, vertical = false)
                }
                NavSide.Right -> Overlay(MATCH, Gravity.START or Gravity.TOP, x = screenSize().width() - thickness, widthPx = thickness) {
                    NavBarContent(thickness, vertical = true)
                }
                NavSide.Left -> Overlay(MATCH, Gravity.START or Gravity.TOP, widthPx = thickness) { NavBarContent(thickness, vertical = true) }
            }
            shownNavSide = navWanted
        }
        // The panel's window only exists while it's pulled, so tell the pull its full distance now.
        panelState.travelPx = panelHeight().toFloat()
    }

    // Between the two bars, so they stay in view while it's open.
    private fun showPanel() {
        if (panel != null) return
        val top = panelTop()
        // Beside a side navigation bar in landscape (Tessera's, or Android's when ours is off), so it stays in reach.
        val side = systemNavSide
        val sideWidth = if (side == NavSide.Left || side == NavSide.Right) navThickness(side) else 0
        panel = Overlay(
            panelHeight(),
            Gravity.TOP or Gravity.START,
            y = top,
            x = if (side == NavSide.Left) sideWidth else 0,
            widthPx = screenSize().width() - sideWidth,
        ) { PanelContent() }
    }

    // In landscape the action center covers the status bar too, to give its content the room.
    private fun panelTop(): Int = if (statusBar != null && !landscape()) statusBarHeight() else 0

    private fun landscape() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun panelHeight(): Int {
        val top = panelTop()
        val bottom = if (systemNavSide == NavSide.Bottom) navBarHeight() else 0
        return (screenSize().height() - top - bottom).coerceAtLeast(1)
    }

    private fun removePanel() {
        panel?.remove()
        panel = null
    }

    // The camera holes along the top edge, as the status bar should avoid them. (The bars are built
    // again on rotation, so reading them once per bar is enough.)
    @Composable
    private fun statusBarCutouts(heightPx: Int): List<StatusBarCutout> {
        val density = LocalDensity.current
        return remember(heightPx) {
            val display = getSystemService(android.hardware.display.DisplayManager::class.java)
                ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
            val rects = runCatching { display?.cutout?.boundingRects }.getOrNull().orEmpty()
            rects.filter { !it.isEmpty && it.top < heightPx }
                .map { with(density) { StatusBarCutout(it.left.toDp(), it.right.toDp()) } }
        }
    }

    @Composable
    private fun StatusBarContent(heightPx: Int) {
        val status by monitor.status.collectAsState()
        val notifications by NotificationStore.list.collectAsState()
        val use24Hour = TesseraTheme.settings.use24Hour(LocalContext.current)
        val time = remember(status.minute, use24Hour) {
            LocalTime.now().format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm")).lowercase(Locale.getDefault())
        }
        // The bar follows the light or dark theme, but stays dark over the always-dark lock screen.
        TesseraTheme(darkTheme = if (locked) true else null) {
        TesseraStatusBar(
            state = StatusBarState(
                time = time,
                batteryPercent = status.batteryPercent,
                charging = status.charging,
                cellLevel = status.cellLevel,
                wifiLevel = status.wifiLevel,
                // One icon per app, like Windows Phone's notification glyphs.
                // Ongoing ones (USB mode, background work) only in the action center, except calls and alarms.
                notificationIcons = notifications
                    .filter { !it.ongoing || it.category == Notification.CATEGORY_CALL || it.category == Notification.CATEGORY_ALARM }
                    .distinctBy { it.packageName }.mapNotNull { notificationItems.icon(it) },
            ),
            height = with(LocalDensity.current) { heightPx.toDp() },
            cutouts = statusBarCutouts(heightPx),
            battery = TesseraTheme.settings.batteryStyle,
            modifier = Modifier.pullsDownNotificationPanel(panelState, enabled = !locked),
        )
        }
    }

    @Composable
    private fun NavBarContent(thicknessPx: Int, vertical: Boolean) {
        val vibrate = TesseraTheme.settings.navBarVibration
        TesseraNavBar(
            onTouchDown = { if (vibrate) tap() },
            // Back closes the action center first, as on Windows Phone.
            onBack = { if (panelState.isVisible) panelState.close() else performGlobalAction(GLOBAL_ACTION_BACK) },
            // While a call or alarm has the PIN lock paused, start and recents lock again instead,
            // so they can't be used to get past it.
            onStart = { panelState.close(); if (!relockIfPaused()) performGlobalAction(GLOBAL_ACTION_HOME) },
            onRecents = { panelState.close(); if (!relockIfPaused()) performGlobalAction(GLOBAL_ACTION_RECENTS) },
            height = with(LocalDensity.current) { thicknessPx.toDp() },
            vertical = vertical,
        )
    }

    @Composable
    private fun PanelContent() {
        val list by NotificationStore.list.collectAsState()
        val access by NotificationStore.connected.collectAsState()
        val use24Hour = TesseraTheme.settings.use24Hour(LocalContext.current)
        // The switches and the time are read each time it opens; the switches again after each tap.
        val slots = TesseraTheme.settings.quickActionSlots
        var toggles by remember(slots) { mutableStateOf(quickActions.read(slots)) }
        var openedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            toggles = quickActions.read(slots)
            openedAt = System.currentTimeMillis()
        }
        val rows = remember(list, openedAt, use24Hour) { notificationItems.rows(list, openedAt, use24Hour) }
        // Wi-Fi and mobile data show the real signal, filling up as it changes.
        val status by monitor.status.collectAsState()
        val shownToggles = remember(toggles, status.wifiLevel, status.cellLevel) {
            toggles.map { toggle ->
                when (toggle.id) {
                    "wifi" -> if (toggle.active) toggle.copy(signal = Signal(SignalKind.Wifi, status.wifiLevel ?: 0)) else toggle
                    "mobile_data" -> status.cellLevel?.let { toggle.copy(signal = Signal(SignalKind.Cellular, it)) } ?: toggle
                    else -> toggle
                }
            }
        }

        val wide = landscape()
        NotificationPanel(
            state = panelState,
            togglesPerRow = if (wide) 8 else 4,
            notificationColumns = if (wide) 2 else 1,
            handleHeight = if (wide) 16.dp else 28.dp,
            toggles = shownToggles,
            notifications = rows,
            onToggleClick = { toggle ->
                if (quickActions.click(toggle.id)) panelState.close()
                scope.launch {
                    delay(TOGGLE_SETTLE_MS)
                    toggles = quickActions.read(slots)
                }
            },
            onNotificationClick = { item ->
                list.firstOrNull { it.key == item.key }?.let { NotificationStore.open(this, it) }
                panelState.close()
            },
            onDismiss = { items -> NotificationStore.dismiss(items.map { it.key }) },
            onClearAll = {
                if (access) {
                    NotificationStore.clearAll()
                } else {
                    Toast.makeText(this, tr(R.string.allow_notifications), Toast.LENGTH_SHORT).show()
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    panelState.close()
                }
            },
            onAllSettings = {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                panelState.close()
            },
        )
    }

    // A short click, as Lumias gave for their keys.
    private fun tap() {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    }

    // The display's real size in its current rotation. (A service's own window metrics can keep
    // reporting the old rotation, which would hide a navigation bar that moved to the side.)
    private fun screenSize(): Rect {
        val display = getSystemService(android.hardware.display.DisplayManager::class.java)
            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val size = android.graphics.Point()
        @Suppress("DEPRECATION")
        display?.getRealSize(size)
        if (size.x > 0 && size.y > 0) return Rect(0, 0, size.x, size.y)
        val metrics = resources.displayMetrics
        return Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    private fun statusBarHeight(): Int = runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        } else {
            dimen("status_bar_height")
        }
    }.getOrDefault(0).coerceAtLeast(dp(MIN_STATUS_BAR_DP))

    // Gesture navigation leaves only a thin strip, so there the bar is at least 40dp and covers the
    // bottom of apps a little; with three-button navigation it fits exactly.
    // How thick Android's bar is on [side] (its width at a side, its height at the bottom).
    private fun navThickness(side: NavSide): Int = if (side == NavSide.Bottom) navBarHeight() else runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            val insets = windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
            if (side == NavSide.Right) insets.right else insets.left
        } else {
            dimen("navigation_bar_width")
        }
    }.getOrDefault(0).coerceAtLeast(dp(MIN_NAV_BAR_DP))

    private fun navBarHeight(): Int = runCatching {
        if (Build.VERSION.SDK_INT >= 30) {
            windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        } else {
            dimen("navigation_bar_height")
        }
    }.getOrDefault(0).coerceAtLeast(dp(MIN_NAV_BAR_DP))

    private fun dimen(name: String): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /** One overlay window with Compose content, drawn over everything else. */
    private inner class Overlay(
        heightPx: Int,
        gravity: Int,
        y: Int = 0,
        x: Int = 0,
        widthPx: Int = MATCH,
        content: @Composable (Int) -> Unit,
    ) {
        private val owner = OverlayOwner()
        private val view: View = ComposeView(this@NavBarService).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { TesseraTheme { content(heightPx) } }
        }

        init {
            val params = WindowManager.LayoutParams(
                widthPx,
                heightPx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                this.gravity = gravity
                this.y = y
                this.x = x
            }
            windowManager.addView(view, params)
            owner.resume()
        }

        fun remove() {
            runCatching { windowManager.removeView(view) }
            owner.destroy()
        }
    }

    private enum class NavSide { Bottom, Left, Right }

    companion object {
        private const val MATCH = WindowManager.LayoutParams.MATCH_PARENT
        private const val MIN_STATUS_BAR_DP = 24
        private const val MIN_NAV_BAR_DP = 40
        // Switches like Bluetooth take a moment to report their new state.
        private const val TOGGLE_SETTLE_MS = 400L
        private const val UNLOCK_GRACE_MS = 1500L
        private const val ALARM_REOPEN_DELAY_MS = 700L
        private const val VOLUME_BAR_MS = 3000L
        private const val ART_PX = 144
        private const val ROTATION_SETTLE_MS = 700L
        private const val SHADE_CLOSE_TRIES = 30
        private const val SHADE_CLOSE_INTERVAL_MS = 100L
        private const val SHADE_BACK_INTERVAL_MS = 500L
        private val _running = MutableStateFlow(false)

        /** True while Tessera's system bars are on. */
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}

// Compose needs a lifecycle and saved state to live in a window that isn't an activity's.
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    init {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

private const val SYSTEM_UI = "com.android.systemui"
