package dev.kalle.calendars

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.TextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val monthName get() = DateTimeFormatter.ofPattern("MMMM", AppLanguage.locale)
private val weekdayName get() = DateTimeFormatter.ofPattern("EEEE", AppLanguage.locale)
private val dayMonthName get() = DateTimeFormatter.ofPattern("d MMMM", AppLanguage.locale)

private class CalendarNotice(val fallbackKey: String? = null, val text: () -> String)

/*
 * Calendar views and their agendas share one scrolling page; Event view lists upcoming dates.
 * The same event rows, drafts and explicit provider write actions serve every view. Month density adapts
 * to available height, temporarily narrowing to the selected week while typing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun CalendarApp(activity: MainActivity, store: Store, device: DeviceCalendars) {
    val prefs = remember { activity.getSharedPreferences("view", 0) }
    val today = activity.today
    val picking = activity.pickingAlarm
    val target = activity.clockEvent
    val initial = remember(today) {
        if (activity.fromClock) {
            val date = activity.intent.getStringExtra("day")?.let(LocalDate::parse) ?: today
            return@remember CalendarFocus(date.toString(), YearMonth.from(date).toString(), "")
        }
        CalendarFocus(
            prefs.getString("day", today.toString())!!,
            prefs.getString("month", YearMonth.from(today).toString())!!,
            prefs.getString("expanded", "")!!
        ).onOpen(prefs.getString("last-opened", null), today)
    }
    var dayText by rememberForDay(today, initial.day)
    var monthText by rememberForDay(today, initial.month)
    var expanded by rememberForDay(today, initial.expanded)
    var viewName by rememberSaveable { mutableStateOf(when {
        picking -> CalendarView.EVENTS
        target != null -> CalendarView.MONTH_COMPACT
        else -> CalendarView.restored(prefs.getString("mode", null), prefs.getBoolean("titles", true))
    }.name) }
    val view = CalendarView.valueOf(viewName)
    var sourcesOpen by rememberForDay(today, false)
    var settingsOpen by rememberForDay(today, false)
    val ai = activity.photoAi
    val aiSettings by ai.models.state.collectAsStateWithLifecycle()
    val photoResult by ai.result.collectAsStateWithLifecycle()
    LaunchedEffect(aiSettings.selected) { ai.modelChanged() }
    var focusNew by remember(today) { mutableStateOf(false) }
    // Restoring an already open editor has no expansion animation to reveal.
    var restoreEditor by remember(today) { mutableStateOf(expanded.takeIf { it.isNotEmpty() && activity.restoringPage }) }
    var reveal by remember(today) { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<CalendarNotice?>(null) }
    var searching by rememberForDay(today, false)
    var focusSearch by remember(today) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val history = activity.edits
    val newLocal = remember(today) { NewLocalEvent() }
    SideEffect { newLocal.editorChanged(expanded) }
    var historyVersion by remember { mutableIntStateOf(0) }
    val day = LocalDate.parse(dayText); val month = YearMonth.parse(monthText); val book = store.book
    val eventView = view == CalendarView.EVENTS
    var throughText by rememberSaveable { mutableStateOf(prefs.getString("upcoming-through", today.plusMonths(3).toString())!!) }
    val through = maxOf(today.plusMonths(3), LocalDate.parse(throughText))
    var searchPage by rememberForDay(today, 0)
    val shiftedSearch = searching && searchPage != 0
    val baseRange = if (eventView) Days(today, through) else Days(gridStart(month), gridStart(month).plusDays(41))
    val searchRange = if (shiftedSearch) baseRange.page(searchPage) else baseRange
    val queryMonth = if (shiftedSearch || eventView) YearMonth.from(searchRange.first) else month
    val queryThrough = searchRange.last.takeIf { shiftedSearch || eventView }
    val sourceList = listOf(localSource) + device.sources
    val destination = newEventDestination(book, sourceList)
    val fallbackKey = destination.fallbackKey(sourceList, device.permission, device.writePermission)
    // Do not mistake an initial empty provider list for a change of destination.
    val sourcesKnown = !device.permission || device.coverage != null
    LaunchedEffect(fallbackKey, sourcesKnown) {
        if (sourcesKnown && !activity.fromClock) {
            val previous = prefs.getString("acknowledged-local", null)
            if (previous != null && previous != fallbackKey) prefs.edit().remove("acknowledged-local").apply()
            if (notice?.fallbackKey?.let { it != fallbackKey } == true) notice = null
        }
    }
    val colors = sourceList.associate { it.id to sourceColor(it) }
    val headerCount = if (searching || eventView) 1 else 2
    val hasDeviceCalendars = book.selected.any { it != "local" }
    val list = if (activity.fromClock) key(view, searching) { androidx.compose.foundation.lazy.rememberLazyListState() }
        else savedList(if (searching) "search-${view.name}" else "page-${view.name}", today,
        if (eventView) "upcoming" else "agenda", headerCount,
        waitingForRows = hasDeviceCalendars && !sourcesKnown && device.error == null && expanded.isEmpty())
    val scope = rememberCoroutineScope(); val snack = remember { SnackbarHostState() }
    var snackHeight by remember { mutableIntStateOf(0) }
    // Food verifies callingPackage, which requires an activity-for-result launch.
    val recipe = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val mealActions = remember { MealActions(activity, scope, snack) { recipe.launch(it) } }
    val mealDrafts = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val typing = WindowInsets.isImeVisible
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { activity.calendarObservation.refresh() }
    fun request() { permission.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }
    fun setup() { try { activity.startActivity(Intent(Settings.ACTION_SYNC_SETTINGS)) } catch (e: Exception) { notice = CalendarNotice { uiText("Account settings could not be opened: ${e.message}", "Det gick inte att öppna kontoinställningarna. ${e.message}") } } }
    fun add(date: LocalDate = if (eventView) today else day) {
        val e = newEvent(destination.source, date)
        newLocal.started(e)
        store.change { it.copy(selected = it.selected + e.source) }
        store.edit(e); expanded = e.id; focusNew = true; reveal = e.id
        destination.notice?.let { message ->
            if (fallbackKey == null || prefs.getString("acknowledged-local", null) != fallbackKey) {
                notice = CalendarNotice(fallbackKey) { retainedMessage(message) }
            }
        }
    }
    fun goToday() { dayText = today.toString(); monthText = YearMonth.from(today).toString(); searchPage = 0; expanded = ""; scope.launch { list.animateScrollToItem(0) } }
    if (!activity.fromClock) SideEffect {
        prefs.edit().putString("last-opened", today.toString())
            .putString("day", dayText).putString("month", monthText).putString("expanded", expanded)
            .putString("mode", viewName).putString("upcoming-through", through.toString()).apply()
    }
    LaunchedEffect(queryMonth, queryThrough) { device.refresh(queryMonth, queryThrough) }
    val originals = device.events.associateBy { it.id }
    val events = if (picking) (book.local.filter { it.problem() == null } + device.events) else device.agendaEvents()
    var locating by rememberSaveable { mutableStateOf(target != null) }
    LaunchedEffect(locating, events, day) {
        if (locating) events.firstOrNull { it.alarmKey == target && it.onDay(day) }?.let {
            expanded = it.id
            reveal = it.id
            locating = false
        }
    }
    val reviews = book.drafts.filter { !picking && it.reviewRequired }
    val visible = events.filter { !it.reviewRequired && (it.source in book.selected || it.id == expanded) }
    var filters by remember { mutableStateOf(Layer.entries.filter { it.name in prefs.getStringSet("layers", emptySet()).orEmpty() }.toSet()) }
    val layerRange = if (eventView || searching) searchRange else Days(minOf(searchRange.first, day.minusDays(6)), maxOf(searchRange.last, day.plusDays(6)))
    val showForecast = !searching && (view == CalendarView.MONTH_EXPANDED || view == CalendarView.WEEK)
    val layers = rememberLayers(if (picking) emptySet() else if (showForecast) filters else filters - Layer.Weather, layerRange)
    val slots = layers.availableMeals(day)
    var planning by rememberSaveable(dayText) { mutableStateOf<String?>(null) }
    var revealPlan by remember(dayText) { mutableStateOf(false) }
    var hourTargets by remember(list) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(slots, layers.loading, planning) {
        if (!layers.loading && Layer.Meals in filters && planning != null && planning !in slots) {
            mealDrafts.removeState(AgendaLine.Plan(day, planning!!).key)
            planning = null
        }
    }
    var hiddenScroll by remember(list, day) { mutableStateOf<Pair<Int, Int>?>(null) }
    var restoreScroll by remember(list, day) { mutableStateOf(false) }
    LaunchedEffect(restoreScroll, layers.loading) {
        if (restoreScroll && !layers.loading) {
            hiddenScroll?.let { (index, offset) -> list.scrollToItem(index, offset) }
            restoreScroll = false
            hiddenScroll = null
        }
    }
    fun usageAccess() {
        if (activity.usageAllowed()) return
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        runCatching { activity.startActivity(Intent(intent).setData(Uri.parse("package:${activity.packageName}"))) }
            .recoverCatching { activity.startActivity(intent) }
            .onFailure { notice = CalendarNotice { uiText("Open Usage access in Android Settings.", "Öppna Åtkomst till användningsdata i Androids inställningar.") } }
    }
    val agenda = visible + layers.events
    val coveringRead = device.covers(if (searching) searchRange.first else if (eventView) today else day,
        if (searching) searchRange.last else if (eventView) through else day)
    val deviceStatus = when {
        !hasDeviceCalendars || coveringRead -> null
        !device.permission -> uiText("Device dates not read: allow calendar access. Local events remain available.", "Ge kalenderåtkomst för att läsa händelser på enheten. Lokala händelser är fortfarande tillgängliga.")
        device.reading -> uiText("Loading device dates… Local events remain available.", "Läser in händelser från enheten… Lokala händelser är fortfarande tillgängliga.")
        else -> uiText("Device dates not read. Retry reading calendars. Local events remain available.", "Det gick inte att läsa händelser på enheten. Försök läsa in kalendrarna igen. Lokala händelser är fortfarande tillgängliga.")
    }
    val lines = if (searching) searchLines(agenda, query, searchRange, expanded) {
            it.source in book.selected || it.id in layers.items
        }
        else if (eventView) upcomingLines(agenda, today, if (hasDeviceCalendars) through else LocalDate.MAX, expanded)
        else dayLines(agenda, day, expanded, layers, planning)
    val hasMatches = searching && lines.firstOrNull() is AgendaLine.Date
    // An inspection belongs to one set of results. An edit, new search or changed
    // viewport retires it, even if the user later returns to the original values.
    val inspection = if ((searching || eventView) && !typing && !sourcesOpen && !settingsOpen && snackHeight == 0) {
        remember(list, lines, reviews, query, searchRange, book.selected, deviceStatus, LocalDensity.current) {
            AgendaInspection(list)
        }
    } else null
    fun closeEditor() {
        inspection?.restore(expanded)
        expanded = ""
        reveal = null
    }
    fun removeLocal(e: EventDraft) {
        val message = removalMessage(e, lines, untouchedLocal = newLocal.untouched(e.id, store.book) != null)
        device.discardDraft(e.id)
        expanded = ""
        if (store.book.local.any { it.id == e.id } || store.book.drafts.any { it.id == e.id }) return
        scope.launch {
            if (snack.showSnackbar(message, uiText("Undo", "Ångra"), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                store.edit(e)
                expanded = e.id
            }
        }
    }
    BackHandler(settingsOpen || expanded.isNotEmpty() || sourcesOpen || searching) {
        when {
            settingsOpen -> settingsOpen = false
            sourcesOpen -> sourcesOpen = false
            expanded.isNotEmpty() -> {
                val empty = newLocal.untouched(expanded, store.book)
                if (empty != null && store.error == null) removeLocal(empty) else closeEditor()
            }
            else -> searching = false
        }
    }

    // Time changes and edits to device drafts can reorder an open row.
    // Stable keys alone anchor only the first visible item, not the active control.
    var editorAnchor by remember(list) { mutableStateOf<LazyListItemInfo?>(null) }
    editorAnchor?.let { before ->
        val after = editorPosition(expanded, headerCount, reviews, lines)
        SideEffect {
            if (after != null && after.key == before.key && after.index != before.index) {
                list.requestScrollToItem(after.index, -before.offset)
            }
            editorAnchor = null
        }
    }
    LaunchedEffect(hourTargets) {
        if (hourTargets.isEmpty()) return@LaunchedEffect
        val first = lines.indexOfFirst { it is AgendaLine.Event && it.key in hourTargets }
        try {
            if (first >= 0) list.animateScrollToItem(headerCount + 1 + reviews.size + first)
        } finally {
            hourTargets = emptySet()
        }
    }
    LaunchedEffect(revealPlan, planning) {
        val index = lines.indexOfFirst { it is AgendaLine.Plan }
        if (revealPlan && index >= 0) {
            revealPlan = false
            list.animateScrollToItem(headerCount + 1 + reviews.size + index)
        }
    }
    val editorRow = (reveal ?: restoreEditor)?.takeIf { it == expanded }?.let {
        editorPosition(it, headerCount, reviews, lines)
    }
    val pageReady = !sourcesOpen && !settingsOpen &&
        (!hasDeviceCalendars || !device.permission || device.error != null || (sourcesKnown && !device.reading))
    LaunchedEffect(list, restoreEditor, expanded, editorRow, pageReady, reveal) {
        val restored = restoreEditor ?: return@LaunchedEffect
        if (expanded != restored || reveal != null) {
            restoreEditor = null
        } else if (pageReady && editorRow != null) {
            list.restoreOpenEditor(editorRow)
            restoreEditor = null
        }
    }
    LaunchedEffect(list, reveal, editorRow) {
        // Explicit openings preserve the current position. Only compose an offscreen item
        // near the edge; EventRow reveals its final bounds after expanding.
        if (reveal != null && editorRow != null && list.layoutInfo.visibleItemsInfo.none { it.key == editorRow.key }) {
            val edge = (list.layoutInfo.viewportEndOffset - 1).coerceAtLeast(0)
            list.scrollToItem(editorRow.index, -edge)
        }
    }
    // Load another window on reaching the end. An empty window offers a local continuation instead
    // of repeatedly querying an unbounded recurrence series while the user is standing still.
    var autoLoadedThrough by rememberSaveable { mutableStateOf("") }
    val lastEventDate = lines.filterIsInstance<AgendaLine.Event>().maxOfOrNull { it.day }
    val nearEnd by remember(list) { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.key == "later" } } }
    LaunchedEffect(eventView, searching, nearEnd, device.reading, through, lastEventDate) {
        if (!searching && eventView && nearEnd && !device.reading && device.error == null && device.permission &&
            device.sources.any { it.id in book.selected } && lastEventDate != null &&
            lastEventDate > through.minusMonths(3) && autoLoadedThrough != through.toString()) {
            autoLoadedThrough = through.toString(); throughText = through.plusMonths(3).toString()
        }
    }

    LaunchedEffect(photoResult, store.error) {
        if (store.error != null) return@LaunchedEffect
        photoResult?.let { event ->
            // A failed disk write can already leave the draft in memory. Retry saves that
            // version, including any edits made since; do not overwrite it with model output.
            if (store.book.drafts.none { it.id == event.id }) store.edit(event)
            if (store.error == null && store.book.drafts.any { it.id == event.id }) {
                expanded = event.id; reveal = event.id; focusNew = false
                ai.acknowledge()
            }
        }
    }
    var linking by remember { mutableStateOf(false) }
    fun pickAlarmEvent(event: EventDraft) {
        if (linking) return
        linking = true
        scope.launch {
            try {
                val link = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { activity.linkEvent(event) }
                activity.setResult(android.app.Activity.RESULT_OK, link.intent())
                activity.finish()
            } catch (e: Exception) {
                notice = CalendarNotice { uiText("Could not link event. ", "Kunde inte länka händelsen. ") + e.message }
            } finally { linking = false }
        }
    }
    val renderEvent: @Composable (EventDraft, LocalDate, Modifier) -> Unit = { e, eventDay, rowModifier ->
        val source = sourceList.firstOrNull { it.id == e.source }; val pending = book.drafts.any { it.id == e.id }
        fun written(saved: EventDraft, deleted: Boolean) {
            val newer = store.book.drafts.firstOrNull { it.id == e.id && it.providerId == saved.providerId }
            if (expanded == e.id) expanded = newer?.id.orEmpty()
            notice = CalendarNotice { calendarWriteMessage(source?.name, deleted, newer != null) }
        }
        EventRow(e, source, expanded == e.id, focusNew && expanded == e.id, { focusNew = false }, {
            if (picking) pickAlarmEvent(e) else if (expanded == e.id) closeEditor() else {
                if (searching) {
                    focusSearch = false
                    focus.clearFocus()
                }
                if (expanded.isEmpty() && !e.reviewRequired) inspection?.begin(e.id)
                else inspection?.cancel()
                expanded = e.id
                reveal = e.id
            }
        }, sourceList, today,
            modifier = rowModifier,
            untouchedLocal = expanded == e.id && newLocal.untouched(e.id, book) != null,
            edit = { next ->
                if (next != e) newLocal.keep()
                val entersAgendaOrder = !searching && e.title.isBlank() != next.title.isBlank()
                if ((next.startTime != e.startTime || entersAgendaOrder) && expanded == e.id && !list.isScrollInProgress) {
                    editorAnchor = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == e.id }
                }
                history.record(e, next, android.os.SystemClock.uptimeMillis())
                historyVersion++
                store.edit(next)
                // A rename can move the same keyed editor past all matching dates.
                if (searching && e.matches(query) != next.matches(query)) reveal = e.id
            },
            changeSource = { s ->
                if (s != e.source) {
                    newLocal.keep()
                    device.discardProblem(e.id)
                }
                store.change { it.copy(destination = s, destinationExplicit = true) }
                store.edit(e.copy(source = s))
            },
            remove = {
                if (e.source == "local" || e.providerId == null) removeLocal(e)
                else device.write(e, true) { written(it, deleted = true) }
            },
            pending = pending, busy = device.writing,
            apply = {
                if (e.source == "local") {
                    store.edit(e.copy(reviewRequired = false, photo = null, photoWarnings = "")); expanded = ""
                    if (store.error == null) notice = CalendarNotice { retainedMessage("Event saved on this device.") }
                } else if (!device.canWrite()) { device.permissionProblem(e); request() }
                else device.write(e) { written(it, deleted = false) }
            },
            discard = { val original = originals[e.id]; device.discardDraft(e.id); if (original == null) expanded = "" },
            systemEdit = {
                try {
                    activity.startActivity(Intent(Intent.ACTION_EDIT, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.providerId!!))
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.instanceBegin ?: 0).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.bounds().second))
                } catch (ex: Exception) { notice = CalendarNotice { retainedMessage("No system calendar editor is available. Install or enable a calendar app to edit recurring events.") } }
            },
            addAnother = { add(eventDay) }, reveal = reveal == e.id, revealed = {
                if (reveal == e.id) {
                    inspection?.revealed(e.id)
                    reveal = null
                }
            },
            undoEdit = if (e.source == "local" && historyVersion >= 0 && history.canUndo(e.id)) ({ history.undo(e)?.let(store::edit); historyVersion++ }) else null,
            copyEvent = if (e.source == "local" && e.providerId == null && !e.recurring && !e.reviewRequired) ({
                val copy = e.localCopy(); store.edit(copy); expanded = copy.id; focusNew = true; reveal = copy.id
            }) else null,
            writeProblem = device.writeProblems[e.id], recoverWrite = {
                val problem = device.writeProblems[e.id]
                if (problem?.receipt == null && (!device.canRead() || (problem?.uncertain != true && !device.canWrite())))
                    activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")))
                else if (problem?.uncertain == true) device.reconcile(e.id) { written(it, problem.delete) }
                else { sourcesOpen = true; device.refresh() }
            }, writeRecoveryLabel = if (device.writeProblems[e.id]?.receipt != null) uiText("Retry saving locally", "Försök spara lokalt igen") else if (!device.canRead() || (device.writeProblems[e.id]?.uncertain != true && !device.canWrite())) uiText("Calendar permission settings", "Kalenderbehörigheter") else null,
            photoContext = if (e.reviewRequired && expanded == e.id) ({ PhotoReviewHeader(ai, e) }) else null)
    }

    Box(Modifier.fillMaxSize().background(Page)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (settingsOpen) PhotoModelSettingsPage(ai) { settingsOpen = false } else {
            TopBar(sourcesOpen, sourceList.filter { it.id in book.selected }.map { sourceColor(it) }, today,
                filter = { if (!picking) FilterMenu(filters, layers, { next, undo ->
                    if (next.isEmpty()) hiddenScroll = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
                    restoreScroll = undo
                    filters = next
                    prefs.edit().putStringSet("layers", next.map { it.name }.toSet()).apply()
                }, ::usageAccess) },
                search = { searching = !searching; focusSearch = searching; searchPage = 0 }, searching = searching, view = view, selectView = { next ->
                    viewName = next.name
                    if (next == CalendarView.WEEK && YearMonth.from(day) != month) dayText = month.atDay(1).toString()
                }, toggle = { sourcesOpen = !sourcesOpen }, goToday = ::goToday)
            store.error?.let { Banner(it, Berry, store.retryLabel, store::retry) }
            if (picking) Banner(uiText("Choose an event for the alarm", "Välj en händelse för alarmet"), SkyDeep,
                uiText("Cancel", "Avbryt")) { activity.finish() }
            if (locating && !device.reading && (target?.startsWith("local:") == true || device.covers(day, day)))
                Banner(uiText("Event no longer on this date", "Händelsen finns inte på det här datumet"), Berry,
                    uiText("Dismiss", "Stäng")) { locating = false }
            notice?.let { shown ->
                Banner(shown.text(), Meadow, uiText("Dismiss", "Stäng")) {
                    shown.fallbackKey?.let { prefs.edit().putString("acknowledged-local", it).apply() }
                    notice = null
                }
            }
            device.error?.let { Banner(it, Berry, uiText("Retry reading calendars", "Läs in kalendrarna igen")) { device.refresh() } }
            if (sourcesOpen) SourcePanel(sourceList, book.selected, device.permission, { source -> store.change { it.copy(selected = if (source in it.selected) it.selected - source else it.selected + source) } },
                ::request, ::setup) { activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}"))) }
            else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Aim to leave ~170dp for the agenda. A brief notice can use some of that space
                // without hiding an entire month on a normal portrait screen.
                val weeks = weeksOf(month).size
                val fit = (((maxHeight - 96.dp - 72.dp - 170.dp) / weeks - 30.dp) / 16.dp).toInt().coerceIn(0, 4)
                val minimumWeek = if (view == CalendarView.MONTH_COMPACT) 56 else 46
                val oneWeek = typing || maxHeight < (if (filters.isEmpty()) weeks * minimumWeek + 96 + 72 + 72 else 390).dp
                // Use the available page for the week, retaining its title, day heading and one agenda row.
                val weekHeight = if (typing) 118.dp else (maxHeight - 64.dp - 160.dp * LocalDensity.current.fontScale).coerceAtLeast(160.dp)
                // BringIntoView must see the actual unobscured viewport. When Undo
                // expires, move its space into trailing scroll room until the editor
                // closes so that a bottom-aligned action doesn't jump under a tap.
                val inset = if (expanded.isEmpty()) 0.dp else with(LocalDensity.current) { snackHeight.toDp() }
                var reserved by remember(list, expanded) { mutableStateOf(inset) }
                SideEffect { if (inset > reserved) reserved = inset }
                LazyColumn(Modifier.fillMaxSize().padding(bottom = inset).trackInspection(inspection)
                    .semantics { contentDescription = uiText("Calendar page", "Kalendersida") }, state = list,
                    contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp + (reserved - inset).coerceAtLeast(0.dp)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!eventView && !searching) item(key = "calendar", contentType = "calendar") {
                        MonthCard(month, day, today, events.filter { !it.reviewRequired && it.source in book.selected }, colors,
                            lanes = if (view == CalendarView.MONTH_COMPACT) 0 else if (oneWeek || view == CalendarView.WEEK) 4 else fit.coerceAtLeast(1),
                            weekOnly = oneWeek || view == CalendarView.WEEK, weekView = view == CalendarView.WEEK,
                            layers = layers, weekHeight = weekHeight, openEvent = { event, date ->
                                if (picking) pickAlarmEvent(event) else {
                                    dayText = date.toString()
                                    monthText = YearMonth.from(date).toString()
                                    if (event.id !in layers.items) { expanded = event.id; reveal = event.id }
                                    else scope.launch { list.animateScrollToItem(1) }
                                }
                            },
                            showHour = { date, ids ->
                                dayText = date.toString()
                                monthText = YearMonth.from(date).toString()
                                expanded = ""
                                hourTargets = ids
                            },
                            moveWeek = { d -> dayText = d.toString(); monthText = YearMonth.from(d).toString(); expanded = "" },
                            move = { monthText = it.toString() }) { d ->
                            dayText = d.toString(); monthText = YearMonth.from(d).toString(); expanded = ""
                        }
                    }
                    item(key = "agenda-header", contentType = "header") {
                        if (searching) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                                val searchFocus = remember { FocusRequester() }
                                LaunchedEffect(focusSearch) {
                                    if (focusSearch) { searchFocus.requestFocus(); focusSearch = false }
                                }
                                TextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(searchFocus), singleLine = true,
                                    placeholder = { Text(uiText("Title, location or notes", "Titel, plats eller anteckningar")) }, label = { Text(uiText("Search events", "Sök händelser")) })
                                SearchDates(searchRange) { direction ->
                                    searchPage += direction
                                    list.requestScrollToItem(0)
                                }
                                if (book.selected.isNotEmpty()) Text(book.selected.joinToString { id ->
                                    sourceList.firstOrNull { it.id == id }?.name ?: uiText("Unavailable calendar ($id)", "Kalendern är inte tillgänglig ($id)")
                                }, style = Small, color = Quiet)
                                if (hasDeviceCalendars) Text(if (coveringRead) uiText("Device coverage read successfully.", "Alla händelser från enheten har lästs in.") else uiText("Device coverage incomplete; results include only previously read events and drafts.", "Vissa händelser på enheten kunde inte läsas in. Endast tidigare inlästa händelser och utkast visas."), style = Small, color = Quiet)
                                if (!hasMatches) Text(
                                    if (book.selected.isEmpty()) uiText("Choose calendars to show.", "Välj vilka kalendrar som ska visas.")
                                    else uiText("No matches in this date range and selected calendars", "Inga träffar för valda datum och kalendrar"),
                                    Modifier.padding(top = 8.dp), style = Body, color = Quiet)
                            }
                        } else if (picking) {
                            if (!eventView) UpcomingDate(day, today)
                        } else if (eventView) UpcomingHeader({ add(today) }) { PhotoEventAction(ai, destination.source, sourceList) { settingsOpen = true } }
                        else DayHeader(day, today, { add() }, if (view == CalendarView.WEEK) layers else null) {
                            if (slots.isNotEmpty()) MealMenu(slots) { planning = it; revealPlan = true }
                            PhotoEventAction(ai, destination.source, sourceList) { settingsOpen = true }
                        }
                        if (!eventView && !searching) DayContext(day, today, layers, ::usageAccess)
                        deviceStatus?.let { status ->
                            Column(Modifier.padding(horizontal = 20.dp)) {
                                Text(status, style = Small, color = Quiet)
                                TextButton(onClick = { if (!device.permission) request() else device.refresh() }, enabled = !device.reading) {
                                    Text(if (!device.permission) uiText("Allow calendar access", "Ge kalenderåtkomst") else uiText("Retry reading calendars", "Läs in kalendrarna igen"))
                                }
                            }
                        }
                    }
                    item(key = "photo-reading") { if (!picking) PhotoReadPanel(ai, sourceList) { settingsOpen = true } }
                    items(reviews, key = { "photo-${it.id}" }, contentType = { "photo-review" }) { event ->
                        renderEvent(event, parseDate(event.startDate) ?: day, Modifier.animateItem())
                    }
                    if (!searching && lines.isEmpty() && reviews.isEmpty()) item(key = "empty") {
                        Text(if (book.selected.isEmpty()) uiText("Choose calendars to show.", "Välj vilka kalendrar som ska visas.") else if (deviceStatus != null) uiText("No local or previously read events here", "Inga lokala eller tidigare inlästa händelser här") else if (eventView) uiText("No upcoming events in the searched dates", "Inga kommande händelser under perioden") else uiText("No events", "Inga händelser"), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = Body, color = Quiet)
                    }
                    lines.forEach { line ->
                        when (line) {
                            is AgendaLine.Date -> stickyHeader(line.key, "date") { UpcomingDate(line.day, today) }
                            AgendaLine.OutsideResults -> stickyHeader(line.key, "date") {
                                AgendaHeading(uiText("Open event · outside results", "Öppen händelse · utanför sökresultatet"))
                            }
                            is AgendaLine.Plan -> item(line.key, "plan") {
                                mealDrafts.SaveableStateProvider(line.key) {
                                    PlanMeal(line, layers, mealActions) { planning = null }
                                }
                            }
                            is AgendaLine.Event -> item(line.key, "event") {
                                val e = line.event
                                val item = layers.items[e.id]
                                if (item != null) LayerRow(item, layers, today, mealActions)
                                else renderEvent(e, line.day, Modifier.animateItem())
                            }
                        }
                    }
                    if (!searching && eventView && device.permission && device.sources.any { it.id in book.selected } && book.selected.isNotEmpty()) item(key = "later") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (device.covers(today, through)) uiText("Device events through ", "Händelser på enheten till och med ") + through.format(longDate) else uiText("Requested device dates through ", "Begärda datum på enheten till och med ") + through.format(longDate), style = Small, color = Quiet)
                            TextButton(enabled = !device.reading, onClick = { throughText = through.plusMonths(3).toString() }) {
                                Text(if (device.reading) uiText("Loading…", "Läser in…") else uiText("Show later events", "Visa senare händelser"))
                            }
                        }
                    }
                    item(key = "connection") { ConnectionCard(device.permission, device.sources.isNotEmpty(), ::request, ::setup) }
                }
            }
        }
            }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().onSizeChanged { snackHeight = it.height })
    }
}

// ---- Top bar ------------------------------------------------------------------------------------------------

@Composable fun TopBar(open: Boolean, colors: List<Color>, today: LocalDate, view: CalendarView, filter: @Composable () -> Unit,
                      selectView: (CalendarView) -> Unit, toggle: () -> Unit, goToday: () -> Unit, search: () -> Unit, searching: Boolean) {
    val label = if (open) uiText("Done", "Klar") else uiText("Calendars", "Kalendrar")
    val style = Body.copy(fontWeight = FontWeight.SemiBold)
    val stack = if (open || colors.isEmpty()) 0.dp else colorStackWidth(colors.size) + 8.dp
    val wordWidth = rememberTextMeasurer().measure(label, style).size.width
    // Measure the actual controls (including the translated Search action) first.
    // Recover padding before moving the intact group to a second line.
    HeaderWithActions(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp),
        wordWidth + with(LocalDensity.current) { (stack + 8.dp).roundToPx() }, title = {
        BoxWithConstraints {
            val spare = maxWidth - stack - with(LocalDensity.current) { wordWidth.toDp() }
            val padding = if (spare >= 28.dp) PaddingValues(start = 12.dp, end = 16.dp) else PaddingValues(horizontal = 4.dp)
            Row(Modifier.clip(CircleShape).background(Mist).clickable(onClick = toggle).heightIn(min = 44.dp).padding(padding),
                verticalAlignment = Alignment.CenterVertically) {
                if (!open) ColorStack(colors)
                Text(label, style = style, color = Ink)
            }
        }
    }) {
        if (!open) {
            filter()
            if (searching) TextButton(onClick = search, modifier = Modifier.semantics { contentDescription = uiText("Close search", "Stäng sökningen") }) { Text(uiText("Close", "Stäng"), color = Ink) }
            else ViewDropdown(view, selectView, search)
        }
        TodayTile(today, goToday)
    }
}

@Composable private fun HeaderWithActions(modifier: Modifier, minimumTitleWidthPx: Int,
                                          title: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Layout(modifier = modifier, content = {
        title()
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }) { children, bounds ->
        val loose = bounds.copy(minWidth = 0, minHeight = 0)
        val controls = children[1].measure(loose)
        val remaining = bounds.maxWidth - controls.width
        val stacked = remaining < minimumTitleWidthPx
        val label = children[0].measure(if (stacked) loose else loose.copy(maxWidth = remaining))
        val height = (if (stacked) label.height + controls.height else maxOf(label.height, controls.height)).coerceIn(bounds.minHeight, bounds.maxHeight)
        layout(bounds.maxWidth, height) {
            label.placeRelative(0, if (stacked) 0 else (height - label.height) / 2)
            controls.placeRelative(remaining, if (stacked) label.height else (height - controls.height) / 2)
        }
    }
}

/** Uses the same anchored menu and dismissal contract as the event's calendar destination. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ViewDropdown(view: CalendarView, select: (CalendarView) -> Unit, search: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(view.label) } }, state = rememberTooltipState()) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = uiText("Choose calendar view", "Välj kalendervy"), role = Role.Button) { open = true }
                .semantics { contentDescription = uiText("Calendar view", "Kalendervy"); stateDescription = view.label }, contentAlignment = Alignment.Center) {
                ViewIcon(view)
            }
        }
        DropdownMenu(open, { open = false }) {
            CalendarView.entries.forEach { option ->
                DropdownMenuItem(text = { Text(option.label, style = if (view == option) Body.copy(fontWeight = FontWeight.SemiBold) else Body, color = Ink) },
                    leadingIcon = { ViewIcon(option, if (view == option) SkyDeep else Ink) },
                    modifier = Modifier.background(if (view == option) tint(Sky, .12f) else Color.Transparent).semantics { selected = view == option },
                    onClick = { open = false; select(option) })
            }
            DropdownMenuItem(text = { Text(uiText("Search events", "Sök händelser"), style = Body, color = Ink) }, onClick = { open = false; search() })
        }
    }
}

private fun colorStackWidth(count: Int) = (14 + 9 * (count.coerceAtMost(4) - 1)).dp

/** The selected calendars' colours, overlapping like a fanned stack. */
@Composable fun ColorStack(colors: List<Color>) {
    val shown = colors.take(4)
    if (shown.isEmpty()) return
    Box(Modifier.padding(end = 8.dp).size(width = colorStackWidth(shown.size), height = 14.dp)) {
        shown.forEachIndexed { i, c -> Box(Modifier.offset(x = (9 * i).dp).size(14.dp).background(Mist, CircleShape).padding(2.dp).background(c, CircleShape)) }
    }
}

