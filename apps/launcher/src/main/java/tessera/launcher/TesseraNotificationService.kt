package tessera.launcher

import android.app.ActivityOptions
import android.app.Notification
import android.content.ComponentName
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppNotificationState(
    val count: Int = 0,
    val lastTitle: String? = null,
    val lastText: String? = null,
)

/** One notification as the action center shows it. */
data class ActiveNotification(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val smallIcon: Icon?,
    val contentIntent: PendingIntent?,
    val autoCancel: Boolean,
    val category: String?,
    /** Can't be cleared: a call, a ringing alarm, USB mode, a download. Not counted on tiles. */
    val ongoing: Boolean = false,
)

/** What the lock screen counts, like Windows Phone's: missed calls, messages, emails. */
data class LockScreenCounts(val calls: Int = 0, val messages: Int = 0, val emails: Int = 0)

/** Notifications from the listener service, for tiles, the action center and the lock screen. */
object NotificationStore {
    private val _list = MutableStateFlow<List<ActiveNotification>>(emptyList())

    /** Ongoing ones first (a call, an alarm, USB mode), then the rest newest first; no group summaries. */
    val list: StateFlow<List<ActiveNotification>> = _list.asStateFlow()

    private val _notifications = MutableStateFlow<Map<String, AppNotificationState>>(emptyMap())

    /** Per app, for tile badges and live text. */
    val notifications: StateFlow<Map<String, AppNotificationState>> = _notifications.asStateFlow()

    private val _connected = MutableStateFlow(false)

    /** False until Tessera has notification access and Android has connected the listener. */
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    internal var service: TesseraNotificationService? = null
        set(value) {
            field = value
            _connected.value = value != null
        }

    fun update(active: Array<StatusBarNotification>?) {
        // Like Android's shade, the action center lists ongoing notifications too (a call, a
        // ringing alarm, USB mode): they're the way back to what's running. Tiles count only the rest.
        val listed = active.orEmpty()
            .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .sortedWith(compareByDescending<StatusBarNotification> { it.isOngoing }.thenByDescending { it.postTime })
        val shown = listed.filter { !it.isOngoing || it.notification.category == Notification.CATEGORY_CALL }

        _list.value = listed.map { sbn ->
            val n = sbn.notification
            val extras = n.extras
            ActiveNotification(
                key = sbn.key,
                packageName = sbn.packageName,
                title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
                    ?.toString().orEmpty(),
                postTime = sbn.postTime,
                smallIcon = n.smallIcon,
                contentIntent = n.contentIntent,
                autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
                category = n.category,
                ongoing = sbn.isOngoing,
            )
        }

        _notifications.value = shown.groupBy { it.packageName }.mapValues { (_, sbns) ->
            val extras = sbns.first().notification.extras
            AppNotificationState(
                count = sbns.size,
                lastTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                lastText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            )
        }
    }

    /** Opens what the notification points to, and removes it if its app asked for that. */
    fun open(context: Context, notification: ActiveNotification) {
        val intent = notification.contentIntent
        if (intent != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 34) {
                    // Android 14+ only lets another app's PendingIntent start an activity if we say so.
                    val options = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    intent.send(context, 0, null, null, null, null, options.toBundle())
                } else {
                    intent.send()
                }
            }
        } else {
            context.packageManager.getLaunchIntentForPackage(notification.packageName)
                ?.let { context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        if (notification.autoCancel) service?.cancelNotification(notification.key)
    }

    /** Quiet hours (Do Not Disturb) is on: anything but "all notifications". */
    fun quietHoursOn(): Boolean =
        service?.let { it.currentInterruptionFilter != NotificationListenerService.INTERRUPTION_FILTER_ALL } ?: false

    /** Turns quiet hours on (priority only) or off. False if Tessera has no notification access. */
    fun setQuietHours(on: Boolean): Boolean {
        val listener = service ?: return false
        listener.requestInterruptionFilter(
            if (on) NotificationListenerService.INTERRUPTION_FILTER_PRIORITY else NotificationListenerService.INTERRUPTION_FILTER_ALL,
        )
        return true
    }

    /** Removes the given notifications (swiped away in the action center). */
    fun dismiss(keys: List<String>) {
        val listener = service ?: return
        keys.forEach { runCatching { listener.cancelNotification(it) } }
    }

    /** Clears every notification that can be cleared (as the system shade's "clear all" does). */
    fun clearAll() {
        service?.cancelAllNotifications()
    }

    fun lockScreenCounts(context: Context, list: List<ActiveNotification>): LockScreenCounts {
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        var calls = 0
        var messages = 0
        var emails = 0
        for (n in list) {
            if (n.ongoing) continue
            when {
                n.category == Notification.CATEGORY_MISSED_CALL ||
                    (n.packageName == dialer && n.category != Notification.CATEGORY_CALL) -> calls++
                n.category == Notification.CATEGORY_MESSAGE || n.packageName == sms -> messages++
                n.category == Notification.CATEGORY_EMAIL -> emails++
            }
        }
        return LockScreenCounts(calls, messages, emails)
    }
}

class TesseraNotificationService : NotificationListenerService() {

    companion object {
        /**
         * Asks Android to connect the listener again when access is on but it isn't connected.
         * Some phones (Huawei's EMUI) don't reconnect it after the launcher is updated, which
         * would leave the action center empty until a restart.
         */
        fun rebindIfNeeded(context: Context) {
            if (NotificationStore.connected.value) return
            val component = ComponentName(context, TesseraNotificationService::class.java)
            val enabled = android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?.contains(component.flattenToString()) == true
            if (!enabled) return
            runCatching { requestRebind(component) }
            // EMUI ignores the rebind request; switching the listener off and on again makes
            // Android bind it afresh. Only Tessera's own component is touched.
            val pm = context.packageManager
            runCatching {
                pm.setComponentEnabledSetting(component, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP)
                pm.setComponentEnabledSetting(component, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP)
            }
        }
    }

    override fun onListenerConnected() {
        NotificationStore.service = this
        NotificationStore.update(activeNotifications)
        // Messages that arrived while the listener was away still bring their pictures.
        activeNotifications?.forEach { WhatsAppPhotos.onPosted(this, it) }
    }

    override fun onListenerDisconnected() {
        NotificationStore.service = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        NotificationStore.update(activeNotifications)
        sbn?.let { WhatsAppPhotos.onPosted(this, it) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        NotificationStore.update(activeNotifications)
    }
}
