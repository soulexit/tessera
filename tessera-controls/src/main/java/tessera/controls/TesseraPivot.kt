// The pager is still experimental in this Compose version.
@file:OptIn(ExperimentalFoundationApi::class)

package tessera.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

// Enough laps that nobody swipes to the end: the pivot appears to wrap around forever.
private const val PIVOT_LAPS = 1000

/** Which pivot page is showing; use [rememberTesseraPivotState]. */
@Stable
class TesseraPivotState internal constructor(
    val pageCount: Int,
    internal val pager: PagerState,
) {
    /** The current page, 0 until [pageCount]. */
    val currentPage: Int get() = pager.currentPage % pageCount

    /** Swipes forward to [page], wrapping around like Windows Phone. */
    suspend fun animateToPage(page: Int) {
        val steps = (page - currentPage + pageCount) % pageCount
        pager.animateScrollToPage(pager.currentPage + steps)
    }
}

@Composable
fun rememberTesseraPivotState(pageCount: Int, initialPage: Int = 0): TesseraPivotState {
    val pager = rememberPagerState(initialPage = PIVOT_LAPS / 2 * pageCount + initialPage) { PIVOT_LAPS * pageCount }
    return remember(pager, pageCount) { TesseraPivotState(pageCount, pager) }
}

/**
 * A Windows Phone pivot: small uppercase [appTitle], a row of large page [titles] with the
 * current one first and the rest trailing off-screen, and swipeable pages that wrap around.
 * [page] draws page `index`; tapping a title jumps to it. An optional [header] sits between the
 * app title and the page titles (e.g. a big clock), and an optional [appBar] stays put while swiping.
 */
@Composable
fun TesseraPivot(
    appTitle: String,
    titles: List<String>,
    modifier: Modifier = Modifier,
    state: TesseraPivotState = rememberTesseraPivotState(titles.size),
    appBar: (@Composable RowScope.() -> Unit)? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    page: @Composable (index: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TesseraTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Text(
            text = appTitle,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = TesseraTheme.colors.textPrimary,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp),
        )
        if (header != null) Column(Modifier.padding(horizontal = 16.dp), content = header)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState(), enabled = false)
                .padding(start = 12.dp, top = 4.dp, bottom = 8.dp),
        ) {
            for (offset in titles.indices) {
                val index = (state.currentPage + offset) % titles.size
                Text(
                    text = titles[index],
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 44.sp,
                    color = if (offset == 0) TesseraTheme.colors.textPrimary else TesseraTheme.colors.textTertiary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clickable { scope.launch { state.animateToPage(index) } }
                        .padding(horizontal = 4.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
        }
        HorizontalPager(
            state = state.pager,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            // Pages start at the top, as on Windows Phone (the pager centres them by default).
            verticalAlignment = Alignment.Top,
        ) { pagerPage ->
            page(pagerPage % state.pageCount)
        }
        if (appBar != null) TesseraAppBar(appBar)
    }
}
