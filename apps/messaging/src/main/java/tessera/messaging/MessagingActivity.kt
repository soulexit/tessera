package tessera.messaging

import androidx.compose.ui.res.stringResource
import tessera.controls.TesseraPage
import tessera.controls.TesseraAppBarButton
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MessagingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                var settingsOpen by rememberSaveable { mutableStateOf(false) }
                if (settingsOpen) MessagingSettingsPage(MessagingSettings(this), onClose = { settingsOpen = false })
                else ThreadsScreen(openSettings = { settingsOpen = true })
            }
        }
    }
}

@Composable
private fun ThreadsScreen(openSettings: () -> Unit) {
    val context = LocalContext.current
    val accent = TesseraTheme.colors.accent
    val use24Hour = TesseraTheme.settings.use24Hour(context)
    var canRead by remember { mutableStateOf(MessagingRepository.canRead(context)) }
    var threads by remember { mutableStateOf<List<SmsThread>?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { canRead = MessagingRepository.canRead(context) }
    val requestPermission = { permissionLauncher.launch(MessagingRepository.PERMISSIONS) }

    LaunchedEffect(Unit) {
        if (!canRead) requestPermission()
    }

    // Refresh when SMS change and when coming back from a conversation.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, canRead) {
        val stopObserving = if (canRead) MessagingRepository.observe(context) { refreshKey++ } else ({})
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canRead = MessagingRepository.canRead(context)
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            stopObserving()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(canRead, refreshKey) {
        if (canRead) {
            // Threads first, so the list shows at once; contact names follow.
            val loaded = withContext(Dispatchers.IO) { MessagingRepository.loadThreads(context) }
            threads = loaded
            threads = withContext(Dispatchers.IO) { MessagingRepository.withNames(context, loaded) }
        }
    }

    TesseraPage(
        title = stringResource(R.string.threads),
        appTitle = stringResource(R.string.app_title),
        appBar = {
            TesseraAppBarButton(TesseraIcons.Add, stringResource(R.string.new_item)) {
                context.startActivity(Intent(context, ConversationActivity::class.java))
            }
            TesseraAppBarButton(TesseraIcons.Settings, stringResource(R.string.settings), onClick = openSettings)
        },
    ) {
        val list = threads
        when {
            !canRead -> CenteredText(stringResource(R.string.allow_access), accent, Modifier.clickable { requestPermission() })
            list == null -> Spacer(modifier = Modifier.weight(1f))
            list.isEmpty() -> CenteredText(stringResource(R.string.no_messages), TesseraTheme.colors.textTertiary)
            else -> LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                items(list, key = { it.threadId }) { thread ->
                    ThreadRow(thread, accent, use24Hour) {
                        context.startActivity(
                            Intent(context, ConversationActivity::class.java)
                                .putExtra(ConversationActivity.EXTRA_THREAD_ID, thread.threadId)
                                .putExtra(ConversationActivity.EXTRA_ADDRESS, thread.address)
                                .putExtra(ConversationActivity.EXTRA_NAME, thread.name),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CenteredText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 18.sp,
            color = color,
            modifier = modifier.padding(12.dp),
        )
    }
}

@Composable
private fun ThreadRow(thread: SmsThread, accent: Color, use24Hour: Boolean, onClick: () -> Unit) {
    val unread = thread.unreadCount > 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = thread.name ?: thread.address.ifBlank { stringResource(R.string.unknown) },
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 26.sp,
                color = if (unread) accent else TesseraTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = messageTimeLabel(thread.date, use24Hour, withTime = false),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                color = if (unread) accent else TesseraTheme.colors.textTertiary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Text(
            text = thread.snippet,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            color = if (unread) TesseraTheme.colors.textPrimary else TesseraTheme.colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
