package tessera.launcher

import androidx.compose.ui.res.stringResource
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tessera.controls.TesseraPage
import tessera.core.TesseraFontFamily
import tessera.core.TesseraPinPad
import tessera.core.TesseraTheme

/**
 * Sets, changes or removes the lock screen PIN. It lives in the launcher (which keeps the PIN) and
 * Tessera Settings opens it; only Tessera's own apps may (see the manifest). Changing or removing a
 * PIN asks for the current one first.
 */
class PinSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                PinSetup(action = intent.getStringExtra(EXTRA_ACTION), onDone = { message ->
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    finish()
                })
            }
        }
    }
}

/** Which step to open on: "set", "change" or "remove"; without it, a menu when a PIN is set. */
const val EXTRA_ACTION = "tessera.extra.PIN_ACTION"

private sealed interface Step {
    data object Menu : Step
    data class Current(val then: Step) : Step
    data object New : Step
    data class Confirm(val pin: String) : Step
    data object Remove : Step
}

@Composable
private fun PinSetup(action: String?, onDone: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember {
        val set = LockPin.isSet(context)
        mutableStateOf(
            when {
                !set -> Step.New
                action == "remove" -> Step.Current(then = Step.Remove)
                action == "change" -> Step.Current(then = Step.New)
                // "set" with a PIN already set: nothing to do but offer the menu.
                else -> Step.Menu
            },
        )
    }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    when (val current = step) {
        Step.Menu -> TesseraPage(appTitle = stringResource(R.string.settings_title), title = stringResource(R.string.pin)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                MenuItem(stringResource(R.string.change_pin)) { step = Step.Current(then = Step.New) }
                MenuItem(stringResource(R.string.remove_pin)) { step = Step.Current(then = Step.Remove) }
            }
        }
        // The pad is keyed by step, so its entry clears when the step changes.
        is Step.Current -> PadPage(stringResource(R.string.enter_current_pin), message, !busy, key = current) { pin ->
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.Default) { LockPin.check(context, pin) }
                busy = false
                when (result) {
                    LockPin.Result.Correct -> {
                        message = null
                        if (current.then == Step.Remove) {
                            withContext(Dispatchers.Default) { LockPin.clear(context) }
                            onDone(context.tr(R.string.pin_removed))
                        } else {
                            step = current.then
                        }
                    }
                    is LockPin.Result.Wrong -> message = context.tr(R.string.wrong_pin)
                    is LockPin.Result.Paused -> message = context.tr(R.string.too_many_tries)
                }
            }
        }
        Step.New -> PadPage(stringResource(R.string.enter_new_pin), message ?: stringResource(R.string.at_least_digits, LockPin.MIN_LENGTH), !busy, key = current) { pin ->
            message = null
            step = Step.Confirm(pin)
        }
        is Step.Confirm -> PadPage(stringResource(R.string.confirm_pin), message, !busy, key = current) { pin ->
            if (pin != current.pin) {
                message = context.tr(R.string.pins_didnt_match)
                step = Step.New
            } else {
                busy = true
                scope.launch {
                    withContext(Dispatchers.Default) { LockPin.set(context, pin) }
                    onDone(context.tr(R.string.pin_set))
                }
            }
        }
        Step.Remove -> Unit
    }
}

@Composable
private fun PadPage(title: String, message: String?, enabled: Boolean, key: Any, onSubmit: (String) -> Unit) {
    TesseraPage(appTitle = stringResource(R.string.settings_title), title = stringResource(R.string.pin)) {
        Spacer(Modifier.weight(1f))
        key(key) {
            TesseraPinPad(
                title = title,
                message = message,
                enabled = enabled,
                minLength = LockPin.MIN_LENGTH,
                maxLength = LockPin.MAX_LENGTH,
                onSubmit = onSubmit,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 28.sp,
        color = TesseraTheme.colors.textPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
    )
}