/** A short label under a control, on long-press: the on-demand explanation for an icon. */
@Composable fun LongPressHint(text: String, show: Boolean, dismiss: () -> Unit) {
    LaunchedEffect(show) { if (show) { delay(1600); dismiss() } }
    val below = with(LocalDensity.current) { 46.dp.roundToPx() }
    if (show) Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, below), onDismissRequest = dismiss) {
        Text(text, Modifier.background(Ink, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp), color = Color.White, style = Small)
    }
}

/** The launcher icon in miniature, today's date over this month's scene. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun TodayTile(today: LocalDate, onClick: () -> Unit) {
    var hint by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp))
            .combinedClickable(onClickLabel = uiText("Go to today", "Gå till i dag"), onLongClick = { hint = true }, onClick = onClick)
            .semantics { contentDescription = uiText("Today, ", "I dag, ") + today.format(longDate); role = Role.Button }, contentAlignment = Alignment.Center) {
            // The layers are drawn on the launcher's 108dp canvas, of which the middle 72dp is visible.
            Image(painterResource(MonthScenes[today.monthValue - 1]), null, Modifier.requiredSize(63.dp), contentScale = ContentScale.FillBounds)
            Image(painterResource(DateNumerals[today.dayOfMonth - 1]), null, Modifier.requiredSize(63.dp), contentScale = ContentScale.FillBounds)
        }
        LongPressHint(uiText("Today", "I dag"), hint) { hint = false }
    }
}

@Composable fun Banner(text: String, color: Color, action: String, onAction: () -> Unit) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().clip(CardShape).background(tint(color, .12f)).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = Small.copy(fontSize = 14.sp, lineHeight = 19.sp), color = shade(color))
        TextButton(onClick = onAction) { Text(action, color = shade(color)) }
    }
}

// ---- Month --------------------------------------------------------------------------------------------------

fun weeksOf(month: YearMonth): List<LocalDate> {
    val start = gridStart(month)
    val weeks = if (start.plusDays(35) <= month.atEndOfMonth()) 6 else 5
    return (0 until weeks).map { start.plusDays(it * 7L) }
}

fun Modifier.monthSwipe(month: YearMonth, move: (YearMonth) -> Unit): Modifier = pointerInput(month) {
    val threshold = 56.dp.toPx()
    var drag = 0f
    detectHorizontalDragGestures(onDragStart = { drag = 0f },
        onDragEnd = { if (drag > threshold) move(month.minusMonths(1)) else if (drag < -threshold) move(month.plusMonths(1)) }) { change, amount -> drag += amount; change.consume() }
}

/** Text that reads on a calendar's colour. */
fun onColor(c: Color) = if (c.luminance() > .55f) Ink else Color.White

