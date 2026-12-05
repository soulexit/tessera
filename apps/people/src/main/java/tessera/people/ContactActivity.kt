package tessera.people

import androidx.compose.ui.res.stringResource
import tessera.controls.TesseraPage
import tessera.controls.TesseraAppBarButton
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import tessera.contacts.ContactDetails
import tessera.contacts.ContactPhoto
import tessera.contacts.Contacts
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ContactActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val contactId = intent.getLongExtra(EXTRA_CONTACT_ID, 0L)
        setContent {
            TesseraTheme {
                ContactScreen(contactId)
            }
        }
    }

    companion object {
        const val EXTRA_CONTACT_ID = "contact_id"
    }
}

private fun startOrToast(context: Context, intent: Intent, missing: String) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, missing, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ContactScreen(contactId: Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var details by remember { mutableStateOf<ContactDetails?>(null) }
    var whatsApp by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    // Reloads on every resume so edits made in the contact editor show up.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, contactId, reload) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            details = withContext(Dispatchers.IO) { Contacts.loadDetails(context, contactId) }
            whatsApp = withContext(Dispatchers.IO) {
                Contacts.whatsAppNumber(context, contactId)?.takeIf { Contacts.hasWhatsAppInstalled(context) }
            }
            loaded = true
        }
    }

    // Calls straight away, as Windows Phone did; without the permission, the phone app opens with the number.
    var pendingCall by remember { mutableStateOf<String?>(null) }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingCall?.let { call(context, it, granted) }
        pendingCall = null
    }
    val writePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val contact = details
        if (granted && contact != null) {
            scope.launch {
                withContext(Dispatchers.IO) { Contacts.setStarred(context, contact.id, !contact.starred) }
                reload++
            }
        }
    }

    val contact = details
    TesseraPage(
        title = contact?.name ?: if (loaded) stringResource(R.string.not_found) else "",
        appTitle = stringResource(R.string.app_title),
        titleMaxLines = 2,
        appBar = {
            TesseraAppBarButton(
                if (contact?.starred == true) TesseraIcons.StarFilled else TesseraIcons.Star,
                if (contact?.starred == true) stringResource(R.string.unfavourite) else stringResource(R.string.favourite),
                enabled = contact != null,
            ) {
                if (Contacts.canWrite(context)) {
                    scope.launch {
                        withContext(Dispatchers.IO) { Contacts.setStarred(context, contactId, contact?.starred != true) }
                        reload++
                    }
                } else {
                    writePermission.launch(android.Manifest.permission.WRITE_CONTACTS)
                }
            }
            TesseraAppBarButton(TesseraIcons.Edit, stringResource(R.string.edit), enabled = contact != null) {
                startOrToast(
                    context,
                    Intent(Intent.ACTION_EDIT, Contacts.contactUri(contactId)),
                    context.getString(R.string.no_editor),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            if (contact == null) {
                if (loaded) ActionRow(stringResource(R.string.gone), null) {}
                return@Column
            }
            Spacer(modifier = Modifier.height(8.dp))
            ContactPhoto(contact.id, size = 150.dp, large = true)
            Spacer(modifier = Modifier.height(12.dp))

            contact.phones.forEach { phone ->
                ActionRow(stringResource(R.string.call_label, phone.label), phone.value) {
                    if (context.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        call(context, phone.value, true)
                    } else {
                        pendingCall = phone.value
                        callPermission.launch(android.Manifest.permission.CALL_PHONE)
                    }
                }
            }
            val textNumber = contact.phones.firstOrNull { it.label == "mobile" } ?: contact.phones.firstOrNull()
            if (textNumber != null) {
                ActionRow(stringResource(R.string.text), textNumber.value) {
                    // Standard "text this number" request: Tessera Messaging or any SMS app answers it.
                    startOrToast(
                        context,
                        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(textNumber.value)}")),
                        context.getString(R.string.no_messaging),
                    )
                }
            }
            whatsApp?.let { number ->
                ActionRow(stringResource(R.string.whatsapp), "+$number") {
                    startOrToast(
                        context,
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number")).setPackage(Contacts.WHATSAPP),
                        context.getString(R.string.no_whatsapp),
                    )
                }
            }
            contact.emails.forEach { email ->
                ActionRow("send email", "${email.value} (${email.label})") {
                    startOrToast(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${email.value}")), "No email app found")
                }
            }
            if (contact.phones.isEmpty() && contact.emails.isEmpty()) {
                ActionRow(stringResource(R.string.nothing), null) {}
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

private fun call(context: Context, number: String, direct: Boolean) {
    val action = if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL
    startOrToast(context, Intent(action, Uri.parse("tel:${Uri.encode(number)}")), "No phone app found")
}

@Composable
private fun ActionRow(title: String, detail: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = title,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = TesseraTheme.colors.textPrimary,
        )
        if (detail != null) {
            Text(
                text = detail,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                color = TesseraTheme.colors.accent,
            )
        }
    }
}
