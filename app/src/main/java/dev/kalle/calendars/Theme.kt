package dev.kalle.calendars

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Light and breezy, taken from the launcher icons' month scenes rather than from any one month: a white page,
 * a pale sky behind the month you browse, night-navy ink, the June sky for today and the sun for creating.
 * Calendars keep their own colours, as markers and as pale tints behind their events, so the colour that
 * identifies a calendar is never also an action or a warning. Dates and times use the icons' rounded Fredoka.
 */
val Page = Color(0xFFFCFDFF)
val SkyTop = Color(0xFFD9ECFB)
val SkyBottom = Color(0xFFEEF6FD)
val Ink = Color(0xFF1B2540)
val Quiet = Color(0xFF65708A)
val Hairline = Color(0x1F1B2540)
/** Today, and links. */
val Sky = Color(0xFF2F92DD)
val SkyDeep = Color(0xFF1C6FB5)
/** Creating something. */
val Sun = Color(0xFFFFC83D)
/** The offline calendar: the icons' meadow. */
val Meadow = Color(0xFF4FAE57)
val Berry = Color(0xFFCF3A40)
/** Soft neutral panels for setup and recovery. */
val Mist = Color(0xFFF0F4F9)

val Round = FontFamily(
    Font(R.font.fredoka, FontWeight.Normal), Font(R.font.fredoka, FontWeight.Medium), Font(R.font.fredoka, FontWeight.SemiBold))
val Sans = FontFamily(
    Font(R.font.instrument_sans_regular), Font(R.font.instrument_sans_medium, FontWeight.Medium),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold))

val ChipShape = RoundedCornerShape(12.dp)
val CardShape = RoundedCornerShape(18.dp)

/** A calendar's own colour, opaque even when a provider stores it without alpha. */
fun sourceColor(s: Source?): Color = s?.let { Color(it.color).copy(alpha = 1f) } ?: Quiet
/** The pale wash behind a calendar's events. */
fun tint(c: Color, amount: Float = .15f) = lerp(Color.White, c, amount)
/** A calendar's colour deep enough to read as text on its own tint. */
fun shade(c: Color) = lerp(c, Ink, .45f)

@Composable fun CalendarTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = SkyDeep, onPrimary = Color.White, secondary = Sun, onSecondary = Ink,
            background = Page, onBackground = Ink, surface = Page, onSurface = Ink, onSurfaceVariant = Quiet,
            surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerLow = Mist,
            outline = Hairline, outlineVariant = Hairline, error = Berry,
            inverseSurface = Ink, inverseOnSurface = Color.White, inversePrimary = Sun),
        typography = Typography(
            bodyLarge = base.bodyLarge.copy(fontFamily = Sans),
            bodyMedium = base.bodyMedium.copy(fontFamily = Sans),
            titleLarge = base.titleLarge.copy(fontFamily = Sans, fontWeight = FontWeight.SemiBold),
            labelLarge = base.labelLarge.copy(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)),
        content = content)
}

val Small = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 17.sp)
val Body = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 21.sp)
