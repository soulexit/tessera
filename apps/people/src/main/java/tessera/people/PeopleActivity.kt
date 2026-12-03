package tessera.people

import tessera.controls.TesseraPage
import tessera.controls.TesseraAppBarButton
import tessera.controls.TesseraLetterHeader
import tessera.controls.TesseraLetterPicker
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private sealed class PeopleItem {
    data class Header(val letter: String) : PeopleItem()
    data class Person(val contact: ContactSummary) : PeopleItem()
}

@Composable
private fun PeopleScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = TesseraTheme.colors.accent
    val listState = rememberLazyListState()
    var canRead by remember { mutableStateOf(ContactsRepository.canRead(context)) }
    var contacts by remember { mutableStateOf<List<ContactSummary>?>(null) }
    var showPicker by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { canRead = it }
    val requestPermission = { permissionLauncher.launch(android.Manifest.permission.READ_CONTACTS) }

    LaunchedEffect(Unit) {
        if (!canRead) requestPermission()
    }

    // Reload on every resume so contacts added or edited elsewhere show up.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, canRead) {
        if (!canRead) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val loaded = withContext(Dispatchers.IO) { ContactsRepository.loadContacts(context) }
            contacts = if (loaded.isEmpty() && ContactsRepository.showSamples(context)) {
                ContactsRepository.sampleContacts()
            } else {
                loaded
            }
        }
    }

    BackHandler(enabled = showPicker) { showPicker = false }

    val list = contacts.orEmpty()
    val items = remember(list) {
        buildList {
            var current = ""
            for (contact in list) {
                val letter = ContactsRepository.groupLetter(contact.name)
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
    val pickerLetters = remember(headerIndices) { ContactsRepository.pickerLetters(headerIndices.keys) }
    val locale = remember { java.util.Locale.getDefault() }

    Box(modifier = Modifier.fillMaxSize()) {
        TesseraPage(
            title = "all",
            appTitle = "PEOPLE",
            appBar = {
                TesseraAppBarButton(TesseraIcons.Add, "new") {
                    context.startActivity(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI))
                }
            },
        ) {
            when {
                !canRead -> PeopleMessage("allow contacts access", accent, Modifier.clickable { requestPermission() })
                contacts == null -> Spacer(modifier = Modifier.weight(1f))
                list.isEmpty() -> PeopleMessage("no contacts", TesseraTheme.colors.textTertiary)
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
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
                            is PeopleItem.Person -> PersonRow(item.contact) {
                                context.startActivity(
                                    Intent(context, ContactActivity::class.java)
                                        .putExtra(ContactActivity.EXTRA_CONTACT_ID, item.contact.id),
                                )
                            }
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
    }
}

@Composable
private fun ColumnScope.PeopleMessage(text: String, color: Color, modifier: Modifier = Modifier) {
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
private fun PersonRow(contact: ContactSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ContactPhoto(contact.id, size = 52.dp, large = false)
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

// The contact's photo, or the accent square with a person glyph Windows Phone used without one.
@Composable
internal fun ContactPhoto(contactId: Long, size: Dp, large: Boolean) {
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, contactId) {
        if (!ContactsRepository.isSample(contactId)) {
            value = withContext(Dispatchers.IO) { ContactsRepository.loadPhoto(context, contactId, large) }
        }
    }
    val current = photo
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .background(TesseraTheme.colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(TesseraIcons.People),
                contentDescription = null,
                tint = TesseraTheme.colors.textOnAccent,
                // Fluent glyphs fill their box; about half the square looks like Windows Phone.
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}
