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

class DeviceCalendars internal constructor(
    private val provider: CalendarProvider,
    private val store: Store,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val io: CoroutineDispatcher = Dispatchers.IO
) {
 constructor(context: Context, store: Store) : this(AndroidCalendars(context), store)
 var sources by mutableStateOf<List<Source>>(emptyList());private set
 var events by mutableStateOf<List<EventDraft>>(emptyList());private set
 var error by mutableStateOf<String?>(null);private set
 var reading by mutableStateOf(false);private set
 var writing by mutableStateOf(false);private set
 var permission by mutableStateOf(canRead());private set
 var writePermission by mutableStateOf(canWrite());private set
 private var readJob:Job?=null
 private var requestedMonth = YearMonth.now()
 private var upcomingThrough:LocalDate?=null
 var coverage by mutableStateOf<Days?>(null);private set
 fun covers(first:LocalDate,last:LocalDate=first)=permission&&coverage?.let{first>=it.first&&last<=it.last}==true
 fun canRead() = provider.canRead()
 fun canWrite() = provider.canWrite()
 fun refresh(month:YearMonth=requestedMonth,through:LocalDate?=upcomingThrough){
  requestedMonth=month
  upcomingThrough=through
  writePermission=canWrite()
  readJob?.cancel();permission=canRead();if(!permission){sources=emptyList();events=emptyList();coverage=null;reading=false;return};readJob=scope.launch{reading=true;try{val result=withContext(io){provider.read(month,through)};sources=result.first;events=result.second;coverage=Days(gridStart(month).minusDays(2),through?:gridStart(month).plusDays(43));error=null}catch(e:CancellationException){throw e}catch(e:Exception){error=(if (AppLanguage.swedish) "Det gick inte att läsa enhetens kalendrar. ${e.message}" else "Device calendars could not be read: ${e.message}");permission=canRead();if(!permission){sources=emptyList();events=emptyList();coverage=null}}finally{if(isActive)reading=false}}}
 // Reads never clear these event-owned write outcomes.
 data class WriteProblem(val event:EventDraft,val delete:Boolean,val detail:String,val uncertain:Boolean,val receipt:EventDraft?=null)
 var writeProblems by mutableStateOf<Map<String,WriteProblem>>(restoreWrites());private set
 fun permissionProblem(e:EventDraft) {
  if(writeProblems[e.id]?.uncertain!=true)writeProblems=writeProblems+(e.id to WriteProblem(e,false,"Calendar write permission is required. Your edits remain unsent.",false))
 }
 private fun restoreWrites():Map<String,WriteProblem> = provider.attempts().mapNotNull { (id,raw) ->
  runCatching { val j=org.json.JSONObject(raw as String); id to WriteProblem(Codec.event(j.getJSONObject("event")),j.getBoolean("delete"),"The previous write was interrupted. Check its outcome before retrying.",true) }.getOrNull()
 }.toMap()
 private fun rememberAttempt(e:EventDraft,delete:Boolean) { check(provider.record(e.id,org.json.JSONObject().put("event",Codec.event(e)).put("delete",delete).toString())) {uiText("Could not record calendar write", "Det gick inte att registrera kalenderändringen")} }

 fun discardDraft(id: String) {
     if (writing || writeProblems[id]?.uncertain == true) return
     store.change { book ->
         book.copy(local = book.local.filterNot { it.id == id }, drafts = book.drafts.filterNot { it.id == id })
     }
     discardProblem(id)
 }

 fun agendaEvents(): List<EventDraft> {
     val book = store.book
     val problems = writeProblems.values
     val merged = events.map { row ->
         fun matches(draft: EventDraft) = draft.id == row.id ||
             (!row.recurring && draft.providerId != null && draft.providerId == row.providerId)
         val problem = problems.firstOrNull { matches(it.event) || it.receipt?.let(::matches) == true }
         book.drafts.firstOrNull { matches(it) || it.id == problem?.event?.id } ?: problem?.event ?: row
     }
     val missing = problems.map { it.event }.filter { draft ->
         draft.providerId == null || events.none { it.providerId == draft.providerId }
     }
     return (book.local + merged + book.drafts + missing).distinctBy { it.id }
 }

 fun discardProblem(id: String) {
     if (writeProblems[id]?.uncertain == false) writeProblems = writeProblems - id
 }

 fun write(e:EventDraft,delete:Boolean=false,done:(EventDraft)->Unit){
  if(writing || writeProblems[e.id]?.uncertain==true)return
  writing=true
  scope.launch{
   var attempted=false
   try{
    require(sources.any{it.id==e.source&&it.writable}){uiText("This calendar is unavailable or read-only", "Kalendern är otillgänglig eller skrivskyddad")}
    val saved=withContext(io){
        provider.write(e, delete) {
            rememberAttempt(e, delete)
            attempted = true
        }
    }
    complete(e,saved,delete,done)
   }catch(ex:Exception){writeProblems=writeProblems+(e.id to WriteProblem(e,delete,(if (AppLanguage.swedish) "Kalenderändringen misslyckades. Utkastet finns kvar. ${ex.message?.let(::retainedMessage)}" else "Calendar change failed. Your draft is kept. ${ex.message}"),attempted))}
   finally{writing=false}
  }
 }

 private fun complete(e:EventDraft,saved:EventDraft,delete:Boolean,done:(EventDraft)->Unit){
    try {
        store.acceptReceipt(e, saved, delete)
    } catch (ex: Exception) {
        // Keep the durable token for process recovery. In this session we can retry locally,
        // even offline, without querying the provider or repeating the mutation.
        val detail = uiText("Calendar change accepted. Could not save it locally.", "Kalenderändringen godkändes men kunde inte sparas lokalt.")
        writeProblems = writeProblems + (e.id to WriteProblem(e, delete, "$detail ${ex.message}", true, saved))
        return
    }
    provider.record(e.id, null)
    writeProblems = writeProblems - e.id
    events=events.filterNot{it.providerId==saved.providerId} + if(delete)emptyList()else listOf(saved)
    done(saved)
    refresh()
 }

 /** A read-only check. Never retries a mutation. Insert tokens prevent matching a similar appointment. */
 fun reconcile(id:String,done:(EventDraft)->Unit){
  val p=writeProblems[id]?:return;if(writing || !p.uncertain)return;writing=true
  scope.launch{try{
   val saved=p.receipt ?: withContext(io){provider.checkOutcome(p)}
   if(saved!=null)complete(p.event,saved,p.delete,done)
   else {
    // Existing event was read successfully and differs (or a deletion did not happen).
    provider.record(id, null)
    writeProblems=writeProblems+(id to p.copy(uncertain=false,detail=(if (AppLanguage.swedish) "Ändringen finns inte i den ursprungliga händelsen. Granska utkastet och välj sedan ${if (p.delete) "Ta bort" else "Uppdatera"} igen." else "Checked the original event. This change is not present. Review your draft, then explicitly retry ${if(p.delete)"Delete"else"Update"}.")))
    refresh()
   }
  }catch(ex:Exception){writeProblems=writeProblems+(id to p.copy(detail=(if (AppLanguage.swedish) "Det gick inte att bekräfta ändringen. ${ex.message?.let(::retainedMessage)}" else "Could not confirm this change. ${ex.message}")))}finally{writing=false}}
 }
 fun close(){scope.cancel()}
}

