package dev.kalle.calendars

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A timed occurrence clipped to one display day, with a lane for simultaneous appointments. */
data class WeekAppointment(val event: EventDraft, val day: Int, val start: Int, val end: Int,
                           val column: Int = 0, val columns: Int = 1)

fun weekAppointments(monday: LocalDate, events: List<EventDraft>, zone: ZoneId = ZoneId.systemDefault()): List<WeekAppointment> {
    val segments = events.filterNot { it.allDay }.flatMap { e ->
        val bounds = runCatching { e.copy(title = e.title.ifBlank { uiText("Untitled", "Utan titel") }).bounds() }.getOrNull()
            ?: return@flatMap emptyList()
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
class WeekTimeAxis(appointments: List<WeekAppointment>, val height: Float) {
    val start = minOf(360, (appointments.minOfOrNull { it.start } ?: 360) / 60 * 60)
    val end = maxOf(1260, minOf(1440, ((appointments.maxOfOrNull { it.end } ?: 1200) + 119) / 60 * 60))
    val hours get() = start / 60..end / 60
    fun y(minute: Int): Float = (minute - start) * height / (end - start)
}