private fun dayLabel(d: LocalDate, count: Int) = d.format(longDate) + when (count) { 0 -> ""; 1 -> uiText(", 1 event", ", 1 händelse"); else -> (if (AppLanguage.swedish) ", $count händelser" else ", $count events") }

/**
 * The browsing month. With [lanes] > 0 each day lists its events by title, multi-day events as one bar across
 * their days and "+n" for the rest; with 0 it is compact, with a dot per event and bars for multi-day ones.
 */
@Composable fun MonthCard(month: YearMonth, day: LocalDate, today: LocalDate, events: List<EventDraft>, colors: Map<String, Color>, lanes: Int, weekOnly: Boolean,
                          layers: Layers, weekView: Boolean, weekHeight: androidx.compose.ui.unit.Dp, openEvent: (EventDraft, LocalDate) -> Unit,
                          showHour: (LocalDate, Set<String>) -> Unit,
                          moveWeek: (LocalDate) -> Unit, move: (YearMonth) -> Unit, select: (LocalDate) -> Unit) {
    val spans = remember(events) { events.mapNotNull { e -> e.dayRange()?.let { Span(e.id, it, e.allDay, e.calendarOrder()) } } }
    val names = remember(events, AppLanguage.locale) { events.associate { it.id to it.title.ifBlank { uiText("Untitled", "Utan titel") } } }
    val tints = remember(events, colors) { events.associate { it.id to (colors[it.source] ?: Quiet) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(SkyTop, SkyBottom)))
        .animateContentSize().padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 6.dp)) {
        if (weekView) WeekTitle(day, moveWeek) else MonthTitle(month, move, big = true)
        if (weekView) {
            // Layer changes can replace both the time axis and overlapping appointment lanes.
            key(layers.visible) {
                WeekGrid(day, today, events + layers.events, colors, weekHeight, select, openEvent, showHour, layers)
            }
        } else {
        WeekdayHeader(weekNumbers = true)
        AnimatedContent(month, Modifier.monthSwipe(month, move), label = "month", transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally { it * dir / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it * dir / 3 } + fadeOut()) using SizeTransform(clip = false)
        }) { m ->
            val all = weeksOf(m)
            val shown = if (weekOnly) all.filter { day in Days(it, it.plusDays(6)) }.ifEmpty { all.take(1) } else all
            Column {
                shown.forEach { monday ->
                    if (lanes > 0) TitledWeek(monday, m, day, today, spans, names, tints, lanes, select, layers)
                    else CompactWeek(monday, m, day, today, spans, tints, select, layers)
                }
            }
        }
        }
        if (layers.showScreen) HeatLegend(weekView)
    }
}

