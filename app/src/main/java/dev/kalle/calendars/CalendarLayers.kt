package dev.kalle.calendars

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*
import java.time.*

enum class Peer(val pkg: String, private val sha256: String, val nameInUi: String) {
    Clock("dev.kalle.appfactory.clock", "683C00369C72E4B206C818F4B12D334BBB198096A84CB2122B380C86BB775079", "Clock"),
    Food("dev.kalle.food", "6B90FE44E363DA68951188A4CB530C5CE4E66346C390EF4EC57361CFBD9CC4EB", "Food"),
    Training("dev.kalle.training", "A39338D46115CBDC67586E865A1CD1D9B07E9F8A06536C9090C278C4724BE616", "Sir KG"),
    Breath("dev.kalle.onebreath", "D611403624B681A53BB80486EC7CA0B2294BA7F5D3A8440EDCA98299BBC2C67B", "1Breath"),
    Cloud("dev.kalle.discgolfdrizzle", "276B2608BF449D8673691A1D646357115C6984AC902625AED5B3A51116EA78FD", "Cloudbreak");

    val uri get() = Uri.parse("content://$pkg.calendar/v1/items")
    private val digest = sha256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    fun trusted(pm: PackageManager) = pm.hasSigningCertificate(pkg, digest, PackageManager.CERT_INPUT_SHA256)
}

enum class Layer(val peer: Peer?, private val en: String, private val sv: String) {
    Meals(Peer.Food, "Meals", "Måltider"), Workouts(Peer.Training, "Workouts", "Träningspass"),
    Meditation(Peer.Breath, "Meditation", "Meditation"), Weather(Peer.Cloud, "Weather", "Väder"),
    Screen(null, "Screen time", "Skärmtid");

    val label get() = uiText(en, sv)
}

data class Recipe(val id: String, val title: String, val slot: String)
data class Forecast(val start: Long, val end: Long, val location: String, val temperature: Double, val condition: String, val rainMm: Double? = null)

data class Occurrence(val layer: Layer, val id: String, val title: String, val start: Long, val end: Long,
                      val meal: Meal? = null) {
    val key get() = "layer-$layer-$id"

    // A view-only projection for Calendar's existing sorting and collision layout. UTC avoids
    // ambiguity during fall-back. Preserve sub-minute sessions by rounding the end up.
    fun displayEvent(): EventDraft {
        val a = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC)
        val b = Instant.ofEpochMilli(end + 59999).atZone(ZoneOffset.UTC)
        return EventDraft(id = key, source = "overlay", title = title, zone = "UTC",
            startDate = a.format(dateFormat), startTime = a.format(timeFormat),
            endDate = b.format(dateFormat), endTime = b.format(timeFormat))
    }
}

enum class LayerIssue { Missing, Disabled, Access, Failed }

data class Layers(
    val visible: Set<Layer> = emptySet(),
    val items: Map<String, Occurrence> = emptyMap(),
    val recipes: List<Recipe> = emptyList(),
    val forecast: List<Forecast> = emptyList(),
    val screen: Map<LocalDate, ScreenDay> = emptyMap(),
    val issues: Map<Layer, LayerIssue> = emptyMap(),
    val zone: ZoneId = ZoneId.systemDefault(),
    val loading: Boolean = false
) {
    val events = items.values.map { it.displayEvent() }
    val showScreen get() = Layer.Screen in visible && Layer.Screen !in issues
    fun markers(day: LocalDate): List<Layer> {
        val start = day.epoch(zone)
        val end = day.plusDays(1).epoch(zone)
        return items.values.filter { it.start < end && it.end > start }.map { it.layer }.distinct().sorted()
    }
    val weatherDays = forecastDays(forecast, zone)
    fun weatherAt(time: Long) = forecast.firstOrNull { time >= it.start && time < it.end }
}

