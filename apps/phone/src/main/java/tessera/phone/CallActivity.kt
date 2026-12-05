package tessera.phone

import androidx.compose.ui.res.stringResource
import android.app.KeyguardManager
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tessera.contacts.ContactPhoto
import tessera.contacts.Contacts
import tessera.core.TesseraFontFamily
import tessera.core.TesseraIcons
import tessera.core.TesseraTheme
import kotlin.math.roundToInt

/** The call screen: calling, in a call, and incoming calls (over the lock screen too). */
class CallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TesseraTheme {
                CallScreen(onDone = { finish() })
            }
        }
    }
}

@Composable
private fun CallScreen(onDone: () -> Unit) {
    val current by Calls.current.collectAsState()
    // Keep showing the last call for a moment after it ends, as "call ended".
    var last by remember { mutableStateOf(current) }
    LaunchedEffect(current) {
        if (current != null) {
            last = current
        } else {
            delay(if (last == null) 0 else 1200)
            onDone()
        }
    }
    val info = current ?: last ?: return
    val ended = current == null
    var showKeypad by remember { mutableStateOf(false) }
    var showReplies by remember { mutableStateOf(false) }
    BackHandler(enabled = showKeypad || showReplies) { showKeypad = false; showReplies = false }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TesseraTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = when {
                    ended -> stringResource(R.string.call_ended)
                    else -> statusText(info)
                },
                fontFamily = TesseraFontFamily,
                fontSize = 16.sp,
                color = TesseraTheme.colors.accent,
            )
            Text(
                text = info.title(LocalContext.current),
                fontFamily = TesseraFontFamily,
                fontWeight = FontWeight.Light,
                fontSize = 40.sp,
                lineHeight = 46.sp,
                color = TesseraTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (info.contact != null && info.number.isNotBlank()) {
                Text(
                    text = info.number,
                    fontFamily = TesseraFontFamily,
                    fontSize = 18.sp,
                    color = TesseraTheme.colors.textSecondary,
                )
            }
            Spacer(Modifier.height(16.dp))
            ContactPhoto(info.contact?.id, size = 180.dp, large = true)
            Spacer(Modifier.weight(1f))
            when {
                ended -> Unit
                info.incoming -> Unit
                showKeypad -> DtmfKeypad(onClose = { showKeypad = false })
                else -> InCallControls(info, onKeypad = { showKeypad = true })
            }
            if (!info.incoming && !ended) {
                WideButton(stringResource(R.string.end_call), TesseraIcons.CallEnd, Modifier.padding(vertical = 12.dp)) { Calls.end() }
            }
        }
        if (info.incoming && !ended) {
            if (showReplies) {
                QuickReplies(info, onClose = { showReplies = false })
            } else {
                AnswerPanel(Modifier.align(Alignment.BottomCenter), onReplies = { showReplies = true })
            }
        }
    }
}

@Composable
private fun statusText(info: CallInfo): String {
    val seconds by produceState(0L, info.connectedAt) {
        while (info.connectedAt > 0) {
            value = (System.currentTimeMillis() - info.connectedAt) / 1000
            delay(500)
        }
    }
    return when (info.state) {
        Call.STATE_RINGING -> stringResource(R.string.incoming_call)
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_NEW -> stringResource(R.string.calling)
        Call.STATE_HOLDING -> stringResource(R.string.on_hold)
        Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> stringResource(R.string.call_ended)
        else -> if (info.connectedAt > 0) "%d:%02d".format(seconds / 60, seconds % 60) else ""
    }
}

@Composable
private fun InCallControls(info: CallInfo, onKeypad: () -> Unit) {
    val audio by Calls.audio.collectAsState()
    var choosingRoute by remember { mutableStateOf(false) }
    val hasBluetooth = audio.supportedRoutes and CallAudioState.ROUTE_BLUETOOTH != 0
    val hasHeadset = audio.supportedRoutes and CallAudioState.ROUTE_WIRED_HEADSET != 0

    if (choosingRoute) {
        // Only the outputs that are connected now.
        val routes = buildList {
            if (hasHeadset) add(CallAudioState.ROUTE_WIRED_HEADSET to stringResource(R.string.headset)) else add(CallAudioState.ROUTE_EARPIECE to stringResource(R.string.route_phone))
            add(CallAudioState.ROUTE_SPEAKER to stringResource(R.string.speaker))
            if (hasBluetooth) add(CallAudioState.ROUTE_BLUETOOTH to stringResource(R.string.bluetooth))
        }
        Column {
            routes.forEach { (route, label) ->
                Text(
                    text = label,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 28.sp,
                    color = if (audio.route == route) TesseraTheme.colors.accent else TesseraTheme.colors.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { Calls.setRoute(route); choosingRoute = false }
                        .padding(vertical = 8.dp),
                )
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CallButton(TesseraIcons.Mute, stringResource(R.string.mute), audio.muted, Modifier.weight(1f)) { Calls.setMuted(!audio.muted) }
            val routeLabel = when (audio.route) {
                CallAudioState.ROUTE_BLUETOOTH -> stringResource(R.string.bluetooth)
                CallAudioState.ROUTE_WIRED_HEADSET -> stringResource(R.string.headset)
                else -> stringResource(R.string.speaker)
            }
            CallButton(
                if (audio.route == CallAudioState.ROUTE_BLUETOOTH) TesseraIcons.Bluetooth else TesseraIcons.Speaker,
                routeLabel,
                audio.route == CallAudioState.ROUTE_SPEAKER || audio.route == CallAudioState.ROUTE_BLUETOOTH,
                Modifier.weight(1f),
            ) {
                if (hasBluetooth || hasHeadset) {
                    choosingRoute = true
                } else {
                    Calls.setRoute(if (audio.route == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_EARPIECE else CallAudioState.ROUTE_SPEAKER)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CallButton(TesseraIcons.Keypad, stringResource(R.string.keypad), false, Modifier.weight(1f), onClick = onKeypad)
            CallButton(TesseraIcons.Pause, stringResource(R.string.hold), info.state == Call.STATE_HOLDING, Modifier.weight(1f)) { Calls.toggleHold() }
        }
    }
}

@Composable
private fun CallButton(icon: Int, label: String, checked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = TesseraTheme.colors
    Row(
        modifier = modifier
            .background(if (checked) colors.accent else colors.chrome)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(icon), null, tint = if (checked) colors.textOnAccent else colors.textPrimary, modifier = Modifier.size(22.dp))
        Text(label, fontFamily = TesseraFontFamily, fontSize = 18.sp, color = if (checked) colors.textOnAccent else colors.textPrimary)
    }
}

@Composable
private fun WideButton(label: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = TesseraTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.accent)
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, tint = colors.textOnAccent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.size(10.dp))
        Text(label, fontFamily = TesseraFontFamily, fontSize = 20.sp, color = colors.textOnAccent)
    }
}

