package dev.kalle.calendars

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate

val Layer.color get() = when (this) {
    Layer.Meals -> Color(0xFFBD4C08)
    Layer.Workouts -> Color(0xFF214FA3)
    Layer.Meditation -> Color(0xFF006C63)
    Layer.Weather -> Color(0xFF438FC1)
    Layer.Screen -> Quiet
}

private fun DrawScope.line(x: Float, y: Float, x2: Float, y2: Float, width: Float, color: Color = Color.White) =
    drawLine(color, Offset(x, y), Offset(x2, y2), width, StrokeCap.Round)

@Composable
fun LayerIcon(layer: Layer, diameter: Dp, describe: Boolean = false) {
    val label = layer.label
    Canvas(Modifier.size(diameter).semantics { if (describe) contentDescription = label }) {
        scale(size.minDimension / 32f, pivot = Offset.Zero) {
            val color = layer.color
            val c = Offset(16f, 16f)
            when (layer) {
                Layer.Meals -> {
                    drawCircle(Color.White, 16f, c)
                    drawCircle(color, 14.5f, c)
                    line(11f, 7f, 11f, 25f, 2.5f)
                    for (x in listOf(7.5f, 14.5f)) {
                        line(x, 7f, x, 14f, 2f)
                        line(x, 14f, 11f, 15.5f, 2f)
                    }
                    drawPath(Path().apply {
                        moveTo(22.5f, 6f)
                        quadraticTo(18f, 8f, 18f, 18f)
                        lineTo(23.5f, 18f)
                        lineTo(23.5f, 7f)
                        close()
                    }, Color.White)
                    line(22.2f, 16f, 22.2f, 25f, 2.6f)
                }
                Layer.Workouts -> {
                    drawRoundRect(Color.White, size = Size(32f,32f), cornerRadius = CornerRadius(7f))
                    drawRoundRect(color, Offset(1.5f,1.5f), Size(29f,29f), CornerRadius(5.5f))
                    rotate(-32f, c) {
                        line(4f,16f,28f,16f,3.2f)
                        for (x in listOf(9f,23f)) line(x,9.5f,x,22.5f,3.5f)
                        for (x in listOf(5.5f,26.5f)) line(x,12.5f,x,19.5f,2.4f)
                    }
                }
                Layer.Meditation -> {
                    drawCircle(Color.White, 16f, c)
                    drawCircle(color, 14.5f, c)
                    drawCircle(Color.White, 3f, c)
                    repeat(10) { i ->
                        rotate(i * 36f, c) {
                            val y = if (i % 2 == 0) 5.5f else 7f
                            val seed = if (i % 2 == 0) Color.White else Color(0xFF92E6DC)
                            line(16f, 11f, 16f, y, 1.5f, seed)
                            drawCircle(seed, 1.65f, Offset(16f,y))
                        }
                    }
                }
                Layer.Weather -> {
                    drawCircle(Sun, 8f, Offset(11f,11f))
                    drawCircle(color, 8f, Offset(19f,14f))
                    drawRoundRect(color, Offset(3f,14f), Size(27f,12f), CornerRadius(6f))
                }
                Layer.Screen -> {
                    drawRoundRect(color, Offset(8f,4f), Size(16f,24f), CornerRadius(4f), style = Stroke(2.2f))
                    line(14f,24f,18f,24f,2f,color)
                }
            }
        }
    }
}

fun heat(fraction: Float) = Color(0xFF343434).copy(alpha = .025f + fraction.coerceIn(0f,1f) * .19f)

