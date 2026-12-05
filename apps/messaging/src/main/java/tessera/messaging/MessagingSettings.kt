package tessera.messaging

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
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

/** A SIM card that can send texts. */
data class Sim(val id: Int, val label: String)

/** Messaging's own settings, kept on the phone. */
class MessagingSettings(context: Context) {
    data class Values(
        /** The SIM texts go out from; null for the phone's default. */
        val simId: Int? = null,
        val enterSends: Boolean = false,
        val characterCount: Boolean = true,
    )

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun read() = Values(
        simId = prefs.getInt("sim", -1).takeIf { it >= 0 },
        enterSends = prefs.getBoolean("enter_sends", false),
        characterCount = prefs.getBoolean("character_count", true),
    )

    fun write(values: Values) {
        prefs.edit()
            .putInt("sim", values.simId ?: -1)
            .putBoolean("enter_sends", values.enterSends)
            .putBoolean("character_count", values.characterCount)
            .apply()
    }

    companion object {
        /** The phone's SIMs, when Android lets Messaging see them (it asks first). */
        @SuppressLint("MissingPermission") // Checked first.
        fun sims(context: Context): List<Sim> {
            if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
            val manager = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
            return runCatching {
                manager.activeSubscriptionInfoList.orEmpty().map { info ->
                    val name = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: info.carrierName?.toString().orEmpty()
                    Sim(info.subscriptionId, "SIM ${info.simSlotIndex + 1}" + if (name.isNotEmpty()) " · $name" else "")
                }
            }.getOrDefault(emptyList())
        }

        fun isDefaultSmsApp(context: Context): Boolean =
            runCatching { Telephony.Sms.getDefaultSmsPackage(context) == context.packageName }.getOrDefault(false)
    }
}

/** "45/160" and how many texts it goes out as, Windows Phone's counter under the reply box. */
fun smsLength(text: String, messages: (Int) -> String = { "$it messages" }): String {
    val (parts, used, left) = runCatching { SmsMessage.calculateLength(text, false).let { Triple(it[0], it[1], it[2]) } }
        .getOrElse { Triple((text.length + 152) / 153, text.length, 160 - text.length) }
    val per = if (parts <= 1) used + left else (used + left) / parts.coerceAtLeast(1)
    val count = "$used/${if (parts <= 1) per else per * parts}"
    return if (parts > 1) "$count · ${messages(parts)}" else count
}

/** Messaging's settings page, opened from the threads' app bar. */
@Composable
fun MessagingSettingsPage(store: MessagingSettings, onClose: () -> Unit, sims: (Context) -> List<Sim> = MessagingSettings::sims) {
    val context = LocalContext.current
    var values by remember { mutableStateOf(store.read()) }
    var simList by remember { mutableStateOf(sims(context)) }
    var picking by remember { mutableStateOf(false) }
    val change: (MessagingSettings.Values) -> Unit = { values = it; store.write(it) }
    val askPhone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        simList = sims(context)
        if (simList.size > 1) picking = true
    }
    BackHandler { if (picking) picking = false else onClose() }

    if (picking) {
        val options = listOf(TesseraOption<Int?>(stringResource(R.string.phones_default), null)) + simList.map { TesseraOption<Int?>(it.label, it.id) }
        TesseraListPickerPage(stringResource(R.string.app_title), stringResource(R.string.send_from), options, values.simId) {
            change(values.copy(simId = it))
            picking = false
        }
        return
    }

    TesseraPage(appTitle = stringResource(R.string.app_title), title = stringResource(R.string.settings)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Label(stringResource(R.string.sms_app))
            Text(
                text = stringResource(if (MessagingSettings.isDefaultSmsApp(context)) R.string.is_sms_app else R.string.not_sms_app),
                fontFamily = TesseraFontFamily, fontSize = 16.sp, color = TesseraTheme.colors.textSecondary,
            )
            Link(stringResource(R.string.default_apps)) { open(context, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }

            Label(stringResource(R.string.send_from))
            TesseraPickerField(
                value = simList.firstOrNull { it.id == values.simId }?.label ?: stringResource(R.string.phones_default),
                onClick = {
                    if (simList.isEmpty()) askPhone.launch(Manifest.permission.READ_PHONE_STATE) else picking = true
                },
            )

            Switch(stringResource(R.string.enter_sends), values.enterSends) { change(values.copy(enterSends = it)) }
            Switch(stringResource(R.string.char_count), values.characterCount) { change(values.copy(characterCount = it)) }

            Label(stringResource(R.string.blocked_numbers))
            Text(
                text = stringResource(R.string.blocked_note),
                fontFamily = TesseraFontFamily, fontSize = 16.sp, color = TesseraTheme.colors.textSecondary,
            )
            Link(stringResource(R.string.blocked_numbers)) {
                val telecom = context.getSystemService(TelecomManager::class.java)
                telecom?.createManageBlockedNumbersIntent()?.let { open(context, it) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, context.getString(R.string.not_offered), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontSize = 16.sp,
        color = TesseraTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun Link(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontFamily = TesseraFontFamily,
        fontSize = 18.sp,
        color = TesseraTheme.colors.accent,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 10.dp),
    )
}

/** A Windows Phone setting: label above, "on"/"off" and the switch below. */
@Composable
private fun Switch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Label(label)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = if (checked) stringResource(R.string.on) else stringResource(R.string.off),
            fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 24.sp, color = TesseraTheme.colors.textPrimary,
        )
        TesseraToggleSwitch(checked = checked, onCheckedChange = onChange)
    }
}

