package tessera.camera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraOption
import tessera.controls.TesseraPage
import tessera.controls.TesseraPickerField
import tessera.controls.TesseraToggleSwitch
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme

private enum class Picking { Aspect, Grid, Video }

/** Lumia Camera's settings: framing, video quality and how to shoot. Follows the theme. */
@Composable
fun CameraSettingsPage(
    values: CameraPrefs.Values,
    videoQualities: List<VideoQuality>,
    onChange: (CameraPrefs.Values) -> Unit,
    onClose: () -> Unit,
) {
    var picking by remember { mutableStateOf<Picking?>(null) }
    BackHandler { if (picking != null) picking = null else onClose() }
    TesseraTheme {
        when (picking) {
            Picking.Aspect -> TesseraListPickerPage(
                APP_TITLE, "photo aspect ratio",
                AspectRatio.entries.map { TesseraOption(it.label, it) }, values.aspect,
            ) { onChange(values.copy(aspect = it)); picking = null }
            Picking.Grid -> TesseraListPickerPage(
                APP_TITLE, "framing grid",
                GridLines.entries.map { TesseraOption(it.label, it) }, values.grid,
            ) { onChange(values.copy(grid = it)); picking = null }
            Picking.Video -> TesseraListPickerPage(
                APP_TITLE, "video quality",
                videoQualities.map { TesseraOption(it.label, it) }, values.video,
            ) { onChange(values.copy(video = it)); picking = null }
            null -> TesseraPage(appTitle = APP_TITLE, title = "settings") {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Label("photo aspect ratio")
                    TesseraPickerField(values.aspect.label, { picking = Picking.Aspect })
                    Label("framing grid")
                    TesseraPickerField(values.grid.label, { picking = Picking.Grid })
                    Label("video quality")
                    TesseraPickerField(values.video.label, { picking = Picking.Video })
                    Switch("pro controls", values.proControls) { onChange(values.copy(proControls = it)) }
                    Switch("capture on screen tap", values.tapToShoot) { onChange(values.copy(tapToShoot = it)) }
                    Switch("volume keys take photos", values.volumeKeys) { onChange(values.copy(volumeKeys = it)) }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 16.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

/** A Windows Phone setting: label above, "on"/"off" and the switch below. */
@Composable
private fun Switch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Label(label)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (checked) "on" else "off",
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = TesseraTheme.colors.textPrimary,
        )
        TesseraToggleSwitch(checked = checked, onCheckedChange = onChange)
    }
}
