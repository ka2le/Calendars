package dev.kalle.calendars

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class LanguageTest {
    private val original = Locale.getDefault()

    @After fun reset() {
        Locale.setDefault(original)
        AppLanguage.restore(null)
    }

    @Test fun englishIsDefaultEvenOnSwedishDevicesAndSwitchingPreservesData() {
        Locale.setDefault(Locale.forLanguageTag("sv-SE"))
        AppLanguage.restore(null)
        assertEquals(Locale.UK, AppLanguage.locale)

        val date = java.time.LocalDate.of(2026, 12, 14)
        val event = EventDraft(title = "Party", startDate = "14.12.2026")
        assertEquals("Monday 14 December 2026", date.format(longDate))
        assertEquals("Week view", CalendarView.WEEK.label)
        AppLanguage.restore("sv")
        assertEquals("måndag 14 december 2026", date.format(longDate))
        assertEquals("Vecka", CalendarView.WEEK.label)
        assertEquals("På den här enheten", localSource.name)
        assertEquals("Party", event.title)
        assertEquals(date, parseDate(event.startDate))
        assertEquals("Ange en titel för händelsen.", event.copy(title = "").problem())
        assertEquals("MTOTFLS", weekdayInitials.joinToString(""))
        AppLanguage.restore("en")
        assertEquals("Week view", CalendarView.WEEK.label)
    }
}
