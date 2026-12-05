package tessera.messaging

import androidx.compose.ui.res.stringResource
import tessera.controls.TesseraPage
import tessera.controls.TesseraAppBarButton
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.controls.TesseraTextField
import androidx.compose.ui.text.input.ImeAction
import tessera.core.TesseraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// "smsto:+90 555 …" or "sms:+905…?body=…" → the number, without any query part.
private fun smsLinkAddress(data: android.net.Uri?): String? {
    if (data == null || (data.scheme != "sms" && data.scheme != "smsto")) return null
    return data.schemeSpecificPart?.substringBefore('?')?.trim()?.takeIf { it.isNotEmpty() }
}

class ConversationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val threadId = intent.getLongExtra(EXTRA_THREAD_ID, NO_THREAD).takeIf { it != NO_THREAD }
        val address = intent.getStringExtra(EXTRA_ADDRESS)
            ?: smsLinkAddress(intent.data)
            ?: ""
        val name = intent.getStringExtra(EXTRA_NAME)
        setContent {
            TesseraTheme {
                ConversationScreen(initialThreadId = threadId, initialAddress = address, initialName = name)
            }
        }
    }

    companion object {
        const val EXTRA_THREAD_ID = "thread_id"
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_NAME = "name"
        private const val NO_THREAD = Long.MIN_VALUE
    }
}

