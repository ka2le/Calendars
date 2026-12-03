package dev.kalle.calendars

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZonedDateTime

class DateRefreshChecks {
    @Test fun nextRefreshFollowsLocalMidnightAcrossMonthAndYearBoundaries() {
        assertEquals(Instant.parse("2027-01-01T00:00:01Z").toEpochMilli(),
            nextDateRefresh(ZonedDateTime.parse("2026-12-31T23:59:59Z")))
        assertEquals(Instant.parse("2028-02-29T00:00:01Z").toEpochMilli(),
            nextDateRefresh(ZonedDateTime.parse("2028-02-28T15:00:00Z")))
    }

    @Test fun nextRefreshUsesCalendarDaysAcrossDaylightSavingTransitions() {
        assertEquals(Instant.parse("2026-03-29T22:00:01Z").toEpochMilli(),
            nextDateRefresh(ZonedDateTime.parse("2026-03-29T00:30:00+01:00[Europe/Budapest]")))
        assertEquals(Instant.parse("2026-10-25T23:00:01Z").toEpochMilli(),
            nextDateRefresh(ZonedDateTime.parse("2026-10-25T00:30:00+02:00[Europe/Budapest]")))
    }

    @Test fun nextRefreshUsesTheCurrentZoneRatherThanUtc() {
        assertEquals(Instant.parse("2026-12-02T15:00:01Z").toEpochMilli(),
            nextDateRefresh(ZonedDateTime.parse("2026-12-02T23:30:00+09:00[Asia/Tokyo]")))
    }
}
