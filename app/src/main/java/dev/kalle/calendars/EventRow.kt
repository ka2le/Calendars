package dev.kalle.calendars

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/*
 * One event in the day's agenda. Collapsed, it reads like a schedule line: its time beside a card tinted in its
 * calendar's colour. Expanded, the same card becomes the editor in place: title, a start → end timeline whose
 * dates open a small month and whose times open hour/minute wheels right there, and chips for the uncommon parts. Local events save as you type;
 * Google and device calendars keep an explicit Add / Update.
 */
@Composable fun EventRow(e: EventDraft, source: Source?, expanded: Boolean, focusNew: Boolean, focused: () -> Unit, expand: () -> Unit, sources: List<Source>, today: LocalDate,
                         modifier: Modifier = Modifier, edit: (EventDraft) -> Unit, changeSource: (String) -> Unit, remove: () -> Unit, pending: Boolean, busy: Boolean,
                         apply: () -> Unit, discard: () -> Unit, systemEdit: () -> Unit, addAnother: () -> Unit,
                         reveal: Boolean, revealed: () -> Unit, untouchedLocal: Boolean, undoEdit: (() -> Unit)? = null, copyEvent: (() -> Unit)? = null,
                         writeProblem: DeviceCalendars.WriteProblem? = null, recoverWrite: () -> Unit = {}, writeRecoveryLabel: String? = null,
                         photoContext: (@Composable () -> Unit)? = null) {
    val color = sourceColor(source); val writable = source?.writable == true
    val requester = remember { BringIntoViewRequester() }
    var animatedHeight by remember(expanded) { mutableIntStateOf(0) }
    var contentHeight by remember(expanded) { mutableIntStateOf(0) }
    // Measure both sides of the size animation: revealing the collapsed/intermediate bounds can
    // leave the editor's last controls below the page. Only an explicit opening requests a reveal.
    LaunchedEffect(reveal, expanded, animatedHeight, contentHeight) {
        if (reveal && expanded && contentHeight > 0 && animatedHeight == contentHeight) {
            requester.bringIntoView()
            revealed()
        }
    }
    Row(modifier.fillMaxWidth().bringIntoViewRequester(requester).padding(horizontal = 12.dp)) {
        if (!expanded) TimeColumn(e)
        Surface(Modifier.weight(1f).onSizeChanged { animatedHeight = it.height }.animateContentSize()
            .onSizeChanged { contentHeight = it.height }, shape = CardShape, color = tint(color, if (expanded) .11f else .15f)) {
            Column {
            photoContext?.invoke()
            when {
                !expanded -> Summary(e, source, color, pending, writable, today, expand)
                (!writable && e.providerId != null) || e.recurring -> Details(e, source, color, writable, today, expand, systemEdit)
                else -> Editor(e, source, sources, color, pending, busy, today, focusNew, focused, expand, edit, changeSource, remove, apply, discard, addAnother, undoEdit, copyEvent, writeProblem?.uncertain == true, untouchedLocal)
            }
            writeProblem?.let { problem ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(retainedMessage(problem.detail), style = Small, color = Berry)
                    TextButton(onClick = recoverWrite, enabled = !busy) {
                        Text(writeRecoveryLabel ?: if (problem.uncertain) uiText("Check write outcome", "Kontrollera om ändringen sparades") else uiText("Check calendar access", "Kontrollera kalenderåtkomst"), color = Ink)
                    }
                }
            }
            }
        }
    }
}

@Composable private fun TimeColumn(e: EventDraft) {
    Column(Modifier.width(10.dp + 46.dp * LocalDensity.current.fontScale).padding(top = 12.dp, end = 10.dp), horizontalAlignment = Alignment.End) {
        if (e.allDay) Text(uiText("All day", "Hela dagen"), style = Small.copy(fontWeight = FontWeight.Medium, textAlign = TextAlign.End), color = Quiet)
        else {
            Text(e.startTime, style = TextStyle(fontFamily = Round, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Ink))
            Text(e.endTime, style = TextStyle(fontFamily = Round, fontSize = 13.sp, color = Quiet))
        }
    }
}

private fun spanText(e: EventDraft, today: LocalDate): String? {
    val days = e.dayRange() ?: return "${e.startDate} – ${e.endDate}"
    return if (days.multi) friendlyDate(days.first, today) + " – " + friendlyDate(days.last, today) else null
}

