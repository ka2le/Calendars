package dev.kalle.calendars

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CalendarFocusChecks {
    private val today = LocalDate.of(2027, 1, 1)
    private val browsing = CalendarFocus("2027-03-08", "2027-04", "draft")

    @Test fun sameDayRetainsSelectionBrowsedMonthAndOpenEditor() {
        assertEquals(browsing, browsing.onOpen("2027-01-01", today))
    }

    @Test fun newYearSelectsTodayEvenWhenBrowsingFutureDates() {
        assertEquals(CalendarFocus("2027-01-01", "2027-01", ""), browsing.onOpen("2026-12-31", today))
    }

    @Test fun newDayResetsTheMonthEvenWhenTodayWasAlreadySelected() {
        val saved = browsing.copy(day = today.toString())
        assertEquals(CalendarFocus("2027-01-01", "2027-01", ""), saved.onOpen("2026-12-18", today))
    }

    @Test fun movingBackAcrossALocalDateBoundaryAlsoRefocuses() {
        assertEquals(CalendarFocus("2027-01-01", "2027-01", ""), browsing.onOpen("2027-01-02", today))
    }

    @Test fun upgradeWithoutAnOpenDatePreservesExistingNavigation() {
        assertEquals(browsing, browsing.onOpen(null, today))
    }

    @Test fun restoredEditorFollowsItsKeyWhenTheProviderPopulatesTheDay() {
        val earlier = List(5) { AgendaLine.Event(EventDraft(id = "earlier-$it"), today) }
        val south = AgendaLine.Event(EventDraft(id = "south", providerId = 12L), today)
        assertEquals(null, editorPosition("south", 2, emptyList(), emptyList()))
        assertEquals(EditorPosition("south", 8), editorPosition("south", 2, emptyList(), earlier + south))
        val reviews = listOf(EventDraft(id = "receipt", reviewRequired = true))
        val upcoming = listOf(AgendaLine.Date(today)) + earlier + south
        assertEquals(EditorPosition("south", 9), editorPosition("south", 1, reviews, upcoming))
        assertEquals(EditorPosition("photo-receipt", 2), editorPosition("receipt", 1, reviews, upcoming))
    }
}
