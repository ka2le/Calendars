package dev.kalle.calendars

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A timed occurrence clipped to one display day, with a lane for simultaneous appointments. */
data class WeekAppointment(val event: EventDraft, val day: Int, val start: Int, val end: Int,
                           val column: Int = 0, val columns: Int = 1)

fun weekAppointments(monday: LocalDate, events: List<EventDraft>, zone: ZoneId = ZoneId.systemDefault()): List<WeekAppointment> {
    val segments = events.filterNot { it.allDay }.flatMap { e ->
        val bounds = e.intervalBounds() ?: return@flatMap emptyList()
        (0..6).mapNotNull { day ->
            val date = monday.plusDays(day.toLong())
            val a = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val b = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            if (bounds.first >= b || bounds.second <= a) return@mapNotNull null
            fun minute(value: Long) = Instant.ofEpochMilli(value).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
            val start = if (bounds.first <= a) 0 else minute(bounds.first)
            val end = if (bounds.second >= b) 1440 else minute(bounds.second)
            WeekAppointment(e, day, start, maxOf(start + 1, end))
        }
    }
    return segments.groupBy { it.day }.values.flatMap { day ->
        val result = mutableListOf<WeekAppointment>()
        val cluster = mutableListOf<WeekAppointment>(); val ends = mutableListOf<Int>()
        var clusterEnd = 0
        fun finish() { result += cluster.map { it.copy(columns = ends.size) }; cluster.clear(); ends.clear() }
        day.sortedWith(compareBy<WeekAppointment> { it.start }.thenBy { it.end }.thenBy { it.event.id }).forEach { e ->
            if (cluster.isNotEmpty() && e.start >= clusterEnd) finish()
            val lane = ends.indexOfFirst { it <= e.start }.let { if (it < 0) ends.size else it }
            if (lane == ends.size) ends += e.end else ends[lane] = e.end
            cluster += e.copy(column = lane); clusterEnd = if (cluster.size == 1) e.end else maxOf(clusterEnd, e.end)
        }
        if (cluster.isNotEmpty()) finish()
        result
    }
}

/** A linear, fully visible week: 06–21 normally, extending to include early/late events and end padding. */
class WeekTimeAxis(appointments: List<WeekAppointment>, val height: Float, usedHours: Set<Int> = emptySet()) {
    val start = minOf(360, (usedHours.minOrNull() ?: 6) * 60, (appointments.minOfOrNull { it.start } ?: 360) / 60 * 60)
    val end = maxOf(1260, ((usedHours.maxOrNull() ?: 20) + 1) * 60,
        minOf(1440, ((appointments.maxOfOrNull { it.end } ?: 1200) + 119) / 60 * 60))
    val hours get() = start / 60..end / 60
    fun y(minute: Int): Float = (minute - start) * height / (end - start)

    /** Keep a generous, centered focus target where there is room on both sides. Sorted
     * appointments share each free gap equally. Concurrent lanes keep their own bounds. */
    internal fun targetHeights(appointments: List<WeekAppointment>): List<Float> {
        var previousEnd = start
        return appointments.mapIndexed { i, item ->
            if (appointments.getOrNull(i - 1)?.day != item.day) previousEnd = start
            val nextStart = appointments.getOrNull(i + 1)?.takeIf { it.day == item.day }?.start ?: end
            val gap = if (item.columns == 1) minOf(item.start - previousEnd, nextStart - item.end).coerceAtLeast(0) else 0
            previousEnd = maxOf(previousEnd, item.end)
            y(item.end + gap) - y(item.start)
        }
    }
}

/**
 * Only the day background asks this question. A hit on an actual block always opens it.
 * x and y are dp relative to the day's timed column, excluding the all-day band.
 * Use the small block's hour, not the tap's hour (a near miss can cross an hour line).
 */
internal fun crowdedHour(
    appointments: List<WeekAppointment>, axis: WeekTimeAxis, day: Int, width: Float, x: Float, y: Float
): Set<String> {
    if (y !in 0f..axis.height || x !in 0f..width) return emptySet()
    val column = appointments.filter { it.day == day }
    val nearby = column.mapNotNull { item ->
        val lane = width / item.columns
        val left = lane * item.column
        val top = axis.y(item.start)
        val bottom = axis.y(item.end)
        if (bottom - top > 12f || x < left - 2f || x > left + lane + 2f) return@mapNotNull null
        val distance = maxOf(0f, top - y, y - bottom)
        if (distance > 6f) null else item to distance
    }.minByOrNull { it.second }?.first ?: return emptySet()

    val hour = nearby.start / 60 * 60
    val group = column.filter { it.start < hour + 60 && it.end > hour }
    if (group.size < 2) return emptySet()
    // Prefer starts inside the hour; a day-long timed event can be many rows above this group.
    val starts = group.filter { it.start >= hour }
    return (if (starts.size >= 2) starts else group).mapTo(linkedSetOf()) { it.event.id }
}
