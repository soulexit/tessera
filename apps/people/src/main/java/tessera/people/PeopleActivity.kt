package tessera.people

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tessera.contacts.CallHistory
import tessera.contacts.ContactPhoto
import tessera.contacts.ContactSort
import tessera.contacts.ContactSummary
import tessera.contacts.Contacts
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraLetterHeader
import tessera.controls.TesseraLetterPicker
import tessera.controls.TesseraListPickerPage
import tessera.controls.TesseraMessageBox
import tessera.controls.TesseraOption
import tessera.controls.TesseraPanorama
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme

class PeopleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                PeopleScreen()
            }
        }
    }
}

/** People's own settings. */
internal object PeoplePrefs {
    private fun prefs(context: Context) = context.getSharedPreferences("people", Context.MODE_PRIVATE)

    fun sort(context: Context): ContactSort =
        prefs(context).getString("sort", null)?.let { name -> ContactSort.entries.firstOrNull { it.name == name } }
            ?: ContactSort.FirstName

    fun setSort(context: Context, sort: ContactSort) = prefs(context).edit().putString("sort", sort.name).apply()
}

private sealed class PeopleItem {
    data class Header(val letter: String) : PeopleItem()
    data class Person(val contact: ContactSummary) : PeopleItem()
}

private val sections = listOf("all", "favourites", "recent")

private fun openContact(context: Context, contactId: Long) {
    context.startActivity(Intent(context, ContactActivity::class.java).putExtra(ContactActivity.EXTRA_CONTACT_ID, contactId))
}