internal interface CalendarProvider {
    fun canRead(): Boolean
    fun canWrite(): Boolean
    fun read(month: YearMonth, through: LocalDate?): Pair<List<Source>, List<EventDraft>>
    fun attempts(): Map<String, *>
    fun record(id: String, data: String?): Boolean
    fun write(e: EventDraft, delete: Boolean, beforeWrite: () -> Unit): EventDraft
    fun checkOutcome(p: DeviceCalendars.WriteProblem): EventDraft?
}

private class AndroidCalendars(private val context: Context) : CalendarProvider {
 private val journal=context.getSharedPreferences("provider-writes",0)
 override fun attempts() = journal.all
 override fun record(id: String, data: String?) = journal.edit().putString(id, data).commit()
 override fun canRead()=context.checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED
 override fun canWrite()=context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR)==PackageManager.PERMISSION_GRANTED

 override fun read(month:YearMonth,through:LocalDate?):Pair<List<Source>,List<EventDraft>>{
  val resolver=context.contentResolver;val sources=mutableListOf<Source>()
  resolver.query(C.Calendars.CONTENT_URI,arrayOf(C.Calendars._ID,C.Calendars.CALENDAR_DISPLAY_NAME,C.Calendars.ACCOUNT_NAME,C.Calendars.CALENDAR_COLOR,C.Calendars.CALENDAR_ACCESS_LEVEL,C.Calendars.ACCOUNT_TYPE,C.Calendars.IS_PRIMARY),null,null,null)?.use{c->while(c.moveToNext()){sources+=Source(c.getLong(0).toString(),c.getString(1)?:uiText("Calendar", "Kalender"),c.getString(2)?:uiText("Device", "Enhet"),c.getInt(3),c.getInt(4)>=C.Calendars.CAL_ACCESS_CONTRIBUTOR,c.getString(5)?:"",c.getInt(6)!=0)}}?:error(uiText("Calendar provider unavailable", "Kalendertjänsten är inte tillgänglig"))
  val start=gridStart(month).minusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();val end=(through?.plusDays(1)?:gridStart(month).plusDays(44)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
  val uri=C.Instances.CONTENT_URI.buildUpon().apply{ContentUris.appendId(this,start);ContentUris.appendId(this,end)}.build();val events=mutableListOf<EventDraft>()
  val projection=arrayOf(C.Instances.EVENT_ID,C.Instances.CALENDAR_ID,C.Instances.TITLE,C.Instances.BEGIN,C.Instances.END,C.Instances.ALL_DAY,C.Instances.EVENT_LOCATION,C.Instances.DESCRIPTION,C.Instances.RRULE,C.Instances.RDATE,C.Instances.ORIGINAL_ID,C.Instances.STATUS)
  // Some provider implementations expose only the basic instance fields. Optional exception
  // metadata must never prevent other events from loading.
  fun instances(fields: Array<String>) = resolver.query(uri, fields, null, null, C.Instances.BEGIN + " ASC")
  val instances = try {
      instances(projection + arrayOf(C.Instances.ORIGINAL_INSTANCE_TIME, C.Instances.ORIGINAL_ALL_DAY))
  } catch (_: IllegalArgumentException) {
      instances(projection)
  } catch (_: android.database.sqlite.SQLiteException) {
      instances(projection)
  }
  instances?.use{c->
   val originalTime = c.getColumnIndex(C.Instances.ORIGINAL_INSTANCE_TIME)
   val originalDay = c.getColumnIndex(C.Instances.ORIGINAL_ALL_DAY)
   while(c.moveToNext()){
   if(c.getInt(11)==C.Events.STATUS_CANCELED)continue
   val eventId=c.getLong(0);val begin=c.getLong(3);val finish=c.getLong(4);val allDay=c.getInt(5)!=0;val z=if(allDay)ZoneOffset.UTC else ZoneId.systemDefault();val a=Instant.ofEpochMilli(begin).atZone(z);val b=Instant.ofEpochMilli(if(allDay)finish-1 else finish).atZone(z)
   events+=EventDraft(id="device-$eventId-$begin",source=c.getLong(1).toString(),providerId=eventId,instanceBegin=begin,recurring=!c.getString(8).isNullOrBlank()||!c.getString(9).isNullOrBlank()||!c.isNull(10),title=c.getString(2)?:"",startDate=a.toLocalDate().format(dateFormat),endDate=b.toLocalDate().format(dateFormat),startTime=a.toLocalTime().format(timeFormat),endTime=b.toLocalTime().format(timeFormat),allDay=allDay,zone=z.id,location=c.getString(6)?:"",notes=c.getString(7)?:"",originalId=if(c.isNull(10)) null else c.getLong(10),
       originalBegin = if (originalTime >= 0 && !c.isNull(originalTime)) c.getLong(originalTime) else null,
       originalAllDay = if (originalDay >= 0 && !c.isNull(originalDay)) c.getInt(originalDay) != 0 else null)
  }}?:error(uiText("Calendar instances unavailable", "Kalenderhändelserna är inte tillgängliga"))
  return sources to events
 }

 override fun write(e: EventDraft, delete: Boolean, beforeWrite: () -> Unit): EventDraft {
     require(canWrite()){uiText("Calendar write permission is required", "Skrivbehörighet för kalendern krävs")}
     require(!e.recurring){uiText("Recurring events must use the system calendar editor", "Återkommande händelser måste redigeras i enhetens kalenderapp")}
     val resolver=context.contentResolver
     if(e.providerId!=null) resolver.query(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),arrayOf(C.Events.RRULE,C.Events.RDATE,C.Events.ORIGINAL_ID,C.Events.CALENDAR_ID),null,null,null)?.use{c->
      require(c.moveToFirst()){uiText("This event no longer exists", "Händelsen finns inte längre")}
      require(c.getLong(3).toString()==e.source){uiText("The original calendar changed", "Ursprungskalendern har ändrats")}
      require(c.getString(0).isNullOrBlank()&&c.getString(1).isNullOrBlank()&&c.isNull(2)){uiText("This event is now recurring; reopen it in the system calendar editor", "Händelsen är nu återkommande. Öppna den igen i enhetens kalenderapp")}
     }?:error(uiText("Event unavailable", "Händelsen är inte tillgänglig"))
     val bounds=if(delete)null else e.bounds()
     beforeWrite()
     return if(delete){require(e.providerId!=null);require(resolver.delete(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),null,null)==1){uiText("Deletion outcome needs checking", "Kontrollera om händelsen togs bort")};e}
     else {
      val values=ContentValues().apply{put(C.Events.TITLE,e.title);put(C.Events.DTSTART,bounds!!.first);put(C.Events.DTEND,bounds.second);put(C.Events.ALL_DAY,if(e.allDay)1 else 0);put(C.Events.EVENT_TIMEZONE,if(e.allDay)"UTC"else e.zone);put(C.Events.EVENT_LOCATION,e.location);put(C.Events.DESCRIPTION,e.notes)
       if(e.providerId==null){put(C.Events.CALENDAR_ID,e.source.toLong());put(C.Events.CUSTOM_APP_URI,"calendars-draft:"+e.id)}}
      val id=if(e.providerId==null)ContentUris.parseId(requireNotNull(resolver.insert(C.Events.CONTENT_URI,values)){uiText("Addition outcome needs checking", "Kontrollera om händelsen lades till")}) else {require(resolver.update(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),values,null,null)==1){uiText("Update outcome needs checking", "Kontrollera om händelsen uppdaterades")};e.providerId}
      e.copy(id="device-$id-${bounds!!.first}",providerId=id,instanceBegin=bounds.first,reviewRequired=false,photo=null,photoWarnings="")
     }
 }
 override fun checkOutcome(p: DeviceCalendars.WriteProblem): EventDraft? {
    require(canRead()){uiText("Calendar read permission is required", "Läsbehörighet för kalendern krävs")}
    val e=p.event
    requireNotNull(context.contentResolver.query(ContentUris.withAppendedId(C.Calendars.CONTENT_URI,e.source.toLong()),arrayOf(C.Calendars._ID),null,null,null)){uiText("Calendar provider unavailable", "Kalendertjänsten är inte tillgänglig")}.use { calendar ->
     require(calendar.moveToFirst()) {"The original calendar is unavailable. Restore its account or access before checking again."}
    }
    val uri=if(e.providerId==null)C.Events.CONTENT_URI else ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId)
    val projection=arrayOf(C.Events._ID,C.Events.CALENDAR_ID,C.Events.TITLE,C.Events.DTSTART,C.Events.DTEND,C.Events.ALL_DAY,C.Events.EVENT_LOCATION,C.Events.DESCRIPTION,C.Events.RRULE,C.Events.RDATE,C.Events.ORIGINAL_ID,C.Events.EVENT_TIMEZONE)
    val cursor=requireNotNull(context.contentResolver.query(uri,projection,if(e.providerId==null)C.Events.CUSTOM_APP_URI+" = ?"else null,if(e.providerId==null)arrayOf("calendars-draft:"+e.id)else null,null)){uiText("Calendar provider unavailable", "Kalendertjänsten är inte tillgänglig")}
    return cursor.use{c->
     if(!c.moveToFirst()) {
      if(p.delete)return@use e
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
}
