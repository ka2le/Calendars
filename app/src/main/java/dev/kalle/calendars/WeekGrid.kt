package dev.kalle.calendars

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** Seven full day columns, with the same vertical time coordinates in every column. */
@Composable fun WeekGrid(day: LocalDate, today: LocalDate, events: List<EventDraft>, colors: Map<String, Color>, height: Dp,
                        select: (LocalDate) -> Unit, open: (EventDraft, LocalDate) -> Unit,
                        showHour: (LocalDate, Set<String>) -> Unit, layers: Layers = Layers()) {
    val monday = day.minusDays((day.dayOfWeek.value - 1).toLong())
    val appointments = remember(monday, events) { weekAppointments(monday, events) }
    val allDay = remember(monday, events) {
        val spans = events.filter { it.allDay }.mapNotNull { e -> e.dayRange()?.let { Span(e.id, it, true, 0) } }
        layoutWeek(monday, spans, spans.size, singles = true).placed
    }
    val byId = events.associateBy { it.id }
    val density = LocalDensity.current
    val fontScale = density.fontScale
    val allDayRows = allDay.maxOfOrNull { it.lane + 1 } ?: 0
    val measure = rememberTextMeasurer()
    val dateStyle = TextStyle(fontFamily = Round, fontSize = 14.sp)
    val hourStyle = TextStyle(fontFamily = Round, fontSize = 10.sp, lineHeight = 12.sp, color = Quiet)
    val labelStyle = Small.copy(fontSize = 10.sp, lineHeight = 12.sp)
    val allDayLabel = uiText("All\nday", "Hela\ndagen")
    val labelSize = if (allDayRows > 0) measure.measure(allDayLabel, labelStyle).size else null
    val dateSize = measure.measure("00", dateStyle).size
    val tickSize = measure.measure("00", hourStyle).size
    val dateSide = with(density) { maxOf(24.dp, dateSize.width.toDp() + 4.dp, dateSize.height.toDp()) }
    val weekdayHeight = with(density) { maxOf(18.dp, measure.measure("W", labelStyle).size.height.toDp()) }
    val gutter = with(density) { maxOf(30.dp, (labelSize?.width ?: 0).toDp() + 2.dp, tickSize.width.toDp() + 4.dp) }
    val labelHeight = with(density) { labelSize?.let { it.height.toDp() + 4.dp } ?: 0.dp }
    val tickHeight = with(density) { maxOf(16.dp, tickSize.height.toDp() + 2.dp) }
    val weather = remember(monday, layers.weatherDays) { List(7) { layers.weatherDays[monday.plusDays(it.toLong())] } }
    val usedHours = remember(monday, layers.screen, weather) {
        (0..6).flatMap { dayIndex ->
            layers.screen[monday.plusDays(dayIndex.toLong())]?.hours?.mapIndexedNotNull { hour, ms ->
                hour.takeIf { (ms ?: 0L) > 0L }
            }.orEmpty() + weather[dayIndex]?.hours?.mapIndexedNotNull { hour, rain ->
                hour.takeIf { (rain ?: 0.0) > 0.0 }
            }.orEmpty()
        }.toSet()
    }
    val minimum = if (layers.showScreen || layers.items.isNotEmpty() || weather.any { it != null }) {
        val span = WeekTimeAxis(appointments, 1f, usedHours)
        90.dp + 19.dp * ((span.end - span.start) / 60) + 24.dp * allDayRows.coerceAtMost(3)
    } else weekdayHeight + dateSide + labelHeight + tickHeight * 3
    Column(Modifier.fillMaxWidth().height(maxOf(height, minimum)).semantics { contentDescription = uiText("Week schedule", "Veckoschema") }) {
        Row(Modifier.fillMaxWidth().height(weekdayHeight + dateSide)) {
            Box(Modifier.width(gutter).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text((if (AppLanguage.swedish) "V.\n${week(monday)}" else "Wk\n${week(monday)}"), Modifier.semantics { contentDescription = (if (AppLanguage.swedish) "ISO-vecka ${week(monday)}" else "ISO week ${week(monday)}") },
                    style = Small.copy(fontSize = 10.sp, lineHeight = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = Quiet)
            }
            repeat(7) { index ->
                val date = monday.plusDays(index.toLong())
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp))
                    .background(if (date == day) Color.White else Color.Transparent).clickable { select(date) }
                    .semantics { contentDescription = date.format(longDate); selected = date == day }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.height(weekdayHeight), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(weekdayInitials[index], style = labelStyle, color = Quiet)
                        weather[index]?.let { WeatherSymbol(it, 16.dp) }
                    }
                    Box(Modifier.size(dateSide).background(if (date == today) Sky else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        Text(date.dayOfMonth.toString(), style = dateStyle, softWrap = false, maxLines = 1,
                            color = if (date == today) Color.White else Ink)
                    }
                }
            }
        }
        if (layers.showScreen) Row(Modifier.fillMaxWidth().padding(start = gutter, bottom = 4.dp)) {
            repeat(7) { index ->
                val date = monday.plusDays(index.toLong())
                Text(layers.screen[date]?.label() ?: if (date > today) "" else "–",
                    Modifier.weight(1f), color = Quiet, maxLines = 1,
                    style = Small.copy(fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center))
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).weekSwipe(day, select)) {
            val column = (maxWidth - gutter) / 7
            val allDayHeight = maxOf(labelHeight, minOf(32.dp * fontScale * allDayRows, maxHeight * .3f))
            val allDayLane = allDayHeight / allDayRows.coerceAtLeast(1)
            // The first and last hour labels straddle their ticks. Every timed layer and
            // the inverse hit test use the same inset, including when midnight is visible.
            val timeTop = allDayHeight + tickHeight / 2
            val axis = remember(appointments, maxHeight, allDayHeight, tickHeight, usedHours) {
                WeekTimeAxis(appointments, (maxHeight - allDayHeight - tickHeight).value.coerceAtLeast(1f), usedHours)
            }
            val hourHeight = axis.height.dp / (axis.end - axis.start) * 60
            val targetHeights = remember(axis) { axis.targetHeights(appointments) }
            val labelStep = kotlin.math.ceil(17f * fontScale / hourHeight.value).toInt().coerceAtLeast(1)
            val onHour by rememberUpdatedState(showHour)
            val onSelect by rememberUpdatedState(select)
            Box(Modifier.fillMaxSize()) {
                repeat(7) { index ->
                    val date = monday.plusDays(index.toLong())
                    Box(Modifier.offset(x = gutter + column * index).width(column).fillMaxHeight()
                        .background(if (date == day) Color.White.copy(alpha = .46f) else Color.Transparent)
                        .clickable(onClickLabel = uiText("Select ", "Välj ") + date.format(longDate)) { select(date) }) {
                        // Foreground appointment clickables win exact hits. Keep keyboard and
                        // accessibility activation of the column a plain day selection.
                        Box(Modifier.matchParentSize().pointerInput(date, axis, timeTop, column) {
                            detectTapGestures { point ->
                                val ids = crowdedHour(appointments, axis, index, column.value,
                                    point.x.toDp().value, point.y.toDp().value - timeTop.value)
                                if (ids.isEmpty()) onSelect(date) else onHour(date, ids)
                            }
                        })
                    }
                }
                Canvas(Modifier.matchParentSize()) {
                    val x0 = gutter.toPx(); val width = column.toPx()
                    if (layers.showScreen) repeat(7) { i ->
                        layers.screen[monday.plusDays(i.toLong())]?.hours?.forEachIndexed { h, ms ->
                            if (ms != null && h * 60 in axis.start until axis.end) drawRect(heat(ms / 3600000f),
                                Offset(x0 + width * i, timeTop.toPx() + axis.y(h * 60).dp.toPx()),
                                androidx.compose.ui.geometry.Size(width, hourHeight.toPx()))
                        }
                    }
                    weather.forEachIndexed { index, forecast ->
                        val band = if (layers.showScreen) width * .27f else width
                        forecast?.hours?.forEachIndexed { h, mm ->
                            if (mm != null && mm > 0.0 && h * 60 in axis.start until axis.end) {
                                drawRect(rainShade(mm), Offset(x0 + width * (index + 1) - band,
                                    timeTop.toPx() + axis.y(h * 60).dp.toPx()),
                                    androidx.compose.ui.geometry.Size(band, hourHeight.toPx()))
                            }
                        }
                    }
                    repeat(8) { i -> drawLine(Hairline, Offset(x0 + width * i, 0f), Offset(x0 + width * i, size.height), 1.dp.toPx()) }
                    axis.hours.forEach { hour ->
                        val y = timeTop.toPx() + axis.y(hour * 60).dp.toPx()
                        drawLine(if (hour % 3 == 0) Hairline else Hairline.copy(alpha = Hairline.alpha * .5f), Offset(x0, y), Offset(size.width, y), 1.dp.toPx())
                    }
                }
                if (allDay.isNotEmpty()) {
                    Text(allDayLabel, Modifier.width(gutter).padding(top = 4.dp), style = labelStyle, softWrap = false, color = Quiet)
                    allDay.forEach { placed ->
                        val e = byId[placed.id] ?: return@forEach
                        val date = maxOf(monday, e.dayRange()!!.first)
                        val color = colors[e.source] ?: Quiet
                        Box(Modifier.offset(x = gutter + column * placed.first + 2.dp, y = allDayLane * placed.lane + 2.dp)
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
                    Box(Modifier.offset(y = allDayHeight + axis.y(hour * 60).dp).size(gutter, tickHeight),
                        contentAlignment = Alignment.Center) {
                        Text("%02d".format(AppLanguage.locale, hour), style = hourStyle, softWrap = false)
                    }
                }
                appointments.forEachIndexed { index, appointment ->
                    key(appointment.event.id, appointment.day) {
                        val e = appointment.event; val color = colors[e.source] ?: Quiet
                        val laneWidth = column / appointment.columns
                        val y = timeTop + axis.y(appointment.start).dp
                        val eventHeight = (axis.y(appointment.end) - axis.y(appointment.start)).dp
                        val item = layers.items[e.id]
                        AppointmentBounds(laneWidth, targetHeights[index].dp) {
                            if (item != null) {
                                val h = maxOf(17.dp, eventHeight - 2.dp)
                                val short = eventHeight < 16.dp
                                val size = minOf(25.dp, laneWidth, h)
                                Box(Modifier.offset(x = gutter + column * appointment.day + laneWidth * appointment.column + 1.dp,
                                    y = (y + 1.dp).coerceAtMost(this@BoxWithConstraints.maxHeight - h))
                                    .size((laneWidth - 2.dp).coerceAtLeast(1.dp), h)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { open(e, monday.plusDays(appointment.day.toLong())) }
                                    .semantics { contentDescription = item.layer.label + ", " + item.title + ", " + item.start.local(layers.zone).format(timeFormat) },
                                    contentAlignment = Alignment.Center) {
                                    Box(Modifier.fillMaxWidth().height(if (short) maxOf(3.dp, eventHeight) else h)
                                        .background(if (short) item.layer.color else tint(item.layer.color, .16f), RoundedCornerShape(6.dp)))
                                    LayerIcon(item.layer, size)
                                }
                            } else {
                                val contentHeight = (eventHeight - 6.dp).coerceAtLeast(0.dp)
                                val clockHeight = (if (appointment.columns > 1) 22.dp else 11.dp) * fontScale
                                val showClock = contentHeight >= clockHeight + 12.dp * fontScale
                                val titleHeight = contentHeight - if (showClock) clockHeight else 0.dp
                                val titleLines = (titleHeight.value / (12f * fontScale)).toInt().coerceIn(0, 4)
                                val shape = RoundedCornerShape(5.dp)
                                // The visible title range affects drawing only. Keep the text
                                // measured and accessible even when only an ellipsis would fit.
                                var hasVisibleTitle by remember { mutableStateOf(true) }
                                val date = monday.plusDays(appointment.day.toLong())
                                Column(Modifier.offset(x = gutter + column * appointment.day + laneWidth * appointment.column + 1.dp, y = y + 1.dp)
                                    .size((laneWidth - 2.dp).coerceAtLeast(1.dp), (eventHeight - 2.dp).coerceAtLeast(2.dp)).clip(shape).background(tint(color, .23f))
                                    .drawBehind {
                                        if (titleLines == 0 || !hasVisibleTitle) {
                                            // The clip keeps the inner 1 dp of this centered stroke.
                                            drawOutline(shape.createOutline(size, layoutDirection, this), shade(color), style = Stroke(2.dp.toPx()))
                                        }
                                    }
                                    .clickable(onClickLabel = uiText("Open ", "Öppna ") + e.title) { open(e, date) }
                                    .semantics { contentDescription = (if (AppLanguage.swedish) "Veckohändelse: ${e.title}, ${date.format(longDate)}, ${appointment.start / 60}:${(appointment.start % 60).toString().padStart(2, '0')}" else "Week event: ${e.title}, ${date.format(longDate)}, ${appointment.start / 60}:${(appointment.start % 60).toString().padStart(2, '0')}") }
                                    .padding(horizontal = if (appointment.columns > 1) 1.dp else 3.dp, vertical = 2.dp)) {
                                    val clock = if (appointment.columns > 1) "%02d:\n%02d" else "%02d:%02d"
                                    if (showClock) Text(clock.format(AppLanguage.locale, appointment.start / 60, appointment.start % 60), style = Small.copy(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold),
                                        color = shade(color), maxLines = if (appointment.columns > 1) 2 else 1, softWrap = false, overflow = TextOverflow.Clip)
                                    if (titleLines > 0) Text(e.title.ifBlank { uiText("Untitled", "Utan titel") },
                                        modifier = Modifier.drawWithContent { if (hasVisibleTitle) drawContent() },
                                        style = Small.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium, hyphens = Hyphens.Auto),
                                        color = Ink, maxLines = titleLines, overflow = TextOverflow.Ellipsis,
                                        onTextLayout = { layout ->
                                            val end = layout.getLineEnd(layout.lineCount - 1, visibleEnd = true)
                                            hasVisibleTitle = layout.layoutInput.text.text.take(end).isNotBlank()
                                        })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compose expands clickable nodes to 48dp, then subtracts later nodes from overlapping
 * accessibility bounds. With a packed timetable that can move focus onto an earlier event.
 * Allow expansion into free space, but never into a different lane or appointment.
 */
@Composable private fun AppointmentBounds(width: Dp, height: Dp, content: @Composable () -> Unit) {
    val base = LocalViewConfiguration.current
    val bounded = remember(base, width, height) {
        object : ViewConfiguration by base {
            override val minimumTouchTargetSize = DpSize(
                minOf(base.minimumTouchTargetSize.width, width),
                minOf(base.minimumTouchTargetSize.height, height)
            )
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides bounded, content = content)
}
