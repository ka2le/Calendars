package dev.kalle.calendars

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import kotlin.coroutines.CoroutineContext

class ProviderWriteChecks {
    private val january = YearMonth.of(2026, 1)
    private val june = YearMonth.of(2026, 6)
    private val through = june.atEndOfMonth().plusMonths(3)
    private val sent = EventDraft(source = "42", title = "Submitted", startDate = "12.01.2026")

    private class Disk : BookFile {
        var data: String? = null
        var full = false
        var dropWrite = false
        override fun read() = data
        override fun write(data: String) {
            if (full) throw IOException("disk full")
            if (!dropWrite) this.data = data
        }
    }

    private class Provider : CalendarProvider {
        val journal = mutableMapOf<String, String>()
        var inserted = 0
        var checks = 0
        var available = true
        var row: EventDraft? = null
        var lastRead: Pair<YearMonth, LocalDate?>? = null
        override fun canRead() = available
        override fun canWrite() = available
        override fun attempts() = journal.toMap()
        override fun record(id: String, data: String?): Boolean {
            if (data == null) journal.remove(id) else journal[id] = data
            return true
        }
        override fun read(month: YearMonth, through: LocalDate?): Pair<List<Source>, List<EventDraft>> {
            lastRead = month to through
            return listOf(Source("42", "Calendar", "Fixture", 0, true)) to listOfNotNull(row)
        }
        override fun write(e: EventDraft, delete: Boolean, beforeWrite: () -> Unit): EventDraft {
            check(available)
            beforeWrite()
            check(journal.containsKey(e.id))
            if (e.providerId == null) inserted++
            row = if (delete) null else e.copy(id = "device-7-100", providerId = 7, instanceBegin = 100)
            return row ?: e
        }
        override fun checkOutcome(p: DeviceCalendars.WriteProblem): EventDraft? {
            checks++
            check(available)
            return if (p.delete && row == null) p.event else row?.takeIf { it.title == p.event.title }
        }
    }

    // Let a newer read finish ahead of an earlier write or check without timers or threads.
    private class Queue : CoroutineDispatcher() {
        val tasks = mutableListOf<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.add(block) }
        fun next() = tasks.removeAt(0).run()
        fun newest() = tasks.removeAt(tasks.lastIndex).run()
    }

    private val file = Disk()
    private val provider = Provider()
    private var store = Store(file)
    private fun open(io: CoroutineDispatcher = Dispatchers.Unconfined) =
        DeviceCalendars(provider, store, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), io)
            .apply { refresh(january) }

    @Test fun failedReceiptSurvivesRestartAndNeverInsertsTwice() {
        val queue = Queue()
        val device = open(queue)
        queue.next()
        store.edit(sent)
        device.write(sent) { fail("Local receipt was not saved") }
        val newer = sent.copy(notes = "Typed while adding")
        store.edit(newer)
        file.full = true
        queue.next()
        assertTrue(device.writeProblems.getValue(sent.id).uncertain)
        device.discardDraft(sent.id)
        assertEquals(newer, store.book.drafts.single())
        device.refresh()
        queue.next()
        assertEquals(newer, device.agendaEvents().single())
        device.close()

        store = Store(file)
        val restored = open()
        assertEquals(newer, store.book.drafts.single())
        restored.write(newer) { fail("Uncertain insertion resubmitted") }
        restored.reconcile(sent.id) { fail("Storage still full") }
        assertTrue(provider.journal.containsKey(sent.id))
        assertEquals(1, provider.checks)
        file.full = false
        provider.available = false
        restored.reconcile(sent.id) {}
        assertTrue(provider.journal.isEmpty())
        assertTrue(restored.writeProblems.isEmpty())
        assertEquals(1, provider.checks)
        val pending = Store(file).book.drafts.single()
        assertEquals(newer.copy(providerId = 7, instanceBegin = 100), pending)
        provider.available = true
        restored.refresh()
        restored.write(pending) {}
        assertEquals(1, provider.inserted)
        assertEquals(newer.notes, provider.row?.notes)
        assertTrue(Store(file).book.drafts.isEmpty())
    }

    @Test fun silentlyLostReceiptStaysBlockedUntilLocalRetry() {
        val device = open()
        store.edit(sent)
        file.dropWrite = true
        device.write(sent) { fail("Unverified write") }
        assertNotNull(device.writeProblems.getValue(sent.id).receipt)
        assertEquals(sent, store.book.drafts.single())
        device.write(sent) { fail("Duplicate Add") }
        file.dropWrite = false
        device.reconcile(sent.id) {}
        assertEquals(1, provider.inserted)
        assertEquals(0, provider.checks)
        assertTrue(Store(file).book.drafts.isEmpty())
        assertTrue(provider.journal.isEmpty())
    }

    @Test fun discardAndDeleteRemoveOnlyTheirOwnDeniedSnapshotsAndUndoRestoresTheDraft() {
        val original = sent.copy(id = "original", providerId = 7, title = "Original")
        provider.row = original
        val device = open()
        val edit = original.copy(title = "Unsent")
        listOf(edit, sent).forEach {
            store.edit(it)
            device.permissionProblem(it)
        }
        device.refresh()
        assertEquals(setOf(edit, sent), device.agendaEvents().toSet())
        device.discardDraft(edit.id)
        device.refresh()
        assertEquals(setOf(original, sent), device.agendaEvents().toSet())
        assertEquals(setOf(sent.id), device.writeProblems.keys)
        device.discardDraft(sent.id)
        device.refresh()
        assertEquals(original, device.agendaEvents().single())
        store.edit(sent) // snackbar Undo
        device.refresh()
        assertEquals(setOf(original, sent), device.agendaEvents().toSet())
        assertTrue(device.writeProblems.isEmpty())
        assertEquals(0, provider.inserted)
    }

    @Test fun delayedWriteAndOutcomeCheckKeepLatestMonthAndUpcomingEndTogether() {
        val queue = Queue()
        val device = open(queue)
        queue.next()
        store.edit(sent)
        device.write(sent) {}
        device.refresh(june, through)
        queue.newest()
        queue.next()
        queue.next()
        assertEquals(june to through, provider.lastRead)
        assertTrue(device.covers(june.atDay(1), through))
        val journal = org.json.JSONObject().put("event", Codec.event(sent)).put("delete", false)
        provider.record(sent.id, journal.toString())
        device.close()

        val restored = open(queue)
        queue.next()
        restored.refresh(january, through)
        queue.next()
        restored.reconcile(sent.id) {}
        restored.refresh(june, null)
        queue.newest()
        queue.next()
        queue.next()
        assertEquals(june to null, provider.lastRead)
        assertTrue(restored.covers(june.atDay(1)))
        assertFalse(restored.covers(through))
        assertTrue(provider.journal.isEmpty())
    }
}
