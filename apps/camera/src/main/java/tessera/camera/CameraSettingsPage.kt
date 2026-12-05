package tessera.camera

import androidx.compose.ui.res.stringResource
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
                stringResource(R.string.app_title), stringResource(R.string.photo_aspect_ratio),
                AspectRatio.entries.map { TesseraOption(it.label, it) }, values.aspect,
            ) { onChange(values.copy(aspect = it)); picking = null }
            Picking.Grid -> TesseraListPickerPage(
                stringResource(R.string.app_title), stringResource(R.string.framing_grid),
                GridLines.entries.map { TesseraOption(stringResource(it.label), it) }, values.grid,
            ) { onChange(values.copy(grid = it)); picking = null }
            Picking.Video -> TesseraListPickerPage(
                stringResource(R.string.app_title), stringResource(R.string.video_quality),
                videoQualities.map { TesseraOption(it.label, it) }, values.video,
            ) { onChange(values.copy(video = it)); picking = null }
            null -> TesseraPage(appTitle = stringResource(R.string.app_title), title = stringResource(R.string.settings)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Label(stringResource(R.string.photo_aspect_ratio))
                    TesseraPickerField(values.aspect.label, { picking = Picking.Aspect })
                    Label(stringResource(R.string.framing_grid))
                    TesseraPickerField(stringResource(values.grid.label), { picking = Picking.Grid })
                    Label(stringResource(R.string.video_quality))
                    TesseraPickerField(values.video.label, { picking = Picking.Video })
                    Switch(stringResource(R.string.pro_controls), values.proControls) { onChange(values.copy(proControls = it)) }
                    Switch(stringResource(R.string.capture_on_tap), values.tapToShoot) { onChange(values.copy(tapToShoot = it)) }
                    Switch(stringResource(R.string.volume_keys), values.volumeKeys) { onChange(values.copy(volumeKeys = it)) }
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
            text = if (checked) stringResource(R.string.on) else stringResource(R.string.off),
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = TesseraTheme.colors.textPrimary,
        )
        TesseraToggleSwitch(checked = checked, onCheckedChange = onChange)
    }
}
