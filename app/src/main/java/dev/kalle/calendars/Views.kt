package dev.kalle.calendars

import java.time.LocalDate

enum class CalendarView(private val english: String, private val svenska: String) {
    MONTH_EXPANDED("Month expanded", "Månad, utökad"), MONTH_COMPACT("Month compact", "Månad, kompakt"), WEEK("Week view", "Vecka"), EVENTS("Event view", "Händelser");

    val label: String get() = uiText(english, svenska)

    companion object {
        fun restored(value: String?, titles: Boolean) = entries.firstOrNull { it.name == value }
            ?: if (titles) MONTH_EXPANDED else MONTH_COMPACT
    }
}

val agendaOrder = compareBy<EventDraft> { !it.allDay }
    .thenBy { runCatching { it.bounds().first }.getOrDefault(Long.MAX_VALUE) }
    .thenBy { it.id }

sealed interface AgendaLine {
    val key: String
    data class Date(val day: LocalDate) : AgendaLine { override val key = "date-$day" }
    data class Event(val event: EventDraft, val day: LocalDate) : AgendaLine { override val key = event.id }
}

/** Each occurrence appears once; an ongoing event belongs under today. Empty dates never get headers. */
fun upcomingLines(events: List<EventDraft>, today: LocalDate, through: LocalDate, expanded: String): List<AgendaLine> {
    val dated = events.mapNotNull { e ->
        val days = e.dayRange()
        val date = when {
            e.id == expanded -> (days?.first ?: today).coerceIn(today, through)
            days == null || days.last < today || days.first > through -> return@mapNotNull null
            else -> maxOf(today, days.first)
        }
        date to e
    }
    return dated.groupBy({ it.first }, { it.second }).toSortedMap().flatMap { (date, group) ->
        listOf(AgendaLine.Date(date)) + group.sortedWith(agendaOrder).map { AgendaLine.Event(it, date) }
    }
}
