package tessera.clock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import tessera.core.TesseraIcons

/**
 * The timer's ongoing notification while it runs (counting down) or is paused, with pause or
 * resume and reset, so it can be watched and stopped without opening the app.
 */
object TimerNotification {
    private const val CHANNEL = "timer"
    private const val ID = 2
    const val ACTION_PAUSE = "tessera.clock.TIMER_PAUSE"
    const val ACTION_RESUME = "tessera.clock.TIMER_RESUME"
    const val ACTION_RESET = "tessera.clock.TIMER_RESET"

    /** Shows the timer as [store] has it, or removes the notification when it isn't set. */
    fun update(context: Context, store: TimerStore) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val endsAt = store.endsAt()
        val pausedLeft = store.pausedLeftMs()
        if (endsAt == null && pausedLeft == null) {
            manager.cancel(ID)
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.tr(R.string.ch_timer), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, ClockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(TesseraIcons.Alarm)
            .setContentTitle(context.tr(R.string.timer))
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
        if (endsAt != null) {
            // Android counts it down itself, so nothing has to run to keep it current.
            builder.setWhen(endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                // Also said in words, for shells (like Tessera's action center) that show no countdown.
                .setContentText(context.tr(R.string.ends_at, timeText(context, java.time.Instant.ofEpochMilli(endsAt).atZone(java.time.ZoneId.systemDefault()).toLocalTime(), tessera.core.TesseraSettings.read(context).use24Hour(context))))
                .addAction(action(context, ACTION_PAUSE, context.tr(R.string.pause)))
        } else {
            builder.setShowWhen(false).setContentText(context.tr(R.string.paused_left, durationText(pausedLeft ?: 0)))
                .addAction(action(context, ACTION_RESUME, context.tr(R.string.resume)))
        }
        builder.addAction(action(context, ACTION_RESET, context.tr(R.string.reset)))
        runCatching { manager.notify(ID, builder.build()) }
    }

    private fun action(context: Context, action: String, label: String) = Notification.Action.Builder(
        null,
        label,
        PendingIntent.getBroadcast(
            context, action.hashCode(), Intent(context, TimerActionReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        ),
    ).build()
}

/** The timer notification's buttons. */
class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val timer = TimerStore(context)
        when (intent.action) {
            TimerNotification.ACTION_PAUSE -> timer.pause()
            TimerNotification.ACTION_RESUME -> timer.resume()
            TimerNotification.ACTION_RESET -> timer.reset()
        }
    }
}
