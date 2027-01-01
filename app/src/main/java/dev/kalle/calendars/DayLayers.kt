package dev.kalle.calendars

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.time.*
import kotlin.math.roundToInt

private val strong = Body.copy(fontWeight = FontWeight.SemiBold)
private fun slotName(slot: String) = if (slot == "lunch") uiText("Lunch","Lunch") else uiText("Dinner","Middag")

// Reveal only when the user expands a row, never on a restored scroll position.
@Composable
private fun revealMeal(): Pair<Modifier, () -> Unit> {
    val requester = remember { BringIntoViewRequester() }
    var pending by remember { mutableStateOf(false) }
    LaunchedEffect(pending) {
        if (pending) {
            withFrameNanos { }
            requester.bringIntoView()
            pending = false
        }
    }
    return Modifier.bringIntoViewRequester(requester) to { pending = true }
}

internal fun Forecast.summary() = "${temperature.roundToInt()}°  " + when (condition) {
    "clear" -> uiText("Clear","Klart")
    "cloud" -> uiText("Cloudy","Molnigt")
    "partly" -> uiText("Partly cloudy","Halvklart")
    "rain" -> uiText("Rain","Regn")
    "snow" -> uiText("Snow","Snö")
    "storm" -> uiText("Storm","Storm")
    "fog" -> uiText("Fog","Dimma")
    else -> ""
}

@Composable
fun DayContext(day: LocalDate, today: LocalDate, layers: Layers, access: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        layers.issues.filterKeys { it != Layer.Weather }.forEach { (layer, issue) ->
            val name = layer.peer?.nameInUi ?: layer.label
            when (issue) {
                LayerIssue.Access -> TextButton(access) {
                    Text(uiText("Allow usage access for screen time","Ge åtkomst till användningsdata för skärmtid"))
                }
                LayerIssue.Disabled -> TextButton({
                    layer.peer?.let { peer ->
                        if (peer.trusted(context.packageManager))
                            context.packageManager.getLaunchIntentForPackage(peer.pkg)?.let { context.startActivity(it) }
                    }
                }) { Text(uiText("Sharing off · Open $name","Delning avstängd · Öppna $name")) }
                else -> Text(name + if (issue == LayerIssue.Missing) uiText(" unavailable", " saknas")
                    else uiText(" could not be read", " kunde inte läsas"), Modifier.padding(start = 8.dp), style = Small, color = Quiet)
            }
        }
        if (layers.showScreen && day <= today && (!layers.loading || day in layers.screen)) {
            val data = layers.screen[day]
            val total = data?.let {
                when {
                    it.total in 1L..59999L -> "<1 min"
                    it.total < 3600000 -> "${it.total / 60000} min"
                    else -> "${it.total / 3600000} h ${it.total / 60000 % 60} min"
                }
            }
            val partial = data != null && data.hours.first() == null
            var showHours by rememberSaveable(day) { mutableStateOf(false) }
            val toggle = if (showHours) uiText("Hide hours", "Dölj timmar") else uiText("Show hours", "Visa timmar")
            Row(Modifier.fillMaxWidth().then(if (data == null) Modifier else Modifier.clickable(role = Role.Button,
                onClickLabel = toggle) { showHours = !showHours }).heightIn(min = 44.dp)
                .padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LayerIcon(Layer.Screen, 24.dp)
                if (total != null) Text(total, style = strong, color = Ink)
                Text(Layer.Screen.label + when {
                    data == null -> uiText(" unavailable"," saknas")
                    partial -> uiText(" · partial"," · ofullständig")
                    else -> ""
                }, Modifier.weight(1f), style = Small, color = Quiet)
                if (data != null) Chevron(Quiet, left = showHours)
            }
            if (showHours && data != null) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                data.hours.forEachIndexed { hour, ms ->
                    if (ms != null) Column(Modifier.background(heat(ms / 3600000f), ChipShape).padding(8.dp)) {
                        Text("%02d:00".format(hour), style = Small, color = Quiet)
                        Text(if (ms in 1..59999L) "<1 min" else "${ms / 60000} min", style = Small, color = Ink)
                    }
                }
            }
        }

    }
}

