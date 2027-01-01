package dev.kalle.calendars

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AgendaInteractionChecks {
    private val day = LocalDate.of(2026, 12, 23)
    private val event = EventDraft(id = "clinic", title = "South clinic", startDate = day.format(dateFormat))
    private val range = Days(day.minusDays(2), day.plusDays(39))

    @After fun resetLanguage() = AppLanguage.restore(null)

    @Test fun onlyAnUntouchedNewLocalEventCanBeAbandoned() {
        val session = NewLocalEvent()
        val fresh = newEvent("local", day, day.atTime(8, 15))
        val book = Book(local = listOf(event, fresh))
        assertNull(session.untouched(fresh.id, book)) // existing blank on reopening
        session.started(fresh)
        session.editorChanged(fresh.id)
        assertEquals(fresh, session.untouched(fresh.id, book))
        assertNull(session.untouched(event.id, book))
        assertNull(session.untouched(fresh.id, Book()))
        assertNull(session.untouched(fresh.id, Book(local = listOf(fresh.copy(startTime = "10:00")))))
        session.keep() // even after an edit is undone
        assertNull(session.untouched(fresh.id, book))
        session.started(fresh)
        session.editorChanged("")
        session.editorChanged(fresh.id)
        assertNull(session.untouched(fresh.id, book))
        for (ineligible in listOf(fresh.copy(source = "42"), fresh.copy(reviewRequired = true), fresh.copy(providerId = 42))) {
            session.started(ineligible)
            assertNull(session.untouched(fresh.id, Book(local = listOf(ineligible))))
        }
    }

    @Test fun removalUsesOnlyTheDistinctionNeededByTheDisplayedRows() {
        val otherDay = event.copy(id = "next", startDate = "30.12.2026", endDate = "30.12.2026")
        val otherTime = event.copy(id = "other", startTime = "09:30")
        fun message(vararg peers: EventDraft) = removalMessage(event,
            (listOf(event) + peers).map { AgendaLine.Event(it, day) })
        assertEquals("South clinic removed", message(otherTime.copy(title = "North clinic")))
        assertEquals("23 Dec · South clinic removed", message(otherDay))
        assertEquals("23 Dec · South clinic removed", message(event.copy(id = "same")))
        assertEquals("23 Dec 09:00 · South clinic removed", message(otherDay, otherTime))
        assertEquals("23 Dec 09:00 · South clinic removed", message(otherTime.copy(allDay = true)))
        assertEquals("23 Dec 2026 · South clinic removed", message(otherDay.copy(startDate = "23.12.2027")))
        AppLanguage.restore("sv")
        assertTrue(message(otherDay, otherTime).endsWith("09:00 · South clinic har tagits bort"))
        assertTrue(message(otherDay).startsWith("23 dec"))
    }

    @Test fun onlyTheOriginalUntouchedSlotOffersKeepAndCancelsAsADraft() {
        val fresh = newEvent("local", day, day.atTime(8, 15))
        val session = NewLocalEvent()
        fun untouched(current: EventDraft) = session.untouched(current.id, Book(local = listOf(current))) != null
        fun label(current: EventDraft) = localCloseLabel(untouched(current))
        fun removal(current: EventDraft) = removalMessage(current, emptyList(), untouched(current))

        session.started(fresh)
        assertEquals("Keep slot", label(fresh))
        assertEquals("Event draft removed", removal(fresh))
        session.editorChanged("") // Kept and reopened, or restored with Undo after cancellation.
        session.editorChanged(fresh.id)
        assertEquals("Done", label(fresh))
        assertEquals("Untitled event removed", removal(fresh))

        for (edited in listOf(fresh.copy(title = "Tour"), fresh.withStartTime(fresh.startTime, "10:00"))) {
            session.started(fresh)
            session.keep() // The first edit disarms cleanup, even if later erased or undone.
            assertEquals("Done", label(edited))
            assertEquals("Done", label(fresh))
            assertEquals("Untitled event removed", removal(fresh))
        }
        AppLanguage.restore("sv")
        session.started(fresh)
        assertEquals("Behåll tid", label(fresh))
        assertEquals("Händelseutkast har tagits bort", removal(fresh))
        session.keep()
        assertEquals("Klar", label(fresh))
        assertEquals("Namnlös händelse har tagits bort", removal(fresh))
    }

    @Test fun unnamedSlotsRetainDuplicateQualifiersAndUnsentDraftsKeepTheirName() {
        val slot = event.copy(title = "")
        val later = slot.copy(id = "later", title = " ", startTime = "10:00", endTime = "11:00")
        val rows = listOf(slot, later).map { AgendaLine.Event(it, day) }
        assertEquals("23 Dec 09:00 · Untitled event removed", removalMessage(slot, rows))
        assertEquals("23 Dec 10:00 · Untitled event removed", removalMessage(later, rows))
        assertEquals("23 Dec 09:00 · Event draft removed", removalMessage(slot, rows, untouchedLocal = true))
        assertEquals("Event draft removed", removalMessage(slot.copy(source = "42"), emptyList()))
        assertEquals("Event draft removed", removalMessage(slot.copy(reviewRequired = true), emptyList()))
    }

    @Test fun changingSearchPreservesTheEditorButDoesNotCountIt() {
        val rota = event.copy(id = "rota", title = "Rota")
        val source = listOf(event, rota)
        val none = searchLines(source, "zebra", range, event.id)
        assertEquals(listOf(AgendaLine.OutsideResults, AgendaLine.Event(event, day)), none)
        assertTrue(searchLines(source, "zebra", range, "").isEmpty())

        val results = searchLines(source, "rot", range, event.id)
        assertEquals(listOf(AgendaLine.Date(day), AgendaLine.Event(rota, day),
            AgendaLine.OutsideResults, AgendaLine.Event(event, day)), results)
        val match = searchLines(source, "clinic", range, event.id)
        assertEquals(listOf(AgendaLine.Date(day), AgendaLine.Event(event, day)), match)
        val renamed = event.copy(title = "Riverside")
        assertEquals(AgendaLine.OutsideResults, searchLines(listOf(renamed), "clinic", range, event.id).first())
        assertEquals(AgendaLine.OutsideResults, searchLines(source, "clinic", range, event.id) { false }.first())
    }

    @Test fun pagingKeepsExactDatesAndIncludesOvernightsInBothWindows() {
        for (window in listOf(range, Days(day, day.plusMonths(3)))) {
            val later = window.page(1)
            assertEquals(window.last.plusDays(1), later.first)
            assertEquals(window.first.minusDays(1), window.page(-1).last)
            assertEquals(window, later.page(-1))
            val train = event.copy(startDate = window.last.format(dateFormat), endDate = later.first.format(dateFormat),
                startTime = "23:30", endTime = "01:30")
            for (page in listOf(window, later)) {
                assertEquals(1, searchLines(listOf(train), "clinic", page, "").filterIsInstance<AgendaLine.Event>().size)
            }
            val outside = searchLines(listOf(event), "clinic", later, event.id)
            assertEquals(AgendaLine.Event(event, day), outside.last())
            assertTrue(searchLines(listOf(event), "clinic", later, "").isEmpty())
        }
    }

    @Test fun nearMissBySmallMiddleLaneRevealsAllThreeNamesAtEitherWidth() {
        val visits = listOf(
            WeekAppointment(event.copy(id = "north"), 2, 540, 600, 0, 3),
            WeekAppointment(event, 2, 555, 570, 1, 3),
            WeekAppointment(event.copy(id = "west"), 2, 555, 600, 2, 3),
            WeekAppointment(event.copy(id = "bus"), 2, 600, 615),
            WeekAppointment(event.copy(id = "quiet"), 3, 555, 570)
        )
        val axis = WeekTimeAxis(visits, 296f, setOf(0, 23))
        for (width in listOf(36.5f, 42.25f)) {
            val x = width / 2
            assertEquals(setOf("north", "clinic", "west"), crowdedHour(visits, axis, 2, width, x, axis.y(570) + 2f))
            assertTrue(crowdedHour(visits, axis, 2, width, x, axis.y(750)).isEmpty())
            assertTrue(crowdedHour(visits, axis, 3, width, x, axis.y(570) + 2f).isEmpty())
            assertTrue(crowdedHour(visits, axis, 2, width, x, -1f).isEmpty())
        }
    }

    @Test fun boundedFocusTargetsShareGapsWithoutCoveringOtherAppointments() {
        val blocks = listOf(
            WeekAppointment(event, 2, 780, 825),
            WeekAppointment(event, 2, 840, 900),
            WeekAppointment(event, 2, 900, 960),
            WeekAppointment(event, 4, 780, 825)
        )
        val axis = WeekTimeAxis(blocks, 296f, setOf(0, 23))
        val targets = axis.targetHeights(blocks)
        val unit = blocks[1]
        assertEquals(axis.y(unit.end) - axis.y(unit.start), targets[1], 0.001f)
        val lunchCenter = (axis.y(780) + axis.y(825)) / 2f
        assertTrue(lunchCenter + targets.first() / 2 < axis.y(unit.start))
        assertTrue(targets.last() >= 48f)
    }

    @Test fun acknowledgementsAreScopedToAccessAndImplicitLocalDestination() {
        val local = newEventDestination(Book(), listOf(localSource))
        val denied = local.fallbackKey(listOf(localSource), false, false)
        assertNotNull(denied)
        repeat(3) { assertEquals(denied, local.fallbackKey(listOf(localSource), false, false)) }
        val allowed = local.fallbackKey(listOf(localSource), true, true)
        assertNotEquals(denied, allowed)
        assertNotEquals(allowed, local.fallbackKey(listOf(localSource), true, false))
        val google = Source("42", "Calendar", "test", 0, true, "com.google")
        assertNull(newEventDestination(Book(), listOf(google)).fallbackKey(listOf(google), true, true))
        assertNull(newEventDestination(Book(destination = "missing"), emptyList()).fallbackKey(emptyList(), false, false))
        assertNull(newEventDestination(Book(destinationExplicit = true), listOf(localSource)).fallbackKey(listOf(localSource), false, false))
        assertNotEquals(allowed, local.fallbackKey(listOf(google.copy(writable = false)), true, true))
        AppLanguage.restore("sv")
        assertTrue(retainedMessage(local.notice!!).contains("Bara på den här enheten"))
    }

    @Test fun writeResultDistinguishesConfirmedReceiptFromANewerDraft() {
        val saved = event.copy(source = "42", providerId = 12)
        val sent = Book(drafts = listOf(event))
        val receipt = sent.acceptWritten(event, saved)
        val editing = sent.copy(drafts = listOf(event.copy(notes = "New"))).acceptWritten(event, saved)
        assertEquals("Saved to Depot on this device.", calendarWriteMessage("Depot", false, receipt.drafts.isNotEmpty()))
        assertTrue(calendarWriteMessage("Depot", false, editing.drafts.isNotEmpty()).endsWith("Newer edits are unsent."))
        AppLanguage.restore("sv")
        assertEquals("Sparad i Depot på den här enheten.", calendarWriteMessage("Depot", false, false))
    }

    @Test fun onlyAConfirmedMovedExceptionShowsItsOldSlot() {
        val zone = ZoneId.of("Europe/Stockholm")
        fun instant(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val moved = event.copy(recurring = true, originalId = 1, providerId = 2,
            instanceBegin = instant(day, 14), originalBegin = instant(day, 10))
        assertEquals("Moved from 10:00", moved.movedFrom(day, zone))
        assertNull(moved.copy(originalId = null).movedFrom(day, zone))
        assertNull(moved.copy(originalBegin = null).movedFrom(day, zone))
        assertNull(moved.copy(originalBegin = moved.instanceBegin).movedFrom(day, zone))
        assertNull(moved.copy(recurring = false).movedFrom(day, zone))
        assertEquals("Moved from Tue 22 Dec 10:00", moved.copy(originalBegin = instant(day.minusDays(1), 10)).movedFrom(day, zone))
        AppLanguage.restore("sv")
        assertEquals("Flyttad från 10:00", moved.movedFrom(day, zone))
    }
}
