package dev.kalle.calendars

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LocalIntervalChecks {
    private val tuesday = LocalDate.of(2026, 12, 29)
    private val wednesday = tuesday.plusDays(1)
    private val monday = tuesday.minusDays(1)
    private val night = EventDraft(id = "night", startDate = "29.12.2026", endDate = "30.12.2026",
        startTime = "23:30", endTime = "01:15", location = "Studio 3")
    private val morning = EventDraft(id = "slot", startDate = "30.12.2026")

    @Test fun clearingAndUndoingATitleKeepsBothAgendaDaysAndWeekSegments() {
        val named = night.copy(title = "Late lighting check")
        val history = EditHistory()
        history.record(named, night, 100)
        val reopened = Codec.decode(Codec.encode(Book(local = listOf(night)))).local.single()
        val restored = history.undo(reopened)!!
        assertEquals(named, restored)
        for (event in listOf(named, night, reopened, restored)) {
            val events = listOf(morning.copy(title = "Roof"), event)
            assertEquals(Days(tuesday, wednesday), event.dayRange())
            assertEquals("night", dayLines(events, tuesday, "", Layers()).single().key)
            for (expanded in listOf("", event.id)) {
                assertEquals(listOf("night", "slot"), dayLines(events, wednesday, expanded, Layers()).map { it.key })
            }
            assertEquals(AgendaLine.Event(event, wednesday),
                searchLines(events, "Studio", Days(wednesday, wednesday), "").last())
            assertEquals(listOf(WeekAppointment(event, 1, 1410, 1440), WeekAppointment(event, 2, 0, 75)),
                weekAppointments(monday, listOf(event)))
        }
    }

    @Test fun midnightIsExclusiveButAllDayDatesRemainInclusive() {
        val midnight = night.copy(endTime = "00:00")
        assertEquals(Days(tuesday, tuesday), midnight.dayRange())
        assertTrue(midnight.onDay(tuesday))
        assertFalse(midnight.onDay(wednesday))
        assertEquals(WeekAppointment(midnight, 1, 1410, 1440), weekAppointments(monday, listOf(midnight)).single())

        val trip = night.copy(allDay = true, startTime = "", endTime = "")
        assertEquals(Days(tuesday, wednesday), trip.dayRange())
        assertTrue(trip.onDay(wednesday))
        assertFalse(trip.onDay(wednesday.plusDays(1)))
        assertEquals(trip.copy(title = "Trip").bounds(), trip.calendarBounds())
        assertTrue(weekAppointments(monday, listOf(trip)).isEmpty())
    }

    @Test fun nineAmSlotSortsBeforeTenAndLunchWithOrWithoutATitle() {
        val ten = morning.copy(id = "roof", title = "Roof", startTime = "10:00", endTime = "11:00")
        val layers = Layers(setOf(Layer.Meals))
        for (name in listOf("", " ", "Hold")) {
            val slot = morning.copy(title = name)
            val events = listOf(ten, slot)
            assertEquals(listOf(AgendaLine.Event(slot, wednesday), AgendaLine.Event(ten, wednesday),
                AgendaLine.Plan(wednesday, "lunch")), dayLines(events, wednesday, "", layers, "lunch"))
            val spans = events.map { Span(it.id, it.dayRange()!!, it.allDay, it.calendarOrder()) }
            assertEquals(slot.id, layoutWeek(monday, spans, 1, singles = true).placed.single().id)
        }
    }

    @Test fun invalidIntervalsStillFallBackToStartDateAndSortLast() {
        for (event in listOf(night.copy(endTime = ""), night.copy(startTime = "24:00"),
            night.copy(endDate = night.startDate), night.copy(zone = "Unknown/Zone"))) {
            assertTrue(event.onDay(tuesday))
            assertFalse(event.onDay(wednesday))
            assertEquals(Days(tuesday, tuesday), event.dayRange())
            assertEquals(Long.MAX_VALUE, event.calendarOrder())
            assertTrue(weekAppointments(monday, listOf(event)).isEmpty())
        }
        val gap = EventDraft(startDate = "29.03.2026", startTime = "02:30", endTime = "04:00", zone = "Europe/Stockholm")
        assertNull(gap.calendarBounds())
    }

    @Test fun localDisplayDoesNotRelaxProviderDraftOrLinkValidation() {
        val provider = night.copy(source = "42", providerId = 12)
        assertNotNull(night.calendarBounds())
        assertEquals(2, weekAppointments(monday, listOf(provider)).size)
        for (event in listOf(night, provider, provider.copy(providerId = null), night.copy(reviewRequired = true))) {
            assertNotNull(event.problem())
            assertThrows(IllegalArgumentException::class.java) { event.bounds() }
            if (event != night) assertNull(event.calendarBounds())
        }
    }
}
