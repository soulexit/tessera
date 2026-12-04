package tessera.clock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime

/**
 * Puts alarms, snoozes and the timer into Android's alarm clock (exact, wakes the phone, and shows
 * as the next alarm in Android and on Tessera's lock screen and tile).
 */
object AlarmScheduler {
    const val EXTRA_KIND = "kind"
    const val EXTRA_ID = "id"
    const val KIND_ALARM = "alarm"
    const val KIND_SNOOZE = "snooze"
    const val KIND_TIMER = "timer"

    // Each kind keeps its own request codes so they never replace each other.
    private const val SNOOZE_OFFSET = 100_000
    private const val TIMER_CODE = 200_000

    /** Schedules every alarm that's on, and cancels the ones that are off. */
    fun scheduleAll(context: Context) {
        AlarmStore(context).all().forEach { schedule(context, it) }
    }

    fun schedule(context: Context, alarm: Alarm) {
        val at = alarm.nextRing()
        if (at == null) cancel(context, alarm.id) else set(context, at, alarm.id, KIND_ALARM, alarm.id)
    }

    fun cancel(context: Context, alarmId: Int) {
        alarmManager(context).cancel(operation(context, alarmId, KIND_ALARM, alarmId))
        alarmManager(context).cancel(operation(context, SNOOZE_OFFSET + alarmId, KIND_SNOOZE, alarmId))
    }

    fun snooze(context: Context, alarm: Alarm) {
        set(context, LocalDateTime.now().plusMinutes(alarm.snoozeMinutes.toLong()), SNOOZE_OFFSET + alarm.id, KIND_SNOOZE, alarm.id)
    }

    fun setTimer(context: Context, endsAtMillis: Long) {
        alarmManager(context).setAlarmClock(
            AlarmManager.AlarmClockInfo(endsAtMillis, showIntent(context)),
            operation(context, TIMER_CODE, KIND_TIMER, 0),
        )
    }

    fun cancelTimer(context: Context) = alarmManager(context).cancel(operation(context, TIMER_CODE, KIND_TIMER, 0))

    private fun set(context: Context, at: LocalDateTime, code: Int, kind: String, alarmId: Int) {
        alarmManager(context).setAlarmClock(
            AlarmManager.AlarmClockInfo(at.toEpochMilli(), showIntent(context)),
            operation(context, code, kind, alarmId),
        )
    }

    private fun operation(context: Context, code: Int, kind: String, alarmId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_KIND, kind).putExtra(EXTRA_ID, alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    // What Android opens when the user taps the next alarm in its own UI.
    private fun showIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, ClockActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)
}
