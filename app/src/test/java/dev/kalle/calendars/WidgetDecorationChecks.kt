package dev.kalle.calendars

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WidgetDecorationChecks {
    @Test fun onlySpecialDaysChangeTheScene() {
        val expected = mapOf(
            "2026-02-14" to WidgetDecoration.HeartBalloon,
            "2026-04-05" to WidgetDecoration.Eggs,
            "2026-06-19" to WidgetDecoration.Maypole,
            "2026-10-31" to WidgetDecoration.Ghost,
            "2026-12-24" to WidgetDecoration.Presents,
            "2026-12-31" to WidgetDecoration.Fireworks
        )
        val start = LocalDate.of(2026, 1, 1)
        for (day in 0..start.lengthOfYear()) {
            val date = start.plusDays(day.toLong())
            assertEquals(date.toString(), expected[date.toString()], widgetDecoration(date))
        }
    }

    @Test fun movingDatesFollowTheYear() {
        for (sunday in listOf("2027-03-28", "2028-04-16", "2038-04-25", "2049-04-18", "2076-04-19")) {
            assertEquals(sunday, WidgetDecoration.Eggs, widgetDecoration(LocalDate.parse(sunday)))
        }
        assertEquals(WidgetDecoration.Maypole, widgetDecoration(LocalDate.of(2027, 6, 25)))
        assertEquals(null, widgetDecoration(LocalDate.of(2027, 6, 19)))
    }
}
