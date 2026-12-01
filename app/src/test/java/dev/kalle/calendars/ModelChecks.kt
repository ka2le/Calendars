package dev.kalle.calendars
import org.junit.Test
import org.junit.Assert.*
import java.time.*
class ModelChecks{
 @Test fun weekTimelineClipsOvernightsAndSeparatesOverlaps(){
  val monday=LocalDate.of(2026,11,30)
  fun event(id:String,date:String,start:String,end:String,endDate:String=date)=EventDraft(id=id,title=id,startDate=date,endDate=endDate,startTime=start,endTime=end,zone="UTC")
  val events=listOf(event("night","30.11.2026","23:00","01:00","01.12.2026"),event("a","01.12.2026","09:00","10:00"),event("b","01.12.2026","09:30","11:00"),event("c","01.12.2026","11:00","12:00"),event("midnight","02.12.2026","23:00","00:00","03.12.2026"))
  val cells=weekAppointments(monday,events,ZoneId.of("UTC"))
  assertEquals(listOf(0,1),cells.filter{it.event.id=="night"}.map{it.day})
  assertEquals(1440,cells.first{it.event.id=="night"&&it.day==0}.end)
  assertEquals(0,cells.first{it.event.id=="night"&&it.day==1}.start)
  assertEquals(60,cells.first{it.event.id=="night"&&it.day==1}.end)
  val a=cells.first{it.event.id=="a"};val b=cells.first{it.event.id=="b"}
  assertEquals(2,a.columns);assertEquals(2,b.columns);assertNotEquals(a.column,b.column)
  assertEquals(1,cells.first{it.event.id=="c"}.columns)
  assertEquals(1,cells.count{it.event.id=="midnight"})
  assertTrue(weekAppointments(monday,listOf(events.first().copy(allDay=true)),ZoneId.of("UTC")).isEmpty())
 }
 @Test fun weekTimeAxisUsesEqualHoursAndFitsTheWholeRange(){
  val e=EventDraft(title="Appointment")
  val cells=listOf(WeekAppointment(e,0,540,570),WeekAppointment(e,1,570,600),WeekAppointment(e,2,1080,1200))
  val axis=WeekTimeAxis(cells,300f)
  assertEquals(360,axis.start);assertEquals(1260,axis.end)
  assertEquals(0f,axis.y(360),.01f);assertEquals(300f,axis.y(1260),.01f)
  for(hour in 6 until 21)assertEquals(20f,axis.y((hour+1)*60)-axis.y(hour*60),.01f)
  assertEquals(axis.y(570)-axis.y(540),axis.y(600)-axis.y(570),.01f)
  val empty=WeekTimeAxis(emptyList(),300f);assertEquals(360,empty.start);assertEquals(1260,empty.end)
 }
 @Test fun weekTimeAxisExtendsForEarlyLateAndOvernightEvents(){
  val e=EventDraft(title="Appointment")
  val axis=WeekTimeAxis(listOf(WeekAppointment(e,0,255,330),WeekAppointment(e,4,1320,1380)),400f)
  assertEquals(240,axis.start);assertEquals(1440,axis.end)
  assertEquals(0f,axis.y(240),.01f);assertEquals(400f,axis.y(1440),.01f)
  assertEquals(20f,axis.y(540)-axis.y(480),.01f)
  assertEquals(0,WeekTimeAxis(listOf(WeekAppointment(e,0,0,1440)),240f).start)
  assertEquals(1440,WeekTimeAxis(listOf(WeekAppointment(e,0,0,1440)),240f).end)
 }
 @Test fun viewPreferenceMigratesAndRestores(){
  assertEquals(CalendarView.MONTH_COMPACT,CalendarView.restored(null,false))
  assertEquals(CalendarView.MONTH_EXPANDED,CalendarView.restored(null,true))
  assertEquals(CalendarView.WEEK,CalendarView.restored("WEEK",false))
  assertEquals(CalendarView.EVENTS,CalendarView.restored("EVENTS",true))
 }
 @Test fun upcomingAgendaSkipsPastAndEmptyDatesAndKeepsOccurrences(){
  val today=LocalDate.of(2026,12,1)
  fun event(id:String,start:String,end:String=start,allDay:Boolean=false)=EventDraft(id=id,title=id,startDate=start,endDate=end,allDay=allDay)
  val past=event("past","30.11.2026")
  val ongoing=event("trip","30.11.2026","03.12.2026",true)
  val timed=event("today","01.12.2026")
  val future=event("future","10.12.2026")
  val distant=event("distant","01.12.2028")
  val unfinished=event("draft","1.")
  val lines=upcomingLines(listOf(past,timed,future,ongoing,distant,unfinished),today,today.plusMonths(3),"draft")
  assertEquals(listOf(today,today.plusDays(9)),lines.filterIsInstance<AgendaLine.Date>().map{it.day})
  assertEquals(listOf("trip","today","draft","future"),lines.filterIsInstance<AgendaLine.Event>().map{it.event.id})
  assertEquals(1,lines.count{it.key=="trip"})
  assertTrue(upcomingLines(listOf(past),today,LocalDate.MAX,"").isEmpty())
  assertTrue(upcomingLines(listOf(distant),today,LocalDate.MAX,"").any{it.key=="distant"})
 }
 @Test fun mondayAndIsoYearBoundaries(){assertEquals(LocalDate.of(2020,12,28),gridStart(YearMonth.of(2021,1)));assertEquals(53,week(LocalDate.of(2021,1,1)));assertEquals(1,week(LocalDate.of(2021,1,4)))}
 @Test fun strictEuropeanDates(){assertNull(parseDate("31.02.2026"));assertEquals(LocalDate.of(2028,2,29),parseDate("29.02.2028"));assertNull(parseDate("11/29/2026"));assertNull(parseTime("24:00"));assertNotNull(parseTime("23:59"))}
 @Test fun allDayUsesUtcExclusiveBoundary(){val e=EventDraft(title="Trip",startDate="28.03.2026",endDate="30.03.2026",allDay=true,zone="Europe/Budapest");assertEquals(3*86400000L,e.bounds().second-e.bounds().first);assertTrue(e.onDay(LocalDate.of(2026,3,30)));assertFalse(e.onDay(LocalDate.of(2026,3,31)));assertEquals(Instant.parse("2026-03-28T00:00:00Z").toEpochMilli(),e.bounds().first)}
 @Test fun dstGapRejectedAndOverlapExplicit(){val gap=EventDraft(title="Gap",startDate="29.03.2026",endDate="29.03.2026",startTime="02:30",endTime="04:00",zone="Europe/Budapest");assertTrue(gap.problem()!!.contains("daylight"));val overlap=gap.copy(startDate="25.10.2026",endDate="25.10.2026");assertNull(overlap.problem());assertTrue(overlap.ambiguous());assertEquals(Instant.parse("2026-10-25T00:30:00Z").toEpochMilli(),overlap.bounds().first)}
 @Test fun overnightAndRanges(){val e=EventDraft(title="Night",startDate="20.11.2026",endDate="21.11.2026",startTime="23:00",endTime="00:00",zone=ZoneId.systemDefault().id);assertTrue(e.onDay(LocalDate.of(2026,11,20)));assertFalse(e.onDay(LocalDate.of(2026,11,21)));assertNotNull(e.copy(endDate="19.11.2026").problem())}
 @Test fun rawDraftsRoundTrip(){val d=EventDraft(source="42",providerId=12,instanceBegin=1234,title="",startDate="2.",endTime="",notes="unfinished");val b=Book(local=listOf(d.copy(source="local",providerId=null)),drafts=listOf(d),selected=setOf("local","42"),destination="42");assertEquals(b,Codec.decode(Codec.encode(b)))}

