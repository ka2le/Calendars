package dev.kalle.calendars

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PhotoEventChecks {
    private fun read(raw: String)=PhotoEventJson.parse(raw,"google-id","Europe/Stockholm","letter.jpg")
    @Test fun fencedLetterProducesReviewWithOneHourDefault() {
        val e=read("Here is the JSON response:\n```json\n" +
            "{\"title\":\"Ultraljudsundersökning av ryggen\",\"start_date\":\"2026-12-17\",\"start_time\":\"13:20\",\"end_time\":null,\"location\":\"Akademiska sjukhuset, ingång 70\"}\n```")
        assertEquals("17.12.2026",e.startDate);assertEquals("13:20",e.startTime)
        assertEquals("14:20",e.endTime);assertEquals(e.startDate,e.endDate)
        assertEquals("google-id",e.source);assertTrue(e.reviewRequired)
        assertEquals("letter.jpg",e.photo);assertNull(e.problem())
        assertFalse(e.photoWarnings.contains("Choose one before saving"))
    }
    @Test fun dateWithoutTimesDefaultsToNoonForOneHour() {
        val e=read("{\"title\":\"Visit\",\"start_date\":\"2026-12-17\",\"start_time\":null,\"end_time\":null}")
        assertEquals("12:00",e.startTime);assertEquals("13:00",e.endTime)
        assertEquals("17.12.2026",e.endDate);assertNull(e.problem())
        assertTrue(e.reviewRequired)
    }
    @Test fun defaultDurationCrossesMidnightAndYearBoundary() {
        for (endDate in listOf("",",\"end_date\":\"2026-12-31\"")) {
            val e=read("{\"title\":\"Visit\",\"start_date\":\"2026-12-31\",\"start_time\":\"23:30\"$endDate}")
            assertEquals("00:30",e.endTime);assertEquals("01.01.2027",e.endDate)
            assertEquals(60L,e.lengthMinutes());assertNull(e.problem())
        }
    }
    @Test fun missingDateDoesNotInventNoonOrADate() {
        val e=read("{\"title\":\"Visit\"}")
        assertEquals("",e.startDate);assertEquals("",e.startTime);assertEquals("",e.endTime)
        val timed=read("{\"title\":\"Visit\",\"start_time\":\"13:20\"}")
        assertEquals("14:20",timed.endTime);assertEquals("",timed.startDate);assertEquals("",timed.endDate)
        assertNotNull(timed.problem())
    }
    @Test fun invalidExtractedTimesRemainForReviewInsteadOfDefaulting() {
        val start=read("{\"title\":\"Visit\",\"start_date\":\"2026-12-17\",\"start_time\":\"25:30\"}")
        assertEquals("",start.startTime);assertEquals("",start.endTime);assertNotNull(start.problem())
        val end=read("{\"title\":\"Visit\",\"start_date\":\"2026-12-17\",\"start_time\":\"13:20\",\"end_time\":\"26:00\"}")
        assertEquals("",end.endTime);assertNotNull(end.problem())
    }
    @Test fun explicitAllDayEventsKeepTheirDatesWithoutTimedDefaults() {
        val e=read("{\"title\":\"Holiday\",\"start_date\":\"2026-12-17\",\"end_date\":\"2026-12-19\",\"all_day\":true}")
        assertTrue(e.allDay);assertEquals("",e.startTime);assertEquals("",e.endTime)
        assertEquals("19.12.2026",e.endDate);assertNull(e.problem())
    }
    @Test fun presentationAndLenientJsonAreRecovered() {
        val e=read("'''json\n{'event': {'title': 'Visit', 'start_date':'2026-12-17', 'start_time':'13:20',},}\n'''")
        assertEquals("Visit",e.title);assertEquals("17.12.2026",e.startDate)
        assertEquals("13:20",e.startTime)
    }
    @Test fun smartQuotesAreAccepted() {
        val e=read("{“title”:“Appointment”,“start_date”:“2026-12-17”,“start_time”:“13:20”}")
        assertEquals("Appointment",e.title);assertEquals("13:20",e.startTime)
    }
    @Test fun brokenValuesAreNotGuessedOrRolledIntoOtherDays() {
        val e=read("{\"title\":\"Visit\",\"start_date\":\"2026-02-31\",\"start_time\":\"25:30\",\"end_time\":\"14:00\"}")
        assertEquals("",e.startDate);assertEquals("",e.startTime);assertNotNull(e.problem())
        val year=read("{\"title\":\"Visit\",\"start_date\":\"17/12\"}")
        assertEquals("",year.startDate)
    }
    @Test fun aliasesAndNestedGoogleDatesWork() {
        val e=read("{\"summary\":\"Visit\",\"start\":{\"dateTime\":\"2026-12-17T13:20:00+01:00\",\"timeZone\":\"Europe/Stockholm\"},\"end\":{\"dateTime\":\"2026-12-17T14:00:00+01:00\"}}")
        assertEquals("13:20",e.startTime);assertEquals("14:00",e.endTime);assertNull(e.problem())
    }
    @Test fun onlyMissingStructuralClosersAreRecovered() {
        assertEquals("Visit",read("{\"title\":\"Visit\",\"start_date\":\"2026-12-17\"").title)
        assertThrows(IllegalStateException::class.java) { read("{\"title\":\"unfinished") }
    }
    @Test fun multipleAppointmentsAreNotSilentlyMergedOrSelected() {
        assertThrows(IllegalArgumentException::class.java) { read("{\"events\":[{\"title\":\"First\"},{\"title\":\"Second\"}]}") }
    }
    @Test fun draftAndItsPhotoSurviveStorageRoundTrip() {
        val e=read("{\"title\":\"Visit\",\"start_date\":\"2026-12-17\",\"start_time\":\"13:20\"}")
        assertEquals(e,Codec.decode(Codec.encode(Book(drafts=listOf(e)))).drafts.single())
        val old=Codec.event(e).apply { remove("reviewRequired");remove("photo");remove("photoWarnings") }
        assertFalse(Codec.event(old).reviewRequired);assertNull(Codec.event(old).photo)
    }
    @Test fun contextIsBoundedToPhotoExtractionAndCurrentReferenceDate() {
        val prompt=photoEventInstructions(LocalDate.of(2026,12,4),"Europe/Stockholm")
        assertTrue(prompt.contains("2026-12-04"));assertTrue(prompt.contains("Europe/Stockholm"))
        assertTrue(prompt.contains("recipient's home address"));assertTrue(prompt.contains("null for missing"))
    }
}
