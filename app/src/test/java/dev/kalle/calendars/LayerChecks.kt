package dev.kalle.calendars

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class LayerChecks {
    private val zone = ZoneId.of("Europe/Stockholm")
    private val day = LocalDate.of(2026, 12, 17)
    private val midnight = day.epoch(zone)
    private val hour = 3600000L

    @Test fun splitAcrossMidnightAndIgnoreDuplicates() {
        val history = screenDays(listOf(
            ScreenChange(midnight - hour / 2, true), ScreenChange(midnight, true),
            ScreenChange(midnight + hour / 4, false)
        ), midnight + 2 * hour, zone)
        assertEquals(hour / 2, history[day.minusDays(1)]!!.total)
        assertEquals(hour / 4, history[day]!!.hours[0])
        assertEquals(0L, history[day]!!.hours[1])
        assertNull(history[day]!!.hours[2])
        assertNull(history[day.minusDays(1)]!!.hours[22])
        assertTrue(screenDays(emptyList(), midnight, zone).isEmpty())
    }

    @Test fun daylightChangesPreserveElapsedTime() {
        for ((date, length) in listOf(LocalDate.of(2026, 3, 29) to 23, LocalDate.of(2026, 10, 25) to 25)) {
            val result = screenDays(listOf(ScreenChange(date.epoch(zone), true)), date.plusDays(1).epoch(zone), zone)
            assertEquals(length * hour, result.getValue(date).total)
        }
    }

    @Test fun onlyScheduledMealsAppearUntilPlanningIsRequested() {
        val meal = Meal(uid(), "tacos", "Tacos", "dinner", midnight + 18 * hour, midnight + 19 * hour, zone.id)
        val dinner = Occurrence(Layer.Meals, meal.id, meal.title, meal.start, meal.end, meal)
        val layers = Layers(setOf(Layer.Meals), mapOf(dinner.key to dinner), zone = zone)
        assertTrue(dayLines(emptyList(), day, "", Layers(setOf(Layer.Meals))).isEmpty())
        assertEquals(dinner.key, dayLines(layers.events, day, "", layers).single().key)
        assertEquals(listOf("lunch"), layers.availableMeals(day))
        assertEquals(dinner.key, dayLines(layers.events, day, "", layers, "dinner").single().key)
        val rows = dayLines(layers.events, day, "", layers, "lunch")
        assertEquals(2, rows.size)
        assertEquals(AgendaLine.Plan(day, "lunch"), rows.first())
        assertEquals(dinner.key, rows.last().key)
        assertTrue(dayLines(emptyList(), day, "", Layers()).isEmpty())
    }

    @Test fun rainCoverageTracksRealLocalDayLength() {
        for ((date, length) in listOf(day to 24, LocalDate.of(2026,3,29) to 23, LocalDate.of(2026,10,25) to 25)) {
            val start = date.epoch(zone)
            val samples = List(length) { i -> Forecast(start+i*hour, start+(i+1)*hour, "Uppsala", 2.0,
                if (i == 6) "storm" else "cloud", 1.0) }
            val result = forecastDays(samples + samples.last(), zone).getValue(date)
            assertTrue(result.complete)
            assertEquals(length.toDouble(), result.total!!, .0001)
            assertEquals("storm", result.sample.condition)
            assertEquals(when (length) { 23 -> null; 25 -> 2.0; else -> 1.0 }, result.hours[2])
        }
    }

    @Test fun partialRainIsNotADryDay() {
        val a = Forecast(midnight, midnight + hour, "Uppsala", 2.0, "cloud")
        val missing = forecastDays(listOf(a), zone).getValue(day)
        assertNull(missing.total)
        assertNull(missing.amountLabel())
        assertNull(forecastDays(listOf(a.copy(rainMm = 0.0)), zone).getValue(day).amountLabel())
        val split = forecastDays(listOf(a.copy(start = midnight - hour/2, end = midnight + hour/2, rainMm = 1.0)), zone)
        assertEquals(.5, split.getValue(day).hours.first()!!, .001)
        assertEquals(.5, split.getValue(day.minusDays(1)).hours.last()!!, .001)
        assertFalse(split.getValue(day).complete)
    }

    @Test fun exactForecastBoundaryChoosesNextHour() {
        val a = Forecast(midnight, midnight + hour, "Uppsala", 2.0, "cloud")
        val b = a.copy(start = midnight + hour, end = midnight + 2 * hour, condition = "rain")
        val layers = Layers(forecast = listOf(a,b))
        assertEquals(b, layers.weatherAt(a.end))
        assertNull(layers.weatherAt(b.end))
    }

    @Test fun layersClipToLocalDayAndKeepShortSessions() {
        val item = Occurrence(Layer.Meditation, "abc", "Check", midnight - 5000, midnight + 5000)
        val layers = Layers(items = mapOf(item.key to item), zone = zone)
        assertEquals(listOf(Layer.Meditation), layers.markers(day))
        assertEquals(listOf(Layer.Meditation), layers.markers(day.minusDays(1)))
        assertTrue(layers.markers(day.plusDays(1)).isEmpty())
        assertNull(item.displayEvent().problem())
        assertEquals(2, weekAppointments(day.minusDays(1), layers.events, zone).size)
        assertEquals(0..24, WeekTimeAxis(emptyList(), 360f, setOf(0, 23)).hours)
        assertEquals(4..22, WeekTimeAxis(emptyList(), 360f, setOf(4, 21)).hours)
    }
}
