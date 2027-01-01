package dev.kalle.calendars

/** Receipt handling compares the submitted snapshot, never a captured Book. */
fun Book.acceptWritten(submitted: EventDraft, saved: EventDraft, deleted: Boolean = false): Book {
    val current = drafts.firstOrNull { it.id == submitted.id }
    val remaining = drafts.filterNot { it.id == submitted.id }
    val newer = current?.takeIf { it != submitted }?.copy(source = saved.source,
        providerId = saved.providerId, instanceBegin = saved.instanceBegin)
    return copy(drafts = remaining + if (!deleted && newer != null) listOf(newer) else emptyList())
}

fun EventDraft.localCopy(): EventDraft {
    require(source == "local" && providerId == null && !recurring)
    return copy(id = uid(), instanceBegin = null)
}
fun EventDraft.matches(query: String) = listOf(title, location, notes).any { it.contains(query.trim(), ignoreCase = true) }

/** Only the original + Event session can abandon its untouched local placeholder.
 * A later Undo edit, reopening the event, or reloading the book never re-arms it. */
internal class NewLocalEvent {
    private var original: EventDraft? = null

    fun started(event: EventDraft) {
        original = event.takeIf { it.source == "local" && it.providerId == null && !it.reviewRequired }
    }

    fun keep() { original = null }

    fun editorChanged(id: String) {
        if (original?.id != id) keep()
    }

    fun untouched(id: String, book: Book): EventDraft? =
        original?.takeIf { it.id == id && it in book.local }
}

internal fun localCloseLabel(untouchedLocal: Boolean): String =
    if (untouchedLocal) uiText("Keep slot", "Behåll tid") else uiText("Done", "Klar")

internal fun removalMessage(event: EventDraft, peers: List<AgendaLine>, untouchedLocal: Boolean = false): String {
    val name = event.title.ifBlank {
        if (untouchedLocal || event.source != "local" || event.reviewRequired) uiText("Event draft", "Händelseutkast")
        else uiText("Untitled event", "Namnlös händelse")
    }
    val collisions = peers.filterIsInstance<AgendaLine.Event>().map { it.event }.filter {
        it.id != event.id && it.title.trim().equals(event.title.trim(), ignoreCase = true)
    }
    val message = uiText("$name removed", "$name har tagits bort")
    if (collisions.isEmpty()) return message

    val date = parseDate(event.startDate)?.let { day ->
        val otherYear = collisions.any { parseDate(it.startDate)?.year != day.year }
        day.format(java.time.format.DateTimeFormatter.ofPattern(if (otherYear) "d MMM yyyy" else "d MMM", AppLanguage.locale))
    } ?: event.startDate
    val needsTime = collisions.any { it.startDate == event.startDate &&
        (it.allDay != event.allDay || !event.allDay && it.startTime != event.startTime) }
    val time = if (event.allDay) uiText("All day", "Hela dagen") else event.startTime
    return if (needsTime) "$date $time · $message" else "$date · $message"
}

/** Android confirmed a device write. It cannot certify account sync. */
internal fun calendarWriteMessage(calendar: String?, deleted: Boolean, newerDraft: Boolean): String {
    val name = calendar?.takeIf { it.isNotBlank() } ?: uiText("calendar", "kalendern")
    val result = if (deleted) uiText("Deleted from $name on this device.", "Borttagen från $name på den här enheten.")
        else uiText("Saved to $name on this device.", "Sparad i $name på den här enheten.")
    return if (newerDraft) result + uiText(" Newer edits are unsent.", " Senare ändringar är oskickade.") else result
}

/** Session-only event history. Consecutive changes to the same field group for 900 ms. */
class EditHistory : androidx.lifecycle.ViewModel() {
    private data class Step(val before: EventDraft, val fields: Set<String>, var at: Long)
    private val steps = mutableMapOf<String, MutableList<Step>>()
    fun record(before: EventDraft, after: EventDraft, now: Long) {
        if (before == after || before.source != "local" || after.source != "local" || before.providerId != null) return
        val fields = buildSet {
            if (before.title != after.title) add("title")
            if (before.location != after.location) add("location")
            if (before.notes != after.notes) add("notes")
            if (before.zone != after.zone) add("zone")
            if (before.allDay != after.allDay) add("allDay")
            if (before.startDate != after.startDate || before.startTime != after.startTime) add("start")
            else if (before.endDate != after.endDate || before.endTime != after.endTime) add("end")
        }
        val history = steps.getOrPut(before.id) { mutableListOf() }
        val last = history.lastOrNull()
        if (last != null && last.before.reviewRequired == before.reviewRequired && last.fields == fields && now - last.at in 0..900) last.at = now
        else { history += Step(before, fields, now); if (history.size > 50) history.removeAt(0) }
    }
    fun canUndo(id: String) = steps[id]?.isNotEmpty() == true
    fun undo(current: EventDraft): EventDraft? {
        val before = steps[current.id]?.removeLastOrNull()?.before ?: return null
        return current.copy(title = before.title, location = before.location, notes = before.notes,
            zone = before.zone, allDay = before.allDay, startDate = before.startDate,
            startTime = before.startTime, endDate = before.endDate, endTime = before.endTime)
    }
}