@Composable fun MonthTitle(month: YearMonth, move: (YearMonth) -> Unit, big: Boolean) {
    Row(Modifier.fillMaxWidth().padding(start = if (big) 14.dp else 6.dp, top = 2.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = Ink, fontWeight = FontWeight.SemiBold)) { append(month.format(monthName)) }
            withStyle(SpanStyle(color = Quiet, fontWeight = FontWeight.Medium)) { append(" " + month.year) }
        }, Modifier.weight(1f).semantics { heading() }, style = TextStyle(fontFamily = Round, fontSize = if (big) 26.sp else 17.sp))
        RoundButton(uiText("Previous month", "Föregående månad"), if (big) 42 else 36, Color.White.copy(alpha = if (big) .75f else 1f), onClick = { move(month.minusMonths(1)) }) { Chevron(Ink, left = true) }
        Spacer(Modifier.width(6.dp))
        RoundButton(uiText("Next month", "Nästa månad"), if (big) 42 else 36, Color.White.copy(alpha = if (big) .75f else 1f), onClick = { move(month.plusMonths(1)) }) { Chevron(Ink, left = false) }
    }
}

fun Modifier.weekSwipe(day: LocalDate, move: (LocalDate) -> Unit): Modifier = pointerInput(day) {
    val threshold = 56.dp.toPx(); var drag = 0f
    detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
        if (drag > threshold) move(day.minusWeeks(1)) else if (drag < -threshold) move(day.plusWeeks(1))
    }) { change, amount -> drag += amount; change.consume() }
}

