package dev.kalle.calendars

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** Seven full day columns, with the same vertical time coordinates in every column. */
@Composable fun WeekGrid(day: LocalDate, today: LocalDate, events: List<EventDraft>, colors: Map<String, Color>, height: Dp,
                        select: (LocalDate) -> Unit, open: (EventDraft, LocalDate) -> Unit) {
    val monday = day.minusDays((day.dayOfWeek.value - 1).toLong())
    val appointments = remember(monday, events) { weekAppointments(monday, events) }
    val allDay = remember(monday, events) {
        val spans = events.filter { it.allDay }.mapNotNull { e -> e.dayRange()?.let { Span(e.id, it, true, 0) } }
        layoutWeek(monday, spans, spans.size, singles = true).placed
    }
    val byId = events.associateBy { it.id }
    val fontScale = LocalDensity.current.fontScale
    val allDayRows = allDay.maxOfOrNull { it.lane + 1 } ?: 0
    Column(Modifier.fillMaxWidth().height(height).semantics { contentDescription = uiText("Week schedule", "Veckoschema") }) {
        Row(Modifier.fillMaxWidth().height(42.dp)) {
            Box(Modifier.width(30.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text((if (AppLanguage.swedish) "V.\n${week(monday)}" else "Wk\n${week(monday)}"), Modifier.semantics { contentDescription = (if (AppLanguage.swedish) "ISO-vecka ${week(monday)}" else "ISO week ${week(monday)}") },
                    style = Small.copy(fontSize = 10.sp, lineHeight = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = Quiet)
            }
            repeat(7) { index ->
                val date = monday.plusDays(index.toLong())
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp))
                    .background(if (date == day) Color.White else Color.Transparent).clickable { select(date) }
                    .semantics { contentDescription = date.format(longDate); selected = date == day }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(weekdayInitials[index], style = Small.copy(fontSize = 10.sp), color = Quiet)
                    Box(Modifier.size(24.dp).background(if (date == today) Sky else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        Text(date.dayOfMonth.toString(), style = TextStyle(fontFamily = Round, fontSize = 14.sp, color = if (date == today) Color.White else Ink))
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).weekSwipe(day, select)) {
            val column = (maxWidth - 30.dp) / 7
            val allDayLane = if (allDayRows == 0) 0.dp else minOf(32.dp * fontScale, maxHeight * .3f / allDayRows)
            val allDayHeight = allDayLane * allDayRows
            val axis = remember(appointments, maxHeight, allDayHeight) {
                WeekTimeAxis(appointments, (maxHeight - allDayHeight - 16.dp).value.coerceAtLeast(1f))
            }
            val hourHeight = axis.height.dp / (axis.end - axis.start) * 60
            val labelStep = kotlin.math.ceil(17f * fontScale / hourHeight.value).toInt().coerceAtLeast(1)
            Box(Modifier.fillMaxSize()) {
                repeat(7) { index ->
                    val date = monday.plusDays(index.toLong())
                    Box(Modifier.offset(x = 30.dp + column * index).width(column).fillMaxHeight()
                        .background(if (date == day) Color.White.copy(alpha = .46f) else Color.Transparent)
                        .clickable(onClickLabel = uiText("Select ", "Välj ") + date.format(longDate)) { select(date) })
                }
                Canvas(Modifier.matchParentSize()) {
                    val x0 = 30.dp.toPx(); val width = column.toPx()
                    repeat(8) { i -> drawLine(Hairline, Offset(x0 + width * i, 0f), Offset(x0 + width * i, size.height), 1.dp.toPx()) }
                    axis.hours.forEach { hour ->
                        val y = allDayHeight.toPx() + axis.y(hour * 60).dp.toPx()
                        drawLine(if (hour % 3 == 0) Hairline else Hairline.copy(alpha = Hairline.alpha * .5f), Offset(x0, y), Offset(size.width, y), 1.dp.toPx())
                    }
                }
                if (allDay.isNotEmpty()) {
                    Text(uiText("All\nday", "Hela\ndagen"), Modifier.width(30.dp).padding(top = 4.dp), style = Small.copy(fontSize = 10.sp, lineHeight = 12.sp), color = Quiet)
                    allDay.forEach { placed ->
                        val e = byId[placed.id] ?: return@forEach
                        val date = maxOf(monday, e.dayRange()!!.first)
                        val color = colors[e.source] ?: Quiet
                        Box(Modifier.offset(x = 30.dp + column * placed.first + 2.dp, y = allDayLane * placed.lane + 2.dp)
                            .size(column * (placed.last - placed.first + 1) - 4.dp, (allDayLane - 4.dp).coerceAtLeast(1.dp))
                            .clip(RoundedCornerShape(5.dp)).background(color)
                            .clickable(onClickLabel = uiText("Open ", "Öppna ") + e.title) { open(e, date) }
                            .semantics { contentDescription = (if (AppLanguage.swedish) "Veckohändelse: ${e.title}, hela dagen" else "Week event: ${e.title}, all day") }.padding(horizontal = 3.dp, vertical = 2.dp)) {
                            Text(e.title.ifBlank { uiText("Untitled", "Utan titel") }, style = Small.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium),
                                color = onColor(color), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                axis.hours.filter { it == axis.hours.first || it == axis.hours.last ||
                    ((it - axis.hours.first) % labelStep == 0 && axis.hours.last - it >= labelStep) }.forEach { hour ->
                    Text("%02d".format(AppLanguage.locale, hour), Modifier.offset(y = allDayHeight + axis.y(hour * 60).dp).width(28.dp).padding(start = 4.dp),
                        style = TextStyle(fontFamily = Round, fontSize = 10.sp, lineHeight = 12.sp, color = Quiet))
                }
                appointments.forEach { appointment ->
                    val e = appointment.event; val color = colors[e.source] ?: Quiet
                    val laneWidth = column / appointment.columns
                    val y = allDayHeight + axis.y(appointment.start).dp
                    val eventHeight = (axis.y(appointment.end) - axis.y(appointment.start)).dp
                    val contentHeight = (eventHeight - 6.dp).coerceAtLeast(0.dp)
                    val clockHeight = (if (appointment.columns > 1) 22.dp else 11.dp) * fontScale
                    val showClock = contentHeight >= clockHeight + 12.dp * fontScale
                    val titleHeight = contentHeight - if (showClock) clockHeight else 0.dp
                    val titleLines = (titleHeight.value / (12f * fontScale)).toInt().coerceIn(0, 4)
                    val date = monday.plusDays(appointment.day.toLong())
                    Column(Modifier.offset(x = 30.dp + column * appointment.day + laneWidth * appointment.column + 1.dp, y = y + 1.dp)
                        .size(laneWidth - 2.dp, (eventHeight - 2.dp).coerceAtLeast(2.dp)).clip(RoundedCornerShape(5.dp)).background(tint(color, .23f))
                        .clickable(onClickLabel = uiText("Open ", "Öppna ") + e.title) { open(e, date) }
                        .semantics { contentDescription = (if (AppLanguage.swedish) "Veckohändelse: ${e.title}, ${date.format(longDate)}, ${appointment.start / 60}:${(appointment.start % 60).toString().padStart(2, '0')}" else "Week event: ${e.title}, ${date.format(longDate)}, ${appointment.start / 60}:${(appointment.start % 60).toString().padStart(2, '0')}") }
                        .padding(horizontal = if (appointment.columns > 1) 1.dp else 3.dp, vertical = 2.dp)) {
                        val clock = if (appointment.columns > 1) "%02d:\n%02d" else "%02d:%02d"
                        if (showClock) Text(clock.format(AppLanguage.locale, appointment.start / 60, appointment.start % 60), style = Small.copy(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = shade(color), maxLines = if (appointment.columns > 1) 2 else 1, softWrap = false, overflow = TextOverflow.Clip)
                        if (titleLines > 0) Text(e.title.ifBlank { uiText("Untitled", "Utan titel") }, style = Small.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium, hyphens = Hyphens.Auto),
                            color = Ink, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