// A horizontal drag can stay inside the card from down to up. Cancel just that
// press before clickable sees the release. The list still owns vertical drags.
private fun Modifier.cancelHorizontalDrag() = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val slop = viewConfiguration.touchSlop
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (change.isConsumed) break
            val delta = change.position - down.position
            if (abs(delta.x) > slop && abs(delta.x) > abs(delta.y)) {
                change.consume()
                break
            }
            if (!change.pressed || abs(delta.y) > slop) break
        }
    }
}

@Composable private fun Summary(e: EventDraft, source: Source?, color: Color, pending: Boolean, writable: Boolean, today: LocalDate, expand: () -> Unit) {
    val status = when { e.reviewRequired -> uiText(" · review before saving", " · granska före sparande"); e.recurring -> uiText(" · repeats", " · återkommande"); pending -> uiText(" · unsent draft", " · oskickat utkast"); source != null && !writable -> uiText(" · read-only", " · skrivskyddad"); else -> "" }
    Row(Modifier.fillMaxWidth().cancelHorizontalDrag().clickable(onClick = expand).height(IntrinsicSize.Min).padding(vertical = 11.dp)) {
        Box(Modifier.padding(start = 10.dp).width(4.dp).fillMaxHeight().background(color, RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f).padding(start = 11.dp, end = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(e.title.ifBlank { uiText("Untitled event", "Namnlös händelse") }, style = Body.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), color = if (e.title.isBlank()) Quiet else Ink)
            Text((source?.name ?: uiText("Unavailable calendar", "Kalendern är inte tillgänglig")) + status, style = Small, color = shade(color))
            if (e.startDate != e.endDate) spanText(e, today)?.let { Text(it, style = Small, color = Quiet) }
            if (e.location.isNotBlank()) Text(e.location, style = Small, color = Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Read-only calendars and repeating events: everything visible, nothing pretending to be editable. */
@Composable private fun Details(e: EventDraft, source: Source?, color: Color, writable: Boolean, today: LocalDate, collapse: () -> Unit, systemEdit: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SourceTag(source, color, if (e.recurring) uiText("repeats", "återkommande") else if (source != null && !writable) uiText("read-only", "skrivskyddad") else null, Modifier.weight(1f))
            CollapseButton(collapse)
        }
        Text(e.title.ifBlank { uiText("Untitled event", "Namnlös händelse") }, style = Body.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold), color = Ink)
        Text(whenText(e, today), style = TextStyle(fontFamily = Round, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = shade(color)))
        e.movedFrom(today)?.let { Text(it, style = Small, color = Quiet) }
        if (e.location.isNotBlank()) Text(e.location, style = Body, color = Ink)
        if (e.notes.isNotBlank()) Text(e.notes, style = Body, color = Quiet)
        if (source != null) EventAlarms(e, color)
        if (e.recurring && writable) {
            Text(uiText("Edit this occurrence or the whole series in your system calendar.", "Redigera det här tillfället eller hela serien i enhetens kalenderapp."), Modifier.padding(top = 4.dp), style = Small, color = Quiet)
            OutlinedButton(onClick = systemEdit, modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) { Text(uiText("Open system calendar editor", "Öppna enhetens kalenderapp"), color = Ink) }
        }
        if (source == null) Text(uiText("This calendar is not available. Restore its account or calendar access from Calendars above. Your draft is kept.", "Kalendern är inte tillgänglig. Återställ kontot eller åtkomsten under Kalendrar ovan. Utkastet finns kvar."), style = Small, color = Berry)
    }
}

private fun whenText(e: EventDraft, today: LocalDate): String {
    val s = parseDate(e.startDate)?.let { friendlyDate(it, today) } ?: e.startDate
    val f = parseDate(e.endDate)?.let { friendlyDate(it, today) } ?: e.endDate
    return when {
        e.allDay -> if (s == f) s else "$s – $f"
        e.startDate == e.endDate -> "$s · ${e.startTime} – ${e.endTime}"
        else -> "$s ${e.startTime} – $f ${e.endTime}"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Editor(e: EventDraft, source: Source?, sources: List<Source>, color: Color, pending: Boolean, busy: Boolean, today: LocalDate, focusNew: Boolean, focused: () -> Unit,
                               collapse: () -> Unit, edit: (EventDraft) -> Unit, changeSource: (String) -> Unit, remove: () -> Unit, apply: () -> Unit, discard: () -> Unit, addAnother: () -> Unit, undoEdit: (() -> Unit)?, copyEvent: (() -> Unit)?, blockedWrite: Boolean, untouchedLocal: Boolean) {
    val title = remember { FocusRequester() }; val focus = LocalFocusManager.current
    LaunchedEffect(focusNew) { if (focusNew) { title.requestFocus(); focused() } }
    var locationOpen by rememberSaveable { mutableStateOf(false) }
    var notesOpen by rememberSaveable { mutableStateOf(false) }
    var zoneOpen by rememberSaveable { mutableStateOf(false) }
    val local = e.source == "local"
    val showZone = !e.allDay && (zoneOpen || e.zone != ZoneId.systemDefault().id)
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (e.providerId == null && !busy && !blockedWrite) DestinationPill(source, sources, color, changeSource)
                else SourceTag(source, color, if (pending) uiText("unsent changes", "oskickade ändringar") else null)
            }
            MoreMenu(if (local) uiText("Delete event", "Ta bort händelse") else if (e.providerId == null) uiText("Delete draft", "Ta bort utkast") else (if (AppLanguage.swedish) "Ta bort från ${source?.name}" else "Delete from ${source?.name}"), busy || blockedWrite,
                if (!e.allDay && !showZone) ({ zoneOpen = true }) else null, remove, copyEvent)
            if (!local || e.reviewRequired) CollapseButton(collapse)
        }
        TitleField(e.title, color, title, focusNew) { edit(e.copy(title = it)) }
        TimeLine(e, color, today, edit)
        Chips(e, color, !locationOpen && e.location.isEmpty(), !notesOpen && e.notes.isEmpty(), { edit(e.copy(allDay = it)) }, { locationOpen = true }, { notesOpen = true })
        if (locationOpen || e.location.isNotEmpty()) SoftField(e.location, uiText("Location", "Plats"), color, singleLine = true, focusOnStart = locationOpen && e.location.isEmpty()) { edit(e.copy(location = it)) }
        if (notesOpen || e.notes.isNotEmpty()) SoftField(e.notes, uiText("Notes", "Anteckningar"), color, singleLine = false, focusOnStart = notesOpen && e.notes.isEmpty()) { edit(e.copy(notes = it)) }
        if (showZone) SoftField(e.zone, uiText("Time zone", "Tidszon"), color, singleLine = true, focusOnStart = zoneOpen && e.zone == ZoneId.systemDefault().id) { edit(e.copy(zone = it)) }
        if (e.ambiguous()) Text(uiText("Clock-change overlap: the earlier offset is used.", "Vid tidsomställningen förekommer tiden två gånger. Det första tillfället används."), Modifier.padding(start = 26.dp, top = 6.dp), style = Small, color = Quiet)
        if (source?.writable != true) Text(uiText("This draft's calendar is unavailable or read-only. Choose a writable calendar above, or restore its account and calendar access. Your edits stay here until you explicitly add the event.", "Utkastets kalender är otillgänglig eller skrivskyddad. Välj en kalender som går att redigera ovan eller återställ kontot och kalenderåtkomsten. Ändringarna stannar här tills du lägger till händelsen."), Modifier.padding(top = 8.dp), style = Small, color = Berry)
        e.problem()?.takeUnless { it == uiText("Enter an event title.", "Ange en titel för händelsen.") && e.title.isBlank() }?.let { problem ->
            val missingPhotoValue = e.reviewRequired && when (problem) {
                uiText("Start date needs dd.mm.yyyy.", "Ange startdatum som dd.mm.åååå.") -> e.startDate.isBlank()
                uiText("End date needs dd.mm.yyyy.", "Ange slutdatum som dd.mm.åååå.") -> e.endDate.isBlank()
                uiText("Start time needs 24-hour HH:mm.", "Ange starttid i 24-timmarsformat, tt:mm.") -> e.startTime.isBlank()
                uiText("End time needs 24-hour HH:mm.", "Ange sluttid i 24-timmarsformat, tt:mm.") -> e.endTime.isBlank()
                else -> false
            }
            val message = if (missingPhotoValue) when (problem) {
                uiText("Start date needs dd.mm.yyyy.", "Ange startdatum som dd.mm.åååå.") -> uiText("Choose the appointment date before saving.", "Välj datum för besöket innan du sparar.")
                uiText("End date needs dd.mm.yyyy.", "Ange slutdatum som dd.mm.åååå.") -> uiText("Choose an end date before saving.", "Välj slutdatum innan du sparar.")
                uiText("Start time needs 24-hour HH:mm.", "Ange starttid i 24-timmarsformat, tt:mm.") -> uiText("Choose the appointment start time before saving.", "Välj starttid för besöket innan du sparar.")
                else -> uiText("Choose an end time before saving.", "Välj sluttid innan du sparar.")
            } else problem
            Text(message, Modifier.padding(start = 26.dp, top = 8.dp), style = Small.copy(fontSize = 14.sp), color = if (missingPhotoValue) Quiet else Berry)
        }
        if (!pending && !e.reviewRequired && (local || e.providerId != null) && (e.providerId != null || e.problem() == null))
            EventAlarms(e, color)
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (local && e.reviewRequired) {
                TextButton(onClick = discard, enabled = !busy) { Text(uiText("Discard", "Förkasta"), color = Ink) }
                Button(onClick = apply, enabled = e.problem() == null && !busy, colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Ink)) { Text(uiText("Save event", "Spara händelse")) }
            } else if (local) {
                undoEdit?.let { TextButton(onClick = it) { Text(uiText("Undo edit", "Ångra redigering"), color = Ink) } }
                if (e.problem() == null) TextButton(onClick = addAnother) { Text(uiText("+ Event", "+ Händelse"), color = Ink) }
                LocalCloseButton(untouchedLocal) { focus.clearFocus(); collapse() }
            } else if (pending || e.providerId == null) {
                if (e.providerId != null || e.reviewRequired) TextButton(onClick = discard, enabled = !busy && !blockedWrite) { Text(if (e.reviewRequired && e.providerId == null) uiText("Discard", "Förkasta") else uiText("Discard changes", "Förkasta ändringarna"), color = Ink) }
                Button(onClick = apply, enabled = source?.writable == true && e.problem() == null && !busy && !blockedWrite, modifier = Modifier.widthIn(max = 320.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Ink)) {
                    Text(if (busy) uiText("Writing to calendar…", "Skriver till kalendern…") else if (source?.writable != true) uiText("Choose a writable calendar", "Välj en kalender som går att redigera") else if (e.providerId == null) (if (AppLanguage.swedish) "Lägg till i ${source.name}" else "Add to ${source.name}") else (if (AppLanguage.swedish) "Uppdatera ${source.name}" else "Update ${source.name}"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---- Editor pieces ------------------------------------------------------------------------------------------

@Composable private fun LocalCloseButton(untouchedLocal: Boolean, onClick: () -> Unit) {
    val padding = ButtonDefaults.ContentPadding
    // Fit the longer label inside Done's usual bounds, allowing growth for larger text.
    val modifier = if (untouchedLocal) {
        val direction = LocalLayoutDirection.current
        val width = rememberTextMeasurer().measure(localCloseLabel(false), MaterialTheme.typography.labelLarge).size.width
        Modifier.widthIn(min = with(LocalDensity.current) { width.toDp() } +
            padding.calculateStartPadding(direction) + padding.calculateEndPadding(direction))
    } else Modifier
    Button(onClick = onClick, modifier = modifier,
        contentPadding = if (untouchedLocal) PaddingValues(horizontal = 5.dp, vertical = padding.calculateTopPadding()) else padding,
        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White)) {
        Text(localCloseLabel(untouchedLocal))
    }
}

/** Where a new event goes. A single writable calendar is just shown; with several, it's a menu, and the card re-tints. */
@Composable private fun DestinationPill(source: Source?, sources: List<Source>, color: Color, change: (String) -> Unit) {
    val choices = sources.filter { it.writable }
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clip(CircleShape).background(Color.White).then(if (choices.size > 1 || (choices.isNotEmpty() && source?.writable != true)) Modifier.clickable { open = true } else Modifier)
            .heightIn(min = 36.dp).padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Text(source?.name ?: uiText("Choose calendar", "Välj kalender"), Modifier.padding(start = 8.dp, end = 6.dp), style = Small.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = Ink)
            if (choices.size > 1 || (choices.isNotEmpty() && source?.writable != true)) Chevron(Quiet, down = true)
        }
        DropdownMenu(open, { open = false }) {
            choices.forEach { s ->
                DropdownMenuItem(text = { Column { Text(s.name, style = Body, color = Ink); Text(s.account, style = Small, color = Quiet) } },
                    leadingIcon = { Box(Modifier.size(12.dp).background(sourceColor(s), CircleShape)) }, onClick = { open = false; change(s.id) })
            }
        }
    }
}

@Composable private fun SourceTag(source: Source?, color: Color, note: String?, modifier: Modifier = Modifier) {
    Row(modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text((source?.name ?: uiText("Unavailable calendar", "Kalendern är inte tillgänglig")) + (note?.let { " · $it" } ?: ""), Modifier.padding(start = 8.dp), style = Small.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = shade(color))
    }
}

@Composable private fun CollapseButton(collapse: () -> Unit) = RoundButton(uiText("Collapse event", "Fäll ihop händelsen"), 40, Color.Transparent, onClick = collapse) { Chevron(Quiet, up = true) }

@Composable private fun MoreMenu(deleteLabel: String, busy: Boolean, zone: (() -> Unit)?, remove: () -> Unit, copyEvent: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        RoundButton(uiText("Event options", "Händelsealternativ"), 40, Color.Transparent, onClick = { open = true }) {
            Canvas(Modifier.size(18.dp, 4.dp)) { repeat(3) { drawCircle(Quiet, 2.dp.toPx(), Offset(size.width * (it + .5f) / 3f, size.height / 2)) } }
        }
        DropdownMenu(open, { open = false }) {
            copyEvent?.let { copy -> DropdownMenuItem(text = { Text(uiText("Copy event", "Kopiera händelse"), color = Ink) }, onClick = { open = false; copy() }) }
            zone?.let { DropdownMenuItem(text = { Text(uiText("Time zone", "Tidszon"), color = Ink) }, onClick = { open = false; it() }) }
            DropdownMenuItem(text = { Text(deleteLabel, color = Berry) }, enabled = !busy, onClick = { open = false; remove() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun TitleField(value: String, color: Color, requester: FocusRequester, focusNew: Boolean, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    // On a short page with Undo and a notice, only the title may fit once the
    // keyboard opens. Reveal it once without following later edits or scrolling.
    val reveal = remember { BringIntoViewRequester() }
    var pending by remember { mutableStateOf(focusNew) }
    var active by remember { mutableStateOf(false) }
    if (pending && active) {
        val density = LocalDensity.current
        val bottom = WindowInsets.ime.getBottom(density)
        if (bottom > 0 && bottom == WindowInsets.imeAnimationTarget.getBottom(density)) {
            LaunchedEffect(Unit) {
                withFrameNanos { }
                reveal.bringIntoView()
                pending = false
            }
        }
    }
    val style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, color = Ink)
    BasicTextField(value, change, Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp, end = 6.dp)
        .bringIntoViewRequester(reveal).onFocusChanged { active = it.isFocused }.focusRequester(requester), textStyle = style,
        cursorBrush = SolidColor(shade(color)), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(uiText("Event title", "Händelsens titel"), style = style.copy(color = Quiet.copy(alpha = .6f))); inner() } })
}

/**
 * Start and end as two stops on a short line. Tapping a date opens a small month under it; tapping a time opens
 * hour and minute wheels there, and the end's wheels come with lengths to pick from. Moving the start carries
 * the end along, so the event keeps its length. One picker is open at a time.
 */
@Composable private fun TimeLine(e: EventDraft, color: Color, today: LocalDate, edit: (EventDraft) -> Unit) {
    var picking by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    fun open(which: String) { focus.clearFocus(); picking = if (picking == which) "" else which }
    val start = parseDate(e.startDate); val end = parseDate(e.endDate)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)) {
        Stop(color, filled = true, lineAbove = false, lineBelow = true) {
            DateChip(e.startDate, start, today, uiText("Start date", "Startdatum"), picking == "startDate", color) { open("startDate") }
            if (!e.allDay) TimeChip(e.startTime, uiText("Start time", "Starttid"), picking == "startTime", color, e.reviewRequired) { open("startTime") }
        }
        when (picking) {
            "startDate" -> DatePicker(start ?: today, today, color, lineThrough = true) { edit(e.withStartDate(it)); picking = "" }
            "startTime" -> if (!e.allDay) TimeWheels(readTime(e.startTime), color, lineThrough = true) { t -> edit(e.withStartTime(e.startTime, t.format(timeFormat))) }
        }
        Stop(color, filled = false, lineAbove = true, lineBelow = false, trailing = e.lengthLabel()) {
            DateChip(e.endDate, end, today, uiText("End date", "Slutdatum"), picking == "endDate", color) { open("endDate") }
            if (!e.allDay) TimeChip(e.endTime, uiText("End time", "Sluttid"), picking == "endTime", color, e.reviewRequired) { open("endTime") }
        }
        when (picking) {
            "endDate" -> DatePicker(end ?: start ?: today, today, color, lineThrough = false) { edit(e.copy(endDate = it.format(dateFormat))); picking = "" }
            "endTime" -> if (!e.allDay) TimeWheels(readTime(e.endTime), color, lineThrough = false, length = e.lengthMinutes(), pickLength = { edit(e.withLength(it)) }) { t ->
                edit(e.withEndTime(t.format(timeFormat)))
            }
        }
    }
}