@Composable private fun WeekTitle(day: LocalDate, move: (LocalDate) -> Unit) {
    val monday = day.minusDays((day.dayOfWeek.value - 1).toLong()); val sunday = monday.plusDays(6)
    val date = DateTimeFormatter.ofPattern("d MMM", AppLanguage.locale)
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 2.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text((if (monday.month == sunday.month) monday.dayOfMonth.toString() else monday.format(date)) + " – " + sunday.format(date) + " " + sunday.year,
            Modifier.weight(1f).semantics { heading() }, style = TextStyle(fontFamily = Round, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Ink))
        RoundButton(uiText("Previous week", "Föregående vecka"), 42, Color.White.copy(alpha = .75f), { move(day.minusWeeks(1)) }) { Chevron(Ink, left = true) }
        Spacer(Modifier.width(6.dp))
        RoundButton(uiText("Next week", "Nästa vecka"), 42, Color.White.copy(alpha = .75f), { move(day.plusWeeks(1)) }) { Chevron(Ink, left = false) }
    }
}

@Composable fun WeekdayHeader(weekNumbers: Boolean) {
    val style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Quiet, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
        if (weekNumbers) Text(uiText("Wk", "V."), Modifier.width(26.dp), style = style.copy(fontWeight = FontWeight.Normal, fontSize = 10.sp))
        weekdayInitials.forEach { Text(it, Modifier.weight(1f), style = style) }
    }
}