fun LocalDate.epoch(zone: ZoneId) = atStartOfDay(zone).toInstant().toEpochMilli()
fun Long.local(zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(this).atZone(zone)

private fun Cursor.string(key: String) = requireNotNull(getString(getColumnIndexOrThrow(key)))
private fun Cursor.ms(key: String) = getLong(getColumnIndexOrThrow(key))
private fun Context.rows(uri: Uri, each: Cursor.() -> Unit): Boolean {
    requireNotNull(contentResolver.query(uri, null, null, null, null)).use { cursor ->
        if (!cursor.extras.getBoolean("enabled", true)) return false
        while (cursor.moveToNext()) cursor.each()
    }
    return true
}

internal fun Context.readLayers(visible: Set<Layer>, range: Days): Layers {
    val zone = ZoneId.systemDefault()
    val from = range.first.epoch(zone)
    val to = range.last.plusDays(1).epoch(zone)
    val items = mutableListOf<Occurrence>()
    val recipes = mutableListOf<Recipe>()
    val forecast = mutableListOf<Forecast>()
    val issues = mutableMapOf<Layer, LayerIssue>()
    var screen = emptyMap<LocalDate, ScreenDay>()
    for (layer in visible) {
        try {
            val peer = layer.peer
            if (peer == null) {
                if (usageAllowed()) screen = screenHistory(zone) else issues[layer] = LayerIssue.Access
                continue
            }
            if (layer == Layer.Meals) rows(mealsUri) {
                val meal = Meal(string("id"), string("recipeId"), string("title"), string("slot"),
                    ms("startMs"), ms("endMs"), string("zone"))
                items += Occurrence(layer, meal.id, meal.title, meal.start, meal.end, meal)
            }
            val provider = packageManager.resolveContentProvider(peer.uri.authority!!, 0)
            if (provider == null) {
                issues[layer] = LayerIssue.Missing
                continue
            }
            require(provider.packageName == peer.pkg && peer.trusted(packageManager))
            val uri = if (layer == Layer.Meals) peer.uri else peer.uri.buildUpon()
                .appendQueryParameter("from", from.toString()).appendQueryParameter("to", to.toString()).build()
            val enabled = rows(uri) {
                if (layer == Layer.Meals) {
                    recipes += Recipe(string("id"), string("title"), string("slot"))
                    return@rows
                }
                val start = ms("startMs")
                val end = ms("endMs")
                if (start >= end || start >= to || end <= from) return@rows
                if (layer == Layer.Weather) {
                    val temp = getColumnIndexOrThrow("tempC")
                    if (!isNull(temp) && getDouble(temp).isFinite())
                        forecast += Forecast(start, end, string("location"), getDouble(temp), string("condition"),
                            getColumnIndex("rainMm").takeIf { it >= 0 && !isNull(it) }?.let { getDouble(it) }
                                ?.takeIf { it.isFinite() && it >= 0 })
                } else items += Occurrence(layer, string("id"), string("title"), start, end)
            }
            if (!enabled) issues[layer] = LayerIssue.Disabled
        } catch (e: Exception) {
            issues[layer] = LayerIssue.Failed
            android.util.Log.w("CalendarLayers", "$layer: ${e.javaClass.simpleName}")
        }
    }
    return Layers(visible, items.associateBy { it.key }, recipes.distinctBy { it.id }, forecast.sortedBy { it.start }, screen, issues, zone)
}

@Composable
fun rememberLayers(visible: Set<Layer>, range: Days): Layers {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    var resumed by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(Layers()) }
    // Drop hidden data immediately without clearing rows in the layers still on screen.
    val shown = remember(result, visible) {
        if (result.visible == visible) result else result.copy(
            visible = visible, items = result.items.filterValues { it.layer in visible },
            recipes = if (Layer.Meals in visible) result.recipes else emptyList(),
            forecast = if (Layer.Weather in visible) result.forecast else emptyList(),
            screen = if (Layer.Screen in visible) result.screen else emptyMap(),
            issues = result.issues.filterKeys { it in visible }, loading = visible.isNotEmpty()
        )
    }
    LifecycleResumeEffect(visible) {
        resumed = true
        revision++
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { revision++ }
        }
        val uris = visible.mapNotNull { it.peer?.uri } + if (Layer.Meals in visible) listOf(mealsUri) else emptyList()
        uris.forEach { runCatching { resolver.registerContentObserver(it, true, observer) } }
        onPauseOrDispose {
            resumed = false
            resolver.unregisterContentObserver(observer)
        }
    }
    LaunchedEffect(visible, range, revision, resumed) {
        if (!resumed) return@LaunchedEffect
        if (visible.isEmpty()) {
            result = Layers()
            return@LaunchedEffect
        }
        while (isActive) {
            result = withContext(Dispatchers.IO) { context.readLayers(visible, range) }
            if (Layer.Screen !in visible && Layer.Weather !in visible) break
            delay(60_000)
        }
    }
    return shown
}