class MealActions(private val context: Context, private val scope: CoroutineScope, private val snack: SnackbarHostState,
                  private val launchRecipe: (Intent) -> Unit) {
    private val resolver get() = context.contentResolver
    fun write(meal: Meal, remove: Boolean = false) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (remove) check(resolver.delete(Uri.withAppendedPath(mealsUri, meal.id), null, null) == 1)
                    else checkNotNull(resolver.insert(mealsUri, meal.values()))
                }
                if (remove && snack.showSnackbar(meal.title + uiText(" removed"," borttagen"), uiText("Undo","Ångra"),
                        duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) write(meal)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snack.showSnackbar(uiText("Could not change meal. Check for an existing plan.","Kunde inte ändra måltiden. Kontrollera befintlig planering."))
            }
        }
    }
    fun recipe(id: String) {
        val food = Peer.Food
        runCatching {
            check(food.trusted(context.packageManager))
            launchRecipe(Intent("${food.pkg}.CALENDAR_RECIPE").setPackage(food.pkg).putExtra("id", id))
        }.onFailure { scope.launch { snack.showSnackbar(uiText("Recipe unavailable in Food","Recept saknas i Food")) } }
    }
}

@Composable
fun LayerRow(item: Occurrence, layers: Layers, today: LocalDate, actions: MealActions) {
    val layer = item.layer
    val meal = item.meal
    val time = item.start.local(layers.zone)
    var open by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf("") }
    val (anchor, reveal) = revealMeal()
    val editLabel = if (open) uiText("Collapse meal", "Fäll ihop måltid") else uiText("Edit meal", "Ändra måltid")
    val shape = RoundedCornerShape(when (layer) {
        Layer.Workouts -> 7.dp
        Layer.Meals -> if (open) 18.dp else 28.dp
        else -> 16.dp
    })
    val fill = when (layer) {
        Layer.Workouts -> Color(0xFFE2EEFF)
        Layer.Meals -> Color(0xFFFFE9D4)
        Layer.Meditation -> Color(0xFFDBF5EE)
        else -> tint(layer.color,.13f)
    }
    Row(anchor.fillMaxWidth().padding(horizontal = 12.dp)) {
        if (!open) Column(Modifier.width(10.dp + 46.dp * LocalDensity.current.fontScale).padding(top = 12.dp, end = 10.dp),
            horizontalAlignment = Alignment.End) {
            Text(time.format(timeFormat), style = Body.copy(fontFamily = Round), color = Ink)
            if (meal != null) Text(item.end.local(layers.zone).format(timeFormat), style = Small.copy(fontFamily = Round), color = Quiet)
        }
        Column(Modifier.weight(1f).clip(shape).background(fill)) {
            Row(Modifier.fillMaxWidth().then(if (meal != null) Modifier.clickable(role = Role.Button, onClickLabel = editLabel) {
                open = !open
                picker = ""
                if (open) reveal()
            } else Modifier)
                .padding(9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LayerIcon(layer, 36.dp)
                Column(Modifier.weight(1f)) {
                    Text(item.title.ifBlank { layer.label }, style = strong, color = Ink)
                    val mins = (item.end - item.start) / 60000
                    val caption = if (meal != null) slotName(meal.slot) + if (meal.recipeId.isBlank()) "" else " · Food"
                        else layer.peer!!.nameInUi + " · " + if (mins == 0L) "<1 min" else "$mins min"
                    Text(caption, style = Small, color = layer.color)
                }
            }
            if (meal != null && open) {
                fun move(date: LocalDate, clock: LocalTime) {
                    val local = date.atTime(clock)
                    if (layers.zone.rules.getValidOffsets(local).isEmpty()) { picker = "invalid"; return }
                    val next = ZonedDateTime.ofLocal(local, layers.zone, time.offset).toInstant().toEpochMilli()
                    if (next == meal.start) return
                    actions.write(meal.copy(start = next, end = next + meal.end - meal.start, zone = layers.zone.id))
                }
                fun toggle(which: String) {
                    picker = if (picker == which) "" else which
                    if (picker.isNotEmpty()) reveal()
                }
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ toggle("day") }, Modifier.weight(1f)) {
                        Text(friendlyDate(time.toLocalDate(), today))
                    }
                    TextButton({ toggle("time") }) { Text(time.format(timeFormat) + " – " + item.end.local(layers.zone).format(timeFormat)) }
                }
                when (picker) {
                    "day" -> DatePicker(time.toLocalDate(), today, layer.color, false) { picker = ""; move(it, time.toLocalTime()) }
                    "time" -> TimeWheels(time.toLocalTime(), layer.color, false) { move(time.toLocalDate(), it) }
                    "invalid" -> Text(uiText("Choose a valid local time","Välj en giltig lokal tid"), color = Berry)
                }
                if (meal.recipeId.isNotBlank()) TextButton({ actions.recipe(meal.recipeId) }, Modifier.padding(start = 8.dp)) {
                    Text(uiText("Recipe & groceries in Food","Recept och inköp i Food"))
                }
                TextButton({ actions.write(meal, remove = true) }, Modifier.padding(start = 8.dp)) { Text(uiText("Remove meal","Ta bort måltid"), color = Berry) }
            }
        }
    }
}

