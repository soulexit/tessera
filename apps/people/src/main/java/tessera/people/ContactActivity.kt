package tessera.people

import tessera.controls.TesseraPage
import tessera.controls.TesseraAppBarButton
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import kotlinx.coroutines.Dispatchers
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
    val sample = ContactsRepository.isSample(contactId)
    var details by remember { mutableStateOf<ContactDetails?>(null) }
    var loaded by remember { mutableStateOf(false) }

    // Reloads on every resume so edits made in the contact editor show up.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, contactId) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            details = if (sample) {
                ContactsRepository.sampleDetails(contactId)
            } else {
                withContext(Dispatchers.IO) { ContactsRepository.loadDetails(context, contactId) }
            }
            loaded = true
        }
    }

    val contact = details
    TesseraPage(
        title = contact?.name ?: if (loaded) "not found" else "",
        appTitle = "PEOPLE",
        titleMaxLines = 2,
        appBar = {
            TesseraAppBarButton(TesseraIcons.Edit, "edit", enabled = contact != null && !sample) {
                startOrToast(
                    context,
                    Intent(Intent.ACTION_EDIT, ContactsRepository.contactUri(contactId)),
                    "No contact editor found",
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
                if (loaded) ActionRow("this contact no longer exists", null) {}
                return@Column
            }
            Spacer(modifier = Modifier.height(8.dp))
            ContactPhoto(contact.id, size = 150.dp, large = true)
            Spacer(modifier = Modifier.height(12.dp))

            contact.phones.forEach { phone ->
                ActionRow("call ${phone.label}", phone.value) {
                    startOrToast(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.value}")), "No phone app found")
                }
            }
            val textNumber = contact.phones.firstOrNull { it.label == "mobile" } ?: contact.phones.firstOrNull()
            if (textNumber != null) {
                ActionRow("text", textNumber.value) {
                    // Standard "text this number" request: Tessera Messaging or any SMS app answers it.
                    startOrToast(
                        context,
                        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(textNumber.value)}")),
                        "No messaging app found",
                    )
                }
            }
            contact.emails.forEach { email ->
                ActionRow("send email", "${email.value} (${email.label})") {
                    startOrToast(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${email.value}")), "No email app found")
                }
            }
            if (contact.phones.isEmpty() && contact.emails.isEmpty()) {
                ActionRow("no phone numbers or email", null) {}
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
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
