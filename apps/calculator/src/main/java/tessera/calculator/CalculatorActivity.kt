package tessera.calculator

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

class CalculatorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                CalculatorScreen()
            }
        }
    }
}

/** One key on the pad: what it shows, what a screen reader says, and what it does. */
private class Key(
    val label: String,
    /** What a screen reader says; 0 says [label]. */
    @StringRes val spoken: Int,
    val kind: KeyKind,
    val icon: Int = 0,
    val press: (Calculator) -> Calculator,
)

private enum class KeyKind { Digit, Function, Equals }

private fun digitKey(d: Char) = Key(d.toString(), 0, KeyKind.Digit) { it.digit(d) }
private fun opKey(op: Op) = Key(op.symbol, op.spoken, KeyKind.Function) { it.op(op) }

private fun keys(decimalMark: Char) = listOf(
    listOf(
        Key("C", R.string.clear, KeyKind.Function) { it.clear() },
        Key("", R.string.backspace, KeyKind.Function, icon = TesseraIcons.Backspace) { it.backspace() },
        Key("%", R.string.percent, KeyKind.Function) { it.percent() },
        opKey(Op.Divide),
    ),
    listOf(digitKey('7'), digitKey('8'), digitKey('9'), opKey(Op.Multiply)),
    listOf(digitKey('4'), digitKey('5'), digitKey('6'), opKey(Op.Subtract)),
    listOf(digitKey('1'), digitKey('2'), digitKey('3'), opKey(Op.Add)),
    listOf(
        Key("±", R.string.change_sign, KeyKind.Function) { it.negate() },
        digitKey('0'),
        Key(decimalMark.toString(), R.string.decimal_point, KeyKind.Digit) { it.point() },
        Key("=", R.string.equals, KeyKind.Equals) { it.equals() },
    ),
)

/**
 * A Windows Phone style calculator: the sum on top, big light digits that shrink to fit, and a
 * pad of flat square keys with = in the accent colour. Beside the pad in landscape.
 */
@Composable
fun CalculatorScreen(initial: Calculator = Calculator()) {
    var calc by remember { mutableStateOf(initial) }
    val locale = currentLocale()
    val decimalMark = remember(locale) { java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator }
    val keys = remember(decimalMark) { keys(decimalMark) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(TesseraTheme.colors.background)
            .safeDrawingPadding()
            // Typing on a hardware keyboard works too.
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val next = typed(calc, event.utf16CodePoint.toChar(), event.nativeKeyEvent.keyCode, decimalMark)
                if (next != null) calc = next
                next != null
            },
    ) {
        val landscape = maxWidth > maxHeight
        if (landscape) {
            Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Display(calc, locale, Modifier.weight(1f).fillMaxHeight())
                Pad(keys, Modifier.weight(1f).fillMaxHeight()) { calc = it.press(calc) }
            }
        } else {
            // Square keys when there's room; flatter ones on short screens.
            val padHeight = minOf((maxWidth - 16.dp) * 5 / 4, maxHeight * 0.66f)
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                Display(calc, locale, Modifier.weight(1f).fillMaxWidth().padding(bottom = 8.dp))
                Pad(keys, Modifier.fillMaxWidth().height(padHeight)) { calc = it.press(calc) }
            }
        }
    }
}

@Composable
private fun currentLocale(): Locale {
    val locales = LocalConfiguration.current.locales
    return if (locales.isEmpty) Locale.getDefault() else locales[0]
}

/** A key from a hardware keyboard, or null when it isn't one of the calculator's. */
private fun typed(calc: Calculator, char: Char, keyCode: Int, decimalMark: Char): Calculator? = when {
    char in '0'..'9' -> calc.digit(char)
    char == '.' || char == ',' || char == decimalMark -> calc.point()
    char == '+' -> calc.op(Op.Add)
    char == '-' -> calc.op(Op.Subtract)
    char == '*' || char == 'x' -> calc.op(Op.Multiply)
    char == '/' -> calc.op(Op.Divide)
    char == '%' -> calc.percent()
    char == '=' || keyCode == AndroidKeyEvent.KEYCODE_ENTER || keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> calc.equals()
    keyCode == AndroidKeyEvent.KEYCODE_DEL -> calc.backspace()
    keyCode == AndroidKeyEvent.KEYCODE_ESCAPE || keyCode == AndroidKeyEvent.KEYCODE_FORWARD_DEL -> calc.clear()
    else -> null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Display(calc: Calculator, locale: Locale, modifier: Modifier) {
    val context = LocalContext.current
    val colors = TesseraTheme.colors
    val text = if (calc.error) stringResource(R.string.divide_by_zero) else calc.display(locale)
    Column(
        modifier = modifier
            .padding(horizontal = 8.dp)
            // Hold the number to copy it.
            .combinedClickable(onClick = {}, onLongClick = {
                if (!calc.error) {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("result", text))
                }
            }),
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.End,
    ) {
        // A long sum keeps its newest end in view; the start slides off the left.
        Box(Modifier.fillMaxWidth().clipToBounds(), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = Calculator.localizeSum(calc.history, locale),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 20.sp,
                color = colors.textSecondary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.wrapContentWidth(align = Alignment.End, unbounded = true),
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomEnd) {
            val size = fittedSize(text, maxWidth, if (calc.error) 32.sp else 80.sp)
            Text(
                text = text,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = size,
                lineHeight = size,
                color = colors.textPrimary,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.semantics { contentDescription = text },
            )
        }
    }
}

/** Big numbers shrink to fit the width: Selawik's light digits are about 0.56 em wide. */
@Composable
private fun fittedSize(text: String, width: Dp, largest: TextUnit): TextUnit = with(LocalDensity.current) {
    val fitted = (width / (text.length.coerceAtLeast(1) * 0.56f)).toSp()
    if (fitted < largest) fitted else largest
}

@Composable
private fun Pad(rows: List<List<Key>>, modifier: Modifier, onKey: (Key) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(GAP)) {
        rows.forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                row.forEach { key -> KeyButton(key) { onKey(key) } }
            }
        }
    }
}

@Composable
private fun RowScope.KeyButton(key: Key, onClick: () -> Unit) {
    val colors = TesseraTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Windows Phone's pressed key: filled with the accent, no ripple.
    val background = when {
        pressed || key.kind == KeyKind.Equals -> colors.accent
        key.kind == KeyKind.Digit -> colors.control
        else -> colors.chrome
    }
    val ink = if (pressed || key.kind == KeyKind.Equals) colors.textOnAccent else colors.textPrimary
    val spoken = if (key.spoken != 0) stringResource(key.spoken) else key.label
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(background)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        if (key.icon != 0) {
            Icon(painterResource(key.icon), contentDescription = null, tint = ink, modifier = Modifier.size(26.dp))
        } else {
            Text(
                text = key.label,
                fontFamily = TesseraFontFamily,
                fontWeight = if (key.kind == KeyKind.Digit) FontWeight.Light else FontWeight.Normal,
                fontSize = if (key.kind == KeyKind.Digit) 32.sp else 28.sp,
                color = ink,
            )
        }
    }
}

private val GAP = 4.dp