@Composable
private fun HeatScale(modifier: Modifier) {
    Row(modifier.height(12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(7) { Box(Modifier.weight(1f).fillMaxHeight().background(heat(it / 6f), RoundedCornerShape(3.dp))) }
    }
}

@Composable
fun HeatLegend(week: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
        val wrap = maxWidth < 250.dp * LocalDensity.current.fontScale
        val label = @Composable { Text(Layer.Screen.label, style = Small.copy(fontWeight = FontWeight.SemiBold), color = Quiet) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (wrap) label()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (!wrap) label()
                Text(if (week) "0" else "0 h", style = Small, color = Quiet)
                HeatScale(Modifier.weight(1f))
                Text(if (week) "60 min" else "6 h+", style = Small, color = Quiet)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterMenu(visible: Set<Layer>, layers: Layers, change: (Set<Layer>, Boolean) -> Unit, access: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var undo by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val title = uiText("Filters", "Filter")
    val active = visible.isNotEmpty()
    val color = if (active) SkyDeep else Ink
    Box {
        TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(title) } }, state = rememberTooltipState()) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = title; stateDescription = visible.joinToString { it.label }.ifEmpty {
                    uiText("All hidden", "Alla dolda")
                } },
                contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(42.dp).background(if (active) SkyTop else Color.Transparent, CircleShape).padding(8.dp)) {
                    scale(size.width / 32f, pivot = Offset.Zero) {
                        listOf(10f,22f,13f).forEachIndexed { index, x ->
                            val y = 7f + 9f * index
                            line(4f,y,x-3f,y,2.3f,color)
                            line(x+3f,y,28f,y,2.3f,color)
                            drawCircle(color,3f,Offset(x,y),style = Stroke(2.3f))
                        }
                    }
                }
            }
        }
        val width = (256.dp * LocalDensity.current.fontScale).coerceIn(256.dp, 340.dp)
        DropdownMenu(open, { open = false }, Modifier.width(width)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = Body.copy(fontWeight = FontWeight.SemiBold), color = Ink)
                if (active) TextButton({
                    undo = visible.mapTo(arrayListOf()) { it.name }
                    change(emptySet(), false)
                }) { Text(uiText("Hide all", "Dölj alla")) }
                else if (undo.isNotEmpty()) TextButton({
                    change(Layer.entries.filter { it.name in undo }.toSet(), true)
                    undo = arrayListOf()
                }) { Text(uiText("Undo", "Ångra")) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Layer.entries.forEach { layer ->
                val checked = layer in visible
                Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                    undo = arrayListOf()
                    change(if (it) visible + layer else visible - layer, false)
                    if (it && layer == Layer.Screen) access()
                }.heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LayerIcon(layer, 30.dp)
                    Column(Modifier.weight(1f)) {
                        Text(layer.label, style = Body, color = Ink)
                        if (layer == Layer.Weather && checked) {
                            val hint = when (layers.issues[layer]) {
                                LayerIssue.Disabled -> uiText("Sharing off in Cloudbreak", "Delning avstängd i Cloudbreak")
                                null -> layers.forecast.firstOrNull()?.location
                                    ?: uiText("Week & expanded month", "Vecka och utökad månad")
                                else -> uiText("Cloudbreak unavailable", "Cloudbreak saknas")
                            }
                            Text(hint, style = Small, color = Quiet)
                        }
                        if (layer == Layer.Screen) {
                            Text(uiText("Background heatmap", "Värmekarta i bakgrunden"), style = Small, color = Quiet)
                            HeatScale(Modifier.fillMaxWidth().padding(top = 5.dp))
                        }
                    }
                    Checkbox(checked, null, colors = CheckboxDefaults.colors(uncheckedColor = Quiet))
                }
            }
        }
    }
}

fun Modifier.dayBackground(layers: Layers, date: LocalDate, chosen: Boolean): Modifier {
    val day = layers.screen[date]
    if (day == null) return background(if (chosen) Color.White else Color.Transparent)
    return background(heat(day.total / 21600000f)).then(
        if (chosen) Modifier.border(1.5.dp, SkyDeep, RoundedCornerShape(10.dp)) else Modifier)
}

@Composable
fun DayMarkers(markers: List<Layer>, modifier: Modifier) {
    if (markers.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val diameter = minOf(18.dp, (maxWidth / minOf(2, markers.size)))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            markers.chunked(2).forEach { pair ->
                Row { pair.forEach { LayerIcon(it, diameter, true) } }
            }
        }
    }
}
