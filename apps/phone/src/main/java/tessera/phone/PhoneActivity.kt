package tessera.phone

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
            .onFailure { Toast.makeText(context, "The call couldn't be made", Toast.LENGTH_SHORT).show() }
    } else {
        Toast.makeText(context, "Allow Phone to make calls first", Toast.LENGTH_SHORT).show()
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
            appTitle = "PHONE",
            titles = listOf("history", "favourites"),
            appBar = {
                TesseraAppBarButton(TesseraIcons.Keypad, "keypad") { page = Page.Keypad }
                TesseraAppBarButton(TesseraIcons.People, "people") {
                    val people = context.packageManager.getLaunchIntentForPackage("tessera.people")
                        ?: Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
                    startOrToast(context, people, "No contacts app found")
                }
                TesseraAppBarButton(TesseraIcons.Settings, "settings") { page = Page.Settings }
            },
        ) { index ->
            if (index == 0) {
                Column(Modifier.fillMaxSize()) {
                    if (!isDefault) {
                        Text(
                            text = "make Tessera your phone app",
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
        !CallHistory.canRead(context) -> Message("allow call history to see your calls")
        history.isEmpty() -> Message("no calls yet")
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
                text = entry.title + if (entry.count > 1) " (${entry.count})" else "",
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

private fun kindText(kind: CallKind) = when (kind) {
    CallKind.Incoming -> "incoming"
    CallKind.Outgoing -> "outgoing"
    CallKind.Missed -> "missed"
    CallKind.Declined -> "declined"
    CallKind.Blocked -> "blocked"
}

// Today: the time; this week: the day; earlier: the date.
private fun whenText(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val locale = Locale.getDefault()
    return when {
        time.toLocalDate() == today -> time.format(DateTimeFormatter.ofPattern("HH:mm"))
        time.toLocalDate() == today.minusDays(1) -> "yesterday"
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
        Message("your favourite people show up here. add them in People.")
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
                        if (number != null) placeCall(context, number.value) else Toast.makeText(context, "No number for ${person.name}", Toast.LENGTH_SHORT).show()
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
            title = "block ${entry.title}?",
            message = "Calls and texts from this number won't reach you. You can unblock it in Phone settings.",
            confirmLabel = "block",
            onConfirm = {
                val done = BlockedNumbers.block(context, entry.number)
                Toast.makeText(context, if (done) "Blocked" else "Couldn't block this number", Toast.LENGTH_SHORT).show()
                confirmBlock = false
                onDismiss()
            },
            onCancel = { confirmBlock = false },
        )
        return
    }

    val actions = buildList<Pair<String, () -> Unit>> {
        if (entry.number.isNotBlank()) {
            add("call" to { placeCall(context, entry.number) })
            add("text" to { startOrToast(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(entry.number)}")), "No messaging app found") })
            if (entry.contact == null) {
                add("save to people" to {
                    startOrToast(
                        context,
                        Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                            .putExtra(ContactsContract.Intents.Insert.PHONE, entry.number),
                        "No contacts app found",
                    )
                })
            }
            if (canBlock) add("block number" to { confirmBlock = true })
        }
        add("delete from history" to {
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
                entry.title,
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
                            if (label != "block number") onDismiss()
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
    TesseraPage(appTitle = "PHONE", title = "keypad") {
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
                        contentDescription = "delete",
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
                Text("call", fontFamily = TesseraFontFamily, fontSize = 20.sp, color = colors.textOnAccent)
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

    TesseraPage(appTitle = "PHONE", title = "settings") {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Label("phone app")
            if (isDefault) {
                Body("Tessera is your phone app: calls ring and show here.")
            } else {
                Body("Another app handles your calls. Make Tessera your phone app to answer and make calls on its screens, and to block numbers.")
                Spacer(Modifier.height(8.dp))
                TesseraButton("make it my phone app", onMakeDefault)
            }

            Label("blocked numbers")
            if (!BlockedNumbers.canUse(context)) {
                Body("Only your phone app can block numbers. Make Tessera your phone app first.")
            } else {
                if (blocked.isEmpty()) Body("No blocked numbers. Hold a call in history to block its number.")
                blocked.forEach { number ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Body(number, Modifier.weight(1f))
                        Text(
                            "unblock",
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
                    TesseraButton("block", {
                        if (newBlocked.isNotBlank() && BlockedNumbers.block(context, newBlocked.trim())) {
                            newBlocked = ""
                            blocked = BlockedNumbers.list(context)
                        }
                    })
                }
            }

            Label("quick replies")
            Body("Sent when you decline a call with a text, by SMS, or by WhatsApp when the caller uses it.")
            replies.forEach { reply ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(reply, Modifier.weight(1f))
                    Text(
                        "remove",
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
                TesseraButton("add", {
                    if (newReply.isNotBlank()) {
                        replies = replies + newReply.trim()
                        PhonePrefs.setReplies(context, replies)
                        newReply = ""
                    }
                })
            }

            Label("call recording")
            Body(
                "Android 10 and newer don't let apps other than the phone maker's record calls, so Tessera can't record them. " +
                    "Your phone's own phone app may offer it.",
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
