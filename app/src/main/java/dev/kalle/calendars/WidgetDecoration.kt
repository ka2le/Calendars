package dev.kalle.calendars

import androidx.annotation.DrawableRes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

/** Offsets in the month's 512-unit artwork keep the fir and the summer cloud clear of two-digit dates. */
internal enum class WidgetDecoration(@get:DrawableRes val drawable: Int, val sceneX: Int = 0, val sceneY: Int = 0) {
    HeartBalloon(R.drawable.widget_heart_balloon),
    Eggs(R.drawable.widget_eggs),
    Maypole(R.drawable.widget_maypole, sceneX = -12, sceneY = -22),
    Ghost(R.drawable.widget_ghost, sceneY = 10),
    Presents(R.drawable.widget_presents, sceneX = -56),
    Fireworks(R.drawable.widget_fireworks, sceneX = -56)
}

internal fun widgetDecoration(date: LocalDate): WidgetDecoration? = with(date) {
    when {
        month == Month.FEBRUARY && dayOfMonth == 14 -> WidgetDecoration.HeartBalloon
        (month == Month.MARCH || month == Month.APRIL) && date == easterSunday(year) -> WidgetDecoration.Eggs
        month == Month.JUNE && dayOfMonth in 19..25 && dayOfWeek == DayOfWeek.FRIDAY -> WidgetDecoration.Maypole
        month == Month.OCTOBER && dayOfMonth == 31 -> WidgetDecoration.Ghost
        month == Month.DECEMBER && dayOfMonth == 24 -> WidgetDecoration.Presents
        month == Month.DECEMBER && dayOfMonth == 31 -> WidgetDecoration.Fireworks
        else -> null
    }
}

/** Gregorian Easter follows the ecclesiastical full moon. Oudin's method, https://aa.usno.navy.mil/faq/easter */
private fun easterSunday(year: Int): LocalDate {
    val century = year / 100
    val cycle = year % 19
    val correction = (century - (century - 17) / 25) / 3
    val offset = (century - century / 4 - correction + 19 * cycle + 15) % 30
    val daysAfterEquinox = if (offset == 29 || (offset == 28 && cycle > 10)) offset - 1 else offset
    return LocalDate.of(year, Month.MARCH, 21).plusDays(daysAfterEquinox.toLong())
        .with(TemporalAdjusters.next(DayOfWeek.SUNDAY))
}
