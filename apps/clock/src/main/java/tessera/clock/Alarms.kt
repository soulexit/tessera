package tessera.clock

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * One alarm, as Windows Phone's Alarms app had it: a time, the days it repeats (none: once),
 * a name, a sound and a snooze length.
 */
data class Alarm(
    val id: Int,
    val time: LocalTime,
    val days: Set<DayOfWeek> = emptySet(),
    val name: String = "",
    val enabled: Boolean = true,
    /** A ringtone URI, or null for the phone's default alarm sound. */
    val sound: String? = null,
    val snoozeMinutes: Int = 10,
) {
    /** When it next rings after [after], or null if it's off. */
    fun nextRing(after: LocalDateTime = LocalDateTime.now()): LocalDateTime? {
        if (!enabled) return null
        for (offset in 0..7L) {
            val day = after.toLocalDate().plusDays(offset)
            val at = day.atTime(time)
            if (!at.isAfter(after)) continue
            if (days.isEmpty() || day.dayOfWeek in days) return at
        }
        return null
    }

    val repeats: Boolean get() = days.isNotEmpty()
}

/** The alarms, kept as JSON in the app's private storage. */
class AlarmStore(context: Context) {
    private val prefs = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    fun all(): List<Alarm> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        (0 until array.length()).map { decode(array.getJSONObject(it)) }
    }.getOrDefault(emptyList()).sortedBy { it.time }

    fun get(id: Int): Alarm? = all().firstOrNull { it.id == id }

    /** Saves [alarm] (a new one gets an id), returning it as stored. */
    fun save(alarm: Alarm): Alarm {
        val others = all().filterNot { it.id == alarm.id }
        val stored = if (alarm.id == NEW) alarm.copy(id = (others.maxOfOrNull { it.id } ?: 0) + 1) else alarm
        write(others + stored)
        return stored
    }

    fun delete(id: Int) = write(all().filterNot { it.id == id })

    private fun write(alarms: List<Alarm>) {
        val array = JSONArray()
        alarms.forEach { array.put(encode(it)) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private fun encode(a: Alarm) = JSONObject()
        .put("id", a.id)
        .put("time", a.time.toString())
        .put("days", JSONArray(a.days.map { it.value }))
        .put("name", a.name)
        .put("enabled", a.enabled)
        .put("sound", a.sound ?: JSONObject.NULL)
        .put("snooze", a.snoozeMinutes)

    private fun decode(o: JSONObject): Alarm {
        val days = o.optJSONArray("days")
        return Alarm(
            id = o.getInt("id"),
            time = LocalTime.parse(o.getString("time")),
            days = (0 until (days?.length() ?: 0)).map { DayOfWeek.of(days!!.getInt(it)) }.toSet(),
            name = o.optString("name"),
            enabled = o.optBoolean("enabled", true),
            sound = o.optString("sound").takeIf { it.isNotEmpty() && it != "null" },
            snoozeMinutes = o.optInt("snooze", 10),
        )
    }

    companion object {
        const val NEW = 0
        private const val KEY = "alarms"
    }
}

fun LocalDateTime.toEpochMilli(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

