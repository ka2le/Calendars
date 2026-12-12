package dev.kalle.calendars
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
class EditStateChecks {
 @Test fun receiptKeepsNewerEditsAndBindsNewIdentity() {
  val sent=EventDraft(source="42",title="Submitted")
  val newer=sent.copy(title="Newer",startTime="09:17")
  val saved=sent.copy(id="device-7-100",providerId=7,instanceBegin=100)
  val book=Book(drafts=listOf(newer)).acceptWritten(sent,saved)
  assertEquals("Newer",book.drafts.single().title);assertEquals("09:17",book.drafts.single().startTime)
  assertEquals(7L,book.drafts.single().providerId);assertEquals(newer.id,book.drafts.single().id)
  assertTrue(Book(drafts=listOf(sent)).acceptWritten(sent,saved).drafts.isEmpty())
  assertTrue(Book().acceptWritten(sent,saved).drafts.isEmpty())
 }
 @Test fun unrelatedDraftIsUntouchedByCompletion() {
  val sent=EventDraft(source="42",title="First");val other=EventDraft(source="43",title="Second")
  assertEquals(listOf(other),Book(drafts=listOf(sent,other)).acceptWritten(sent,sent.copy(providerId=1)).drafts)
 }
 @Test fun historyGroupsTypingAndKeepsWholeTimeShift() {
  val e=EventDraft(title="Before",startDate="03.12.2026",endDate="03.12.2026")
  val h=EditHistory();val one=e.copy(title="A");val two=one.copy(title="AB")
  h.record(e,one,100);h.record(one,two,200)
  val moved=two.withStartTime(two.startTime,"23:17");h.record(two,moved,300)
  assertEquals(two,h.undo(moved));assertEquals(e,h.undo(two));assertFalse(h.canUndo(e.id))
  val other=EventDraft(title="Other");h.record(other,other.copy(notes="Note"),500)
  assertFalse(h.canUndo(e.id));assertTrue(h.canUndo(other.id))
  h.record(e.copy(source="42"),e.copy(source="42",title="Provider"),600);assertFalse(h.canUndo(e.id))
 }
 @Test fun photoEditsUndoAcrossAcceptance() {
  val draft = EventDraft(title="Scan", reviewRequired=true, photo="receipt.jpg", photoWarnings="Check time")
  val moved = draft.withStartTime(draft.startTime, "23:17")
  val corrected = moved.copy(title="Appointment")
  val accepted = corrected.copy(reviewRequired=false, photo=null, photoWarnings="")
  val renamed = accepted.copy(title="Visit")
  val history = EditHistory()
  history.record(draft, moved, 100)
  history.record(moved, corrected, 200)
  history.record(accepted, renamed, 300)
  assertEquals(accepted, history.undo(renamed))
  val titleRestored = history.undo(accepted)!!
  assertEquals(accepted.copy(title=draft.title), titleRestored)
  assertEquals(draft.copy(reviewRequired=false, photo=null, photoWarnings=""), history.undo(titleRestored))
 }
 @Test fun localCopiesAreIndependentAndRetainOddMinutesAndSpan() {
  val original=EventDraft(title="Trip",startDate="03.12.2026",endDate="05.12.2026",startTime="09:17",endTime="10:23",zone="Europe/Budapest",location="Hall",notes="Bring pass")
  val copy=original.localCopy();assertNotEquals(original.id,copy.id);assertEquals(original,copy.copy(id=original.id))
  assertNotEquals(original.title,copy.copy(title="Changed").title);assertNull(copy.providerId)
  assertThrows(IllegalArgumentException::class.java){original.copy(source="42").localCopy()}
  assertThrows(IllegalArgumentException::class.java){original.copy(recurring=true).localCopy()}
 }
 @Test fun searchUsesAllThreeFieldsCaseInsensitively() {
  val e=EventDraft(title="Museum",location="East entrance",notes="Bring PASS")
  assertTrue(e.matches("museum"));assertTrue(e.matches(" EAST "));assertTrue(e.matches("pass"));assertFalse(e.matches("Dinner"))
 }
}
