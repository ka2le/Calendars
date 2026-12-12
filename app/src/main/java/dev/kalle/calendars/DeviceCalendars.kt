package dev.kalle.calendars
import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract as C
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.time.*

class DeviceCalendars(private val context:Context){
 val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 var sources by mutableStateOf<List<Source>>(emptyList());private set
 var events by mutableStateOf<List<EventDraft>>(emptyList());private set
 var error by mutableStateOf<String?>(null);private set
 var reading by mutableStateOf(false);private set
 var writing by mutableStateOf(false);private set
 var permission by mutableStateOf(canRead());private set
 private var readJob:Job?=null
 private var upcomingThrough:LocalDate?=null
 var coverage by mutableStateOf<Days?>(null);private set
 fun covers(first:LocalDate,last:LocalDate=first)=permission&&coverage?.let{first>=it.first&&last<=it.last}==true
 fun canRead()=context.checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED
 fun canWrite()=context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR)==PackageManager.PERMISSION_GRANTED
 fun refresh(month:YearMonth,through:LocalDate?=upcomingThrough){upcomingThrough=through;readJob?.cancel();permission=canRead();if(!permission){sources=emptyList();events=emptyList();coverage=null;reading=false;return};readJob=scope.launch{reading=true;try{val result=withContext(Dispatchers.IO){read(month,through)};sources=result.first;events=result.second;coverage=Days(gridStart(month).minusDays(2),through?:gridStart(month).plusDays(43));error=null}catch(e:CancellationException){throw e}catch(e:Exception){error=(if (AppLanguage.swedish) "Det gick inte att läsa enhetens kalendrar. ${e.message}" else "Device calendars could not be read: ${e.message}");permission=canRead();if(!permission){sources=emptyList();events=emptyList();coverage=null}}finally{reading=false}}}
 private fun read(month:YearMonth,through:LocalDate?):Pair<List<Source>,List<EventDraft>>{
  val resolver=context.contentResolver;val sources=mutableListOf<Source>()
  resolver.query(C.Calendars.CONTENT_URI,arrayOf(C.Calendars._ID,C.Calendars.CALENDAR_DISPLAY_NAME,C.Calendars.ACCOUNT_NAME,C.Calendars.CALENDAR_COLOR,C.Calendars.CALENDAR_ACCESS_LEVEL,C.Calendars.ACCOUNT_TYPE,C.Calendars.IS_PRIMARY),null,null,null)?.use{c->while(c.moveToNext()){sources+=Source(c.getLong(0).toString(),c.getString(1)?:uiText("Calendar", "Kalender"),c.getString(2)?:uiText("Device", "Enhet"),c.getInt(3),c.getInt(4)>=C.Calendars.CAL_ACCESS_CONTRIBUTOR,c.getString(5)?:"",c.getInt(6)!=0)}}?:error(uiText("Calendar provider unavailable", "Kalendertjänsten är inte tillgänglig"))
  val start=gridStart(month).minusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();val end=(through?.plusDays(1)?:gridStart(month).plusDays(44)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
  val uri=C.Instances.CONTENT_URI.buildUpon().apply{ContentUris.appendId(this,start);ContentUris.appendId(this,end)}.build();val events=mutableListOf<EventDraft>()
  val projection=arrayOf(C.Instances.EVENT_ID,C.Instances.CALENDAR_ID,C.Instances.TITLE,C.Instances.BEGIN,C.Instances.END,C.Instances.ALL_DAY,C.Instances.EVENT_LOCATION,C.Instances.DESCRIPTION,C.Instances.RRULE,C.Instances.RDATE,C.Instances.ORIGINAL_ID,C.Instances.STATUS)
  resolver.query(uri,projection,null,null,C.Instances.BEGIN+" ASC")?.use{c->while(c.moveToNext()){
   if(c.getInt(11)==C.Events.STATUS_CANCELED)continue
   val eventId=c.getLong(0);val begin=c.getLong(3);val finish=c.getLong(4);val allDay=c.getInt(5)!=0;val z=if(allDay)ZoneOffset.UTC else ZoneId.systemDefault();val a=Instant.ofEpochMilli(begin).atZone(z);val b=Instant.ofEpochMilli(if(allDay)finish-1 else finish).atZone(z)
   events+=EventDraft(id="device-$eventId-$begin",source=c.getLong(1).toString(),providerId=eventId,instanceBegin=begin,recurring=!c.getString(8).isNullOrBlank()||!c.getString(9).isNullOrBlank()||!c.isNull(10),title=c.getString(2)?:"",startDate=a.toLocalDate().format(dateFormat),endDate=b.toLocalDate().format(dateFormat),startTime=a.toLocalTime().format(timeFormat),endTime=b.toLocalTime().format(timeFormat),allDay=allDay,zone=z.id,location=c.getString(6)?:"",notes=c.getString(7)?:"")
  }}?:error(uiText("Calendar instances unavailable", "Kalenderhändelserna är inte tillgängliga"))
  return sources to events
 }
 // Reads never clear these event-owned write outcomes.
 data class WriteProblem(val event:EventDraft,val delete:Boolean,val detail:String,val uncertain:Boolean)
 private val journal=context.getSharedPreferences("provider-writes",0)
 var writeProblems by mutableStateOf<Map<String,WriteProblem>>(restoreWrites());private set
 fun permissionProblem(e:EventDraft) {
  if(writeProblems[e.id]?.uncertain!=true)writeProblems=writeProblems+(e.id to WriteProblem(e,false,"Calendar write permission is required. Your edits remain unsent.",false))
 }
 private fun restoreWrites():Map<String,WriteProblem> = journal.all.mapNotNull { (id,raw) ->
  runCatching { val j=org.json.JSONObject(raw as String); id to WriteProblem(Codec.event(j.getJSONObject("event")),j.getBoolean("delete"),"The previous write was interrupted. Check its outcome before retrying.",true) }.getOrNull()
 }.toMap()
 private fun rememberAttempt(e:EventDraft,delete:Boolean) { check(journal.edit().putString(e.id,org.json.JSONObject().put("event",Codec.event(e)).put("delete",delete).toString()).commit()) {uiText("Could not record calendar write", "Det gick inte att registrera kalenderändringen")} }
 private fun clearAttempt(id:String) { journal.edit().remove(id).commit();writeProblems=writeProblems-id }
 fun write(e:EventDraft,delete:Boolean=false,month:YearMonth,done:(EventDraft)->Unit){
  if(writing || writeProblems[e.id]?.uncertain==true)return
  writing=true
  scope.launch{
   var attempted=false
   try{
    val saved=withContext(Dispatchers.IO){
     require(canWrite()){uiText("Calendar write permission is required", "Skrivbehörighet för kalendern krävs")}
     require(sources.any{it.id==e.source&&it.writable}){uiText("This calendar is unavailable or read-only", "Kalendern är otillgänglig eller skrivskyddad")}
     require(!e.recurring){uiText("Recurring events must use the system calendar editor", "Återkommande händelser måste redigeras i enhetens kalenderapp")}
     val resolver=context.contentResolver
     if(e.providerId!=null) resolver.query(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),arrayOf(C.Events.RRULE,C.Events.RDATE,C.Events.ORIGINAL_ID,C.Events.CALENDAR_ID),null,null,null)?.use{c->
      require(c.moveToFirst()){uiText("This event no longer exists", "Händelsen finns inte längre")}
      require(c.getLong(3).toString()==e.source){uiText("The original calendar changed", "Ursprungskalendern har ändrats")}
      require(c.getString(0).isNullOrBlank()&&c.getString(1).isNullOrBlank()&&c.isNull(2)){uiText("This event is now recurring; reopen it in the system calendar editor", "Händelsen är nu återkommande. Öppna den igen i enhetens kalenderapp")}
     }?:error(uiText("Event unavailable", "Händelsen är inte tillgänglig"))
     val bounds=if(delete)null else e.bounds()
     rememberAttempt(e,delete);attempted=true
     if(delete){require(e.providerId!=null);require(resolver.delete(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),null,null)==1){uiText("Deletion outcome needs checking", "Kontrollera om händelsen togs bort")};e}
     else {
      val values=ContentValues().apply{put(C.Events.TITLE,e.title);put(C.Events.DTSTART,bounds!!.first);put(C.Events.DTEND,bounds.second);put(C.Events.ALL_DAY,if(e.allDay)1 else 0);put(C.Events.EVENT_TIMEZONE,if(e.allDay)"UTC"else e.zone);put(C.Events.EVENT_LOCATION,e.location);put(C.Events.DESCRIPTION,e.notes)
       if(e.providerId==null){put(C.Events.CALENDAR_ID,e.source.toLong());put(C.Events.CUSTOM_APP_URI,"calendars-draft:"+e.id)}}
      val id=if(e.providerId==null)ContentUris.parseId(requireNotNull(resolver.insert(C.Events.CONTENT_URI,values)){uiText("Addition outcome needs checking", "Kontrollera om händelsen lades till")}) else {require(resolver.update(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),values,null,null)==1){uiText("Update outcome needs checking", "Kontrollera om händelsen uppdaterades")};e.providerId}
      e.copy(id="device-$id-${bounds!!.first}",providerId=id,instanceBegin=bounds.first,reviewRequired=false,photo=null,photoWarnings="")
     }
    }
    complete(e,saved,delete,month,done)
   }catch(ex:Exception){writeProblems=writeProblems+(e.id to WriteProblem(e,delete,(if (AppLanguage.swedish) "Kalenderändringen misslyckades. Utkastet finns kvar. ${ex.message?.let(::retainedMessage)}" else "Calendar change failed. Your draft is kept. ${ex.message}"),attempted))}
   finally{writing=false}
  }
 }
 private fun complete(e:EventDraft,saved:EventDraft,delete:Boolean,month:YearMonth,done:(EventDraft)->Unit){
  // Publish accepted content before refreshing, so an unchanged draft need not linger.
  events=events.filterNot{it.providerId==saved.providerId} + if(delete)emptyList()else listOf(saved)
  done(saved);clearAttempt(e.id);refresh(month)
 }
 /** A read-only check. Never retries a mutation. Insert tokens prevent matching a similar appointment. */
 fun reconcile(id:String,month:YearMonth,done:(EventDraft)->Unit){
  val p=writeProblems[id]?:return;if(writing)return;writing=true
  scope.launch{try{
   val saved=withContext(Dispatchers.IO){
    require(canRead()){uiText("Calendar read permission is required", "Läsbehörighet för kalendern krävs")}
    val e=p.event
    requireNotNull(context.contentResolver.query(ContentUris.withAppendedId(C.Calendars.CONTENT_URI,e.source.toLong()),arrayOf(C.Calendars._ID),null,null,null)){uiText("Calendar provider unavailable", "Kalendertjänsten är inte tillgänglig")}.use { calendar ->
     require(calendar.moveToFirst()) {"The original calendar is unavailable. Restore its account or access before checking again."}
    }
    val uri=if(e.providerId==null)C.Events.CONTENT_URI else ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId)
    val projection=arrayOf(C.Events._ID,C.Events.CALENDAR_ID,C.Events.TITLE,C.Events.DTSTART,C.Events.DTEND,C.Events.ALL_DAY,C.Events.EVENT_LOCATION,C.Events.DESCRIPTION,C.Events.RRULE,C.Events.RDATE,C.Events.ORIGINAL_ID,C.Events.EVENT_TIMEZONE)
    val cursor=requireNotNull(context.contentResolver.query(uri,projection,if(e.providerId==null)C.Events.CUSTOM_APP_URI+" = ?"else null,if(e.providerId==null)arrayOf("calendars-draft:"+e.id)else null,null)){uiText("Calendar provider unavailable", "Kalendertjänsten är inte tillgänglig")}
    cursor.use{c->
     if(!c.moveToFirst()) {
      if(p.delete)return@withContext e
      if(e.providerId==null)error("No confirmed addition found. Keep this draft and check the original calendar; another Add is blocked to avoid duplicates.")
      error("The event is missing. Restore its original calendar before checking again.")
     }
     require(c.count==1){"Multiple matching events found; check the original calendar."}
     require(c.getLong(1).toString()==e.source){"The event's original calendar changed"}
     require(c.getString(8).isNullOrBlank()&&c.getString(9).isNullOrBlank()&&c.isNull(10)){"This event is now recurring. Use the system calendar editor."}
     val eventId=c.getLong(0);val b=if(p.delete)null else e.bounds()
     val matches=!p.delete&&c.getString(2).orEmpty()==e.title&&c.getLong(3)==b!!.first&&c.getLong(4)==b.second&&(c.getInt(5)!=0)==e.allDay&&c.getString(6).orEmpty()==e.location&&c.getString(7).orEmpty()==e.notes&&(e.allDay||c.getString(11)==e.zone)
     if(matches)e.copy(id="device-$eventId-${b!!.first}",providerId=eventId,instanceBegin=b.first)
     else if(e.providerId!=null)null else error("The added event changed. Check it in the original calendar before continuing.")
    }
   }
   if(saved!=null)complete(p.event,saved,p.delete,month,done)
   else {
    // Existing event was read successfully and differs (or a deletion did not happen).
    journal.edit().remove(id).commit()
    writeProblems=writeProblems+(id to p.copy(uncertain=false,detail=(if (AppLanguage.swedish) "Ändringen finns inte i den ursprungliga händelsen. Granska utkastet och välj sedan ${if (p.delete) "Ta bort" else "Uppdatera"} igen." else "Checked the original event. This change is not present. Review your draft, then explicitly retry ${if(p.delete)"Delete"else"Update"}.")))
    refresh(month)
   }
  }catch(ex:Exception){writeProblems=writeProblems+(id to p.copy(detail=(if (AppLanguage.swedish) "Det gick inte att bekräfta ändringen. ${ex.message?.let(::retainedMessage)}" else "Could not confirm this change. ${ex.message}")))}finally{writing=false}}
 }
 fun close(){scope.cancel()}
}