 @Test fun typedTimesAreRead(){
  assertEquals("09:00",normalizeTime("9"));assertEquals("09:30",normalizeTime("930"));assertEquals("14:30",normalizeTime("1430"))
  assertEquals("09:05",normalizeTime("9.05"));assertEquals("07:45",normalizeTime("7:45"));assertEquals("23:59",normalizeTime("23:59"))
  assertNull(normalizeTime("2460"));assertNull(normalizeTime("24"));assertNull(normalizeTime("9:5"));assertNull(normalizeTime(""));assertNull(normalizeTime("12345"))
 }
 @Test fun movingTheStartKeepsTheLength(){
  val e=EventDraft(title="Talk",startDate="01.12.2026",endDate="01.12.2026",startTime="09:00",endTime="10:30")
  val moved=e.copy(startTime="14").withStartTime("09:00","14:00");assertEquals("15:30",moved.endTime);assertEquals("01.12.2026",moved.endDate)
  val late=e.withStartTime("09:00","23:00");assertEquals("02.12.2026",late.endDate);assertEquals("00:30",late.endTime)
  val days=EventDraft(title="Trip",startDate="01.12.2026",endDate="03.12.2026",allDay=true).withStartDate(LocalDate.of(2026,12,10));assertEquals("10.12.2026",days.startDate);assertEquals("12.12.2026",days.endDate)
 }
 @Test fun earlierEndMeansNextDay(){
  val e=EventDraft(title="Late",startDate="01.12.2026",endDate="01.12.2026",startTime="22:00",endTime="23:00").withEndTime("01:00")
  assertEquals("02.12.2026",e.endDate);assertNull(e.problem());assertEquals("3 h",e.lengthLabel())
 }
 @Test fun lengthsAndDayRanges(){
  assertEquals("1 h 30 min",EventDraft(startDate="01.12.2026",endDate="01.12.2026",startTime="09:00",endTime="10:30").lengthLabel())
  assertEquals("3 days",EventDraft(startDate="01.12.2026",endDate="03.12.2026",allDay=true).lengthLabel())
  assertNull(EventDraft(startDate="01.12.2026",endDate="01.12.2026",allDay=true).lengthLabel())
  val trip=EventDraft(title="Trip",startDate="30.11.2026",endDate="02.12.2026",allDay=true).dayRange()!!
  assertTrue(trip.multi);assertTrue(LocalDate.of(2026,12,1) in trip);assertFalse(LocalDate.of(2026,12,3) in trip)
  val night=EventDraft(title="Night",startDate="20.11.2026",endDate="21.11.2026",startTime="23:00",endTime="00:00",zone=ZoneId.systemDefault().id).dayRange()!!
  assertFalse(night.multi)
 }
 @Test fun newEventsStartAtASensibleHour(){
  val today=LocalDate.of(2026,12,1)
  val now=newEvent("local",today,LocalDateTime.of(2026,12,1,12,26));assertEquals("13:00",now.startTime);assertEquals("14:00",now.endTime)
  val other=newEvent("local",today.plusDays(3),LocalDateTime.of(2026,12,1,12,26));assertEquals("09:00",other.startTime);assertEquals("04.12.2026",other.startDate)
  val late=newEvent("local",today,LocalDateTime.of(2026,12,1,22,40));assertEquals("23:00",late.startTime);assertEquals("02.12.2026",late.endDate);assertEquals("00:00",late.endTime)
 }
 @Test fun pickerTimesAndLengths(){
  assertEquals(java.time.LocalTime.of(9,30),readTime("930"));assertEquals(java.time.LocalTime.of(9,0),readTime(""));assertEquals(java.time.LocalTime.of(14,5),readTime("14:05"))
  val e=EventDraft(title="Talk",startDate="01.12.2026",endDate="01.12.2026",startTime="23:00",endTime="23:30")
  assertEquals(30L,e.lengthMinutes());val long=e.withLength(90);assertEquals("02.12.2026",long.endDate);assertEquals("00:30",long.endTime);assertEquals(90L,long.lengthMinutes())
  assertNull(e.copy(endTime="22:00").lengthMinutes());assertNull(e.copy(allDay=true).lengthMinutes())
 }
 @Test fun weekRowsPlaceTripsFirstAndCountTheRest(){
  val monday=LocalDate.of(2026,11,30)
  fun one(id:String,d:Int,order:Long=0)=Span(id,Days(monday.plusDays(d.toLong()),monday.plusDays(d.toLong())),false,order)
  val trip=Span("trip",Days(LocalDate.of(2026,11,28),LocalDate.of(2026,12,2)),true,0)
  val spans=listOf(one("a",1,10),one("b",1,5),one("c",1,20),trip,Span("next",Days(LocalDate.of(2026,12,6),LocalDate.of(2026,12,8)),true,0))
  val w=layoutWeek(monday,spans,2,singles=true)
  val t=w.placed.first{it.id=="trip"};assertEquals(0,t.lane);assertEquals(0,t.first);assertEquals(2,t.last);assertTrue(t.opensLeft);assertFalse(t.opensRight)
  val n=w.placed.first{it.id=="next"};assertEquals(6,n.first);assertTrue(n.opensRight)
  assertEquals("b",w.placed.first{it.lane==1&&it.first==1}.id);assertEquals(2,w.hidden[1]);assertEquals(4,w.counts[1]);assertEquals(0,w.hidden[0])
  val compact=layoutWeek(monday,spans,2,singles=false);assertEquals(setOf("trip","next"),compact.placed.map{it.id}.toSet());assertEquals(0,compact.hidden.sum())
 }
}