@Composable private fun Stop(color: Color, filled: Boolean, lineAbove: Boolean, lineBelow: Boolean, trailing: String? = null, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth().drawBehind {
        val x = 8.dp.toPx(); val cy = 26.dp.toPx(); val line = color.copy(alpha = .45f); val w = 2.dp.toPx(); val r = 5.dp.toPx()
        if (lineAbove) drawLine(line, Offset(x, 0f), Offset(x, cy), w)
        if (lineBelow) drawLine(line, Offset(x, cy), Offset(x, size.height), w)
        if (filled) drawCircle(color, r, Offset(x, cy)) else { drawCircle(Color.White, r, Offset(x, cy)); drawCircle(color, r - w / 2, Offset(x, cy), style = Stroke(w)) }
    }.padding(start = 26.dp, top = 6.dp, bottom = 6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        content()
        // A weighted FlowRow child reserves its intrinsic minimum before line breaking.
        // Keep the entire length together, right-aligned on the next line when necessary.
        trailing?.let {
            Text(it, Modifier.weight(1f).width(IntrinsicSize.Max).padding(end = 8.dp), softWrap = false, maxLines = 1,
                style = Small, textAlign = TextAlign.End, color = Quiet)
        }
    }
}

@Composable private fun DateChip(raw: String, date: LocalDate?, today: LocalDate, label: String, open: Boolean, color: Color, onClick: () -> Unit) {
    val text = date?.let { friendlyDate(it, today) } ?: raw.ifBlank { uiText("Choose date", "Välj datum") }
    Box(Modifier.clip(ChipShape).background(if (open) tint(color, .35f) else Color.White).clickable(onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = label; stateDescription = text; role = Role.Button }
        .heightIn(min = 40.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(text, style = Body.copy(fontWeight = FontWeight.Medium), color = if (date == null) Berry else Ink)
    }
}

@Composable private fun TimeChip(raw: String, label: String, open: Boolean, color: Color, photoReview: Boolean = false, onClick: () -> Unit) {
    val valid = parseTime(raw) != null
    val incomplete = photoReview && raw.isBlank()
    Box(Modifier.clip(ChipShape).background(if (open) tint(color, .35f) else Color.White).then(if (valid || incomplete) Modifier else Modifier.border(1.5.dp, Berry, ChipShape))
        .clickable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = label; stateDescription = raw.ifBlank { uiText("not set", "inte angivet") }; role = Role.Button }
        .heightIn(min = 40.dp).widthIn(min = 72.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(raw.ifBlank { if (incomplete) label else "--:--" }, style = TextStyle(fontFamily = Round, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = if (valid || incomplete) Ink else Berry))
    }
}

private val presetLengths = listOf(15L to "15 min", 30L to "30 min", 60L to "1 h", 90L to "1 h 30", 120L to "2 h")

/**
 * Hour and minute wheels right under the time being changed: flick or tap a number, and the time saves as the
 * wheel settles after a fling or immediately on a tap. Minutes move in fives, plus the event's own odd minute. The end's wheels
 * come with common lengths, the quickest way to say how long something lasts.
 */
@Composable internal fun TimeWheels(time: LocalTime, color: Color, lineThrough: Boolean, length: Long? = null, pickLength: ((Long) -> Unit)? = null, pick: (LocalTime) -> Unit) {
    val initialMinute = remember { time.minute }
    val minutes = remember(time.minute) { ((0..55 step 5).toList() + initialMinute + time.minute).distinct().sorted() }
    Box(Modifier.fillMaxWidth().drawBehind {
        if (lineThrough) drawLine(color.copy(alpha = .45f), Offset(8.dp.toPx(), 0f), Offset(8.dp.toPx(), size.height), 2.dp.toPx())
    }.padding(start = 26.dp, end = 6.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Wheel((0..23).toList(), time.hour, uiText("Hour", "Timme"), color) { h -> pick(LocalTime.of(h, time.minute)) }
                Text(":", Modifier.padding(horizontal = 2.dp), style = TextStyle(fontFamily = Round, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Ink))
                Wheel(minutes, time.minute, uiText("Minute", "Minut"), color) { m -> pick(LocalTime.of(time.hour, m)) }
            }
            if (pickLength != null) Column(Modifier.padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presetLengths.forEach { (m, label) -> LengthChip(label, length == m, color) { pickLength(m) } }
            }
        }
    }
}

