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
 fun canRead()=context.checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED
 fun canWrite()=context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR)==PackageManager.PERMISSION_GRANTED
 fun refresh(month:YearMonth,through:LocalDate?=upcomingThrough){upcomingThrough=through;readJob?.cancel();permission=canRead();if(!permission){sources=emptyList();events=emptyList();reading=false;return};readJob=scope.launch{reading=true;try{val result=withContext(Dispatchers.IO){read(month,through)};sources=result.first;events=result.second;error=null}catch(e:CancellationException){throw e}catch(e:Exception){error="Device calendars could not be read: ${e.message}";permission=canRead();if(!permission){sources=emptyList();events=emptyList()}}finally{reading=false}}}
 private fun read(month:YearMonth,through:LocalDate?):Pair<List<Source>,List<EventDraft>>{
  val resolver=context.contentResolver;val sources=mutableListOf<Source>()
  resolver.query(C.Calendars.CONTENT_URI,arrayOf(C.Calendars._ID,C.Calendars.CALENDAR_DISPLAY_NAME,C.Calendars.ACCOUNT_NAME,C.Calendars.CALENDAR_COLOR,C.Calendars.CALENDAR_ACCESS_LEVEL),null,null,null)?.use{c->while(c.moveToNext()){sources+=Source(c.getLong(0).toString(),c.getString(1)?:"Calendar",c.getString(2)?:"Device",c.getInt(3),c.getInt(4)>=C.Calendars.CAL_ACCESS_CONTRIBUTOR)}}?:error("Calendar provider unavailable")
  val start=gridStart(month).minusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();val end=(through?.plusDays(1)?:gridStart(month).plusDays(44)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
  val uri=C.Instances.CONTENT_URI.buildUpon().apply{ContentUris.appendId(this,start);ContentUris.appendId(this,end)}.build();val events=mutableListOf<EventDraft>()
  val projection=arrayOf(C.Instances.EVENT_ID,C.Instances.CALENDAR_ID,C.Instances.TITLE,C.Instances.BEGIN,C.Instances.END,C.Instances.ALL_DAY,C.Instances.EVENT_LOCATION,C.Instances.DESCRIPTION,C.Instances.RRULE,C.Instances.RDATE,C.Instances.ORIGINAL_ID,C.Instances.STATUS)
  resolver.query(uri,projection,null,null,C.Instances.BEGIN+" ASC")?.use{c->while(c.moveToNext()){
   if(c.getInt(11)==C.Events.STATUS_CANCELED)continue
   val eventId=c.getLong(0);val begin=c.getLong(3);val finish=c.getLong(4);val allDay=c.getInt(5)!=0;val z=if(allDay)ZoneOffset.UTC else ZoneId.systemDefault();val a=Instant.ofEpochMilli(begin).atZone(z);val b=Instant.ofEpochMilli(if(allDay)finish-1 else finish).atZone(z)
   events+=EventDraft(id="device-$eventId-$begin",source=c.getLong(1).toString(),providerId=eventId,instanceBegin=begin,recurring=!c.getString(8).isNullOrBlank()||!c.getString(9).isNullOrBlank()||!c.isNull(10),title=c.getString(2)?:"",startDate=a.toLocalDate().format(dateFormat),endDate=b.toLocalDate().format(dateFormat),startTime=a.toLocalTime().format(timeFormat),endTime=b.toLocalTime().format(timeFormat),allDay=allDay,zone=z.id,location=c.getString(6)?:"",notes=c.getString(7)?:"")
  }}?:error("Calendar instances unavailable")
  return sources to events
 }
 fun write(e:EventDraft,delete:Boolean=false,month:YearMonth,done:()->Unit){if(writing)return;scope.launch{writing=true;try{withContext(Dispatchers.IO){require(canWrite()){"Calendar write permission is required"};require(sources.any{it.id==e.source&&it.writable}){"This calendar is unavailable or read-only"};require(!e.recurring){"Recurring events must use the system calendar editor"};val resolver=context.contentResolver
   if(e.providerId!=null){resolver.query(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),arrayOf(C.Events.RRULE,C.Events.RDATE,C.Events.ORIGINAL_ID),null,null,null)?.use{c->require(c.moveToFirst()){"This event no longer exists"};require(c.getString(0).isNullOrBlank()&&c.getString(1).isNullOrBlank()&&c.isNull(2)){"This event is now recurring; reopen it in the system calendar editor"}}?:error("Event unavailable")}
   if(delete){require(e.providerId!=null);require(resolver.delete(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),null,null)==1){"Event was not deleted; it may have changed"}}else{val bounds=e.bounds();val values=ContentValues().apply{put(C.Events.TITLE,e.title);put(C.Events.DTSTART,bounds.first);put(C.Events.DTEND,bounds.second);put(C.Events.ALL_DAY,if(e.allDay)1 else 0);put(C.Events.EVENT_TIMEZONE,if(e.allDay)"UTC"else e.zone);put(C.Events.EVENT_LOCATION,e.location);put(C.Events.DESCRIPTION,e.notes);if(e.providerId==null)put(C.Events.CALENDAR_ID,e.source.toLong())}
   if(e.providerId==null)requireNotNull(resolver.insert(C.Events.CONTENT_URI,values)){"Event could not be added"}else require(resolver.update(ContentUris.withAppendedId(C.Events.CONTENT_URI,e.providerId),values,null,null)==1){"Event was not updated; it may have changed"}}
  };error=null;done();refresh(month)}catch(e:Exception){error="Calendar change failed. Your draft is kept. ${e.message}"}finally{writing=false}}}
 fun close(){scope.cancel()}
}