@Composable private fun WeekNumber(monday: LocalDate, height: Int) {
    Box(Modifier.width(26.dp).height(height.dp), contentAlignment = Alignment.Center) {
        Text(week(monday).toString(), style = TextStyle(fontFamily = Round, fontSize = 11.sp, color = Quiet.copy(alpha = .8f)))
    }
}

@Composable private fun DayNumber(d: LocalDate, inMonth: Boolean, chosen: Boolean, isToday: Boolean, size: Int, fontSize: Int) {
    Box(Modifier.size(size.dp).background(if (isToday) Sky else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
        Text(d.dayOfMonth.toString(), style = TextStyle(fontFamily = Round, fontSize = fontSize.sp,
            fontWeight = if (isToday || chosen) FontWeight.SemiBold else FontWeight.Medium,
            color = when { isToday -> Color.White; !inMonth -> Ink.copy(alpha = .3f); else -> Ink }))
    }
}

private fun markerSpace(layers: Layers, monday: LocalDate) =
    18.dp * (0..6).maxOf { (layers.markers(monday.plusDays(it.toLong())).size + 1) / 2 }

/** Each day lists its events: one-day events as chips, multi-day ones as a bar across their days. */
@Composable fun TitledWeek(monday: LocalDate, month: YearMonth, day: LocalDate, today: LocalDate, spans: List<Span>, names: Map<String, String>, tints: Map<String, Color>,
                           lanes: Int, select: (LocalDate) -> Unit, layers: Layers = Layers()) {
    val layout = remember(monday, spans, lanes) { layoutWeek(monday, spans, lanes, singles = true) }
    val byId = remember(spans) { spans.associateBy { it.id } }
    val extra = markerSpace(layers, monday)
    val weather = List(7) { layers.weatherDays[monday.plusDays(it.toLong())] }
    val space = if (weather.any { it != null }) 19.dp else 0.dp
    val countStyle = TextStyle(fontFamily = Round, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = Quiet)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val chipHeight = with(density) { maxOf(14.dp, 12.sp.toDp() + 2.dp) }
    val laneHeight = chipHeight + 2.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val col = (maxWidth - 26.dp) / 7
        // Reserve the same date band across the week so a spanning event stays on one baseline.
        val countSpace = Constraints(maxWidth = with(density) { (col - 3.dp).roundToPx() }.coerceAtLeast(1))
        val counts = layout.hidden.filter { it > 0 }.distinct().map {
            measurer.measure("+$it", style = countStyle, constraints = countSpace).size
        }
        val stack = counts.any { with(density) { it.width.toDp() } + 29.dp > col }
        val countBand = if (stack) with(density) { counts.maxOf { it.height }.toDp() } else 0.dp
        Row(Modifier.fillMaxWidth().height(30.dp + laneHeight * lanes + countBand + extra + space)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                WeekNumber(monday, 28)
                if (weather.any { it?.total != null }) Text("mm", style = Small.copy(fontSize = 10.sp), color = SkyDeep)
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxSize()) {
                    repeat(7) { i ->
                        val d = monday.plusDays(i.toLong()); val chosen = d == day
                        Box(Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(10.dp)).dayBackground(layers, d, chosen)
                            .clickable { select(d) }.semantics { contentDescription = dayLabel(d, layout.counts[i]); if (chosen) selected = true }) {
                            val count = layout.hidden[i]
                            Row(Modifier.align(Alignment.TopCenter).padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                                DayNumber(d, YearMonth.from(d) == month, chosen, d == today, 24, 13)
                                if (!stack && count > 0) Text("+$count", style = countStyle)
                            }
                            if (stack && count > 0) Text("+$count", Modifier.align(Alignment.TopCenter).padding(top = 26.dp), style = countStyle)
                            weather[i]?.let { MonthForecast(it, Modifier.align(Alignment.TopCenter).padding(top = 26.dp + countBand)) }
                            if (extra > 0.dp) DayMarkers(layers.markers(d), Modifier.align(Alignment.BottomCenter)
                                .height(extra).padding(horizontal = 2.dp).padding(bottom = 2.dp))
                        }
                    }
                }
                layout.placed.forEach { p ->
                    val s = byId[p.id] ?: return@forEach; val c = tints[p.id] ?: Quiet
                    val solid = s.allDay || s.days.multi
                    val faded = (p.first..p.last).none { YearMonth.from(monday.plusDays(it.toLong())) == month }
                    val startInset = if (p.opensLeft) 0.dp else 3.dp; val endInset = if (p.opensRight) 0.dp else 3.dp
                    val shape = RoundedCornerShape(topStart = if (p.opensLeft) 0.dp else 4.dp, bottomStart = if (p.opensLeft) 0.dp else 4.dp,
                        topEnd = if (p.opensRight) 0.dp else 4.dp, bottomEnd = if (p.opensRight) 0.dp else 4.dp)
                    Box(Modifier.offset(x = col * p.first + startInset, y = 29.dp + laneHeight * p.lane + countBand + space).size(width = col * (p.last - p.first + 1) - startInset - endInset, height = chipHeight)
                        .alpha(if (faded) .45f else 1f).clip(shape).background(if (solid) c else tint(c, .26f)), contentAlignment = Alignment.CenterStart) {
                        if (!solid) Box(Modifier.width(2.dp).fillMaxHeight().background(c))
                        Text(names[p.id] ?: "", Modifier.padding(start = if (solid) 4.dp else 5.dp, end = 2.dp), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 12.sp, color = if (solid) onColor(c) else Ink))
                    }
                }
            }
        }
    }
}

