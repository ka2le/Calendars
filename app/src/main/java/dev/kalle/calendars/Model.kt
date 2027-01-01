package dev.kalle.calendars
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.UUID

val dateFormat:DateTimeFormatter=DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
val timeFormat:DateTimeFormatter=DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)
fun parseDate(s:String):LocalDate?=runCatching{LocalDate.parse(s,dateFormat)}.getOrNull()
fun parseTime(s:String):LocalTime?=runCatching{LocalTime.parse(s,timeFormat)}.getOrNull()
fun gridStart(month:YearMonth):LocalDate=month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
fun week(d:LocalDate)=d.get(WeekFields.ISO.weekOfWeekBasedYear())
fun uid()=UUID.randomUUID().toString()
data class Source(val id:String,val name:String,val account:String,val color:Int,val writable:Boolean,val accountType:String="",val primary:Boolean=false)
val localSource get()=Source("local",uiText("On this device", "På den här enheten"),"Offline",0xFF4FAE57.toInt(),true)
data class EventDraft(val id:String=uid(),val source:String="local",val providerId:Long?=null,val instanceBegin:Long?=null,val recurring:Boolean=false,val title:String="",val startDate:String=LocalDate.now().format(dateFormat),val endDate:String=startDate,val startTime:String="09:00",val endTime:String="10:00",val allDay:Boolean=false,val zone:String=ZoneId.systemDefault().id,val location:String="",val notes:String="",val reviewRequired:Boolean=false,val photo:String?=null,val photoWarnings:String="",val originalId:Long?=null,
    // Provider-only details of an exception. These read-only instances never enter the draft book.
    val originalBegin: Long? = null, val originalAllDay: Boolean? = null) {
 val alarmKey get() = if (providerId == null) "local:$id" else "device:$source:${originalId ?: providerId}"
 fun problem():String? {
  if(title.isBlank())return uiText("Enter an event title.", "Ange en titel för händelsen.")
  return intervalProblem()
 }
 private fun intervalProblem():String? {
  val start=parseDate(startDate)?:return uiText("Start date needs dd.mm.yyyy.", "Ange startdatum som dd.mm.åååå.")
  val end=parseDate(endDate)?:return uiText("End date needs dd.mm.yyyy.", "Ange slutdatum som dd.mm.åååå.")
  if(allDay)return if(end<start)uiText("End date must be on or after the start.", "Slutdatum får inte vara före startdatum.")else null
  val st=parseTime(startTime)?:return uiText("Start time needs 24-hour HH:mm.", "Ange starttid i 24-timmarsformat, tt:mm.")
  val et=parseTime(endTime)?:return uiText("End time needs 24-hour HH:mm.", "Ange sluttid i 24-timmarsformat, tt:mm.")
  val tz=runCatching{ZoneId.of(zone)}.getOrNull()?:return uiText("Use a valid time zone, for example Europe/Budapest.", "Ange en giltig tidszon, till exempel Europe/Stockholm.")
  val a=LocalDateTime.of(start,st);val b=LocalDateTime.of(end,et)
  if(tz.rules.getValidOffsets(a).isEmpty()||tz.rules.getValidOffsets(b).isEmpty())return uiText("This time falls in a daylight-saving clock change. Choose an existing time.", "Tiden finns inte på grund av tidsomställningen. Välj en annan tid.")
  if(!b.atZone(tz).isAfter(a.atZone(tz)))return uiText("End must be later than start.", "Slutet måste vara efter starten.")
  return null
 }
 private fun parsedBounds(): Pair<Long, Long> {
  val start = parseDate(startDate)!!
  val end = parseDate(endDate)!!
  if (allDay) return start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() to
      end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
  val tz = ZoneId.of(zone)
  return start.atTime(parseTime(startTime)!!).atZone(tz).toInstant().toEpochMilli() to
      end.atTime(parseTime(endTime)!!).atZone(tz).toInstant().toEpochMilli()
 }
 /** Writes and alarm links still require a complete, titled event. */
 fun bounds(): Pair<Long, Long> {
  require(problem() == null)
  return parsedBounds()
 }
 /** Week draws valid time intervals even for untitled provider events. */
 internal fun intervalBounds(): Pair<Long, Long>? =
     if (intervalProblem() == null) runCatching { parsedBounds() }.getOrNull() else null

 /** Only a booking kept on this device can omit its title in agendas and month layouts. */
 internal fun calendarBounds(): Pair<Long, Long>? =
     if (source == "local" && providerId == null && !reviewRequired) intervalBounds()
     else runCatching { bounds() }.getOrNull()

 fun onDay(day: LocalDate): Boolean {
  val start = parseDate(startDate) ?: return startDate == day.format(dateFormat)
  val end = parseDate(endDate) ?: return start == day
  if (allDay) return day >= start && day <= end
  val bounds = calendarBounds() ?: return day == start
  val zone = ZoneId.systemDefault()
  val a = day.atStartOfDay(zone).toInstant().toEpochMilli()
  val b = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
  return bounds.first < b && bounds.second > a
 }
 fun ambiguous():Boolean=if(allDay)false else runCatching{val z=ZoneId.of(zone);z.rules.getValidOffsets(LocalDateTime.of(parseDate(startDate),parseTime(startTime))).size>1||z.rules.getValidOffsets(LocalDateTime.of(parseDate(endDate),parseTime(endTime))).size>1}.getOrDefault(false)
}
data class Book(val local:List<EventDraft> = emptyList(),val drafts:List<EventDraft> = emptyList(),val selected:Set<String> = setOf("local"),val destination:String="local",val destinationExplicit:Boolean=destination!="local")
