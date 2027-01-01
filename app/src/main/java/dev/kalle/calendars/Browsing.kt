package dev.kalle.calendars
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

// Older installations have a selection but no record of when it was made.
internal fun changedDay(lastOpened: String?, today: LocalDate) =
    lastOpened != null && lastOpened != today.toString()

internal data class CalendarFocus(val day: String, val month: String, val expanded: String) {
    fun onOpen(lastOpened: String?, today: LocalDate) =
        if (changedDay(lastOpened, today)) CalendarFocus(today.toString(), YearMonth.from(today).toString(), "")
        else this
}

// Give Android's saved state a date-specific key so yesterday's task cannot restore over today's focus.
@Composable
internal fun <T : Any> rememberForDay(today: LocalDate, initial: T) =
    key(today) { rememberSaveable { mutableStateOf(initial) } }

internal data class EditorPosition(val key: String, val index: Int)

/** Undo only the scroll made by the inline editor's bringIntoView. The list's own
 * index and offset exclude pinned date headers and also work midway down a row. */
internal class AgendaInspection(private val list: LazyListState) {
    private data class Position(val index: Int, val offset: Int)
    private fun position() = Position(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)

    private var editor: String? = null
    private var before: Position? = null
    private var after: Position? = null
    private var viewport: IntSize? = null

    fun resized(size: IntSize) {
        // The layout callback can run again for the same size during expansion.
        if (viewport != size) cancel()
        viewport = size
    }

    fun begin(id: String) {
        cancel()
        if (!list.isScrollInProgress) {
            editor = id
            before = position()
        }
    }

    fun revealed(id: String) {
        if (editor == id) after = position().takeUnless { it == before }
    }

    fun restore(id: String) {
        val original = before
        if (editor == id && original != null && !list.isScrollInProgress && after == position()) {
            list.requestScrollToItem(original.index, original.offset)
        }
        cancel()
    }

    fun cancel() {
        editor = null
        before = null
        after = null
    }

    // bringIntoView also reports UserInput to nested scroll. Only a real drag
    // starts a drag interaction, even when it interrupts the reveal.
    suspend fun watchDrags() {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start) cancel() }
    }
}

@Composable
internal fun Modifier.trackInspection(inspection: AgendaInspection?): Modifier {
    if (inspection == null) return this
    LaunchedEffect(inspection) { inspection.watchDrags() }
    return onSizeChanged(inspection::resized)
}

/** The photo read panel takes a list slot even when empty. Recompute the position from
 * the current rows, since the provider may only have supplied a placeholder page so far. */
internal fun editorPosition(id: String, headers: Int, reviews: List<EventDraft>, lines: List<AgendaLine>): EditorPosition? {
    val review = reviews.indexOfFirst { it.id == id }
    if (review >= 0) return EditorPosition("photo-$id", headers + 1 + review)
    val line = lines.indexOfFirst { it is AgendaLine.Event && it.key == id }
    if (line < 0) return null
    return EditorPosition(id, headers + 1 + reviews.size + line)
}

/** Anchor a restored editor on the next measure of the populated list. A one-pixel sliver at
 * the lower edge can fall entirely inside content padding and never compose the editor. */
internal suspend fun LazyListState.restoreOpenEditor(row: EditorPosition) {
    val previous = layoutInfo
    requestScrollToItem(row.index)
    val page = snapshotFlow { layoutInfo }.first { info ->
        info !== previous && info.visibleItemsInfo.any { it.index == row.index && it.key == row.key && it.size > 0 }
    }
    // Upcoming and Search can have a pinned date covering the top of the editor.
    val date = page.visibleItemsInfo.lastOrNull { it.contentType == "date" && it.index < row.index } ?: return
    val inset = date.offset + date.size + page.mainAxisItemSpacing
    val top = page.visibleItemsInfo.first { it.index == row.index }.offset
    if (top < inset && inset < page.viewportEndOffset) scrollToItem(row.index, -inset)
}

@Composable fun savedList(key: String, today: LocalDate, legacyKey: String? = null, leadingItems: Int = 0,
                          waitingForRows: Boolean = false): LazyListState {
    val prefs = LocalContext.current.getSharedPreferences("scroll", 0)
    val initial = remember(key, today) {
        if (changedDay(prefs.getString("$key-date", null), today)) return@remember 0 to 0
        val oldIndex = legacyKey?.let { prefs.getInt("$it-index", 0) } ?: 0
        val oldOffset = legacyKey?.let { prefs.getInt("$it-offset", 0) } ?: 0
        val migratedIndex = if (oldIndex > 0 || oldOffset > 0) oldIndex + leadingItems else 0
        prefs.getInt("$key-index", migratedIndex) to prefs.getInt("$key-offset", oldOffset)
    }
    val state = remember(key, today) { LazyListState(initial.first, initial.second) }
    val waiting by rememberUpdatedState(waitingForRows)
    LaunchedEffect(state) {
        // On recreation, a short placeholder list can clamp a scrolled provider agenda to the
        // top. Restore once after its read, unless the user already started navigating.
        if (waiting && initial.first > 0) {
            val interrupted = snapshotFlow { state.isScrollInProgress to waiting }
                .first { (moving, pending) -> moving || !pending }.first
            if (!interrupted) state.scrollToItem(initial.first, initial.second)
        }
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }.collect {
            prefs.edit().putString("$key-date", today.toString())
                .putInt("$key-index", it.first).putInt("$key-offset", it.second).apply()
        }
    }
    return state
}
