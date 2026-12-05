package tessera.clock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime

/** What's ringing now: an alarm (with its id) or the timer. */
data class Ringing(val kind: String, val alarmId: Int, val title: String, val time: LocalTime, val snoozeMinutes: Int?)

/** Fired by Android's alarm clock: turns off a one-time alarm, schedules a repeating one's next day, and rings. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra(AlarmScheduler.EXTRA_KIND) ?: return
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val ringing = when (kind) {
            AlarmScheduler.KIND_TIMER -> {
                TimerStore(context).finished()
                Ringing(kind, 0, context.tr(R.string.timer), LocalTime.now(), snoozeMinutes = null)
            }
            else -> {
                val store = AlarmStore(context)
                val alarm = store.get(id) ?: return
                if (kind == AlarmScheduler.KIND_ALARM) {
                    // A one-time alarm turns itself off; a repeating one waits for its next day.
                    val after = if (alarm.repeats) alarm else store.save(alarm.copy(enabled = false))
                    AlarmScheduler.schedule(context, after)
                }
                Ringing(kind, alarm.id, alarm.name.ifBlank { context.tr(R.string.alarm) }, alarm.time, alarm.snoozeMinutes)
            }
        }
        RingService.start(context, ringing)
    }
}

/** After a reboot, a clock change or an update, Android forgets alarms; put them back. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmScheduler.scheduleAll(context)
        val timer = TimerStore(context)
        timer.endsAt()?.let { AlarmScheduler.setTimer(context, it) }
        TimerNotification.update(context, timer)
    }
}

/**
 * Plays the alarm (as an alarm, so it's heard in silent mode and Tessera's lock screen steps aside),
 * vibrates, and shows a notification whose full-screen page is [RingActivity]. Stops by itself
 * after the time chosen in settings, as a phone alarm does.
 */
class RingService : Service() {
    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val giveUp = Runnable { stopRinging() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISMISS -> stopRinging()
            ACTION_SNOOZE -> {
                _ringing.value?.let { ring ->
                    AlarmStore(this).get(ring.alarmId)?.let { AlarmScheduler.snooze(this, it) }
                }
                stopRinging()
            }
            else -> intent?.let { ring(readRinging(it)) }
        }
        return START_NOT_STICKY
    }

    private fun ring(ringing: Ringing) {
        _ringing.value = ringing
        val notification = notification(ringing)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        val prefs = ClockPrefs(this)
        playSound(ringing, prefs.rampSeconds)
        if (prefs.vibrate) vibrator()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 600), 0))
        // Open the ringing page straight away when Android allows it; otherwise the full-screen
        // notification does (always, when the phone is locked).
        runCatching { startActivity(Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        handler.removeCallbacks(giveUp)
        handler.postDelayed(giveUp, prefs.silenceAfterMinutes * 60_000L)
    }

    private fun playSound(ringing: Ringing, rampSeconds: Int) {
        player?.release()
        handler.removeCallbacks(louder)
        // The alarm's own sound, else the one chosen in settings, else the phone's.
        // The alarm's own sound, else the one chosen in settings, else the phone's. A file that
        // can't be played any more (deleted, or its permission gone) falls back to the phone's,
        // so an alarm never rings silently.
        val chosen = (ringing.takeIf { it.kind != AlarmScheduler.KIND_TIMER }?.let { AlarmStore(this).get(it.alarmId)?.sound }
            ?: ClockPrefs(this).alarmSound)
            ?.let(Uri::parse)
        val fallbacks = listOfNotNull(
            chosen,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            Settings.System.DEFAULT_ALARM_ALERT_URI,
        ).distinct()
        player = fallbacks.firstNotNullOfOrNull { play(it, rampSeconds) }
        if (rampSeconds > 0) {
            rampStartedAt = System.currentTimeMillis()
            rampMs = rampSeconds * 1000L
            handler.post(louder)
        }
    }

    private fun play(sound: Uri, rampSeconds: Int): MediaPlayer? {
        val p = MediaPlayer()
        return runCatching {
            p.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(this@RingService, sound)
                isLooping = true
                setWakeMode(this@RingService, PowerManager.PARTIAL_WAKE_LOCK)
                prepare()
                if (rampSeconds > 0) setVolume(RAMP_START, RAMP_START)
                start()
            }
        }.onFailure { p.release() }.getOrNull()
    }

    // Gradually louder: from quiet to full over the chosen time, a step every half second.
    private var rampStartedAt = 0L
    private var rampMs = 0L
    private val louder = object : Runnable {
        override fun run() {
            val p = player ?: return
            val f = ((System.currentTimeMillis() - rampStartedAt).toFloat() / rampMs).coerceIn(0f, 1f)
            val v = RAMP_START + (1f - RAMP_START) * f
            runCatching { p.setVolume(v, v) }
            if (f < 1f) handler.postDelayed(this, 500)
        }
    }

    private fun stopRinging() {
        handler.removeCallbacks(giveUp)
        handler.removeCallbacks(louder)
        player?.release()
        player = null
        vibrator()?.cancel()
        _ringing.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(giveUp)
        handler.removeCallbacks(louder)
        player?.release()
        vibrator()?.cancel()
        _ringing.value = null
        super.onDestroy()
    }

    private fun notification(ringing: Ringing): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, tr(R.string.ch_alarms), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // the service plays the sound itself, looping
                enableVibration(false)
            },
        )
        val page = PendingIntent.getActivity(
            this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(tessera.core.TesseraIcons.Alarm)
            .setContentTitle(ringing.title)
            .setContentText(timeText(this, ringing.time))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setFullScreenIntent(page, true)
            .setContentIntent(page)
        if (ringing.snoozeMinutes != null) {
            builder.addAction(Notification.Action.Builder(null, tr(R.string.snooze), serviceIntent(this, ACTION_SNOOZE)).build())
        }
        builder.addAction(Notification.Action.Builder(null, tr(R.string.dismiss), serviceIntent(this, ACTION_DISMISS)).build())
        return builder.build()
    }

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }

    companion object {
        const val ACTION_SNOOZE = "tessera.clock.SNOOZE"
        const val ACTION_DISMISS = "tessera.clock.DISMISS"
        private const val CHANNEL = "alarms"
        private const val NOTIFICATION_ID = 1
        private const val RAMP_START = 0.08f

        private val _ringing = MutableStateFlow<Ringing?>(null)

        /** What's ringing now, for the ringing page; null when nothing is. */
        val ringing: StateFlow<Ringing?> = _ringing.asStateFlow()

        fun start(context: Context, ringing: Ringing) {
            context.startForegroundService(
                Intent(context, RingService::class.java)
                    .putExtra("kind", ringing.kind)
                    .putExtra("id", ringing.alarmId)
                    .putExtra("title", ringing.title)
                    .putExtra("time", ringing.time.toString())
                    .putExtra("snooze", ringing.snoozeMinutes ?: -1),
            )
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, RingService::class.java).setAction(action))
        }

        private fun serviceIntent(context: Context, action: String): PendingIntent = PendingIntent.getService(
            context, action.hashCode(), Intent(context, RingService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )

        private fun readRinging(intent: Intent) = Ringing(
            kind = intent.getStringExtra("kind") ?: AlarmScheduler.KIND_ALARM,
            alarmId = intent.getIntExtra("id", 0),
            title = intent.getStringExtra("title") ?: "alarm",
            time = intent.getStringExtra("time")?.let(LocalTime::parse) ?: LocalTime.now(),
            snoozeMinutes = intent.getIntExtra("snooze", -1).takeIf { it > 0 },
        )
    }
}
