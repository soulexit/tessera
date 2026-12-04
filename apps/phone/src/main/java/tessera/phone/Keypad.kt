package tessera.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

private val keys = listOf(
    listOf('1' to "", '2' to "ABC", '3' to "DEF"),
    listOf('4' to "GHI", '5' to "JKL", '6' to "MNO"),
    listOf('7' to "PQRS", '8' to "TUV", '9' to "WXYZ"),
    listOf('*' to "", '0' to "+", '#' to ""),
)

/** Windows Phone's keypad: flat grey keys, a big digit with its letters beside it. Hold 0 for +. */
@Composable
fun Keypad(onKey: (Char) -> Unit, modifier: Modifier = Modifier) {
    val colors = TesseraTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (digit, letters) ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .background(colors.chrome)
                            .combinedClickable(
                                onClick = { onKey(digit) },
                                onLongClick = { onKey(if (digit == '0') '+' else digit) },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(digit.toString(), fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 34.sp, color = colors.textPrimary)
                        Text(letters, fontFamily = TesseraFontFamily, fontSize = 13.sp, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}
