package tessera.phone

import tessera.core.TesseraLanguage
import androidx.compose.ui.res.stringResource
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tessera.contacts.ContactSummary
import tessera.contacts.Contacts

/** What the call screen shows about the current call. */
data class CallInfo(
    val number: String,
    val contact: ContactSummary?,
    val state: Int,
    /** When the call was answered (wall clock), for the duration; 0 until then. */
    val connectedAt: Long = 0,
) {
    val incoming: Boolean get() = state == Call.STATE_RINGING
    fun title(context: Context): String =
        contact?.name ?: number.ifBlank { TesseraLanguage.string(context, tessera.contacts.R.string.tessera_private_number) }
}

/** Where the call's sound goes, as the in-call screen offers it. */
data class AudioInfo(
    val muted: Boolean = false,
    val route: Int = CallAudioState.ROUTE_EARPIECE,
    val supportedRoutes: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER,
)

/**
 * The calls Android has handed to Tessera (as the default phone app), for the call screen to show
 * and control. One call at a time is shown: the ringing one first, then the active one.
 */
object Calls {
    private val calls = mutableListOf<Call>()
    private val _current = MutableStateFlow<CallInfo?>(null)
    val current: StateFlow<CallInfo?> = _current.asStateFlow()
    private val _audio = MutableStateFlow(AudioInfo())
    val audio: StateFlow<AudioInfo> = _audio.asStateFlow()

    internal var service: TesseraInCallService? = null
    private val connectedAt = mutableMapOf<Call, Long>()
    private val contacts = mutableMapOf<String, ContactSummary?>()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_ACTIVE) connectedAt.getOrPut(call) { System.currentTimeMillis() }
            publish()
        }
    }

    internal fun added(call: Call) {
        calls += call
        call.registerCallback(callback)
        publish()
    }

    internal fun removed(call: Call) {
        call.unregisterCallback(callback)
        calls -= call
        connectedAt -= call
        publish()
    }

    internal fun audioChanged(state: CallAudioState?) {
        state ?: return
        _audio.value = AudioInfo(state.isMuted, state.route, state.supportedRouteMask)
    }

    /** The call to show: ringing first, then active or dialling, then any. */
    private fun shown(): Call? =
        calls.firstOrNull { it.state == Call.STATE_RINGING }
            ?: calls.firstOrNull { it.state == Call.STATE_ACTIVE || it.state == Call.STATE_DIALING || it.state == Call.STATE_CONNECTING }
            ?: calls.firstOrNull()

    private fun publish() {
        val call = shown()
        val service = service
        if (call == null) {
            _current.value = null
            service?.let { Notifications.cancel(it) }
            return
        }
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        val contact = if (service != null) contacts.getOrPut(number) { Contacts.lookup(service, number) } else null
        val info = CallInfo(number, contact, call.state, connectedAt[call] ?: 0)
        _current.value = info
        service?.let { Notifications.show(it, info) }
    }

    fun answer() = shown()?.answer(VideoProfile.STATE_AUDIO_ONLY)

    /** Declines a ringing call, or hangs up. */
    fun end() {
        val call = shown() ?: return
        if (call.state == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
    }

    fun setMuted(muted: Boolean) = service?.setMuted(muted)

    fun setRoute(route: Int) = service?.setAudioRoute(route)

    fun toggleHold() {
        val call = shown() ?: return
        if (call.state == Call.STATE_HOLDING) call.unhold() else call.hold()
    }

    fun tone(digit: Char) {
        val call = shown() ?: return
        call.playDtmfTone(digit)
        call.stopDtmfTone()
    }
}

/** Android binds this while there are calls, once Tessera is the default phone app. */
class TesseraInCallService : InCallService() {
    override fun onCreate() {
        super.onCreate()
        Calls.service = this
    }

    override fun onCallAdded(call: Call) {
        Calls.added(call)
        startActivity(Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onCallRemoved(call: Call) = Calls.removed(call)

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) = Calls.audioChanged(audioState)

    override fun onDestroy() {
        Notifications.cancel(this)
        if (Calls.service === this) Calls.service = null
        super.onDestroy()
    }
}

/**
 * The call's notification: for a ringing call it opens the call screen at once (over the lock
 * screen too); during a call it stays, so the call screen is always one tap away.
 */
internal object Notifications {
    private const val INCOMING = "incoming"
    private const val ONGOING = "ongoing"
    private const val ID = 1

    private fun channels(context: Context): NotificationManager {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(INCOMING, TesseraLanguage.string(context, R.string.ch_incoming), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
        )
        manager.createNotificationChannel(NotificationChannel(ONGOING, TesseraLanguage.string(context, R.string.ch_ongoing), NotificationManager.IMPORTANCE_LOW))
        return manager
    }

    fun show(context: Context, info: CallInfo) {
        val manager = channels(context)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(context, if (info.incoming) INCOMING else ONGOING)
            .setSmallIcon(tessera.core.R.drawable.ic_tessera_phone)
            .setContentTitle(info.title(context))
            .setContentText(TesseraLanguage.string(context, if (info.incoming) R.string.incoming_call else R.string.in_progress))
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(open)
        if (info.incoming) builder.setFullScreenIntent(open, true)
        if (info.connectedAt > 0) builder.setUsesChronometer(true).setWhen(info.connectedAt)
        runCatching { manager.notify(ID, builder.build()) }
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }
}
