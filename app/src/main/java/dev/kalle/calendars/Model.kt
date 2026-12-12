package dev.kalle.calendars
import org.json.JSONArray
import org.json.JSONObject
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
data class EventDraft(val id:String=uid(),val source:String="local",val providerId:Long?=null,val instanceBegin:Long?=null,val recurring:Boolean=false,val title:String="",val startDate:String=LocalDate.now().format(dateFormat),val endDate:String=startDate,val startTime:String="09:00",val endTime:String="10:00",val allDay:Boolean=false,val zone:String=ZoneId.systemDefault().id,val location:String="",val notes:String="",val reviewRequired:Boolean=false,val photo:String?=null,val photoWarnings:String="") {
 fun problem():String? {
  if(title.isBlank())return uiText("Enter an event title.", "Ange en titel för händelsen.")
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
 fun bounds():Pair<Long,Long>{require(problem()==null);return if(allDay)parseDate(startDate)!!.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() to parseDate(endDate)!!.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else LocalDateTime.of(parseDate(startDate),parseTime(startTime)).atZone(ZoneId.of(zone)).toInstant().toEpochMilli() to LocalDateTime.of(parseDate(endDate),parseTime(endTime)).atZone(ZoneId.of(zone)).toInstant().toEpochMilli()}
 fun onDay(day:LocalDate):Boolean {val start=parseDate(startDate)?:return startDate==day.format(dateFormat);val end=parseDate(endDate)?:return start==day;return if(allDay)day>=start&&day<=end else {val bounds=runCatching{bounds()}.getOrNull();if(bounds==null)day==start else {val a=day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();val b=day.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();bounds.first<b&&bounds.second>a}}}
 fun ambiguous():Boolean=if(allDay)false else runCatching{val z=ZoneId.of(zone);z.rules.getValidOffsets(LocalDateTime.of(parseDate(startDate),parseTime(startTime))).size>1||z.rules.getValidOffsets(LocalDateTime.of(parseDate(endDate),parseTime(endTime))).size>1}.getOrDefault(false)
}
data class Book(val local:List<EventDraft> = emptyList(),val drafts:List<EventDraft> = emptyList(),val selected:Set<String> = setOf("local"),val destination:String="local",val destinationExplicit:Boolean=destination!="local")
object Codec{
 fun event(e:EventDraft)=JSONObject().put("id",e.id).put("source",e.source).put("provider",e.providerId).put("begin",e.instanceBegin).put("recurring",e.recurring).put("title",e.title).put("startDate",e.startDate).put("endDate",e.endDate).put("startTime",e.startTime).put("endTime",e.endTime).put("allDay",e.allDay).put("zone",e.zone).put("location",e.location).put("notes",e.notes).put("reviewRequired",e.reviewRequired).put("photo",e.photo).put("photoWarnings",e.photoWarnings)
 fun event(j:JSONObject)=EventDraft(j.getString("id"),j.getString("source"),if(j.has("provider"))j.getLong("provider")else null,if(j.has("begin"))j.getLong("begin")else null,j.optBoolean("recurring"),j.getString("title"),j.getString("startDate"),j.getString("endDate"),j.getString("startTime"),j.getString("endTime"),j.getBoolean("allDay"),j.getString("zone"),j.getString("location"),j.getString("notes"),j.optBoolean("reviewRequired"),j.optString("photo").takeUnless { it.isBlank() || it == "null" },j.optString("photoWarnings"))
 private fun list(a:JSONArray)=(0 until a.length()).map{event(a.getJSONObject(it))}
 fun encode(b:Book)=JSONObject().put("version",1).put("local",JSONArray(b.local.map(::event))).put("drafts",JSONArray(b.drafts.map(::event))).put("selected",JSONArray(b.selected.toList())).put("destination",b.destination).put("destinationExplicit",b.destinationExplicit).toString()
 fun decode(raw:String):Book{val j=JSONObject(raw);require(j.getInt("version")==1);return Book(list(j.getJSONArray("local")),list(j.getJSONArray("drafts")),j.getJSONArray("selected").let{a->(0 until a.length()).map{a.getString(it)}.toSet()},j.getString("destination"),j.optBoolean("destinationExplicit",j.getString("destination")!="local"))}
}
