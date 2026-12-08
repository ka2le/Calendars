package dev.kalle.calendars

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DestinationPolicyChecks {
    private fun google(id:String,primary:Boolean=false,writable:Boolean=true,account:String="person@example.invalid") =
        Source(id,"Calendar $id",account,0,writable,"com.google",primary)

    @Test fun newBookPrefersWritableGooglePrimary() {
        val result=newEventDestination(Book(),listOf(localSource,google("secondary"),google("primary",primary=true)))
        assertEquals("primary",result.source);assertNull(result.notice)
    }
    @Test fun selectedPrimaryResolvesMultipleAccounts() {
        val result=newEventDestination(Book(selected=setOf("work")),listOf(google("personal",true),google("work",true,account="work@example.invalid")))
        assertEquals("work",result.source);assertNull(result.notice)
    }
    @Test fun uniqueWritableGoogleIsUsableWithoutPrimaryFlag() {
        assertEquals("google",newEventDestination(Book(),listOf(localSource,google("google"))).source)
    }
    @Test fun googleIdentityRequiresProviderAccountType() {
        val misleading=Source("other","Google Calendar","person@gmail.com",0,true,accountType="LOCAL",primary=true)
        val result=newEventDestination(Book(),listOf(localSource,misleading))
        assertEquals("local",result.source);assertTrue(result.notice!!.contains("No writable Google"))
    }
    @Test fun readOnlyGoogleIsNeverDefault() {
        val result=newEventDestination(Book(),listOf(localSource,google("read-only",true,false)))
        assertEquals("local",result.source);assertNotNull(result.notice)
    }
    @Test fun ambiguousAccountsRequireAnExplicitChoice() {
        val result=newEventDestination(Book(),listOf(localSource,google("one",true),google("two",true,account="other@example.invalid")))
        assertEquals("local",result.source);assertTrue(result.notice!!.contains("Several Google calendars"))
    }
    @Test fun explicitLocalRemainsLocalWithGoogleAvailable() {
        val book=Book(destination="local",destinationExplicit=true)
        assertEquals("local",newEventDestination(book,listOf(localSource,google("primary",true))).source)
        assertEquals(book,Codec.decode(Codec.encode(book)))
    }
    @Test fun explicitSecondaryCalendarWinsOverPrimary() {
        val result=newEventDestination(Book(destination="secondary"),listOf(localSource,google("primary",true),google("secondary")))
        assertEquals("secondary",result.source);assertNull(result.notice)
    }
    @Test fun unavailableExplicitChoiceIsKeptForRecovery() {
        val result=newEventDestination(Book(destination="missing"),listOf(localSource,google("primary",true)))
        assertEquals("missing",result.source);assertTrue(result.notice!!.contains("keeps its destination"))
    }
    @Test fun legacyBooksMigrateWithoutMovingEventsOrDrafts() {
        val event=EventDraft(source="local",title="Existing offline event")
        val draft=EventDraft(source="secondary",title="Unsent Google draft")
        val book=Book(local=listOf(event),drafts=listOf(draft))
        val oldJson=JSONObject(Codec.encode(book)).also{it.remove("destinationExplicit")}.toString()
        val restored=Codec.decode(oldJson)
        assertFalse(restored.destinationExplicit)
        assertEquals("primary",newEventDestination(restored,listOf(localSource,google("primary",true))).source)
        assertEquals(listOf(event),restored.local);assertEquals(listOf(draft),restored.drafts)
        val chosenJson=JSONObject(oldJson).put("destination","secondary").toString()
        assertTrue(Codec.decode(chosenJson).destinationExplicit)
        assertEquals("secondary",newEventDestination(Codec.decode(chosenJson),emptyList()).source)
    }
}