@Composable internal fun LengthChip(label: String, on: Boolean, color: Color, onClick: () -> Unit) {
    Box(Modifier.clip(ChipShape).background(if (on) tint(color, .4f) else Mist).clickable(onClick = onClick).semantics { role = Role.Button; if (on) selected = true }
        .heightIn(min = 32.dp).widthIn(min = 72.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(label, style = Small.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = Ink)
    }
}

/** A tap commits synchronously. Only a drag/fling needs to wait for the wheel to settle. */
@Composable private fun Wheel(values: List<Int>, selected: Int, label: String, color: Color, onChange: (Int) -> Unit) {
    val row = 40.dp
    val state = rememberLazyListState(initialFirstVisibleItemIndex = values.indexOf(selected).coerceAtLeast(0))
    val fling = rememberSnapFlingBehavior(state, SnapPosition.Center)
    val change by rememberUpdatedState(onChange)
    val current by rememberUpdatedState(selected)
    val choices by rememberUpdatedState(values)
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.drop(1).collect { moving ->
            if (!moving) {
                val value = choices[state.centered().coerceIn(choices.indices)]
                if (value != current) change(value)
            }
        }
    }
    LaunchedEffect(selected, values) {
        val index = values.indexOf(selected)
        if (index >= 0 && !state.isScrollInProgress && state.centered() != index) state.scrollToItem(index)
    }
    fun adjust(index: Int): Boolean {
        if (index !in values.indices) return false
        change(values[index])
        state.requestScrollToItem(index)
        return true
    }
    Box(Modifier.width(64.dp).height(row * 5).clearAndSetSemantics {
        contentDescription = label
        stateDescription = selected.toString().padStart(2, '0')
        val index = values.indexOf(selected).coerceAtLeast(0)
        progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..values.lastIndex.toFloat(), (values.size - 2).coerceAtLeast(0))
        setProgress { requested -> adjust(kotlin.math.round(requested).toInt().coerceIn(values.indices)) }
        customActions = listOfNotNull(
            values.getOrNull(index - 1)?.let { CustomAccessibilityAction((if (AppLanguage.swedish) "Föregående ${label.lowercase()}: $it" else "Previous $label: $it")) { adjust(index - 1) } },
            values.getOrNull(index + 1)?.let { CustomAccessibilityAction((if (AppLanguage.swedish) "Nästa ${label.lowercase()}: $it" else "Next $label: $it")) { adjust(index + 1) } })
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(row).background(tint(color, .28f), RoundedCornerShape(12.dp)))
        LazyColumn(Modifier.fillMaxSize(), state = state, flingBehavior = fling, contentPadding = PaddingValues(vertical = row * 2), horizontalAlignment = Alignment.CenterHorizontally) {
            items(values.size) { i ->
                val v = values[i]; val on = v == selected; val text = v.toString().padStart(2, '0')
                Box(Modifier.fillMaxWidth().height(row).clickable { adjust(i) }
                    .semantics { contentDescription = "$label $text"; if (on) this.selected = true }, contentAlignment = Alignment.Center) {
                    Text(text, style = TextStyle(fontFamily = Round, fontSize = if (on) 22.sp else 17.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) Ink else Quiet.copy(alpha = .75f)))
                }
            }
        }
    }
}

