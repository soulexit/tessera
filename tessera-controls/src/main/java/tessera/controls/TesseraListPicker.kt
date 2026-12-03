package tessera.controls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

/** One choice in a [TesseraListPickerPage]: what the user reads, and the value it stands for. */
data class TesseraOption<T>(val label: String, val value: T)

/**
 * Windows Phone's full-screen list picker: large lowercase choices, the selected one in the
 * accent colour. Tapping a choice calls [onSelect] straight away (there's no done button).
 * Open it from a [TesseraPickerField] and handle back to close it.
 */
@Composable
fun <T> TesseraListPickerPage(
    appTitle: String,
    title: String,
    options: List<TesseraOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val accent = TesseraTheme.colors.accent
    TesseraPage(appTitle = appTitle, title = title) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            items(options) { option ->
                Text(
                    text = option.label,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 28.sp,
                    color = if (option.value == selected) accent else TesseraTheme.colors.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(option.value) }
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}
