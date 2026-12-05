package tessera.controls

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private val WHEEL_ITEM_HEIGHT = 84.dp
private const val WHEEL_VISIBLE_ITEMS = 5

/**
 * A Windows Phone scroll wheel: a column of square cells that snaps so one sits in the middle.
 * [onSelected] reports the centred index as it changes. Draw each cell with [cell], usually
 * [TesseraWheelCell]. Put several side by side (each with `Modifier.weight(1f)`) for a picker.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TesseraScrollWheel(
    count: Int,
    initialIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cell: @Composable (index: Int, selected: Boolean) -> Unit,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val currentOnSelected by rememberUpdatedState(onSelected)
    val centerIndex by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: initialIndex
        }
    }

    LaunchedEffect(centerIndex) { currentOnSelected(centerIndex) }

    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(vertical = WHEEL_ITEM_HEIGHT * (WHEEL_VISIBLE_ITEMS / 2)),
        modifier = modifier.height(WHEEL_ITEM_HEIGHT * WHEEL_VISIBLE_ITEMS),
    ) {
        items(count) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WHEEL_ITEM_HEIGHT)
                    .padding(vertical = 3.dp),
            ) {
                cell(index, index == centerIndex)
            }
        }
    }
}

/** A wheel cell: big [primary] text top-left, optional small [secondary] text bottom-left; accent when selected. */
@Composable
fun TesseraWheelCell(primary: String, secondary: String?, selected: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (selected) TesseraTheme.colors.accent else TesseraTheme.colors.control)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = primary,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 28.sp,
            color = if (selected) TesseraTheme.colors.textOnAccent else TesseraTheme.colors.textSecondary,
            modifier = Modifier.align(Alignment.TopStart),
        )
        if (secondary != null) {
            Text(
                text = secondary,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                color = if (selected) TesseraTheme.colors.textOnAccent else TesseraTheme.colors.textSecondary,
                maxLines = 1,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

/** Full-screen date picker: day, month and year wheels, with done and cancel in the app bar. */
@Composable
fun TesseraDatePickerPage(
    appTitle: String,
    initial: LocalDate,
    onDone: (LocalDate) -> Unit,
    onCancel: () -> Unit,
    title: String = stringResource(R.string.tessera_choose_date),
) {
    val years = remember { (minOf(initial.year, LocalDate.now().year) - 1..LocalDate.now().year + 10).toList() }
    var year by remember { mutableStateOf(initial.year) }
    var month by remember { mutableStateOf(initial.monthValue) }
    var day by remember { mutableStateOf(initial.dayOfMonth) }
    val daysInMonth = YearMonth.of(year, month).lengthOfMonth()
    val safeDay = day.coerceAtMost(daysInMonth)

    TesseraPage(
        appTitle = appTitle,
        title = title,
        appBar = {
            TesseraAppBarButton(TesseraIcons.Check, stringResource(R.string.tessera_done)) { onDone(LocalDate.of(year, month, safeDay)) }
            TesseraAppBarButton(TesseraIcons.Close, stringResource(R.string.tessera_cancel)) { onCancel() }
        },
    ) {
        WheelRow {
            // Re-created when the month length changes so the selection stays valid.
            key(daysInMonth) {
                TesseraScrollWheel(
                    count = daysInMonth,
                    initialIndex = safeDay - 1,
                    onSelected = { day = it + 1 },
                    modifier = Modifier.weight(1f),
                ) { index, selected ->
                    val weekday = LocalDate.of(year, month, index + 1).dayOfWeek
                        .getDisplayName(TextStyle.SHORT, Locale.getDefault()).lowercase()
                    TesseraWheelCell((index + 1).toString(), weekday, selected)
                }
            }
            TesseraScrollWheel(
                count = 12,
                initialIndex = month - 1,
                onSelected = { month = it + 1 },
                modifier = Modifier.weight(1f),
            ) { index, selected ->
                val name = Month.of(index + 1).getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()
                TesseraWheelCell("%02d".format(index + 1), name, selected)
            }
            TesseraScrollWheel(
                count = years.size,
                initialIndex = years.indexOf(initial.year).coerceAtLeast(0),
                onSelected = { year = years[it] },
                modifier = Modifier.weight(1f),
            ) { index, selected ->
                TesseraWheelCell(years[index].toString(), null, selected)
            }
        }
    }
}

/** Full-screen time picker: hour and minute wheels (plus am/pm unless [use24Hour]). */
@Composable
fun TesseraTimePickerPage(
    appTitle: String,
    initial: LocalTime,
    use24Hour: Boolean,
    onDone: (LocalTime) -> Unit,
    onCancel: () -> Unit,
    title: String = stringResource(R.string.tessera_choose_time),
) {
    var hour by remember { mutableStateOf(initial.hour) }
    var minute by remember { mutableStateOf(initial.minute) }

    TesseraPage(
        appTitle = appTitle,
        title = title,
        appBar = {
            TesseraAppBarButton(TesseraIcons.Check, stringResource(R.string.tessera_done)) { onDone(LocalTime.of(hour, minute)) }
            TesseraAppBarButton(TesseraIcons.Close, stringResource(R.string.tessera_cancel)) { onCancel() }
        },
    ) {
        WheelRow {
            if (use24Hour) {
                TesseraScrollWheel(
                    count = 24,
                    initialIndex = initial.hour,
                    onSelected = { hour = it },
                    modifier = Modifier.weight(1f),
                ) { index, selected -> TesseraWheelCell("%02d".format(index), null, selected) }
            } else {
                // Index 0..11 maps to 12, 1, 2 ... 11.
                TesseraScrollWheel(
                    count = 12,
                    initialIndex = initial.hour % 12,
                    onSelected = { hour = (if (hour >= 12) 12 else 0) + it },
                    modifier = Modifier.weight(1f),
                ) { index, selected -> TesseraWheelCell(if (index == 0) "12" else index.toString(), null, selected) }
            }
            TesseraScrollWheel(
                count = 60,
                initialIndex = initial.minute,
                onSelected = { minute = it },
                modifier = Modifier.weight(1f),
            ) { index, selected -> TesseraWheelCell("%02d".format(index), null, selected) }
            if (!use24Hour) {
                TesseraScrollWheel(
                    count = 2,
                    initialIndex = if (initial.hour >= 12) 1 else 0,
                    onSelected = { hour = hour % 12 + if (it == 1) 12 else 0 },
                    modifier = Modifier.weight(1f),
                ) { index, selected -> TesseraWheelCell(stringResource(if (index == 0) R.string.tessera_am else R.string.tessera_pm), null, selected) }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.WheelRow(
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