/** The compact month: a dot per one-day event and bars for multi-day ones, in their calendars' colours. */
@Composable fun CompactWeek(monday: LocalDate, month: YearMonth, day: LocalDate, today: LocalDate, spans: List<Span>, tints: Map<String, Color>, select: (LocalDate) -> Unit, layers: Layers = Layers()) {
    val layout = remember(monday, spans) { layoutWeek(monday, spans, 2, singles = false) }
    val barred = remember(layout) { layout.placed.map { it.id }.toSet() }
    val extra = markerSpace(layers, monday)
    Row(Modifier.fillMaxWidth().height(56.dp + extra)) {
        WeekNumber(monday, 40)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxSize()) {
                repeat(7) { i ->
                    val d = monday.plusDays(i.toLong()); val chosen = d == day; val inMonth = YearMonth.from(d) == month
                    val dots = spans.filter { it.id !in barred && d in it.days }.map { tints[it.id] ?: Quiet }
                    Box(Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(10.dp)).dayBackground(layers, d, chosen)
                        .clickable { select(d) }.semantics { contentDescription = dayLabel(d, layout.counts[i]); if (chosen) selected = true }) {
                        Column(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            DayNumber(d, inMonth, chosen, d == today, 30, 16)
                            if (extra > 0.dp) DayMarkers(layers.markers(d), Modifier.height(extra))
                            Row(Modifier.padding(top = 2.dp).height(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                dots.take(4).forEach { Box(Modifier.size(5.dp).background(if (inMonth) it else it.copy(alpha = .4f), CircleShape)) }
                            }
                        }
                    }
                }
            }
            if (layout.placed.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
                val col = size.width / 7f; val h = 4.dp.toPx(); val inset = 6.dp.toPx()
                layout.placed.forEach { b ->
                    val left = b.first * col + if (b.opensLeft) 0f else inset
                    val right = (b.last + 1) * col - if (b.opensRight) 0f else inset
                    val top = size.height - 3.dp.toPx() - h - if (b.lane == 0) h + 2.dp.toPx() else 0f
                    drawRoundRect(tints[b.id] ?: Quiet, Offset(left, top), Size(right - left, h), CornerRadius(h / 2))
                }
            }
        }
    }
}

// ---- Day ----------------------------------------------------------------------------------------------------

@Composable private fun UpcomingHeader(add: () -> Unit, photo: @Composable () -> Unit = {}) {
    val label = uiText("Upcoming", "Kommande")
    val style = TextStyle(fontFamily = Round, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Ink)
    val width = rememberTextMeasurer().measure(label, style).size.width
    HeaderWithActions(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
        width, title = { Text(label, Modifier.semantics { heading() }, style = style) }) {
        photo()
        Button(onClick = add, colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Ink), contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier.heightIn(min = 48.dp)) { Text(uiText("+ Event", "+ Händelse"), style = Body.copy(fontWeight = FontWeight.SemiBold)) }
    }
}

@Composable private fun SearchDates(range: Days, shift: (Int) -> Unit) {
    val format = DateTimeFormatter.ofPattern("d\u00a0MMM\u00a0yyyy", AppLanguage.locale)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(uiText("Earlier dates", "Tidigare datum"), 40, Mist, { shift(-1) }) { Chevron(Ink, left = true) }
        Text(range.first.format(format) + " – " + range.last.format(format),
            Modifier.weight(1f).padding(horizontal = 6.dp), style = Small, color = Ink, textAlign = TextAlign.Center)
        RoundButton(uiText("Later dates", "Senare datum"), 40, Mist, { shift(1) }) { Chevron(Ink) }
    }
}

@Composable private fun UpcomingDate(day: LocalDate, today: LocalDate) {
    AgendaHeading((if (day == today) uiText("Today · ", "I dag · ") else "") + day.format(longDate),
        if (day == today) SkyDeep else Ink)
}

@Composable private fun AgendaHeading(text: String, color: Color = Ink) {
    Text(text, Modifier.fillMaxWidth().background(Page)
        .padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 4.dp).semantics { heading() },
        style = Body.copy(fontWeight = FontWeight.SemiBold), color = color)
}

