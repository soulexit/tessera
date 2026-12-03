package tessera.launcher

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppNotificationState(
    val count: Int = 0,
    val lastTitle: String? = null,
    val lastText: String? = null,
)

object NotificationStore {
    private val _notifications = MutableStateFlow<Map<String, AppNotificationState>>(emptyMap())
    val notifications: StateFlow<Map<String, AppNotificationState>> = _notifications.asStateFlow()

    fun update(active: Array<StatusBarNotification>) {
        val grouped = active
            .filter { !it.isOngoing }
            .groupBy { it.packageName }

        val map = grouped.mapValues { (_, sbns) ->
            val latest = sbns.maxByOrNull { it.postTime }
            val extras = latest?.notification?.extras
            AppNotificationState(
                count = sbns.size,
                lastTitle = extras?.getCharSequence("android.title")?.toString(),
                lastText = extras?.getCharSequence("android.text")?.toString(),
            )
        }
        _notifications.value = map
    }
}

class TesseraNotificationService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        NotificationStore.update(activeNotifications)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        NotificationStore.update(activeNotifications)
    }

    override fun onListenerConnected() {
        NotificationStore.update(activeNotifications)
    }
}
