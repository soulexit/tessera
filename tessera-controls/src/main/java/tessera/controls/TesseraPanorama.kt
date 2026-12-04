// The pager is still experimental in this Compose version.
@file:OptIn(ExperimentalFoundationApi::class)

package tessera.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

/** At most, how far the big title moves for each section the content moves: slower, for depth. */
private const val TITLE_RATE = 0.4f

/** How much of the screen one section takes; the rest shows the next section peeking in. */
private const val SECTION_WIDTH = 0.86f

/**
 * A Windows Phone panorama: one wide page with a huge [title] that slides slower than the
 * content, and [sections] side by side, each with its own heading, the next one peeking in from
 * the right. It wraps around like a pivot, and the title glides back as the last section gives way
 * to the first. [section] draws section `index` below its heading. Shares [TesseraPivotState]
 * with the pivot (use [rememberTesseraPivotState]).
 */
@Composable
fun TesseraPanorama(
    title: String,
    sections: List<String>,
    modifier: Modifier = Modifier,
    state: TesseraPivotState = rememberTesseraPivotState(sections.size),
    appBar: (@Composable RowScope.() -> Unit)? = null,
    section: @Composable ColumnScope.(index: Int) -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TesseraTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val sectionWidth = maxWidth * SECTION_WIDTH
            val sectionPx = with(LocalDensity.current) { sectionWidth.toPx() }
            val count = sections.size
            // A short title moves less, so it never slides out of view; a long one up to TITLE_RATE.
            var titleWidth by remember { mutableIntStateOf(0) }
            val titleStep = if (count > 1) {
                ((titleWidth - sectionPx * 0.6f) / (count - 1)).coerceIn(sectionPx * 0.08f, sectionPx * TITLE_RATE)
            } else {
                0f
            }

            // The title, read late: it moves every frame while swiping.
            Box(Modifier.fillMaxWidth().clipToBounds()) {
                Text(
                    text = title,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 72.sp,
                    lineHeight = 80.sp,
                    color = TesseraTheme.colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .padding(start = 10.dp)
                        .onSizeChanged { titleWidth = it.width }
                        .graphicsLayer {
                            val position = state.pager.currentPage + state.pager.currentPageOffsetFraction
                            val inLap = position - floor(position / count) * count
                            // Along the sections the title trails behind; past the last one it
                            // glides back to the start as the first section comes round again.
                            val steps = if (inLap <= count - 1) inLap else (count - 1) * (count - inLap)
                            translationX = -steps * titleStep
                        },
                )
            }

            HorizontalPager(
                state = state.pager,
                pageSize = PageSize.Fixed(sectionWidth),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 92.dp),
                // Sections start at the top, as on Windows Phone.
                verticalAlignment = Alignment.Top,
            ) { pagerPage ->
                val index = pagerPage % count
                Column(Modifier.fillMaxSize()) {
                    Text(
                        text = sections[index],
                        fontFamily = TesseraFontFamily,
                        fontWeight = FontWeight.Light,
                        fontSize = 36.sp,
                        lineHeight = 42.sp,
                        color = TesseraTheme.colors.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                    )
                    section(index)
                }
            }
        }
        if (appBar != null) TesseraAppBar(appBar)
    }
}
