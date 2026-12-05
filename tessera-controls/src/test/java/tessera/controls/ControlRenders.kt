package tessera.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithText
import java.time.LocalDate
import java.time.LocalTime
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.core.NotificationItem
import tessera.core.NotificationPanel
import tessera.core.QuickToggle
import tessera.core.rememberNotificationPanelState
import androidx.compose.runtime.LaunchedEffect
import tessera.core.TesseraFontFamily
import tessera.core.Signal
import tessera.core.SignalKind
import tessera.core.TesseraIcons
import tessera.core.BatteryStyle
import tessera.core.TesseraNavBar
import tessera.core.TesseraPinPad
import tessera.core.StatusBarCutout
import tessera.core.StatusBarState
import tessera.core.TesseraStatusBar
import tessera.testing.TesseraRender
import tessera.core.TesseraNowPlaying
import tessera.core.TesseraVolumeBar
import tessera.core.TesseraVolumeLevel
import tessera.core.TesseraTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth

// Run with ./gradlew render; images land in tessera-controls/build/tessera-renders/.
@OptIn(ExperimentalLayoutApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class ControlRenders {
    @get:Rule
    val tessera = TesseraRender()

    @Test
    fun pageWithAppBar() {
        // One lambda for both renders, so the app bar keeps its open/closed state between them.
        val page: @Composable () -> Unit = {
            TesseraPage(
                appTitle = "MAIL",
                title = "inbox",
                appBar = {
                    TesseraAppBarButton(TesseraIcons.Add, "new") {}
                    TesseraAppBarButton(TesseraIcons.Refresh, "sync") {}
                    TesseraAppBarButton(TesseraIcons.Search, "search") {}
                },
            ) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    listOf("Alex" to "Lunch tomorrow?", "Deniz" to "The photos from Saturday").forEach { (from, subject) ->
                        Text(from, fontFamily = TesseraFontFamily, fontSize = 24.sp, color = Color.White)
                        Text(subject, fontFamily = TesseraFontFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.6f))
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
        tessera.render("page-app-bar", content = page)
        tessera.compose.onNodeWithContentDescription("more").performClick()
        tessera.render("page-app-bar-labels", content = page)
    }

    @Test
    fun icons() {
        tessera.render("icons", width = 360.dp) {
            FlowRow(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TesseraIcons.all.forEach { (name, icon) ->
                    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(icon), contentDescription = name, tint = Color.White, modifier = Modifier.size(32.dp))
                        Text(name.lowercase(), fontFamily = TesseraFontFamily, fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
                    }
                }
            }
        }
    }

    @Test
    fun panorama() {
        // Swiping from the first section to the second: the title trails behind the content.
        tessera.filmstrip("panorama-swipe", durationMs = 300, frames = 5, trigger = { tessera.compose.onNodeWithText("Alex · all").performTouchInput { swipeLeft() } }) {
            TesseraPanorama(title = "people", sections = listOf("all", "favourites", "recent")) { section ->
                Column(Modifier.padding(horizontal = 16.dp)) {
                    listOf("Alex", "Deniz", "Can").forEach {
                        Text("$it · ${listOf("all", "favourites", "recent")[section]}", fontFamily = TesseraFontFamily, fontSize = 24.sp, color = Color.White)
                    }
                }
            }
        }
    }

    @Test
    fun pivot() {
        tessera.filmstrip(
            "pivot-swipe",
            durationMs = 300,
            frames = 7,
            trigger = { tessera.compose.onNodeWithText("unread").performClick() },
        ) {
            TesseraPivot(appTitle = "MAIL", titles = listOf("all", "unread", "flagged")) { page ->
                Column(Modifier.padding(horizontal = 16.dp)) {
                    listOf("Alex", "Deniz", "Can").forEach {
                        Text("$it · page $page", fontFamily = TesseraFontFamily, fontSize = 24.sp, color = Color.White)
                    }
                }
            }
        }
    }

    @Test
    fun pickers() {
        tessera.render("date-picker") {
            TesseraDatePickerPage(appTitle = "CALENDAR", initial = LocalDate.of(2026, 12, 3), onDone = {}, onCancel = {})
        }
        tessera.render("time-picker-24h") {
            TesseraTimePickerPage(appTitle = "CALENDAR", initial = LocalTime.of(9, 30), use24Hour = true, onDone = {}, onCancel = {})
        }
        tessera.render("time-picker-12h") {
            TesseraTimePickerPage(appTitle = "CALENDAR", initial = LocalTime.of(21, 30), use24Hour = false, onDone = {}, onCancel = {})
        }
        tessera.render("list-picker") {
            TesseraListPickerPage(
                appTitle = "CALENDAR",
                title = "reminder",
                options = listOf(
                    TesseraOption("none", 0), TesseraOption("5 minutes", 5),
                    TesseraOption("15 minutes", 15), TesseraOption("1 hour", 60),
                ),
                selected = 15,
                onSelect = {},
            )
        }
    }

    @Test
    fun messageBox() {
        tessera.render("message-box") {
            Box(Modifier.fillMaxSize()) {
                TesseraPage(appTitle = "CALENDAR", title = "team standup") {}
                TesseraMessageBox(
                    title = "delete appointment?",
                    message = "\"Team standup\" will be deleted.",
                    confirmLabel = "delete",
                    onConfirm = {},
                    onCancel = {},
                )
            }
        }
    }

    @Test
    fun lightTheme() {
        tessera.render("light-page-app-bar", darkTheme = false) {
            TesseraPage(
                appTitle = "MAIL",
                title = "inbox",
                appBar = {
                    TesseraAppBarButton(TesseraIcons.Add, "new") {}
                    TesseraAppBarButton(TesseraIcons.Search, "search") {}
                },
            ) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    TesseraTextField("", {})
                    Spacer(Modifier.height(12.dp))
                    TesseraTextField("Lunch with Alex", {})
                    Spacer(Modifier.height(12.dp))
                    TesseraPickerField("1 hour", {})
                    Spacer(Modifier.height(16.dp))
                    TesseraToggleSwitch(checked = true, onCheckedChange = {})
                    Spacer(Modifier.height(12.dp))
                    TesseraToggleSwitch(checked = false, onCheckedChange = {})
                }
            }
        }
        tessera.render("light-letter-picker", darkTheme = false) {
            TesseraLetterPicker(activeLetters = setOf("#", "A", "C", "M"), onLetterSelected = {}, onDismiss = {})
        }
        tessera.render("light-date-picker", darkTheme = false) {
            TesseraDatePickerPage(appTitle = "CALENDAR", initial = LocalDate.of(2026, 12, 3), onDone = {}, onCancel = {})
        }
        tessera.render("light-message-box", darkTheme = false) {
            Box(Modifier.fillMaxSize()) {
                TesseraPivot(appTitle = "CALENDAR", titles = listOf("today", "calendar", "settings")) {}
                TesseraMessageBox(
                    title = "delete appointment?",
                    message = "\"Team standup\" will be deleted.",
                    confirmLabel = "delete",
                    onConfirm = {},
                    onCancel = {},
                )
            }
        }
    }

    @Test
    fun notificationPanelPull() {
        // The panel following a finger: dragged a third of the way, let go, and settling open.
        val state = mutableListOf<tessera.core.NotificationPanelState>()
        tessera.filmstrip(
            "notification-panel-pull",
            durationMs = 360,
            frames = 7,
            trigger = { state.single().dragBy(800f); state.single().settle(0f) },
        ) {
            val s = rememberNotificationPanelState()
            if (state.isEmpty()) state += s
            NotificationPanel(
                state = s,
                toggles = listOf(QuickToggle("Wi-Fi", true, TesseraIcons.Browser), QuickToggle("mid", true, TesseraIcons.Brightness)),
                notifications = listOf(NotificationItem("CALENDAR", "Team standup", "Starting in 30 minutes", "28m ago", TesseraIcons.Calendar)),
                onToggleClick = {},
            )
        }
    }

    @Test
    fun pinPad() {
        tessera.render("pin-pad") {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                TesseraPinPad(title = "enter PIN", message = "wrong PIN", onSubmit = {}, modifier = Modifier.padding(bottom = 24.dp))
            }
        }
    }

    @Test
    fun statusBar() {
        tessera.render("status-bar", width = 360.dp) {
            Column {
                TesseraStatusBar(StatusBarState(time = "23:41", batteryPercent = 72, cellLevel = 3, wifiLevel = 4))
                Spacer(Modifier.height(8.dp))
                TesseraStatusBar(StatusBarState(time = "9:05", batteryPercent = 9, charging = true, wifiLevel = 1), battery = BatteryStyle.Both)
                Spacer(Modifier.height(8.dp))
                TesseraStatusBar(StatusBarState(time = "12:00", batteryPercent = 8))
            }
        }
    }

    @Test
    fun lightBars() {
        // The light theme: black on the app bar's grey.
        tessera.render("light-bars", width = 360.dp, darkTheme = false) {
            Column {
                TesseraStatusBar(StatusBarState(time = "23:41", batteryPercent = 72, cellLevel = 3, wifiLevel = 4))
                Spacer(Modifier.height(8.dp))
                TesseraStatusBar(StatusBarState(time = "9:05", batteryPercent = 9, charging = true, wifiLevel = 1), battery = BatteryStyle.Both)
                Spacer(Modifier.height(8.dp))
                TesseraStatusBar(StatusBarState(time = "12:00", batteryPercent = 8, cellLevel = 2), battery = BatteryStyle.Percent)
                Spacer(Modifier.height(8.dp))
                TesseraNavBar()
            }
        }
    }

    @Test
    fun statusBarCutouts() {
        // A camera hole at the left (Huawei) and in the middle (Samsung), drawn grey to show where it is.
        val icons = List(8) { ImageBitmap(14, 14).also { b -> androidx.compose.ui.graphics.Canvas(b).drawRect(0f, 0f, 14f, 14f, androidx.compose.ui.graphics.Paint().apply { color = Color.White }) } }
        val state = StatusBarState(time = "10:53", batteryPercent = 60, cellLevel = 4, wifiLevel = 3, notificationIcons = icons)
        tessera.render("status-bar-cutouts", width = 360.dp) {
            Column {
                Box {
                    TesseraStatusBar(state, height = 43.dp, cutouts = listOf(StatusBarCutout(0.dp, 96.dp)))
                    Box(Modifier.offset(x = 30.dp, y = 8.dp).size(27.dp).background(Color.Gray))
                }
                Spacer(Modifier.height(8.dp))
                Box {
                    TesseraStatusBar(state, height = 30.dp, cutouts = listOf(StatusBarCutout(168.dp, 192.dp)))
                    Box(Modifier.offset(x = 170.dp, y = 5.dp).size(20.dp).background(Color.Gray))
                }
            }
        }
    }

    @Test
    fun notificationPanelLandscape() {
        // Wide panel: apps take turns across two columns, each app's notifications kept together.
        tessera.render("notification-panel-landscape", width = 800.dp) {
            val state = rememberNotificationPanelState()
            LaunchedEffect(Unit) { state.open() }
            NotificationPanel(
                state = state,
                toggles = listOf(QuickToggle("Wi-Fi", true, TesseraIcons.Browser), QuickToggle("mid", true, TesseraIcons.Brightness)),
                notifications = listOf(
                    NotificationItem("MESSAGING", "Alex", "Lunch tomorrow?", "2m ago", TesseraIcons.Messaging, key = "m1"),
                    NotificationItem("CALENDAR", "Team standup", "In 30 minutes", "5m ago", TesseraIcons.Calendar, key = "c1"),
                    NotificationItem("MESSAGING", "Deniz", "On my way", "8m ago", TesseraIcons.Messaging, key = "m2"),
                    NotificationItem("EMAIL", "Weekly report", "Please review", "20m ago", TesseraIcons.Email, key = "e1"),
                    NotificationItem("CALENDAR", "Dentist", "Tomorrow 10:00", "1h ago", TesseraIcons.Calendar, key = "c2"),
                ),
                onToggleClick = {},
                togglesPerRow = 8,
                notificationColumns = 2,
                handleHeight = 16.dp,
            )
        }
    }

    @Test
    fun navBar() {
        // One lambda for both renders, so the held-down state carries over.
        val bar: @Composable () -> Unit = { TesseraNavBar() }
        tessera.render("nav-bar", width = 360.dp, content = bar)
        // Held down on start: the pressed button lights up.
        tessera.compose.onNodeWithContentDescription("start").performTouchInput { down(center) }
        tessera.render("nav-bar-pressed", width = 360.dp, content = bar)
    }

    @Test
    @Config(qualifiers = "tr-w360dp-h800dp-xxhdpi")
    fun turkishNotificationPanel() {
        notificationPanelIn("tr-notification-panel", dark = true)
    }

    @Test
    fun notificationPanel() {
        notificationPanelIn("notification-panel", dark = true)
    }

    @Test
    fun lightNotificationPanel() {
        notificationPanelIn("light-notification-panel", dark = false)
    }

    private fun notificationPanelIn(name: String, dark: Boolean) {
        tessera.render(name, darkTheme = dark) {
            val state = rememberNotificationPanelState()
            LaunchedEffect(Unit) { state.open() }
            NotificationPanel(
                state = state,
                toggles = listOf(
                    QuickToggle("Wi-Fi", true, TesseraIcons.Browser, signal = Signal(SignalKind.Wifi, 2)),
                    QuickToggle("mobile data", false, TesseraIcons.Browser, signal = Signal(SignalKind.Cellular, 3)),
                    QuickToggle("Bluetooth", false, TesseraIcons.Share),
                    QuickToggle("Location", true, TesseraIcons.Pin),
                    QuickToggle("mid", true, TesseraIcons.Brightness, id = "Brightness"),
                ),
                notifications = panelNotifications,
                onToggleClick = {},
            )
        }
    }

    private val panelNotifications = listOf(
        NotificationItem("PHONE", "Ongoing call", "Deniz · 2:14", "now", TesseraIcons.Phone, key = "p1", clearable = false),
        NotificationItem("MESSAGING", "Alex", "Lunch tomorrow?", "2m ago", TesseraIcons.Messaging, key = "m1"),
        NotificationItem("MESSAGING", "Deniz", "On my way", "8m ago", TesseraIcons.Messaging, key = "m2"),
        NotificationItem("CALENDAR", "Team standup", "Starting in 30 minutes", "28m ago", TesseraIcons.Calendar, key = "c1"),
    )

    @Test
    fun notificationSwipe() {
        // A notification swiped to the right slides out and the rest close up.
        tessera.filmstrip(
            "notification-swipe",
            durationMs = 300,
            frames = 6,
            trigger = {
                tessera.compose.onNodeWithText("Alex").performTouchInput {
                    down(centerLeft + Offset(40f, 0f))
                    repeat(4) { moveBy(Offset(90f, 0f)) }
                    up()
                }
            },
        ) {
            val state = rememberNotificationPanelState()
            LaunchedEffect(Unit) { state.open() }
            NotificationPanel(state = state, toggles = emptyList(), notifications = panelNotifications, onToggleClick = {})
        }
    }

    @Test
    fun notificationGroupSwipe() {
        // The app's name swiped: all of its notifications go together.
        tessera.filmstrip(
            "notification-group-swipe",
            durationMs = 300,
            frames = 6,
            trigger = {
                tessera.compose.onNodeWithText("MESSAGING").performTouchInput {
                    down(centerLeft + Offset(40f, 0f))
                    repeat(4) { moveBy(Offset(90f, 0f)) }
                    up()
                }
            },
        ) {
            val state = rememberNotificationPanelState()
            LaunchedEffect(Unit) { state.open() }
            NotificationPanel(state = state, toggles = emptyList(), notifications = panelNotifications, onToggleClick = {})
        }
    }

    @Test
    fun letterPicker() {
        tessera.render("letter-picker") {
            TesseraLetterPicker(
                activeLetters = setOf("#", "A", "C", "D", "M", "S", "Z"),
                onLetterSelected = {},
                onDismiss = {},
            )
        }
    }

    @Test
    fun letterHeaders() {
        tessera.render("letter-headers", width = 360.dp) {
            Column {
                TesseraIconHeader(TesseraIcons.History, "recent", onClick = {})
                Text("Maps", fontFamily = TesseraFontFamily, fontSize = 24.sp, color = Color.White,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp))
                TesseraLetterHeader("A", onClick = {})
                Text("Alex", fontFamily = TesseraFontFamily, fontSize = 24.sp, color = Color.White,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp))
                TesseraLetterHeader("C", onClick = {})
                Text("Can", fontFamily = TesseraFontFamily, fontSize = 24.sp, color = Color.White,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp))
            }
        }
    }

    @Test
    fun fieldsAndSwitches() {
        tessera.render("fields-and-switches", width = 360.dp) {
            Column(Modifier.padding(16.dp)) {
                TesseraTextField("", {})
                Spacer(Modifier.height(12.dp))
                TesseraTextField("Lunch with Alex", {})
                Spacer(Modifier.height(12.dp))
                TesseraPickerField("1 hour", {})
                Spacer(Modifier.height(16.dp))
                TesseraToggleSwitch(checked = true, onCheckedChange = {})
                Spacer(Modifier.height(12.dp))
                TesseraToggleSwitch(checked = false, onCheckedChange = {})
            }
        }
    }

    @Composable
    private fun VolumeBarSample(startExpanded: Boolean, media: Boolean) {
        var expanded by remember { mutableStateOf(startExpanded) }
        Box(Modifier.fillMaxSize().background(TesseraTheme.colors.background)) {
            TesseraVolumeBar(
                levels = listOf(
                    TesseraVolumeLevel("media + apps", 9, 15, {}),
                    TesseraVolumeLevel("ringer + notifications", 5, 15, {}, vibrate = false),
                ),
                expanded = expanded,
                onExpand = { expanded = it },
                nowPlaying = if (media) TesseraNowPlaying("Northern Lights (Extended Mix)", "Aurora Ensemble", playing = true) else null,
            )
        }
    }

    @Test fun volumeBar() { tessera.render("volume-bar") { VolumeBarSample(startExpanded = false, media = false) } }

    @Test fun volumeBarExpanded() { tessera.render("volume-bar-expanded") { VolumeBarSample(startExpanded = true, media = true) } }

    @Test fun volumeBarLight() { tessera.render("light-volume-bar-expanded", darkTheme = false) { VolumeBarSample(startExpanded = true, media = true) } }

    @Test fun volumeBarNarrow() { tessera.render("volume-bar-narrow", width = 320.dp) { VolumeBarSample(startExpanded = true, media = true) } }

    @Test fun volumeBarExpanding() {
        tessera.filmstrip("volume-bar-expanding", durationMs = 200, frames = 5, trigger = {
            tessera.compose.onNodeWithContentDescription("more volumes").performClick()
        }) { VolumeBarSample(startExpanded = false, media = true) }
    }

    @Composable
    private fun SoundPickerSample() {
        var selected by remember { mutableStateOf("2") }
        TesseraSoundPickerPage(
            appTitle = "SETTINGS",
            title = "ringtone",
            sounds = listOf("none" to "", "Atomic Bell" to "1", "Beep Once" to "2", "Chime Time" to "3", "Over the Horizon" to "4")
                .map { TesseraOption(it.first, it.second) },
            selected = selected,
            onSelect = { selected = it },
            onSave = {},
            onCancel = {},
            previewUri = { null },
        )
    }

    @Test fun soundPicker() { tessera.render("sound-picker") { SoundPickerSample() } }

    @Test fun appBarMenu() {
        tessera.filmstrip("app-bar-menu", durationMs = 300, frames = 4, trigger = {
            tessera.compose.onNodeWithContentDescription("more").performClick()
        }) {
            TesseraPage(
                appTitle = "FILES",
                title = "download",
                appBar = {
                    TesseraAppBarButton(TesseraIcons.Share, "share") {}
                    TesseraAppBarButton(TesseraIcons.Delete, "delete") {}
                },
                appBarMenu = listOf(TesseraMenuItem("select all") {}, TesseraMenuItem("select none", enabled = false) {}),
            ) { Box(Modifier.weight(1f)) }
        }
    }
}
