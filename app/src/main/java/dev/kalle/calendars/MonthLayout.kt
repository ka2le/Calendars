package dev.kalle.calendars

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** An event's footprint in the month: its days, and how it sorts within a day (all-day first, then by start). */
data class Span(val id: String, val days: Days, val allDay: Boolean, val order: Long)
/** A span placed in one week row: columns first..last in a lane, open-ended where it continues into the next week. */
data class Placed(val id: String, val first: Int, val last: Int, val lane: Int, val opensLeft: Boolean, val opensRight: Boolean)
/** One week row: what was placed, how many events per day didn't fit, and how many each day has in total. */
class WeekLayout(val placed: List<Placed>, val hidden: IntArray, val counts: IntArray)

/**
 * Lays a week row out in [lanes] lanes. Multi-day events go first, as one bar across their days, so a trip
 * reads as a trip; with [singles], one-day events fill the remaining lanes in day order. What doesn't fit is
 * counted per day for a "+n".
 */
fun layoutWeek(monday: LocalDate, spans: List<Span>, lanes: Int, singles: Boolean): WeekLayout {
    val sunday = monday.plusDays(6)
    val used = Array(lanes) { BooleanArray(7) }
    val placed = mutableListOf<Placed>(); val hidden = IntArray(7); val counts = IntArray(7)
    fun column(d: LocalDate) = ChronoUnit.DAYS.between(monday, d).toInt()
    val week = spans.filter { !it.days.first.isAfter(sunday) && !it.days.last.isBefore(monday) }
    week.forEach { s -> (column(if (s.days.first.isBefore(monday)) monday else s.days.first)..column(if (s.days.last.isAfter(sunday)) sunday else s.days.last)).forEach { counts[it]++ } }
    val long = week.filter { it.days.multi }.sortedWith(compareBy<Span> { it.days.first }.thenByDescending { it.days.last })
    val short = if (singles) week.filter { !it.days.multi }.sortedWith(compareBy<Span> { it.days.first }.thenBy { !it.allDay }.thenBy { it.order }) else emptyList()
    (long + short).forEach { s ->
        val opensLeft = s.days.first.isBefore(monday); val opensRight = s.days.last.isAfter(sunday)
        val first = column(if (opensLeft) monday else s.days.first); val last = column(if (opensRight) sunday else s.days.last)
        val lane = (0 until lanes).firstOrNull { l -> (first..last).none { used[l][it] } }
        if (lane == null) (first..last).forEach { hidden[it]++ }
        else { (first..last).forEach { used[lane][it] = true }; placed += Placed(s.id, first, last, lane, opensLeft, opensRight) }
    }
    return WeekLayout(placed, hidden, counts)
}
