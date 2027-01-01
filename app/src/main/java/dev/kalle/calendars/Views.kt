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

internal fun EventDraft.calendarOrder(): Long = calendarBounds()?.first ?: Long.MAX_VALUE

val agendaOrder = compareBy<EventDraft> { !it.allDay }
    .thenBy { it.calendarOrder() }
    .thenBy { it.id }

sealed interface AgendaLine {
    val key: String
    data class Date(val day: LocalDate) : AgendaLine { override val key = "date-$day" }
    data object OutsideResults : AgendaLine { override val key = "outside-results" }
    data class Event(val event: EventDraft, val day: LocalDate) : AgendaLine { override val key = event.id }
    data class Plan(val day: LocalDate, val slot: String) : AgendaLine {
        override val key = "plan-$day-$slot"
        val clock get() = if (slot == "lunch") "12:30" else "19:00"
    }
}

/** Search pages are adjacent, inclusive windows. Paging does not change the underlying calendar. */
internal fun Days.page(offset: Int): Days {
    val shift = (last.toEpochDay() - first.toEpochDay() + 1) * offset
    return Days(first.plusDays(shift), last.plusDays(shift))
}

/** An open editor must not count as a match, or acquire a made-up date inside the window. */
internal fun searchLines(
    events: List<EventDraft>, query: String, window: Days, expanded: String,
    included: (EventDraft) -> Boolean = { true }
): List<AgendaLine> {
    val results = upcomingLines(events.filter { included(it) && it.matches(query) }, window.first, window.last, "")
    val open = events.firstOrNull { it.id == expanded } ?: return results
    if (results.any { it.key == expanded }) return results
    return results + AgendaLine.OutsideResults + AgendaLine.Event(open, open.dayRange()?.first ?: window.first)
}

fun Layers.availableMeals(day: LocalDate): List<String> {
    if (Layer.Meals !in visible || loading && recipes.isEmpty() && items.values.none { it.meal != null }) return emptyList()
    return listOf("lunch", "dinner").filterNot { slot ->
        items.values.any { it.meal?.slot == slot && it.start.local(zone).toLocalDate() == day }
    }
}

fun dayLines(events: List<EventDraft>, day: LocalDate, expanded: String, layers: Layers, slot: String? = null): List<AgendaLine> {
    val rows = events.filter { it.onDay(day) || it.id == expanded }.sortedWith(agendaOrder)
        .mapTo(mutableListOf<AgendaLine>()) { AgendaLine.Event(it, day) }
    if (slot != null && slot in layers.availableMeals(day)) {
        val plan = AgendaLine.Plan(day, slot)
        val instant = day.atTime(readTime(plan.clock)).atZone(layers.zone).toInstant().toEpochMilli()
        val index = rows.indexOfFirst { row ->
            row is AgendaLine.Event && !row.event.allDay && row.event.calendarOrder() > instant
        }
        rows.add(if (index < 0) rows.size else index, plan)
    }
    return rows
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
