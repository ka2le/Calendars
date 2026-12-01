package dev.kalle.calendars

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Small calendar glyphs drawn with the same rounded strokes as the app's navigation controls. */
@Composable fun ViewIcon(view: CalendarView, color: Color = Ink) {
    Canvas(Modifier.size(24.dp)) {
        val unit = size.width / 24f
        fun line(x: Float, y: Float, x2: Float, y2: Float) = drawLine(color, Offset(x * unit, y * unit), Offset(x2 * unit, y2 * unit), 1.7f * unit, StrokeCap.Round)
        fun bar(x: Float, y: Float, width: Float, height: Float) = drawRoundRect(color, Offset(x * unit, y * unit), Size(width * unit, height * unit), CornerRadius(unit, unit))
        if (view == CalendarView.EVENTS) {
            repeat(3) { row -> val y = 5f + row * 7; bar(2f, y, 3f, 3f); line(9f, y + 1.5f, 22f, y + 1.5f) }
        } else {
            drawRoundRect(color, Offset(2 * unit, 4 * unit), Size(20 * unit, 18 * unit), CornerRadius(3 * unit, 3 * unit), style = Stroke(1.7f * unit))
            line(2f, 9f, 22f, 9f); line(7f, 2f, 7f, 6f); line(17f, 2f, 17f, 6f)
            when (view) {
                CalendarView.MONTH_EXPANDED -> repeat(3) { row -> repeat(3) { col -> bar(5f + col * 5, 12f + row * 3.5f, 3.4f, 1.8f) } }
                CalendarView.MONTH_COMPACT -> repeat(2) { row -> repeat(3) { col -> drawCircle(color, unit, Offset((7f + col * 5) * unit, (13f + row * 5) * unit)) } }
                CalendarView.WEEK -> { line(9f, 9f, 9f, 22f); line(15f, 9f, 15f, 22f); bar(4f, 11f, 3f, 5f); bar(11f, 16f, 2f, 4f); bar(17f, 12f, 3f, 6f) }
                else -> Unit
            }
        }
    }
}
