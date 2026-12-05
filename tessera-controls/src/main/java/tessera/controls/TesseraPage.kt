package tessera.controls

import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

/**
 * A full-screen page: small uppercase app title, large lowercase page title, your content,
 * and an optional app bar at the bottom, with [appBarMenu] items under its buttons when expanded.
 */
@Composable
fun TesseraPage(
    appTitle: String,
    title: String,
    titleMaxLines: Int = 1,
    appBar: (@Composable RowScope.() -> Unit)? = null,
    appBarMenu: List<TesseraMenuItem> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TesseraTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Text(
            text = appTitle,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = TesseraTheme.colors.textPrimary,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp),
        )
        Text(
            text = title,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 40.sp,
            lineHeight = 44.sp,
            color = TesseraTheme.colors.textPrimary,
            maxLines = titleMaxLines,
            modifier = Modifier.padding(start = 14.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        )
        content()
        if (appBar != null || appBarMenu.isNotEmpty()) TesseraAppBar(appBar ?: {}, appBarMenu)
    }
}

private val LocalAppBarExpanded = compositionLocalOf { false }
private val LocalAppBarCollapse = compositionLocalOf { {} }

/**
 * Bottom app bar: icon buttons; the ••• button reveals their labels and the [menu] items (lowercase
 * text actions, as Windows Phone's app bar menu). Put [TesseraAppBarButton]s in it.
 */
@Composable
fun TesseraAppBar(buttons: @Composable RowScope.() -> Unit, menu: List<TesseraMenuItem> = emptyList()) {
    var expanded by remember { mutableStateOf(false) }
    BackHandler(enabled = expanded) { expanded = false }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(TesseraTheme.colors.chrome)
            .animateContentSize(tween(150)),
    ) {
        CompositionLocalProvider(
            LocalAppBarExpanded provides expanded,
            LocalAppBarCollapse provides { expanded = false },
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 7.dp, bottom = if (expanded) 10.dp else 7.dp)
                        // Room for the dots when the bar has no buttons.
                        .heightIn(min = 34.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                    content = buttons,
                )
                if (expanded) {
                    menu.forEach { item ->
                        Text(
                            text = item.label,
                            fontFamily = TesseraFontFamily,
                            fontSize = 20.sp,
                            color = if (item.enabled) TesseraTheme.colors.textPrimary else TesseraTheme.colors.textTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = item.enabled) { expanded = false; item.onClick() }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    if (menu.isNotEmpty()) Spacer(Modifier.height(8.dp))
                }
            }
        }
        val moreLabel = stringResource(R.string.tessera_more)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clickable(onClickLabel = if (expanded) stringResource(R.string.tessera_hide_labels) else stringResource(R.string.tessera_show_labels)) { expanded = !expanded }
                .semantics { contentDescription = moreLabel }
                .padding(start = 24.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        // The "more" dots. tessera-check: allow rounded-corners
                        .background(TesseraTheme.colors.textPrimary, CircleShape),
                )
            }
        }
    }
}

/** A round icon button for [TesseraAppBar]. [label] shows only while the bar is expanded. */
@Composable
fun TesseraAppBarButton(icon: Int, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val showLabel = LocalAppBarExpanded.current
    val collapse = LocalAppBarCollapse.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled) {
                collapse()
                onClick()
            },
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                // App bar buttons are Metro's one round thing. tessera-check: allow rounded-corners
                .border(2.dp, TesseraTheme.colors.textPrimary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = label,
                tint = TesseraTheme.colors.textPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showLabel) {
            Text(
                text = label,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                color = TesseraTheme.colors.textPrimary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