/**
 * The incoming call's answer panel: a strip to swipe up first (so a pocket can't answer), which
 * then shows answer, ignore and text reply.
 */
@Composable
private fun AnswerPanel(modifier: Modifier, onReplies: () -> Unit) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val travel = with(density) { 160.dp.toPx() }
    val lift = remember { Animatable(0f) }
    val open = lift.value >= travel - 1f
    val colors = TesseraTheme.colors

    Column(modifier.fillMaxWidth()) {
        if (open) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WideButton(stringResource(R.string.answer), TesseraIcons.Phone) { Calls.answer() }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CallButton(TesseraIcons.CallEnd, stringResource(R.string.ignore), false, Modifier.weight(1f)) { Calls.end() }
                    CallButton(TesseraIcons.Chat, stringResource(R.string.text_reply), false, Modifier.weight(1f), onClick = onReplies)
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, -lift.value.roundToInt()) }
                    .background(colors.chrome)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta -> scope.launch { lift.snapTo((lift.value - delta).coerceIn(0f, travel)) } },
                        onDragStopped = {
                            scope.launch { if (lift.value > travel * 0.4f) lift.animateTo(travel) else lift.animateTo(0f) }
                        },
                    )
                    .padding(vertical = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.swipe_answer), fontFamily = TesseraFontFamily, fontSize = 20.sp, color = colors.textPrimary)
            }
        }
    }
}

/** Decline with a text: by SMS to any number, or by WhatsApp when the caller has it. */
@Composable
private fun QuickReplies(info: CallInfo, onClose: () -> Unit) {
    val context = LocalContext.current
    val replies = remember { PhonePrefs.replies(context) }
    val waNumber by produceState<String?>(null, info.contact?.id) {
        val id = info.contact?.id ?: return@produceState
        value = withContext(Dispatchers.IO) {
            Contacts.whatsAppNumber(context, id)?.takeIf { Contacts.hasWhatsAppInstalled(context) }
        }
    }
    var useWhatsApp by remember { mutableStateOf(false) }
    val colors = TesseraTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(16.dp),
    ) {
        Text(stringResource(R.string.text_reply), fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 40.sp, color = colors.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            ChannelTab("sms", !useWhatsApp) { useWhatsApp = false }
            if (waNumber != null) ChannelTab(stringResource(R.string.whatsapp), useWhatsApp) { useWhatsApp = true }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            replies.forEach { reply ->
                Text(
                    text = reply,
                    fontFamily = TesseraFontFamily,
                    fontWeight = FontWeight.Light,
                    fontSize = 24.sp,
                    color = colors.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val wa = waNumber
                            Calls.end()
                            if (useWhatsApp && wa != null) {
                                openUnlocked(context) { context.startActivity(QuickReply.whatsAppIntent(wa, reply)) }
                            } else if (info.number.isNotBlank()) {
                                val sent = QuickReply.sms(info.number, reply)
                                Toast.makeText(context, context.getString(if (sent) R.string.text_sent else R.string.text_not_sent), Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(vertical = 10.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.cancel),
            fontFamily = TesseraFontFamily,
            fontSize = 20.sp,
            color = colors.accent,
            modifier = Modifier.clickable(onClick = onClose).padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun ChannelTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        fontFamily = TesseraFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 24.sp,
        color = if (selected) TesseraTheme.colors.textPrimary else TesseraTheme.colors.textTertiary,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

// WhatsApp can't open over the lock screen: ask Android to unlock first.
private fun openUnlocked(context: android.content.Context, open: () -> Unit) {
    val activity = context as? android.app.Activity
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    if (activity == null || keyguard?.isKeyguardLocked != true) {
        open()
        return
    }
    keyguard.requestDismissKeyguard(
        activity,
        object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = open()
        },
    )
}

/** Tones during a call, for menus that ask "press 1 for…". */
@Composable
private fun DtmfKeypad(onClose: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    Column {
        Text(typed, fontFamily = TesseraFontFamily, fontWeight = FontWeight.Light, fontSize = 32.sp, color = TesseraTheme.colors.textPrimary, maxLines = 1)
        Keypad(onKey = { key -> typed += key; Calls.tone(key) })
        Text(
            text = stringResource(R.string.hide_keypad),
            fontFamily = TesseraFontFamily,
            fontSize = 18.sp,
            color = TesseraTheme.colors.accent,
            modifier = Modifier.clickable(onClick = onClose).padding(vertical = 8.dp),
        )
    }
}
