package tessera.launcher

import androidx.compose.ui.res.stringResource
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import tessera.controls.TesseraContextMenu
import tessera.controls.TesseraIconHeader
import tessera.controls.TesseraMenuItem
import tessera.controls.TesseraLetterHeader
import tessera.controls.TesseraLetterPicker
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import kotlinx.coroutines.launch

private sealed class ListItem {
    data object RecentHeader : ListItem()
    data class Header(val letter: String) : ListItem()
    data class App(val info: AppInfo, val recent: Boolean = false) : ListItem()
}

/** How many recently opened apps the list starts with. */
const val RECENT_APP_COUNT = 3

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AppListScreen(
    apps: List<AppInfo>,
    /** White glyphs by package, shown on the accent instead of the app's icon. */
    glyphs: Map<String, AppGlyph> = TESSERA_GLYPHS.mapValues { AppGlyph.Res(it.value) },
    onAppClick: (AppInfo) -> Unit,
    recentApps: List<AppInfo> = emptyList(),
    onPinApp: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = TesseraTheme.colors
    var showLetterPicker by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val activeLetters = remember(apps) {
        apps.map { app ->
            val first = app.label.firstOrNull()?.uppercase() ?: "#"
            if (first[0].isLetter()) first else "#"
        }.toSet()
    }

    val items = buildList {
        // Recently opened apps first, under a history icon instead of a letter.
        if (recentApps.isNotEmpty()) {
            add(ListItem.RecentHeader)
            recentApps.take(RECENT_APP_COUNT).forEach { add(ListItem.App(it, recent = true)) }
        }
        var currentLetter = ""
        for (app in apps) {
            val first = app.label.firstOrNull()?.uppercase() ?: "#"
            val letter = if (first[0].isLetter()) first else "#"
            if (letter != currentLetter) {
                currentLetter = letter
                add(ListItem.Header(letter))
            }
            add(ListItem.App(app))
        }
    }

    val headerIndices = remember(items) {
        items.mapIndexedNotNull { index, item ->
            if (item is ListItem.Header) item.letter to index else null
        }.toMap()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = 16.dp,
                    bottom = 80.dp,
                ),
            ) {
                items(
                    count = items.size,
                    key = { index ->
                        when (val item = items[index]) {
                            is ListItem.RecentHeader -> "header_recent"
                            is ListItem.Header -> "header_${item.letter}"
                            // A recent app also appears under its letter, so it needs its own key.
                            is ListItem.App -> if (item.recent) "recent_${item.info.packageName}" else "app_${item.info.packageName}"
                        }
                    },
                ) { index ->
                    when (val item = items[index]) {
                        is ListItem.RecentHeader -> TesseraIconHeader(
                            icon = TesseraIcons.History,
                            description = stringResource(R.string.recent),
                            onClick = { showLetterPicker = true },
                        )
                        is ListItem.Header -> TesseraLetterHeader(
                            letter = item.letter,
                            onClick = { showLetterPicker = true },
                        )
                        is ListItem.App -> AppRow(item.info, glyphs[item.info.packageName], onAppClick, onPinApp)
                    }
                }
            }
        }

        if (showLetterPicker) {
            TesseraLetterPicker(
                activeLetters = activeLetters,
                onLetterSelected = { letter ->
                    showLetterPicker = false
                    val index = headerIndices[letter]
                    if (index != null) {
                        scope.launch { listState.animateScrollToItem(index) }
                    }
                },
                onDismiss = { showLetterPicker = false },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    app: AppInfo,
    glyph: AppGlyph?,
    onClick: (AppInfo) -> Unit,
    onLongClick: (AppInfo) -> Unit,
) {
    val colors = TesseraTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        if (menuExpanded) menuExpanded = false
                        else onClick(app)
                    },
                    onLongClick = { menuExpanded = !menuExpanded },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (glyph != null) {
                // A glyph on the accent colour, so it follows the accent like tiles do.
                Box(
                    modifier = Modifier.size(40.dp).background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    when (glyph) {
                        is AppGlyph.Res -> Icon(
                            painter = painterResource(glyph.id),
                            contentDescription = app.label,
                            tint = colors.textOnAccent,
                            modifier = Modifier.size(22.dp),
                        )
                        is AppGlyph.Mask -> Icon(
                            bitmap = glyph.image,
                            contentDescription = app.label,
                            tint = colors.textOnAccent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            } else {
                DrawableImage(
                    drawable = app.icon,
                    contentDescription = app.label,
                    modifier = Modifier.size(40.dp),
                )
            }
            Text(
                text = app.label,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 21.sp,
                color = colors.textPrimary,
            )
        }

        // Unrolls downwards under the app, as Windows Phone's long-press menu did.
        val context = androidx.compose.ui.platform.LocalContext.current
        val removable = remember(app.packageName) {
            runCatching {
                val flags = context.packageManager.getApplicationInfo(app.packageName, 0).flags
                flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 ||
                    flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
            }.getOrDefault(false)
        }
        TesseraContextMenu(
            visible = menuExpanded,
            items = listOfNotNull(
                TesseraMenuItem(stringResource(R.string.pin_to_start)) {
                    menuExpanded = false
                    onLongClick(app)
                },
                // Android asks the user to confirm; its own apps can't be removed, so they don't offer it.
                if (removable && app.packageName != context.packageName) TesseraMenuItem(stringResource(R.string.uninstall)) {
                    menuExpanded = false
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:${app.packageName}"))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                } else null,
            ),
        )
    }
}

@Composable
private fun DrawableImage(
    drawable: Drawable,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    // Converted once per icon, not on every redraw while scrolling.
    val bitmap = remember(drawable) { drawable.toBitmap(96, 96).asImageBitmap() }
    androidx.compose.foundation.Image(
        bitmap = bitmap,
        contentDescription = contentDescription,
        modifier = modifier,
    )
}
