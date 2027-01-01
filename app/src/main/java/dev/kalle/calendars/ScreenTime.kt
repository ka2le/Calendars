package dev.kalle.calendars

import android.app.AppOpsManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.*

data class ScreenDay(val hours: List<Long?>) {
    val total get() = hours.filterNotNull().sum()
    fun label() = "%d:%02d".format(total / 3600000, total / 60000 % 60)
}

data class ScreenChange(val time: Long, val interactive: Boolean)

/** Split the union of interactive intervals at local clock boundaries. Do not assign zero
 * to hours before the first retained observation or to hours which haven't happened yet. */
fun screenDays(changes: List<ScreenChange>, now: Long, zone: ZoneId): Map<LocalDate, ScreenDay> {
    val days = mutableMapOf<LocalDate, MutableList<Long?>>()
    changes.forEachIndexed { index, change ->
        var cursor = change.time
        val stop = minOf(now, changes.getOrNull(index + 1)?.time ?: now)
        while (cursor < stop) {
            val local = Instant.ofEpochMilli(cursor).atZone(zone)
            val hour = local.hour
            val next = minOf(stop, local.withMinute(0).withSecond(0).withNano(0).plusHours(1)
                .toInstant().toEpochMilli().coerceAtLeast(cursor + 1))
            val hours = days.getOrPut(local.toLocalDate()) { MutableList(24) { null } }
            hours[hour] = (hours[hour] ?: 0L) + if (change.interactive) next - cursor else 0L
            cursor = next
        }
    }
    return days.mapValues { ScreenDay(it.value) }
}

@Suppress("DEPRECATION")
fun Context.usageAllowed() = getSystemService(AppOpsManager::class.java)
    .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED

fun Context.screenHistory(zone: ZoneId): Map<LocalDate, ScreenDay> {
    val now = System.currentTimeMillis()
    val events = getSystemService(UsageStatsManager::class.java).queryEvents(now - 45L * 86400000, now)
    val changes = mutableListOf<ScreenChange>()
    val event = Event()
    while (events != null && events.hasNextEvent()) {
        events.getNextEvent(event)
        when (event.eventType) {
            Event.SCREEN_INTERACTIVE -> changes += ScreenChange(event.timeStamp, true)
            Event.SCREEN_NON_INTERACTIVE, Event.DEVICE_SHUTDOWN, Event.DEVICE_STARTUP ->
                changes += ScreenChange(event.timeStamp, false)
        }
    }
    // Android retains detailed events for only a few days. Keep completed hourly totals
    // locally, keyed by time zone. Never store package names or application history.
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val prefs = getSharedPreferences("screen-totals", 0)
    val edit = prefs.edit()
    val days = mutableMapOf<LocalDate, ScreenDay>()
    prefs.all.forEach { (key, value) ->
        val date = LocalDate.parse(key.substringBefore('|'))
        if (date < today.minusDays(92)) edit.remove(key)
        else if (key == "$date|$zone" && date < today)
            days[date] = ScreenDay(value.toString().split(",").map { it.toLongOrNull() })
    }
    val observed = screenDays(changes, now, zone)
    val first = observed.keys.minOrNull()
    observed.forEach { (date, data) ->
        if (date != first || date !in days) days[date] = data
        if (date != first && date < today)
            edit.putString("$date|$zone", data.hours.joinToString(",") { it?.toString().orEmpty() })
    }
    edit.apply()
    return days
}