@Composable
private fun ConversationScreen(initialThreadId: Long?, initialAddress: String, initialName: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = TesseraTheme.colors.accent
    val use24Hour = TesseraTheme.settings.use24Hour(context)

    var threadId by remember { mutableStateOf(initialThreadId) }
    var address by remember { mutableStateOf(initialAddress) }
    var name by remember { mutableStateOf(initialName) }
    var recipientField by remember { mutableStateOf(if (initialThreadId == null) initialAddress else "") }
    var draft by remember { mutableStateOf("") }
    val settings = remember { MessagingSettings(context).read() }
    var messages by remember { mutableStateOf<List<SmsMessage>>(emptyList()) }
    // Shown until the system records the sent message in the SMS provider.
    var localSends by remember { mutableStateOf<List<SmsMessage>>(emptyList()) }
    var canRead by remember { mutableStateOf(MessagingRepository.canRead(context)) }
    var refreshKey by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { canRead = MessagingRepository.canRead(context) }

    LaunchedEffect(Unit) {
        if (!canRead) permissionLauncher.launch(MessagingRepository.PERMISSIONS)
    }

    DisposableEffect(canRead) {
        val stop = if (canRead) MessagingRepository.observe(context) { refreshKey++ } else ({})
        onDispose { stop() }
    }

    LaunchedEffect(address) {
        if (address.isNotBlank()) {
            name = withContext(Dispatchers.IO) { MessagingRepository.contactName(context, address) }
        }
    }

    LaunchedEffect(threadId, canRead, refreshKey) {
        val id = threadId ?: return@LaunchedEffect
        if (!canRead) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { MessagingRepository.loadMessages(context, id) }
        messages = loaded
        localSends = localSends.filterNot { local ->
            loaded.any { it.outgoing && it.body == local.body && it.date >= local.date - 10_000 }
        }
    }

    fun send() {
        val to = if (threadId == null) recipientField.trim() else address
        val text = draft.trim()
        if (to.isEmpty() || text.isEmpty()) return
        draft = ""
        val now = System.currentTimeMillis()
        val local = SmsMessage(id = -now, body = text, date = now, outgoing = true, pending = true)
        localSends = localSends + local
        scope.launch {
            val sent = withContext(Dispatchers.IO) { MessagingRepository.send(context, to, text, settings.simId) }
            if (!sent) {
                localSends = localSends.map { if (it.id == local.id) it.copy(pending = false, failed = true) else it }
                Toast.makeText(context, context.getString(R.string.send_failed), Toast.LENGTH_SHORT).show()
            }
            if (threadId == null) {
                address = to
                threadId = withContext(Dispatchers.IO) { MessagingRepository.threadIdFor(context, to) }
            }
            refreshKey++
        }
    }

    val isNew = threadId == null
    // Companies text from a name or a short code; replies to those go nowhere, so there's no reply box.
    val canReply = isNew || MessagingRepository.canReplyTo(address)
    TesseraPage(
        title = when {
            isNew -> stringResource(R.string.new_message)
            else -> name ?: address.ifBlank { stringResource(R.string.unknown) }
        },
        appTitle = stringResource(R.string.app_title),
        appBar = if (!canReply) null else {
            {
                TesseraAppBarButton(
                    TesseraIcons.Send, stringResource(R.string.send),
                    enabled = draft.isNotBlank() && (!isNew || recipientField.isNotBlank()),
                ) { send() }
            }
        },
    ) {
        if (isNew) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = stringResource(R.string.to),
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    color = TesseraTheme.colors.textSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                TesseraTextField(recipientField, { recipientField = it }, keyboardType = KeyboardType.Phone)
            }
        }
        if (!canRead) {
            Text(
                text = stringResource(R.string.allow_access),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 18.sp,
                color = accent,
                modifier = Modifier
                    .padding(16.dp)
                    .clickable { permissionLauncher.launch(MessagingRepository.PERMISSIONS) },
            )
        }

        val shown = messages + localSends
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            // Newest at the bottom, and the list sticks to the bottom as messages arrive.
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
        ) {
            items(shown.asReversed(), key = { it.id }) { message ->
                MessageBubble(message, accent, use24Hour)
            }
        }

        if (canReply) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                TesseraTextField(
                    draft, { draft = it }, maxLines = 4,
                    imeAction = if (settings.enterSends) ImeAction.Send else ImeAction.Default,
                    onImeAction = if (settings.enterSends) ({ send() }) else null,
                )
                if (settings.characterCount && draft.isNotEmpty()) {
                    Text(
                        text = smsLength(draft) { context.getString(R.string.n_messages, it) },
                        fontFamily = TesseraFontFamily,
                        fontSize = 13.sp,
                        color = TesseraTheme.colors.textTertiary,
                        modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                    )
                }
            }
        } else {
            Text(
                text = stringResource(R.string.cant_reply),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                color = TesseraTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun MessageBubble(message: SmsMessage, accent: Color, use24Hour: Boolean) {
    // Received in the accent colour, sent in a darker shade, as on Windows Phone.
    // Sent messages use a darker shade of the accent. tessera-check: allow hard-coded-color
    val color = if (message.outgoing) lerp(accent, Color.Black, 0.35f) else accent
    val status = when {
        message.failed -> stringResource(R.string.not_sent)
        message.pending -> stringResource(R.string.sending)
        else -> messageTimeLabel(message.date, use24Hour, withTime = true)
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
    ) {
        if (!message.outgoing) BubbleTail(color, incoming = true)
        Column(
            modifier = Modifier
                .padding(
                    start = if (message.outgoing) 48.dp else 0.dp,
                    end = if (message.outgoing) 0.dp else 48.dp,
                )
                .widthIn(max = 300.dp)
                .background(color)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = message.body,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                color = TesseraTheme.colors.textOnAccent,
            )
            Text(
                text = status,
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = TesseraTheme.colors.textOnAccent.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (message.outgoing) BubbleTail(color, incoming = false)
    }
}

@Composable
private fun BubbleTail(color: Color, incoming: Boolean) {
    // Received: above the bubble on the left. Sent: below the bubble on the right.
    Canvas(
        modifier = Modifier
            .padding(start = if (incoming) 14.dp else 0.dp, end = if (incoming) 0.dp else 14.dp)
            .size(width = 14.dp, height = 10.dp),
    ) {
        val path = Path().apply {
            if (incoming) {
                moveTo(0f, 0f)
                lineTo(0f, size.height)
                lineTo(size.width, size.height)
            } else {
                moveTo(size.width, 0f)
                lineTo(size.width, size.height)
                lineTo(0f, 0f)
            }
            close()
        }
        drawPath(path, color)
    }
}
