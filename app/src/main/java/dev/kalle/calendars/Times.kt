package dev.kalle.calendars

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Reads what people type for a time: 9, 930, 0930, 9:30, 9.30 and 14:30 all work. Returns HH:mm or null. */
fun normalizeTime(raw: String): String? {
    val s = raw.trim().replace('.', ':')
    val (h, m) = when {
        s.contains(':') -> s.split(':').takeIf { it.size == 2 }?.let { it[0] to it[1] } ?: return null
        s.isNotEmpty() && s.all(Char::isDigit) && s.length <= 2 -> s to "00"
        s.all(Char::isDigit) && s.length in 3..4 -> s.dropLast(2) to s.takeLast(2)
        else -> return null
    }
    if (h.isEmpty() || h.length > 2 || m.length != 2 || !h.all(Char::isDigit) || !m.all(Char::isDigit)) return null
    if (h.toInt() > 23 || m.toInt() > 59) return null
    return h.padStart(2, '0') + ":" + m
}

/** Moves the start time and keeps the event's length; `from` is the start time before the user began typing. */
fun EventDraft.withStartTime(from: String, to: String): EventDraft {
    val moved = copy(startTime = to)
    val date = parseDate(startDate) ?: return moved
    val oldStart = parseTime(from) ?: return moved
    val newStart = parseTime(to) ?: return moved
    val end = LocalDateTime.of(parseDate(endDate) ?: return moved, parseTime(endTime) ?: return moved)
    val length = Duration.between(LocalDateTime.of(date, oldStart), end)
    if (length.isNegative || length.isZero) return moved
    val next = LocalDateTime.of(date, newStart).plus(length)
    return moved.copy(endDate = next.toLocalDate().format(dateFormat), endTime = next.toLocalTime().format(timeFormat))
}

/** An end time earlier than the start on the same day means the next day, as in 22:00 – 01:00. */
fun EventDraft.withEndTime(to: String): EventDraft {
    val moved = copy(endTime = to)
    val st = parseTime(startTime) ?: return moved
    val et = parseTime(to) ?: return moved
    return if (!allDay && startDate == endDate && et < st) moved.copy(endDate = parseDate(startDate)?.plusDays(1)?.format(dateFormat) ?: endDate) else moved
}

/** Moves the start date and the end date together, so a three-day trip stays three days. */
fun EventDraft.withStartDate(to: LocalDate): EventDraft {
    val moved = copy(startDate = to.format(dateFormat))
    val old = parseDate(startDate) ?: return moved.copy(endDate = moved.startDate)
    val end = parseDate(endDate) ?: return moved.copy(endDate = moved.startDate)
    return moved.copy(endDate = end.plusDays(ChronoUnit.DAYS.between(old, to)).format(dateFormat))
}

/** An inclusive run of calendar days. */
data class Days(val first: LocalDate, val last: LocalDate) {
    operator fun contains(d: LocalDate) = !d.isBefore(first) && !d.isAfter(last)
    val multi get() = last.isAfter(first)
}

/** The calendar days an event appears on, matching [EventDraft.onDay]. */
fun EventDraft.dayRange(): Days? {
    val start = parseDate(startDate) ?: return null
    val end = parseDate(endDate) ?: return Days(start, start)
    if (allDay) return Days(start, if (end.isAfter(start)) end else start)
    val b = calendarBounds() ?: return Days(start, start)
    val zone = ZoneId.systemDefault()
    val first = Instant.ofEpochMilli(b.first).atZone(zone).toLocalDate()
    val last = Instant.ofEpochMilli(b.second - 1).atZone(zone).toLocalDate()
    return Days(first, if (last.isAfter(first)) last else first)
}

/** A stored time, or what an unfinished one most likely meant, for a picker to start from. */
fun readTime(raw: String): LocalTime = parseTime(raw) ?: normalizeTime(raw)?.let(::parseTime) ?: LocalTime.of(9, 0)

