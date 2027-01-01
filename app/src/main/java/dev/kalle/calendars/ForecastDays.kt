package dev.kalle.calendars

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoField
import kotlin.math.abs

data class ForecastDay(val sample: Forecast, val hours: List<Double?>, val complete: Boolean) {
    val total = hours.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
}

private class DayBuckets {
    val amounts = MutableList<Double?>(24) { null }
    val samples = mutableListOf<Forecast>()
    var coverage = 0L
}

// Cloudbreak timestamps precipitation at the start of the interval. Clip and apportion
// crossing intervals in Calendar's time zone, including non-whole-hour UTC offsets.
fun forecastDays(forecast: List<Forecast>, zone: ZoneId): Map<LocalDate, ForecastDay> {
    val days = mutableMapOf<LocalDate, DayBuckets>()
    for (sample in forecast.distinctBy { it.start }) {
        var time = sample.start
        while (time < sample.end) {
            val local = time.local(zone)
            val day = days.getOrPut(local.toLocalDate()) { DayBuckets() }
            val boundary = time + 3_600_000L - local.get(ChronoField.MILLI_OF_DAY) % 3_600_000L
            val change = zone.rules.nextTransition(local.toInstant())?.instant?.toEpochMilli()
            val until = minOf(sample.end, boundary, change ?: Long.MAX_VALUE)
            day.samples.add(sample)
            sample.rainMm?.let { mm ->
                val portion = mm * (until - time) / (sample.end - sample.start)
                day.amounts[local.hour] = (day.amounts[local.hour] ?: 0.0) + portion
                day.coverage += until - time
            }
            time = until
        }
    }
    return days.mapValues { (date, day) ->
        // Prioritize hazardous weather. Otherwise use the most common daytime
        // condition, breaking ties in favour of the hour closest to noon.
        val sorted = day.samples.distinct().sortedBy { abs(it.start.local(zone).hour - 12) }
        val daylight = sorted.filter { it.start.local(zone).hour in 7..18 }.ifEmpty { sorted }
        val sample = sorted.firstOrNull { it.condition == "storm" }
            ?: sorted.firstOrNull { it.condition == "snow" || it.condition == "rain" }
            ?: daylight.groupBy { it.condition }.values.maxBy { it.size }.first()
        ForecastDay(sample, day.amounts, day.coverage == date.plusDays(1).epoch(zone) - date.epoch(zone))
    }
}
