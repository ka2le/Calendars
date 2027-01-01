package dev.kalle.calendars

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import java.time.LocalDate
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.text.NumberFormat
import kotlin.math.*

private val Blue = Color(0xFF087AD1)
private val Slate = Color(0xFF56738C)
private val Amber = Color(0xFFEB9518)

internal fun rainShade(mm: Double) = Blue.copy(alpha = .12f + .43f * sqrt(mm.toFloat() / 4f).coerceIn(0f, 1f))

internal fun ForecastDay.amountLabel(): String? {
    val mm = total ?: return null
    if (!complete && mm == 0.0) return null
    val number = NumberFormat.getNumberInstance(AppLanguage.locale).apply {
        maximumFractionDigits = if (mm < 10) 1 else 0
        isGroupingUsed = false
    }
    if (mm < .1 && mm > 0) return if (complete) "<" + number.format(.1) else ">0"
    if (!complete) number.roundingMode = java.math.RoundingMode.DOWN
    return (if (complete) "" else "≥") + number.format(mm)
}

@Composable
internal fun HourlyForecast(date: LocalDate, day: ForecastDay, layers: Layers, close: () -> Unit) {
    val from = date.epoch(layers.zone)
    val to = date.plusDays(1).epoch(layers.zone)
    val number = NumberFormat.getNumberInstance(AppLanguage.locale).apply { maximumFractionDigits = 2 }
    DropdownMenu(true, close, Modifier.width(268.dp).heightIn(max = 340.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            WeatherSymbol(day, 22.dp)
            Text(day.sample.location, Modifier.weight(1f), style = Body, color = Ink)
            day.amountLabel()?.let { Text("$it mm", style = Body, color = SkyDeep) }
        }
        for (sample in layers.forecast) {
            if (sample.start >= to || sample.end <= from) continue
            val mm = sample.rainMm
            val background = if (mm == null || mm <= 0.0) Color.Transparent else rainShade(mm)
            Row(Modifier.fillMaxWidth().background(background).padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(sample.start.local(layers.zone).format(timeFormat), style = Small, color = Ink)
                Text(sample.summary(), Modifier.weight(1f), style = Small, color = Ink)
                if (mm != null) Text(number.format(mm) + " mm", style = Small, color = Ink)
            }
        }
    }
}

private fun DrawScope.sun(center: Offset, radius: Float) {
    drawCircle(Amber, radius, center)
    repeat(8) {
        rotate(it * 45f, center) {
            drawLine(Amber, center - Offset(0f, radius * 1.45f), center - Offset(0f, radius * 1.94f),
                2.2f, StrokeCap.Round)
        }
    }
}

private fun DrawScope.cloud(color: Color) {
    drawCircle(color, 4.3f, Offset(6.7f, 12.2f))
    drawCircle(color, 6.3f, Offset(12f, 10.2f))
    drawCircle(color, 4.6f, Offset(17.3f, 11.9f))
    drawRect(color, Offset(6.7f, 11.9f), Size(10.6f, 4.6f))
}

@Composable
internal fun WeatherSymbol(day: ForecastDay, sizeDp: Dp) {
    val condition = day.sample.condition
    val label = listOfNotNull(day.sample.location, day.sample.summary(), day.amountLabel()?.let { "$it mm" }).joinToString(", ")
    Canvas(Modifier.size(sizeDp).semantics { contentDescription = label }) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            when (condition) {
                "clear" -> sun(Offset(12f,12f), 5.2f)
                "partly" -> {
                    sun(Offset(15.7f,8.3f), 3.7f)
                    translate(-1f, 4f) { scale(.90f) { cloud(Slate) } }
                }
                "fog" -> repeat(3) { i ->
                    val inset = if (i == 1) 3f else 6f
                    drawLine(Slate, Offset(inset, 7f + 5*i), Offset(24f - inset, 7f + 5*i), 2.6f, StrokeCap.Round)
                }
                "storm" -> {
                    cloud(Color(0xFF39516B))
                    drawPath(Path().apply {
                        moveTo(12f,10f); lineTo(7f,18f); lineTo(11f,18f); lineTo(9f,24f)
                        lineTo(18f,14f); lineTo(14f,14f); lineTo(16f,10f); close()
                    }, Amber)
                }
                "snow", "rain" -> {
                    translate(top = -2f) { cloud(Slate) }
                    repeat(3) { i ->
                        val x = 7f + i * 5.5f
                        val y = if (i == 1) 19f else 17f
                        if (condition == "snow") drawCircle(Blue, 1.9f, Offset(x - 1f, y + 1.5f))
                        else drawLine(Blue, Offset(x, y), Offset(x - 1.6f, y + 3f), 2.4f, StrokeCap.Round)
                    }
                }
                "cloud" -> translate(top = 2f) { cloud(Slate) }
                else -> drawCircle(Slate, 5f, style = Stroke(2f))
            }
        }
    }
}

@Composable
internal fun MonthForecast(day: ForecastDay, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(end = 1.dp).height(17.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        val label = day.amountLabel()
        WeatherSymbol(day, if (label == null) 17.dp else 15.dp)
        if (label != null) {
            val fraction = sqrt(day.total!!.toFloat() / 15f).coerceIn(0f, 1f)
            BoxWithConstraints(Modifier.weight(1f, fill = false).widthIn(max = 30.dp).fillMaxWidth().height(14.dp)
                .clip(CircleShape).background(Color(0xFFD4EBFF)), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Color(0xFF74BBF7)))
                val font = min(10f, maxWidth.value / (label.length * .59f)).coerceAtLeast(7f)
                Text(label, Modifier.align(Alignment.Center).clearAndSetSemantics {}, maxLines = 1, softWrap = false,
                    style = Small.copy(fontSize = with(LocalDensity.current) { font.dp.toSp() }, lineHeight = 1.em,
                        fontWeight = FontWeight.SemiBold), color = Color(0xFF073F68))
            }
        }
    }
}