@Composable
fun MealMenu(slots: List<String>, choose: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }, Modifier.semantics {
            contentDescription = uiText("Plan meal", "Planera måltid")
        }) { LayerIcon(Layer.Meals, 30.dp) }
        DropdownMenu(menu, { menu = false }) {
            slots.forEach { slot ->
                DropdownMenuItem(text = { Text(slotName(slot), style = strong, color = Ink) },
                    onClick = { menu = false; choose(slot) })
            }
        }
    }
}

@Composable
fun PlanMeal(plan: AgendaLine.Plan, layers: Layers, actions: MealActions, close: () -> Unit) {
    val (day, slot) = plan
    var clock by rememberSaveable { mutableStateOf(plan.clock) }
    var wheel by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val (anchor, reveal) = revealMeal()
    val label = slotName(slot)
    val local = day.atTime(readTime(clock))
    val valid = layers.zone.rules.getValidOffsets(local).isNotEmpty()
    val start = local.atZone(layers.zone).toInstant().toEpochMilli()
    fun plan(title: String, recipe: String = "") {
        if (!valid || title.isBlank()) return
        focus.clearFocus()
        actions.write(Meal(uid(), recipe, title, slot, start, start + 3600000, layers.zone.id))
    }
    Column(anchor.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton({
                focus.clearFocus()
                wheel = !wheel
                if (wheel) reveal()
            }, Modifier.semantics { contentDescription = uiText("Change time for $label", "Ändra tid för $label") }) { Text(clock) }
            val action = uiText("Close", "Stäng")
            Row(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = action) {
                focus.clearFocus()
                wheel = false
                close()
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LayerIcon(Layer.Meals, 24.dp)
                Text(label, Modifier.weight(1f), style = strong, color = Ink)
                Text("×", Modifier.clearAndSetSemantics {}, style = Body.copy(fontSize = 23.sp), color = SkyDeep)
            }
        }
        if (wheel) TimeWheels(readTime(clock), Layer.Meals.color, false) { clock = it.format(timeFormat) }
        if (!valid) Text(uiText("Choose a valid local time","Välj en giltig lokal tid"), color = Berry)
        val recipes = layers.recipes.filter { it.slot == "any" || it.slot == slot }
        val matches = recipes.filter { it.title.contains(name.trim(), ignoreCase = true) }
        val prompt = if (recipes.isEmpty()) uiText("Write my own", "Skriv eget")
            else uiText("Find or write a meal", "Sök eller skriv en måltid")
        Row(Modifier.padding(start = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(name, { name = it }, Modifier.weight(1f), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { plan(name.trim()) }),
                label = { Text(prompt) })
            if (name.isNotBlank()) TextButton({ plan(name.trim()) }, enabled = valid) { Text(uiText("Plan","Planera")) }
        }
        if (matches.isNotEmpty()) {
            Column(Modifier.padding(start = 12.dp)) {
                Text(uiText("Suggestions from Food","Förslag från Food"), style = Small, color = Quiet)
                matches.take(4).forEach { recipe ->
                    HorizontalDivider(Modifier.padding(top = 3.dp))
                    Text(recipe.title, Modifier.fillMaxWidth().clickable(enabled = valid, role = Role.Button,
                        onClickLabel = uiText("Plan for $label", "Planera för $label")) { plan(recipe.title, recipe.id) }
                        .heightIn(min = 48.dp).padding(vertical = 12.dp), style = strong, color = SkyDeep)
                }
            }
        }
    }
}
