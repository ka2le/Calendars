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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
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

/*
 * Calendar views and their agendas share one scrolling page; Event view lists upcoming dates.
 * The same event rows, drafts and explicit provider write actions serve every view. Month density adapts
 * to available height, temporarily narrowing to the selected week while typing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun CalendarApp(activity: MainActivity, store: Store, device: DeviceCalendars) {
    val prefs = remember { activity.getSharedPreferences("view", 0) }
    var dayText by rememberSaveable { mutableStateOf(prefs.getString("day", LocalDate.now().toString())!!) }
    var monthText by rememberSaveable { mutableStateOf(prefs.getString("month", YearMonth.now().toString())!!) }
    var expanded by rememberSaveable { mutableStateOf(prefs.getString("expanded", "")!!) }
    var viewName by rememberSaveable { mutableStateOf(CalendarView.restored(prefs.getString("mode", null), prefs.getBoolean("titles", true)).name) }
    val view = CalendarView.valueOf(viewName)
    var sourcesOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val ai = activity.photoAi
    val aiSettings by ai.models.state.collectAsStateWithLifecycle()
    val photoResult by ai.result.collectAsStateWithLifecycle()
    LaunchedEffect(aiSettings.selected) { ai.modelChanged() }
    var focusNew by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val history = remember { EditHistory() }
    var historyVersion by remember { mutableIntStateOf(0) }
    val day = LocalDate.parse(dayText); val month = YearMonth.parse(monthText); val book = store.book
    val today = activity.today
    val eventView = view == CalendarView.EVENTS
    var throughText by rememberSaveable { mutableStateOf(prefs.getString("upcoming-through", today.plusMonths(3).toString())!!) }
    val through = maxOf(today.plusMonths(3), LocalDate.parse(throughText))
    val queryMonth = if (eventView) YearMonth.from(today) else month
    val sourceList = listOf(localSource) + device.sources
    val colors = sourceList.associate { it.id to sourceColor(it) }
    val headerCount = if (searching || eventView) 1 else 2
    val list = savedList(if (searching) "search-${view.name}" else "page-${view.name}", if (eventView) "upcoming" else "agenda", headerCount)
    val scope = rememberCoroutineScope(); val snack = remember { SnackbarHostState() }
    val typing = WindowInsets.isImeVisible
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { activity.watch(); device.refresh(queryMonth) }
    fun request() { permission.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }
    fun setup() { try { activity.startActivity(Intent(Settings.ACTION_SYNC_SETTINGS)) } catch (e: Exception) { notice = (if (AppLanguage.swedish) "Det gick inte att öppna kontoinställningarna. ${e.message}" else "Account settings could not be opened: ${e.message}") } }
    fun undo(e: EventDraft) { scope.launch { if (snack.showSnackbar((if (AppLanguage.swedish) "${e.title.ifBlank { "Händelseutkast" }} har tagits bort" else "${e.title.ifBlank { "Event draft" }} removed"), uiText("Undo", "Ångra"), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) { store.edit(e); expanded = e.id } } }
    fun removeLocal(e: EventDraft) { store.change { it.copy(local = it.local.filterNot { v -> v.id == e.id }, drafts = it.drafts.filterNot { v -> v.id == e.id }) }; expanded = ""; undo(e) }
    fun add(date: LocalDate = if (eventView) today else day) {
        val destination = newEventDestination(book, sourceList)
        val e = newEvent(destination.source, date)
        store.change { it.copy(selected = it.selected + e.source) }
        store.edit(e); expanded = e.id; focusNew = true; reveal = e.id
        destination.notice?.let { notice = it }
    }
    fun goToday() { dayText = today.toString(); monthText = YearMonth.from(today).toString(); expanded = ""; scope.launch { list.animateScrollToItem(0) } }
    SideEffect { activity.month = queryMonth; prefs.edit().putString("day", dayText).putString("month", monthText).putString("expanded", expanded).putString("mode", viewName).putString("upcoming-through", through.toString()).apply() }
    LaunchedEffect(queryMonth, eventView, through) { device.refresh(queryMonth, if (eventView) through else null) }
    BackHandler(settingsOpen || expanded.isNotEmpty() || sourcesOpen || searching) { if (settingsOpen) settingsOpen = false else if (sourcesOpen) sourcesOpen = false else if (expanded.isNotEmpty()) expanded = "" else searching = false }
    val originals = device.events.associateBy { it.id }
    val events = (book.local + device.events.map { e -> book.drafts.firstOrNull { it.id == e.id || (!e.recurring && it.providerId != null && it.providerId == e.providerId) } ?: device.writeProblems.values.firstOrNull { it.event.id == e.id || (!e.recurring && it.event.providerId == e.providerId) }?.event ?: e } + book.drafts + device.writeProblems.values.map { it.event }.filter { failed -> failed.providerId == null || device.events.none { it.providerId == failed.providerId } }).distinctBy { it.id }
    val reviews = book.drafts.filter { it.reviewRequired }
    val visible = events.filter { !it.reviewRequired && (it.source in book.selected || it.id == expanded) }
    val hasDeviceCalendars = book.selected.any { it != "local" }
    val searchRange = if (eventView) Days(today, through) else Days(gridStart(month), gridStart(month).plusDays(41))
    val coveringRead = device.covers(if (searching) searchRange.first else if (eventView) today else day,
        if (searching) searchRange.last else if (eventView) through else day)
    val deviceStatus = when {
        !hasDeviceCalendars || coveringRead -> null
        !device.permission -> uiText("Device dates not read: allow calendar access. Local events remain available.", "Ge kalenderåtkomst för att läsa händelser på enheten. Lokala händelser är fortfarande tillgängliga.")
        device.reading -> uiText("Loading device dates… Local events remain available.", "Läser in händelser från enheten… Lokala händelser är fortfarande tillgängliga.")
        else -> uiText("Device dates not read. Retry reading calendars. Local events remain available.", "Det gick inte att läsa händelser på enheten. Försök läsa in kalendrarna igen. Lokala händelser är fortfarande tillgängliga.")
    }
    val lines = if (searching) upcomingLines(visible.filter { it.matches(query) && it.dayRange()?.let { days -> days.first <= searchRange.last && days.last >= searchRange.first } == true || it.id == expanded }, searchRange.first, searchRange.last, expanded)
        else if (eventView) upcomingLines(visible, today, if (hasDeviceCalendars) through else LocalDate.MAX, expanded)
        else visible.filter { it.onDay(day) || it.id == expanded }.sortedWith(agendaOrder).map { AgendaLine.Event(it, day) }
    LaunchedEffect(reveal, expanded, lines.map { it.key }, reviews.map { it.id }, view) {
        reveal?.takeIf { it == expanded }?.let { id ->
            val reviewIndex = reviews.indexOfFirst { it.id == id }
            val lineIndex = lines.indexOfFirst { it.key == id }
            // The read panel occupies a list item even while empty. Photo drafts live before the
            // normal agenda and use distinct keys, but share the same reveal/editor contract.
            val key = if (reviewIndex >= 0) "photo-$id" else id
            val index = if (reviewIndex >= 0) headerCount + 1 + reviewIndex
                else if (lineIndex >= 0) headerCount + 1 + reviews.size + lineIndex else -1
            // An offscreen row must be composed before it can reveal its full expanded bounds.
            // Visible rows keep their position; EventRow scrolls only as far as necessary.
            if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.key == key }) {
                val edge = (list.layoutInfo.viewportEndOffset - 1).coerceAtLeast(0)
                list.scrollToItem(index, -edge)
            }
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
    val renderEvent: @Composable (EventDraft, LocalDate, Modifier) -> Unit = { e, eventDay, rowModifier ->
                            val source = sourceList.firstOrNull { it.id == e.source }; val pending = book.drafts.any { it.id == e.id }
                            EventRow(e, source, expanded == e.id, focusNew && expanded == e.id, { focusNew = false }, {
                                expanded = if (expanded == e.id) "" else e.id
                                reveal = e.id.takeIf { expanded == it }
                            }, sourceList, today,
                                modifier = rowModifier,
                                edit = { next -> history.record(e, next, android.os.SystemClock.uptimeMillis()); historyVersion++; store.edit(next) },
                                changeSource = { s -> store.change { it.copy(destination = s, destinationExplicit = true) }; store.edit(e.copy(source = s)) },
                                remove = {
                                    if (e.source == "local" || e.providerId == null) removeLocal(e)
                                    else device.write(e, true, queryMonth) { saved -> store.change { it.acceptWritten(e, saved, true) }; if (expanded == e.id) expanded = ""; notice = "Event deleted in Android Calendar Provider. Account sync is managed by Android." }
                                },
                                pending = pending, busy = device.writing,
                                apply = {
                                    if (e.source == "local") {
                                        store.edit(e.copy(reviewRequired = false, photo = null, photoWarnings = "")); expanded = ""
                                        notice = "Event saved on this device."
                                    } else if (!device.canWrite()) { device.permissionProblem(e); request() }
                                    else device.write(e, month = queryMonth) { saved ->
                                        store.change { it.acceptWritten(e, saved) }
                                        if (expanded == e.id) expanded = store.book.drafts.firstOrNull { it.providerId == saved.providerId }?.id ?: ""
                                        notice = "Submitted version saved to Android Calendar Provider. Any newer edits remain unsent. Account sync is managed by Android."
                                    }
                                },
                                discard = { val original = originals[e.id]; store.change { it.copy(drafts = it.drafts.filterNot { d -> d.id == e.id }) }; if (original == null) expanded = "" },
                                systemEdit = {
                                    try {
                                        activity.startActivity(Intent(Intent.ACTION_EDIT, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.providerId!!))
                                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.instanceBegin ?: 0).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.bounds().second))
                                    } catch (ex: Exception) { notice = "No system calendar editor is available. Install or enable a calendar app to edit recurring events." }
                                },
                                addAnother = { add(eventDay) }, reveal = reveal == e.id, revealed = { if (reveal == e.id) reveal = null },
                                undoEdit = if (e.source == "local" && historyVersion >= 0 && history.canUndo(e.id)) ({ history.undo(e)?.let(store::edit); historyVersion++ }) else null,
                                copyEvent = if (e.source == "local" && e.providerId == null && !e.recurring && !e.reviewRequired) ({
                                    val copy = e.localCopy(); store.edit(copy); expanded = copy.id; focusNew = true; reveal = copy.id
                                }) else null,
                                writeProblem = device.writeProblems[e.id], recoverWrite = {
                                    val problem = device.writeProblems[e.id]
                                    if (!device.canRead() || (problem?.uncertain != true && !device.canWrite()))
                                        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")))
                                    else if (problem?.uncertain == true) device.reconcile(e.id, queryMonth) { saved ->
                                        store.change { it.acceptWritten(problem.event, saved, problem.delete) }
                                        if (expanded == e.id) expanded = store.book.drafts.firstOrNull { it.providerId == saved.providerId }?.id ?: ""
                                        notice = "Checked Android Calendar Provider: the submitted change is present. Newer edits remain unsent."
                                    } else { sourcesOpen = true; device.refresh(queryMonth) }
                                }, writeRecoveryLabel = if (!device.canRead() || (device.writeProblems[e.id]?.uncertain != true && !device.canWrite())) uiText("Calendar permission settings", "Kalenderbehörigheter") else null,
                                photoContext = if (e.reviewRequired && expanded == e.id) ({ PhotoReviewHeader(ai, e) }) else null)
    }

    Box(Modifier.fillMaxSize().background(Page)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (settingsOpen) PhotoModelSettingsPage(ai) { settingsOpen = false } else {
            TopBar(sourcesOpen, sourceList.filter { it.id in book.selected }.map { sourceColor(it) }, !sourcesOpen &&
                (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 || (!eventView && (day != today || month != YearMonth.from(today)))), today,
                search = { searching = !searching }, searching = searching, view = view, selectView = { next ->
                    viewName = next.name
                    if (next == CalendarView.WEEK && YearMonth.from(day) != month) dayText = month.atDay(1).toString()
                }, toggle = { sourcesOpen = !sourcesOpen }, goToday = ::goToday)
            store.error?.let { Banner(it, Berry, store.retryLabel, store::retry) }
            notice?.let { Banner(retainedMessage(it), Meadow, uiText("Dismiss", "Stäng")) { notice = null } }
            device.error?.let { Banner(it, Berry, uiText("Retry reading calendars", "Läs in kalendrarna igen")) { device.refresh(queryMonth) } }
            if (sourcesOpen) SourcePanel(sourceList, book.selected, device.permission, { source -> store.change { it.copy(selected = if (source in it.selected) it.selected - source else it.selected + source) } },
                ::request, ::setup) { activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}"))) }
            else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Rows of titles per week that still leave ~170dp for the day's events below. With the keyboard up,
                // or on a screen too short even for the compact month, only the selected week is shown.
                val weeks = weeksOf(month).size
                val fit = (((maxHeight - 96.dp - 72.dp - 170.dp) / weeks - 30.dp) / 16.dp).toInt().coerceIn(0, 4)
                val oneWeek = typing || maxHeight < (weeks * 56 + 96 + 72 + 150).dp
                // Use the available page for the week, retaining its title, day heading and one agenda row.
                val weekHeight = if (typing) 118.dp else (maxHeight - 64.dp - 160.dp * LocalDensity.current.fontScale).coerceAtLeast(160.dp)
                LazyColumn(Modifier.fillMaxSize().semantics { contentDescription = uiText("Calendar page", "Kalendersida") }, state = list,
                    contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!eventView && !searching) item(key = "calendar", contentType = "calendar") {
                        MonthCard(month, day, today, events.filter { !it.reviewRequired && it.source in book.selected }, colors,
                            lanes = if (view == CalendarView.MONTH_COMPACT) 0 else if (oneWeek || view == CalendarView.WEEK) 4 else fit,
                            weekOnly = oneWeek || view == CalendarView.WEEK, weekView = view == CalendarView.WEEK,
                            weekHeight = weekHeight, openEvent = { event, date ->
                                dayText = date.toString(); monthText = YearMonth.from(date).toString(); expanded = event.id; reveal = event.id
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
                                LaunchedEffect(Unit) { searchFocus.requestFocus() }
                                TextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(searchFocus), singleLine = true,
                                    placeholder = { Text(uiText("Title, location or notes", "Titel, plats eller anteckningar")) }, label = { Text(uiText("Search events", "Sök händelser")) })
                                Text(searchRange.first.format(longDate) + " – " + searchRange.last.format(longDate) + " · " +
                                    book.selected.joinToString { id -> sourceList.firstOrNull { it.id == id }?.name ?: (if (AppLanguage.swedish) "Kalendern är inte tillgänglig ($id)" else "Unavailable calendar ($id)") },
                                    Modifier.padding(top = 6.dp), style = Small, color = Quiet)
                                if (hasDeviceCalendars) Text(if (coveringRead) uiText("Device coverage read successfully.", "Alla händelser från enheten har lästs in.") else uiText("Device coverage incomplete; results include only previously read events and drafts.", "Vissa händelser på enheten kunde inte läsas in. Endast tidigare inlästa händelser och utkast visas."), style = Small, color = Quiet)
                            }
                        } else if (eventView) UpcomingHeader({ add(today) }) { PhotoEventAction(ai, newEventDestination(book, sourceList).source, sourceList) { settingsOpen = true } }
                        else DayHeader(day, today, { add() }) { PhotoEventAction(ai, newEventDestination(book, sourceList).source, sourceList) { settingsOpen = true } }
                        deviceStatus?.let { status ->
                            Column(Modifier.padding(horizontal = 20.dp)) {
                                Text(status, style = Small, color = Quiet)
                                TextButton(onClick = { if (!device.permission) request() else device.refresh(queryMonth) }, enabled = !device.reading) {
                                    Text(if (!device.permission) uiText("Allow calendar access", "Ge kalenderåtkomst") else uiText("Retry reading calendars", "Läs in kalendrarna igen"))
                                }
                            }
                        }
                    }
                    item(key = "photo-reading") { PhotoReadPanel(ai, sourceList) { settingsOpen = true } }
                    items(reviews, key = { "photo-${it.id}" }, contentType = { "photo-review" }) { event ->
                        renderEvent(event, parseDate(event.startDate) ?: day, Modifier.animateItem())
                    }
                    if (lines.isEmpty() && reviews.isEmpty()) item(key = "empty") {
                        Text(if (book.selected.isEmpty()) uiText("Choose calendars to show.", "Välj vilka kalendrar som ska visas.") else if (searching) uiText("No matches in this date range and selected calendars", "Inga träffar för valda datum och kalendrar") else if (deviceStatus != null) uiText("No local or previously read events here", "Inga lokala eller tidigare inlästa händelser här") else if (eventView) uiText("No upcoming events in the searched dates", "Inga kommande händelser under perioden") else uiText("No events", "Inga händelser"), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = Body, color = Quiet)
                    }
                    items(lines, key = { it.key }, contentType = { if (it is AgendaLine.Date) "date" else "event" }) { line ->
                        if (line is AgendaLine.Date) UpcomingDate(line.day, today)
                        else if (line is AgendaLine.Event) {
                            val e = line.event
                            renderEvent(e, line.day, Modifier.animateItem())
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
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
}

// ---- Top bar ------------------------------------------------------------------------------------------------

@Composable fun TopBar(open: Boolean, colors: List<Color>, showToday: Boolean, today: LocalDate, view: CalendarView,
                      selectView: (CalendarView) -> Unit, toggle: () -> Unit, goToday: () -> Unit, search: () -> Unit, searching: Boolean) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(CircleShape).background(Mist).clickable(onClick = toggle).heightIn(min = 44.dp).padding(start = 12.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (!open) ColorStack(colors)
            Text(if (open) uiText("Done", "Klar") else uiText("Calendars", "Kalendrar"), style = Body.copy(fontWeight = FontWeight.SemiBold), color = Ink)
        }
        Spacer(Modifier.weight(1f))
        AnimatedVisibility(showToday, enter = fadeIn() + scaleIn(initialScale = .8f), exit = fadeOut() + scaleOut(targetScale = .8f)) { TodayTile(today, goToday) }
        if (!open) {
            if (searching) TextButton(onClick = search, modifier = Modifier.semantics { contentDescription = uiText("Close search", "Stäng sökningen") }) { Text(uiText("Close", "Stäng"), color = Ink) }
            else ViewDropdown(view, selectView, search)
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

/** The selected calendars' colours, overlapping like a fanned stack. */
@Composable fun ColorStack(colors: List<Color>) {
    val shown = colors.take(4)
    if (shown.isEmpty()) return
    Box(Modifier.padding(end = 8.dp).size(width = (14 + 9 * (shown.size - 1)).dp, height = 14.dp)) {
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

/** The launcher icon in miniature, today's date over this month's scene. Shown once you have browsed away. */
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
                          weekView: Boolean, weekHeight: androidx.compose.ui.unit.Dp, openEvent: (EventDraft, LocalDate) -> Unit,
                          moveWeek: (LocalDate) -> Unit, move: (YearMonth) -> Unit, select: (LocalDate) -> Unit) {
    val spans = remember(events) { events.mapNotNull { e -> e.dayRange()?.let { Span(e.id, it, e.allDay, runCatching { e.bounds().first }.getOrDefault(Long.MAX_VALUE)) } } }
    val names = remember(events, AppLanguage.locale) { events.associate { it.id to it.title.ifBlank { uiText("Untitled", "Utan titel") } } }
    val tints = remember(events, colors) { events.associate { it.id to (colors[it.source] ?: Quiet) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(SkyTop, SkyBottom)))
        .animateContentSize().padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 6.dp)) {
        if (weekView) WeekTitle(day, moveWeek) else MonthTitle(month, move, big = true)
        if (weekView) {
            WeekGrid(day, today, events, colors, weekHeight, select, openEvent)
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
                    if (lanes > 0) TitledWeek(monday, m, day, today, spans, names, tints, lanes, select)
                    else CompactWeek(monday, m, day, today, spans, tints, select)
                }
            }
        }
        }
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
        Text(monday.format(date) + " – " + sunday.format(date) + " " + sunday.year,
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

/** Each day lists its events: one-day events as chips, multi-day ones as a bar across their days. */
@Composable fun TitledWeek(monday: LocalDate, month: YearMonth, day: LocalDate, today: LocalDate, spans: List<Span>, names: Map<String, String>, tints: Map<String, Color>,
                           lanes: Int, select: (LocalDate) -> Unit) {
    val layout = remember(monday, spans, lanes) { layoutWeek(monday, spans, lanes, singles = true) }
    val byId = remember(spans) { spans.associateBy { it.id } }
    Row(Modifier.fillMaxWidth().height((30 + 16 * lanes).dp)) {
        WeekNumber(monday, 28)
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val col = maxWidth / 7
            Row(Modifier.fillMaxSize()) {
                repeat(7) { i ->
                    val d = monday.plusDays(i.toLong()); val chosen = d == day
                    Box(Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(10.dp)).background(if (chosen) Color.White else Color.Transparent)
                        .clickable { select(d) }.semantics { contentDescription = dayLabel(d, layout.counts[i]); if (chosen) selected = true }) {
                        Box(Modifier.align(Alignment.TopCenter).padding(top = 2.dp)) { DayNumber(d, YearMonth.from(d) == month, chosen, d == today, 24, 13) }
                        if (layout.hidden[i] > 0) Text("+${layout.hidden[i]}", Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 3.dp),
                            style = TextStyle(fontFamily = Round, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = Quiet))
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
                Box(Modifier.offset(x = col * p.first + startInset, y = (29 + 16 * p.lane).dp).size(width = col * (p.last - p.first + 1) - startInset - endInset, height = 14.dp)
                    .alpha(if (faded) .45f else 1f).clip(shape).background(if (solid) c else tint(c, .26f)), contentAlignment = Alignment.CenterStart) {
                    if (!solid) Box(Modifier.width(2.dp).fillMaxHeight().background(c))
                    Text(names[p.id] ?: "", Modifier.padding(start = if (solid) 4.dp else 5.dp, end = 2.dp), maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 12.sp, color = if (solid) onColor(c) else Ink))
                }
            }
        }
    }
}