private fun LazyListState.centered(): Int {
    val info = layoutInfo; val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - mid) }?.index ?: firstVisibleItemIndex
}

/** The month right under the date being changed: same Monday-first geometry as the calendar above. */
@Composable internal fun DatePicker(selected: LocalDate, today: LocalDate, color: Color, lineThrough: Boolean, pick: (LocalDate) -> Unit) {
    var shown by remember(selected) { mutableStateOf(YearMonth.from(selected)) }
    val mark = if (color.luminance() > .55f) Ink else Color.White
    Box(Modifier.fillMaxWidth().drawBehind {
        if (lineThrough) drawLine(color.copy(alpha = .45f), Offset(8.dp.toPx(), 0f), Offset(8.dp.toPx(), size.height), 2.dp.toPx())
    }.padding(start = 26.dp, end = 6.dp, bottom = 6.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 4.dp, vertical = 6.dp)) {
            MonthTitle(shown, { shown = it }, big = false)
            WeekdayHeader(weekNumbers = false)
            AnimatedContent(shown, Modifier.monthSwipe(shown) { shown = it }, label = "picker", transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it * dir / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it * dir / 3 } + fadeOut()) using SizeTransform(clip = false)
            }) { m ->
                Column {
                    weeksOf(m).forEach { monday ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { i ->
                                val d = monday.plusDays(i.toLong()); val chosen = d == selected
                                Box(Modifier.weight(1f).height(40.dp).clip(CircleShape).clickable { pick(d) }
                                    .semantics { contentDescription = d.format(longDate); if (chosen) this.selected = true }, contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(34.dp).background(if (chosen) color else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                                        Text(d.dayOfMonth.toString(), style = TextStyle(fontFamily = Round, fontSize = 15.sp,
                                            fontWeight = if (chosen || d == today) FontWeight.SemiBold else FontWeight.Medium,
                                            color = when { chosen -> mark; d == today -> SkyDeep; YearMonth.from(d) != m -> Ink.copy(alpha = .3f); else -> Ink }))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Chips(e: EventDraft, color: Color, offerLocation: Boolean, offerNotes: Boolean, allDay: (Boolean) -> Unit, location: () -> Unit, notes: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(start = 26.dp, top = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.clip(ChipShape).background(if (e.allDay) tint(color, .4f) else Color.White).toggleable(e.allDay, role = Role.Checkbox, onValueChange = allDay)
            .heightIn(min = 36.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (e.allDay) Canvas(Modifier.padding(end = 6.dp).size(12.dp)) {
                val p = Path().apply { moveTo(size.width * .1f, size.height * .55f); lineTo(size.width * .4f, size.height * .82f); lineTo(size.width * .92f, size.height * .2f) }
                drawPath(p, shade(color), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Text(uiText("All day", "Hela dagen"), style = Small.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = Ink)
        }
        if (offerLocation) AddChip(uiText("+ Location", "+ Plats"), onClick = location)
        if (offerNotes) AddChip(uiText("+ Notes", "+ Anteckningar"), onClick = notes)
    }
}

@Composable internal fun AddChip(label: String, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.clip(ChipShape).background(Color.White).clickable(onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        leading?.invoke()
        Text(label, style = Small.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = Ink)
    }
}

@Composable private fun SoftField(value: String, placeholder: String, color: Color, singleLine: Boolean, focusOnStart: Boolean, change: (String) -> Unit) {
    val requester = remember { FocusRequester() }; val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { if (focusOnStart) requester.requestFocus() }
    BasicTextField(value, change, Modifier.fillMaxWidth().padding(start = 26.dp, end = 6.dp, top = 6.dp).clip(ChipShape).background(Color.White).heightIn(min = 44.dp).focusRequester(requester),
        textStyle = Body.copy(color = Ink), singleLine = singleLine, minLines = if (singleLine) 1 else 2, cursorBrush = SolidColor(shade(color)),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (singleLine) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { inner -> Box(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) { if (value.isEmpty()) Text(placeholder, style = Body, color = Quiet.copy(alpha = .7f)); inner() } })
}
