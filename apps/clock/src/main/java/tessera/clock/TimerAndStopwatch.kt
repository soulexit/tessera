package tessera.clock

import android.content.Context
import android.text.format.DateFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The timer: running (it ends at a wall-clock time, also set as an Android alarm so it rings when the
 * app isn't open), paused with time left, or set but not started.
 */
class TimerStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("timer", Context.MODE_PRIVATE)

    /** The length last chosen, so the wheels start there. */
    fun durationMs(): Long = prefs.getLong("duration", 5 * 60_000L)

    fun endsAt(): Long? = prefs.getLong("ends_at", 0).takeIf { it > 0 }

    fun pausedLeftMs(): Long? = prefs.getLong("paused_left", 0).takeIf { it > 0 }

    fun start(durationMs: Long) {
        val endsAt = System.currentTimeMillis() + durationMs
        prefs.edit().putLong("duration", durationMs).putLong("ends_at", endsAt).remove("paused_left").apply()
        AlarmScheduler.setTimer(context, endsAt)
        TimerNotification.update(context, this)
    }

    fun pause() {
        val left = (endsAt() ?: return) - System.currentTimeMillis()
        prefs.edit().remove("ends_at").putLong("paused_left", left.coerceAtLeast(1)).apply()
        AlarmScheduler.cancelTimer(context)
        TimerNotification.update(context, this)
    }

    fun resume() {
        val left = pausedLeftMs() ?: return
        val endsAt = System.currentTimeMillis() + left
        prefs.edit().putLong("ends_at", endsAt).remove("paused_left").apply()
        AlarmScheduler.setTimer(context, endsAt)
        TimerNotification.update(context, this)
    }

    fun reset() {
        prefs.edit().remove("ends_at").remove("paused_left").apply()
        AlarmScheduler.cancelTimer(context)
        TimerNotification.update(context, this)
    }

    /** Called when it rings. */
    fun finished() {
        prefs.edit().remove("ends_at").remove("paused_left").apply()
        TimerNotification.update(context, this)
    }
}

/** The stopwatch, kept across closing the app: time from earlier runs, the current run's start, and laps. */
class StopwatchStore(context: Context) {
    private val prefs = context.getSharedPreferences("stopwatch", Context.MODE_PRIVATE)

    /** Wall-clock start of the current run, or null when stopped. */
    fun runningSince(): Long? = prefs.getLong("since", 0).takeIf { it > 0 }

    fun elapsedMs(now: Long = System.currentTimeMillis()): Long =
        prefs.getLong("banked", 0) + (runningSince()?.let { now - it } ?: 0)

    /** Lap totals, oldest first. */
    fun laps(): List<Long> = prefs.getString("laps", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    fun start() = prefs.edit().putLong("since", System.currentTimeMillis()).apply()

    fun stop() {
        prefs.edit().putLong("banked", elapsedMs()).remove("since").apply()
    }

    fun lap() = prefs.edit().putString("laps", (laps() + elapsedMs()).joinToString(",")).apply()

    fun reset() = prefs.edit().clear().apply()
}

/** A time of day the way the user wants it (Tessera Settings' clock format, else the phone's). */
fun timeText(context: Context, time: LocalTime, use24Hour: Boolean = DateFormat.is24HourFormat(context)): String =
    time.format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a")).lowercase(Locale.getDefault())

/** 1:05:09 or 05:09 for a timer. */
fun durationText(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** 01:05.42 for a stopwatch, with hundredths. */
fun stopwatchText(ms: Long): String {
    val h = ms / 3_600_000
    val m = ms % 3_600_000 / 60_000
    val s = ms % 60_000 / 1000
    val cs = ms % 1000 / 10
    return if (h > 0) "%d:%02d:%02d.%02d".format(h, m, s, cs) else "%02d:%02d.%02d".format(m, s, cs)
}