/** The compact month: a dot per one-day event and bars for multi-day ones, in their calendars' colours. */
@Composable fun CompactWeek(monday: LocalDate, month: YearMonth, day: LocalDate, today: LocalDate, spans: List<Span>, tints: Map<String, Color>, select: (LocalDate) -> Unit) {
    val layout = remember(monday, spans) { layoutWeek(monday, spans, 2, singles = false) }
    val barred = remember(layout) { layout.placed.map { it.id }.toSet() }
    Row(Modifier.fillMaxWidth().height(56.dp)) {
        WeekNumber(monday, 40)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxSize()) {
                repeat(7) { i ->
                    val d = monday.plusDays(i.toLong()); val chosen = d == day; val inMonth = YearMonth.from(d) == month
                    val dots = spans.filter { it.id !in barred && d in it.days }.map { tints[it.id] ?: Quiet }
                    Box(Modifier.weight(1f).fillMaxHeight().padding(2.dp).clip(RoundedCornerShape(14.dp)).background(if (chosen) Color.White else Color.Transparent)
                        .clickable { select(d) }.semantics { contentDescription = dayLabel(d, layout.counts[i]); if (chosen) selected = true }) {
                        Column(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            DayNumber(d, inMonth, chosen, d == today, 30, 16)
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
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(uiText("Upcoming", "Kommande"), Modifier.weight(1f).semantics { heading() }, style = TextStyle(fontFamily = Round, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Ink))
        photo()
        Button(onClick = add, colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Ink), contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier.heightIn(min = 48.dp)) { Text(uiText("+ Event", "+ Händelse"), style = Body.copy(fontWeight = FontWeight.SemiBold)) }
    }
}

@Composable private fun UpcomingDate(day: LocalDate, today: LocalDate) {
    Text((if (day == today) uiText("Today · ", "I dag · ") else "") + day.format(longDate),
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 2.dp).semantics { heading() },
        style = Body.copy(fontWeight = FontWeight.SemiBold), color = if (day == today) SkyDeep else Ink)
}

@Composable fun DayHeader(day: LocalDate, today: LocalDate, add: () -> Unit, photo: @Composable () -> Unit = {}) {
    val relative = when (day) { today -> uiText("Today, ", "I dag, "); today.plusDays(1) -> uiText("Tomorrow, ", "I morgon, "); today.minusDays(1) -> uiText("Yesterday, ", "I går, "); else -> "" }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(relative + day.format(weekdayName), style = Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = if (day == today) SkyDeep else Quiet)
            Text(day.format(dayMonthName) + if (day.year != today.year) " " + day.year else "", style = TextStyle(fontFamily = Round, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, color = Ink))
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
