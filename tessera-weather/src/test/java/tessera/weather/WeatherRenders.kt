package tessera.weather

import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tessera.core.TesseraFontFamily
import tessera.core.TesseraTheme
import tessera.testing.TesseraRender

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class WeatherRenders {
    @get:Rule val tessera = TesseraRender()

    private val all = WeatherKind.entries.map { it to true } + listOf(WeatherKind.Clear to false, WeatherKind.PartlyCloudy to false)

    @OptIn(ExperimentalLayoutApi::class)
    @Test fun scenes() { tessera.render("weather-scenes") {
        FlowRow(Modifier.background(TesseraTheme.colors.background), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            all.forEach { (kind, day) ->
                Column {
                    WeatherScene(kind, day, Modifier.size(112.dp))
                    Text(kind.label(LocalContext.current, day), fontFamily = TesseraFontFamily, fontSize = 12.sp, color = TesseraTheme.colors.textSecondary)
                }
            }
        }
    }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Test fun scenesLight() { tessera.render("light-weather-scenes", darkTheme = false) {
        FlowRow(Modifier.background(TesseraTheme.colors.background)) {
            all.forEach { (kind, day) -> WeatherScene(kind, day, Modifier.size(112.dp)) }
        }
    }
    }

    @Test fun rain() { tessera.filmstrip("weather-rain", startMs = 2000, durationMs = 1200, frames = 6) {
        WeatherScene(WeatherKind.Rain, true, Modifier.size(160.dp).background(TesseraTheme.colors.background))
    }
    }

    @Test fun thunder() { tessera.filmstrip("weather-thunder", startMs = 2300, durationMs = 800, frames = 6) {
        WeatherScene(WeatherKind.Thunder, true, Modifier.size(160.dp).background(TesseraTheme.colors.background))
    }
    }

    @Test fun snow() { tessera.filmstrip("weather-snow", startMs = 0, durationMs = 3000, frames = 6) {
        WeatherScene(WeatherKind.Snow, true, Modifier.size(160.dp).background(TesseraTheme.colors.background))
    }
    }
}