@Composable
private fun PeopleScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var canRead by remember { mutableStateOf(Contacts.canRead(context)) }
    var contacts by remember { mutableStateOf<List<ContactSummary>?>(null) }
    var recent by remember { mutableStateOf<List<ContactSummary>>(emptyList()) }
    var sort by remember { mutableStateOf(PeoplePrefs.sort(context)) }
    var showPicker by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { canRead = Contacts.canRead(context); reload++ }
    val requestPermissions = {
        permissionLauncher.launch(
            arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG),
        )
    }
    LaunchedEffect(Unit) {
        if (!canRead || !Contacts.canWrite(context) || !CallHistory.canRead(context)) requestPermissions()
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { VCardImport.import(context, uri) }.getOrNull() }
            importMessage = when {
                result == null -> context.getString(R.string.import_unreadable)
                result.added == 0 && result.skipped == 0 -> context.getString(R.string.import_none)
                else -> context.getString(R.string.import_added, result.added) +
                    if (result.skipped > 0) context.getString(R.string.import_skipped, result.skipped) else ""
            }
            reload++
        }
    }

    // Reload on every resume, so contacts added or edited elsewhere show up.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, canRead, sort, reload) {
        if (!canRead) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            contacts = withContext(Dispatchers.IO) { Contacts.load(context, sort) }
            recent = withContext(Dispatchers.IO) { CallHistory.recentPeople(context) }
        }
    }

    BackHandler(enabled = showPicker) { showPicker = false }
    BackHandler(enabled = showSettings) { showSettings = false }

    if (showSettings) {
        TesseraListPickerPage(
            appTitle = stringResource(R.string.app_title),
            title = stringResource(R.string.sort_by),
            options = listOf(TesseraOption(stringResource(R.string.first_name), ContactSort.FirstName), TesseraOption(stringResource(R.string.last_name), ContactSort.LastName)),
            selected = sort,
            onSelect = {
                PeoplePrefs.setSort(context, it)
                sort = it
                showSettings = false
            },
        )
        return
    }

    val list = contacts.orEmpty()
    val items = remember(list) {
        buildList {
            var current = ""
            for (contact in list) {
                val letter = Contacts.groupLetter(contact.sortName)
                if (letter != current) {
                    current = letter
                    add(PeopleItem.Header(letter))
                }
                add(PeopleItem.Person(contact))
            }
        }
    }
    val headerIndices = remember(items) {
        items.mapIndexedNotNull { i, item -> (item as? PeopleItem.Header)?.let { it.letter to i } }.toMap()
    }
    val pickerLetters = remember(headerIndices) { Contacts.pickerLetters(headerIndices.keys) }
    val locale = remember { java.util.Locale.getDefault() }
    val listState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize()) {
        TesseraPanorama(
            title = stringResource(R.string.people),
            sections = listOf(stringResource(R.string.sec_all), stringResource(R.string.sec_favourites), stringResource(R.string.sec_recent)),
            appBar = {
                TesseraAppBarButton(TesseraIcons.Add, stringResource(R.string.new_item)) {
                    context.startActivity(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI))
                }
                TesseraAppBarButton(TesseraIcons.Import, stringResource(R.string.import_label)) {
                    importLauncher.launch(arrayOf("text/x-vcard", "text/vcard", "text/directory", "application/octet-stream"))
                }
                TesseraAppBarButton(TesseraIcons.Settings, stringResource(R.string.settings)) { showSettings = true }
            },
        ) { index ->
            when {
                !canRead -> PeopleMessage(stringResource(R.string.allow_contacts), TesseraTheme.colors.accent, Modifier.clickable { requestPermissions() })
                contacts == null -> Unit
                else -> when (sections[index]) {
                    "all" -> if (list.isEmpty()) PeopleMessage(stringResource(R.string.no_contacts), TesseraTheme.colors.textTertiary) else LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                    ) {
                        items(
                            count = items.size,
                            key = { i ->
                                when (val item = items[i]) {
                                    is PeopleItem.Header -> "h_${item.letter}"
                                    is PeopleItem.Person -> "c_${item.contact.id}"
                                }
                            },
                        ) { i ->
                            when (val item = items[i]) {
                                is PeopleItem.Header -> TesseraLetterHeader(item.letter, { showPicker = true }, locale)
                                is PeopleItem.Person -> PersonRow(item.contact) { openContact(context, item.contact.id) }
                            }
                        }
                    }
                    "favourites" -> FavouritesGrid(list.filter { it.starred })
                    else -> if (recent.isEmpty()) {
                        PeopleMessage(
                            if (CallHistory.canRead(context)) stringResource(R.string.recent_hint) else stringResource(R.string.recent_allow),
                            TesseraTheme.colors.textTertiary,
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                            items(recent, key = { it.id }) { person -> PersonRow(person) { openContact(context, person.id) } }
                        }
                    }
                }
            }
        }

        if (showPicker) {
            TesseraLetterPicker(
                activeLetters = headerIndices.keys,
                letters = pickerLetters,
                locale = locale,
                onLetterSelected = { letter ->
                    showPicker = false
                    headerIndices[letter]?.let { scope.launch { listState.animateScrollToItem(it) } }
                },
                onDismiss = { showPicker = false },
            )
        }

        importMessage?.let { message ->
            TesseraMessageBox(
                title = stringResource(R.string.import_contacts),
                message = message,
                confirmLabel = stringResource(R.string.ok),
                onConfirm = { importMessage = null },
                onCancel = { importMessage = null },
            )
        }
    }
}

// Favourites as square photos, three across, name below: Windows Phone's tile-like people grid.
@Composable
private fun FavouritesGrid(favourites: List<ContactSummary>) {
    val context = LocalContext.current
    if (favourites.isEmpty()) {
        PeopleMessage(stringResource(R.string.fav_hint), TesseraTheme.colors.textTertiary)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        items(favourites.size, key = { favourites[it].id }) { i ->
            val person = favourites[i]
            Box(Modifier.clickable { openContact(context, person.id) }) {
                BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    ContactPhoto(person.id, size = maxWidth, large = true)
                }
                // The name on a dark strip along the bottom, as on a photo tile.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(TesseraTheme.colors.scrim)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = person.name,
                        fontFamily = TesseraFontFamily,
                        fontSize = 13.sp,
                        color = TesseraTheme.colors.textOnAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PeopleMessage(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 18.sp,
        color = color,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun PersonRow(contact: ContactSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ContactPhoto(contact.id, size = 52.dp)
        Text(
            text = contact.name,
            fontFamily = TesseraFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = 24.sp,
            color = TesseraTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

