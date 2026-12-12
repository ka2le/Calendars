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

/** Session-only event history. Consecutive changes to the same field group for 900 ms. */
class EditHistory {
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
