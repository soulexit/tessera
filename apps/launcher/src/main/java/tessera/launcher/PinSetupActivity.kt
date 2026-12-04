package tessera.launcher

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
        Step.Menu -> TesseraPage(appTitle = "SETTINGS", title = "PIN") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                MenuItem("change PIN") { step = Step.Current(then = Step.New) }
                MenuItem("remove PIN") { step = Step.Current(then = Step.Remove) }
            }
        }
        // The pad is keyed by step, so its entry clears when the step changes.
        is Step.Current -> PadPage("enter current PIN", message, !busy, key = current) { pin ->
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.Default) { LockPin.check(context, pin) }
                busy = false
                when (result) {
                    LockPin.Result.Correct -> {
                        message = null
                        if (current.then == Step.Remove) {
                            withContext(Dispatchers.Default) { LockPin.clear(context) }
                            onDone("PIN removed")
                        } else {
                            step = current.then
                        }
                    }
                    is LockPin.Result.Wrong -> message = "wrong PIN"
                    is LockPin.Result.Paused -> message = "too many tries. try again later"
                }
            }
        }
        Step.New -> PadPage("enter new PIN", message ?: "at least ${LockPin.MIN_LENGTH} digits", !busy, key = current) { pin ->
            message = null
            step = Step.Confirm(pin)
        }
        is Step.Confirm -> PadPage("confirm PIN", message, !busy, key = current) { pin ->
            if (pin != current.pin) {
                message = "the PINs didn't match. try again"
                step = Step.New
            } else {
                busy = true
                scope.launch {
                    withContext(Dispatchers.Default) { LockPin.set(context, pin) }
                    onDone("PIN set")
                }
            }
        }
        Step.Remove -> Unit
    }
}

@Composable
private fun PadPage(title: String, message: String?, enabled: Boolean, key: Any, onSubmit: (String) -> Unit) {
    TesseraPage(appTitle = "SETTINGS", title = "PIN") {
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