@Composable fun DayHeader(day: LocalDate, today: LocalDate, add: () -> Unit, layers: Layers? = null, photo: @Composable () -> Unit = {}) {
    val relative = when (day) { today -> uiText("Today, ", "I dag, "); today.plusDays(1) -> uiText("Tomorrow, ", "I morgon, "); today.minusDays(1) -> uiText("Yesterday, ", "I går, "); else -> "" }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val width = maxWidth.value / LocalDensity.current.fontScale
            val weather = layers?.weatherDays?.get(day)
            val short = width < (if (weather == null) 145 else 166)
            val format = if (width < 175) DateTimeFormatter.ofPattern("d MMM", AppLanguage.locale) else dayMonthName
            val date = day.format(format) + if (day.year != today.year) " " + day.year else ""
            val weekday = day.format(weekdayName)
            var showHours by remember(day) { mutableStateOf(false) }
            val action = if (weather == null) Modifier else Modifier.clickable(
                onClickLabel = uiText("Hourly forecast", "Timprognos")) { showHours = true }
            Column(action) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (weather != null) WeatherSymbol(weather, 17.dp)
                    val style = Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    val label = if (short) weekday else relative + weekday
                    val space = this@BoxWithConstraints.maxWidth - if (weather == null) 0.dp else 21.dp
                    val abbreviate = rememberTextMeasurer().measure(label, style).size.width > with(LocalDensity.current) { space.roundToPx() }
                    Text(if (abbreviate) day.format(DateTimeFormatter.ofPattern("EEE", AppLanguage.locale)) else label,
                        if (abbreviate) Modifier.clearAndSetSemantics { contentDescription = relative + weekday } else Modifier,
                        style = style, color = if (day == today) SkyDeep else Quiet)
                }
                Text(date, style = TextStyle(fontFamily = Round, fontWeight = FontWeight.SemiBold,
                    fontSize = if (width < 110 || date.length > 9 && width < 145) 20.sp else 24.sp, color = Ink))
            }
            if (showHours && weather != null) HourlyForecast(day, weather, layers) { showHours = false }
        }
        photo()
        Button(onClick = add, colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Ink), contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier.heightIn(min = 48.dp)) { Text(uiText("+ Event", "+ Händelse"), style = Body.copy(fontWeight = FontWeight.SemiBold)) }
    }
}

@Composable fun ConnectionCard(permission: Boolean, hasSources: Boolean, request: () -> Unit, setup: () -> Unit) {
    if (permission && hasSources) return
    Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp).fillMaxWidth().clip(CardShape).background(Mist).padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 6.dp)) {
        Text(if (!permission) uiText("Google & device calendars", "Google- och enhetskalendrar") else uiText("No synced calendars", "Inga synkroniserade kalendrar"), style = Body.copy(fontWeight = FontWeight.SemiBold), color = Ink)
        Text(if (!permission) uiText("Use the calendars synced by your phone’s Google account. Local events work offline.", "Använd de kalendrar som är synkroniserade med telefonens Google-konto. Lokala händelser fungerar offline.") else uiText("Add a Google account and enable Calendar sync in Android settings.", "Lägg till ett Google-konto och aktivera kalendersynkronisering i Android-inställningarna."),
            Modifier.padding(top = 4.dp, end = 10.dp, bottom = 4.dp), style = Small.copy(fontSize = 14.sp, lineHeight = 19.sp), color = Quiet)
        if (!permission) TextButton(onClick = request) { Text(uiText("Allow calendar access", "Ge kalenderåtkomst")) }
        TextButton(onClick = setup) { Text(if (!permission) uiText("Account & calendar sync settings", "Inställningar för konton och synkronisering") else uiText("Set up calendar sync", "Ställ in kalendersynkronisering")) }
    }
}

// ---- Calendars ----------------------------------------------------------------------------------------------

@Composable fun SourcePanel(sources: List<Source>, selected: Set<String>, allowed: Boolean, toggle: (String) -> Unit, request: () -> Unit, setup: () -> Unit, appSettings: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp)) {
        sources.groupBy { it.account }.forEach { (account, group) ->
            item(key = "account-$account") { Text(account, Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp).semantics { heading() }, style = Small.copy(fontWeight = FontWeight.SemiBold), color = Quiet) }
            items(group, key = { it.id }) { s -> SourceRow(s, s.id in selected) { toggle(s.id) } }
        }
        item(key = "access") {
            Column(Modifier.padding(top = 20.dp).fillMaxWidth().clip(CardShape).background(Mist).padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp)) {
                if (!allowed) {
                    Text(uiText("Allow access to Google calendars already synced to this phone.", "Ge åtkomst till Google-kalendrar som redan har synkroniserats med telefonen."), Modifier.padding(top = 4.dp, end = 10.dp, bottom = 4.dp), style = Small.copy(fontSize = 14.sp, lineHeight = 19.sp), color = Quiet)
                    TextButton(onClick = request) { Text(uiText("Allow calendar access", "Ge kalenderåtkomst")) }
                    TextButton(onClick = appSettings) { Text(uiText("Calendar permission settings", "Kalenderbehörigheter")) }
                }
                TextButton(onClick = setup) { Text(uiText("Account & calendar sync settings", "Inställningar för konton och synkronisering")) }
            }
        }
    }
}

@Composable fun SourceRow(s: Source, checked: Boolean, toggle: () -> Unit) {
    val color = sourceColor(s)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).toggleable(checked, role = Role.Checkbox, onValueChange = { toggle() }).heightIn(min = 56.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ColorCheck(checked, color)
        Column(Modifier.weight(1f).padding(start = 14.dp, top = 6.dp, bottom = 6.dp)) {
            Text(s.name, style = Body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium), color = Ink)
            if (!s.writable) Text(uiText("Read-only", "Skrivskyddad"), style = Small, color = Quiet)
        }
    }
}

/** A checkbox in the calendar's own colour, so the list doubles as the colour key. */
@Composable fun ColorCheck(checked: Boolean, color: Color) {
    val mark = onColor(color)
    Canvas(Modifier.size(24.dp)) {
        val r = CornerRadius(7.dp.toPx())
        if (checked) {
            drawRoundRect(color, cornerRadius = r)
            val p = Path().apply { moveTo(size.width * .27f, size.height * .52f); lineTo(size.width * .44f, size.height * .68f); lineTo(size.width * .74f, size.height * .34f) }
            drawPath(p, mark, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            val w = 2.dp.toPx()
            drawRoundRect(color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), r, style = Stroke(w))
        }
    }
}

// ---- Small shared pieces ------------------------------------------------------------------------------------

@Composable fun RoundButton(label: String, size: Int, background: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(background).clickable(onClick = onClick).semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center) { content() }
}

@Composable fun Chevron(color: Color, left: Boolean = false, up: Boolean = false, down: Boolean = false) {
    Canvas(Modifier.size(12.dp)) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            when {
                up -> { moveTo(w * .12f, h * .68f); lineTo(w * .5f, h * .3f); lineTo(w * .88f, h * .68f) }
                down -> { moveTo(w * .12f, h * .32f); lineTo(w * .5f, h * .7f); lineTo(w * .88f, h * .32f) }
                left -> { moveTo(w * .68f, h * .12f); lineTo(w * .3f, h * .5f); lineTo(w * .68f, h * .88f) }
                else -> { moveTo(w * .32f, h * .12f); lineTo(w * .7f, h * .5f); lineTo(w * .32f, h * .88f) }
            }
        }
        drawPath(p, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