/** Minutes from start to end on the wall clock; null unless both are valid and the end is later. */
fun EventDraft.lengthMinutes(): Long? {
    if (allDay) return null
    val s = LocalDateTime.of(parseDate(startDate) ?: return null, parseTime(startTime) ?: return null)
    val e = LocalDateTime.of(parseDate(endDate) ?: return null, parseTime(endTime) ?: return null)
    return Duration.between(s, e).toMinutes().takeIf { it > 0 }
}

/** Ends the event a given number of minutes after its start, on the next day if need be. */
fun EventDraft.withLength(minutes: Long): EventDraft {
    val end = LocalDateTime.of(parseDate(startDate) ?: return this, parseTime(startTime) ?: return this).plusMinutes(minutes)
    return copy(endDate = end.toLocalDate().format(dateFormat), endTime = end.toLocalTime().format(timeFormat))
}

/** "1 h 30 min", "3 days"; null while the times don't describe a real span. */
fun EventDraft.lengthLabel(): String? {
    val s = parseDate(startDate) ?: return null
    val e = parseDate(endDate) ?: return null
    if (allDay) return (ChronoUnit.DAYS.between(s, e) + 1).takeIf { it > 1 }?.let { (if (AppLanguage.swedish) "$it dagar" else "$it days") }
    val minutes = lengthMinutes() ?: return null
    val parts = listOfNotNull((minutes / 1440).takeIf { it > 0 }?.let { "$it d" }, (minutes % 1440 / 60).takeIf { it > 0 }?.let { "$it h" },
        (minutes % 60).takeIf { it > 0 }?.let { "$it min" })
    return parts.joinToString(" ")
}

/** New events start at the next full hour today, and at 09:00 on other days. Both last an hour. */
fun newEvent(source: String, day: LocalDate, now: LocalDateTime = LocalDateTime.now()): EventDraft {
    val start = if (day == now.toLocalDate() && now.hour < 23) LocalDateTime.of(day, LocalTime.of(now.hour, 0)).plusHours(1) else LocalDateTime.of(day, LocalTime.of(9, 0))
    val end = start.plusHours(1)
    return EventDraft(source = source, startDate = day.format(dateFormat), endDate = end.toLocalDate().format(dateFormat),
        startTime = start.toLocalTime().format(timeFormat), endTime = end.toLocalTime().format(timeFormat))
}

private val dayMonth get() = DateTimeFormatter.ofPattern("EEE d MMM", AppLanguage.locale)
private val dayMonthYear get() = DateTimeFormatter.ofPattern("EEE d MMM yyyy", AppLanguage.locale)
/** "Tue 1 Dec", with the year only when it isn't this one. */
fun friendlyDate(d: LocalDate, today: LocalDate): String = d.format(if (d.year == today.year) dayMonth else dayMonthYear)

/** Describe only an actual provider exception. The original slot may be outside the loaded dates. */
internal fun EventDraft.movedFrom(today: LocalDate, displayZone: ZoneId = ZoneId.systemDefault()): String? {
    if (!recurring || originalId == null || originalBegin == null || instanceBegin == null) return null
    val wasAllDay = originalAllDay ?: allDay
    if (originalBegin == instanceBegin && wasAllDay == allDay) return null
    val before = Instant.ofEpochMilli(originalBegin).atZone(if (wasAllDay) ZoneOffset.UTC else displayZone)
    val now = Instant.ofEpochMilli(instanceBegin).atZone(if (allDay) ZoneOffset.UTC else displayZone)
    val date = before.toLocalDate()
    val slot = when {
        wasAllDay -> friendlyDate(date, today) + " · " + uiText("all day", "hela dagen")
        date == now.toLocalDate() -> before.format(timeFormat)
        else -> friendlyDate(date, today) + " " + before.format(timeFormat)
    }
    return uiText("Moved from $slot", "Flyttad från $slot")
}
val longDate: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", AppLanguage.locale)
