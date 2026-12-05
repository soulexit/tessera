package tessera.phone

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tessera.contacts.CallEntry
import tessera.contacts.CallHistory
import tessera.contacts.CallKind
import tessera.contacts.ContactPhoto
import tessera.contacts.ContactSummary
import tessera.contacts.Contacts
import tessera.contacts.PhoneBook
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraButton
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraPage
import tessera.controls.TesseraPivot
import tessera.controls.TesseraTextField
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

class PhoneActivity : ComponentActivity() {
    // A number handed over by "dial this number" (from People, a link, any app): opens the keypad with it.
    private val dialRequest = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            TesseraTheme {
                PhoneScreen(dialRequest)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == Intent.ACTION_DIAL || intent?.action == Intent.ACTION_VIEW) {
            dialRequest.value = intent.data?.schemeSpecificPart.orEmpty()
        }
    }
}

private enum class Page { Main, Keypad, Settings }

/** Places a call through Android (the call screen is Tessera's when it's the default phone app). */
internal fun placeCall(context: Context, number: String) {
    if (number.isBlank()) return
    val uri = Uri.fromParts("tel", number, null)
    if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
        runCatching { context.getSystemService(TelecomManager::class.java).placeCall(uri, Bundle()) }
            .onFailure { Toast.makeText(context, context.getString(R.string.call_failed), Toast.LENGTH_SHORT).show() }
    } else {
        Toast.makeText(context, context.getString(R.string.allow_calls), Toast.LENGTH_SHORT).show()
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
private fun PhoneScreen(dialRequest: MutableStateFlow<String?>) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(Page.Main) }
    var dialNumber by remember { mutableStateOf("") }
    var history by remember { mutableStateOf<List<CallEntry>?>(null) }
    var favourites by remember { mutableStateOf<List<ContactSummary>>(emptyList()) }
    var isDefault by remember { mutableStateOf(DefaultPhoneApp.isDefault(context)) }
    var menuFor by remember { mutableStateOf<CallEntry?>(null) }
    var reload by remember { mutableStateOf(0) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { reload++ }
    val roleRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = DefaultPhoneApp.isDefault(context)
        reload++
    }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissions.launch(wanted.toTypedArray())
    }
    LaunchedEffect(Unit) {
        dialRequest.collect { number ->
            if (number != null) {
                dialNumber = number
                page = Page.Keypad
                dialRequest.value = null
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, reload) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            isDefault = DefaultPhoneApp.isDefault(context)
            history = withContext(Dispatchers.IO) { CallHistory.load(context) }
            favourites = withContext(Dispatchers.IO) { Contacts.favourites(context) }
        }
    }

    BackHandler(enabled = page != Page.Main) { page = Page.Main }
    BackHandler(enabled = menuFor != null) { menuFor = null }

    when (page) {
        Page.Keypad -> {
            DialPage(dialNumber, onChange = { dialNumber = it })
            return
        }
        Page.Settings -> {
            SettingsPage(isDefault, onMakeDefault = { DefaultPhoneApp.requestIntent(context)?.let { roleRequest.launch(it) } })
            return
        }
        Page.Main -> Unit
    }

    Box(Modifier.fillMaxSize()) {
        TesseraPivot(
            appTitle = stringResource(R.string.app_title),
            titles = listOf(stringResource(R.string.history), stringResource(R.string.favourites)),
            appBar = {
                TesseraAppBarButton(TesseraIcons.Keypad, stringResource(R.string.keypad)) { page = Page.Keypad }
                TesseraAppBarButton(TesseraIcons.People, stringResource(R.string.people)) {
                    val people = context.packageManager.getLaunchIntentForPackage("tessera.people")
                        ?: Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
                    startOrToast(context, people, context.getString(R.string.no_contacts_app))
                }
                TesseraAppBarButton(TesseraIcons.Settings, stringResource(R.string.settings)) { page = Page.Settings }
            },
        ) { index ->
            if (index == 0) {
                Column(Modifier.fillMaxSize()) {
                    if (!isDefault) {
                        Text(
                            text = stringResource(R.string.make_phone_app),
                            fontFamily = TesseraFontFamily,
                            fontSize = 18.sp,
                            color = TesseraTheme.colors.accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { DefaultPhoneApp.requestIntent(context)?.let { roleRequest.launch(it) } }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    HistoryList(history, onMenu = { menuFor = it })
                }
            } else {
                SpeedDial(favourites)
            }
        }

        menuFor?.let { entry ->
            CallMenu(
                entry = entry,
                canBlock = BlockedNumbers.canUse(context),
                onDismiss = { menuFor = null },
                onChanged = { reload++ },
            )
        }
    }
}

@Composable
private fun HistoryList(history: List<CallEntry>?, onMenu: (CallEntry) -> Unit) {
    val context = LocalContext.current
    when {
        history == null -> Unit
        !CallHistory.canRead(context) -> Message(stringResource(R.string.allow_history))
        history.isEmpty() -> Message(stringResource(R.string.no_calls))
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(history, key = { it.id }) { entry ->
                HistoryRow(entry, onClick = { placeCall(context, entry.number) }, onLongClick = { onMenu(entry) })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(entry: CallEntry, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = TesseraTheme.colors
    val missed = entry.kind == CallKind.Missed
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ContactPhoto(entry.contact?.id, size = 52.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title(LocalContext.current) + if (entry.count > 1) " (${entry.count})" else "",
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 24.sp,
                color = if (missed) colors.accent else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${kindText(entry.kind)}, ${whenText(entry.dateMillis)}",
                fontFamily = TesseraFontFamily,
                fontSize = 14.sp,
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun kindText(kind: CallKind) = when (kind) {
    CallKind.Incoming -> stringResource(R.string.k_incoming)
    CallKind.Outgoing -> stringResource(R.string.k_outgoing)
    CallKind.Missed -> stringResource(R.string.k_missed)
    CallKind.Declined -> stringResource(R.string.k_declined)
    CallKind.Blocked -> stringResource(R.string.k_blocked)
}

// Today: the time; this week: the day; earlier: the date.
@Composable
private fun whenText(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val locale = Locale.getDefault()
    return when {
        time.toLocalDate() == today -> time.format(DateTimeFormatter.ofPattern("HH:mm"))
        time.toLocalDate() == today.minusDays(1) -> stringResource(R.string.yesterday)
        time.toLocalDate().isAfter(today.minusDays(7)) -> time.dayOfWeek.getDisplayName(TextStyle.FULL, locale).lowercase(locale)
        else -> time.format(DateTimeFormatter.ofPattern("d MMM", locale)).lowercase(locale)
    }
}

/** Favourites as photo squares; tapping one calls them. */
@Composable
private fun SpeedDial(favourites: List<ContactSummary>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (favourites.isEmpty()) {
        Message(stringResource(R.string.fav_hint))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(favourites.size, key = { favourites[it].id }) { i ->
            val person = favourites[i]
            Box(
                Modifier.clickable {
                    scope.launch {
                        val details = withContext(Dispatchers.IO) { Contacts.loadDetails(context, person.id) }
                        val number = details?.phones?.firstOrNull { it.label == "mobile" } ?: details?.phones?.firstOrNull()
                        if (number != null) placeCall(context, number.value) else Toast.makeText(context, context.getString(R.string.no_number_for, person.name), Toast.LENGTH_SHORT).show()
                    }
                },
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    ContactPhoto(person.id, size = maxWidth, large = true)
                }
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(TesseraTheme.colors.scrim)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Text(person.name, fontFamily = TesseraFontFamily, fontSize = 13.sp, color = TesseraTheme.colors.textOnAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Long press on a call: call back, text, save, block, delete. */
@Composable
private fun CallMenu(entry: CallEntry, canBlock: Boolean, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmBlock by remember { mutableStateOf(false) }
    val colors = TesseraTheme.colors

    if (confirmBlock) {
        TesseraMessageBox(
            title = stringResource(R.string.block_q, entry.title(context)),
            message = stringResource(R.string.block_msg),
            confirmLabel = stringResource(R.string.block),
            onConfirm = {
                val done = BlockedNumbers.block(context, entry.number)
                Toast.makeText(context, context.getString(if (done) R.string.blocked_toast else R.string.couldnt_block), Toast.LENGTH_SHORT).show()
                confirmBlock = false
                onDismiss()
            },
            onCancel = { confirmBlock = false },
        )
        return
    }

    val blockLabel = stringResource(R.string.block_number)
    val actions = buildList<Pair<String, () -> Unit>> {
        if (entry.number.isNotBlank()) {
            add(stringResource(R.string.call) to { placeCall(context, entry.number) })
            add(stringResource(R.string.text) to { startOrToast(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(entry.number)}")), context.getString(R.string.no_messaging_app)) })
            if (entry.contact == null) {
                add(stringResource(R.string.save_to_people) to {
                    startOrToast(
                        context,
                        Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                            .putExtra(ContactsContract.Intents.Insert.PHONE, entry.number),
                        context.getString(R.string.no_contacts_app),
                    )
                })
            }
            if (canBlock) add(blockLabel to { confirmBlock = true })
        }
        add(stringResource(R.string.delete_history) to {
            scope.launch {
                withContext(Dispatchers.IO) { CallHistory.delete(context, entry.ids) }
                onChanged()
            }
        })
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(colors.chrome)
                .clickable(enabled = false) {}
                .padding(vertical = 12.dp),
        ) {
            Text(
                entry.title(LocalContext.current),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = colors.textPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            actions.forEach { (label, action) ->
                Text(
                    label,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 24.sp,
                    color = colors.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            action()
                            if (label != blockLabel) onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun DialPage(number: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    // The phone book is read once; matching runs on every key.
    val book by produceState<PhoneBook?>(null) { value = withContext(Dispatchers.IO) { PhoneBook.load(context) } }
    val matches = remember(book, number) { book?.match(number).orEmpty() }
    val colors = TesseraTheme.colors
    TesseraPage(appTitle = stringResource(R.string.app_title), title = stringResource(R.string.keypad)) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = number,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 40.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
                if (number.isNotEmpty()) {
                    Icon(
                        painterResource(TesseraIcons.Backspace),
                        contentDescription = stringResource(R.string.delete),
                        tint = colors.textPrimary,
                        modifier = Modifier
                            .size(48.dp)
                            .combinedClickableCompat(onClick = { onChange(number.dropLast(1)) }, onLongClick = { onChange("") })
                            .padding(12.dp),
                    )
                }
            }
            // People matching what's typed (by number, or by name spelled on the keys). Tapping one
            // puts their number in; calling stays a separate tap on "call".
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                matches.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChange(entry.number) }
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ContactPhoto(entry.contactId, size = 40.dp)
                        Column {
                            Text(entry.name, fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 20.sp, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${entry.label} ${entry.number}", fontFamily = TesseraFontFamily, fontSize = 14.sp, color = colors.accent, maxLines = 1)
                        }
                    }
                }
            }
            Keypad(onKey = { onChange(number + it) })
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (number.isNotBlank()) colors.accent else colors.control)
                    .clickable(enabled = number.isNotBlank()) { placeCall(context, number) }
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(TesseraIcons.Phone), null, tint = colors.textOnAccent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.size(10.dp))
                Text(stringResource(R.string.call), fontFamily = TesseraFontFamily, fontSize = 20.sp, color = colors.textOnAccent)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: () -> Unit) =
    combinedClickable(onClick = onClick, onLongClick = onLongClick)

@Composable
private fun SettingsPage(isDefault: Boolean, onMakeDefault: () -> Unit) {
    val context = LocalContext.current
    var blocked by remember { mutableStateOf(BlockedNumbers.list(context)) }
    var replies by remember { mutableStateOf(PhonePrefs.replies(context)) }
    var newBlocked by remember { mutableStateOf("") }
    var newReply by remember { mutableStateOf("") }
    val colors = TesseraTheme.colors

    TesseraPage(appTitle = stringResource(R.string.app_title), title = stringResource(R.string.settings)) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Label(stringResource(R.string.phone_app))
            if (isDefault) {
                Body(stringResource(R.string.is_phone_app))
            } else {
                Body(stringResource(R.string.other_phone_app))
                Spacer(Modifier.height(8.dp))
                TesseraButton(stringResource(R.string.make_it), onMakeDefault)
            }

            Label(stringResource(R.string.blocked_numbers))
            if (!BlockedNumbers.canUse(context)) {
                Body(stringResource(R.string.only_phone_app))
            } else {
                if (blocked.isEmpty()) Body(stringResource(R.string.no_blocked))
                blocked.forEach { number ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Body(number, Modifier.weight(1f))
                        Text(
                            stringResource(R.string.unblock),
                            fontFamily = TesseraFontFamily,
                            fontSize = 16.sp,
                            color = colors.accent,
                            modifier = Modifier
                                .clickable {
                                    BlockedNumbers.unblock(context, number)
                                    blocked = BlockedNumbers.list(context)
                                }
                                .padding(8.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TesseraTextField(newBlocked, { newBlocked = it }, Modifier.weight(1f), keyboardType = KeyboardType.Phone)
                    TesseraButton(stringResource(R.string.block), {
                        if (newBlocked.isNotBlank() && BlockedNumbers.block(context, newBlocked.trim())) {
                            newBlocked = ""
                            blocked = BlockedNumbers.list(context)
                        }
                    })
                }
            }

            Label(stringResource(R.string.quick_replies))
            Body(stringResource(R.string.replies_note))
            replies.forEach { reply ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(reply, Modifier.weight(1f))
                    Text(
                        stringResource(R.string.remove),
                        fontFamily = TesseraFontFamily,
                        fontSize = 16.sp,
                        color = colors.accent,
                        modifier = Modifier
                            .clickable {
                                replies = replies - reply
                                PhonePrefs.setReplies(context, replies)
                            }
                            .padding(8.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TesseraTextField(newReply, { newReply = it }, Modifier.weight(1f))
                TesseraButton(stringResource(R.string.add), {
                    if (newReply.isNotBlank()) {
                        replies = replies + newReply.trim()
                        PhonePrefs.setReplies(context, replies)
                        newReply = ""
                    }
                })
            }

            Label(stringResource(R.string.call_recording))
            Body(
                stringResource(R.string.recording_note),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 26.sp,
        color = TesseraTheme.colors.textPrimary,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) {
    Text(text, fontFamily = TesseraFontFamily, fontSize = 16.sp, color = TesseraTheme.colors.textSecondary, modifier = modifier.padding(vertical = 4.dp))
}

@Composable
private fun Message(text: String) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 18.sp,
        color = TesseraTheme.colors.textTertiary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}
