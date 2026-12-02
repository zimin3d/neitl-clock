package com.neitl.clock.util

import com.neitl.clock.data.AlarmItem
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object ClockUtils {

    val DAY_LABELS = arrayOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС")
    val WEEKDAYS = setOf(1, 2, 3, 4, 5)
    val WEEKENDS = setOf(6, 7)
    val ALL_DAYS = setOf(1, 2, 3, 4, 5, 6, 7)

    const val MAX_TIMER_MILLIS = 24L * 60L * 60L * 1000L

    fun calendarDayToIso(calendarDayOfWeek: Int): Int =
        if (calendarDayOfWeek == Calendar.SUNDAY) 7 else calendarDayOfWeek - 1

    /**
     * Computes the next trigger epoch millis strictly after [nowMillis] for an alarm
     * at [hour]:[minute] with optional ISO [repeatDays] (1=Mon..7=Sun).
     */
    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        repeatDays: Set<Int>,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val validDays = repeatDays.filter { it in 1..7 }.toSet()

        val base = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, safeMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (validDays.isEmpty()) {
            if (base.timeInMillis <= nowMillis) {
                base.add(Calendar.DAY_OF_YEAR, 1)
            }
            return base.timeInMillis
        }

        for (offset in 0..7) {
            val candidate = (base.clone() as Calendar).apply {
                if (offset > 0) add(Calendar.DAY_OF_YEAR, offset)
            }
            val isoDay = calendarDayToIso(candidate.get(Calendar.DAY_OF_WEEK))
            if (isoDay in validDays && candidate.timeInMillis > nowMillis) {
                return candidate.timeInMillis
            }
        }

        base.add(Calendar.DAY_OF_YEAR, 1)
        return base.timeInMillis
    }

    fun computeSnoozeTriggerMillis(nowMillis: Long, snoozeMinutes: Int = 5): Long {
        val mins = snoozeMinutes.coerceIn(1, 60)
        return nowMillis + mins * 60_000L
    }

    fun formatTime(hour: Int, minute: Int): String =
        String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun formatRepeatDays(repeatDays: Set<Int>): String {
        val valid = repeatDays.filter { it in 1..7 }.toSet()
        return when {
            valid.isEmpty() -> "ОДИН РАЗ"
            valid == ALL_DAYS -> "КАЖДЫЙ ДЕНЬ"
            valid == WEEKDAYS -> "БУДНИ"
            valid == WEEKENDS -> "ВЫХОДНЫЕ"
            else -> valid.sorted().joinToString(" ") { DAY_LABELS[it - 1] }
        }
    }

    fun formatCountdown(diffMillis: Long): String {
        if (diffMillis <= 0L) return "сейчас"
        if (diffMillis < 60_000L) return "через <1м"
        val totalMinutes = diffMillis / 60_000L
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val mins = totalMinutes % 60L
        return when {
            days > 0L && hours > 0L -> "через ${days}д ${hours}ч"
            days > 0L -> "через ${days}д"
            hours > 0L && mins > 0L -> "через ${hours}ч ${mins}м"
            hours > 0L -> "через ${hours}ч"
            else -> "через ${mins}м"
        }
    }

    fun formatTimerMillis(millis: Long): String {
        val clamped = millis.coerceAtLeast(0L)
        val totalSec = if (clamped == 0L) 0L else (clamped + 999L) / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Parses manual timer input: "MM:SS", "HH:MM:SS", or plain minutes "MM".
     * Returns null if invalid or <= 0 or > 24h.
     */
    fun parseTimerInput(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(":")
        val totalSeconds: Long = when (parts.size) {
            1 -> {
                val mins = parts[0].toLongOrNull() ?: return null
                if (mins <= 0L) return null
                mins * 60L
            }
            2 -> {
                val mins = parts[0].toLongOrNull() ?: return null
                val secs = parts[1].toLongOrNull() ?: return null
                if (mins < 0L || secs < 0L || secs > 59L) return null
                mins * 60L + secs
            }
            3 -> {
                val hrs = parts[0].toLongOrNull() ?: return null
                val mins = parts[1].toLongOrNull() ?: return null
                val secs = parts[2].toLongOrNull() ?: return null
                if (hrs < 0L || mins < 0L || mins > 59L || secs < 0L || secs > 59L) return null
                hrs * 3600L + mins * 60L + secs
            }
            else -> return null
        }
        if (totalSeconds <= 0L) return null
        val millis = totalSeconds * 1000L
        return if (millis > MAX_TIMER_MILLIS) null else millis
    }

    fun formatStopwatchMillis(millis: Long): String {
        val clamped = millis.coerceAtLeast(0L)
        val centis = (clamped / 10L) % 100L
        val totalSec = clamped / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%02d", hours, minutes, seconds, centis)
        } else {
            String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
        }
    }

    fun alarmsToJson(alarms: List<AlarmItem>): String {
        val arr = JSONArray()
        for (alarm in alarms) {
            val daysArr = JSONArray()
            alarm.repeatDays.filter { it in 1..7 }.sorted().forEach { daysArr.put(it) }
            val obj = JSONObject()
                .put("id", alarm.id)
                .put("hour", alarm.hour.coerceIn(0, 23))
                .put("minute", alarm.minute.coerceIn(0, 59))
                .put("days", daysArr)
                .put("label", alarm.label.take(64))
                .put("enabled", alarm.enabled)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun alarmsFromJson(json: String?): List<AlarmItem> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            val result = ArrayList<AlarmItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optInt("id", -1)
                if (id <= 0) continue
                val hour = obj.optInt("hour", -1)
                val minute = obj.optInt("minute", -1)
                if (hour !in 0..23 || minute !in 0..59) continue
                val daysArr = obj.optJSONArray("days")
                val days = LinkedHashSet<Int>()
                if (daysArr != null) {
                    for (j in 0 until daysArr.length()) {
                        val d = daysArr.optInt(j, -1)
                        if (d in 1..7) days.add(d)
                    }
                }
                val label = obj.optString("label", "").take(64)
                val enabled = obj.optBoolean("enabled", true)
                result.add(AlarmItem(id, hour, minute, days, label, enabled))
            }
            result.sortedWith(compareBy<AlarmItem> { it.hour }.thenBy { it.minute }.thenBy { it.id })
        } catch (_: Exception) {
            emptyList()
        }
    }
}
