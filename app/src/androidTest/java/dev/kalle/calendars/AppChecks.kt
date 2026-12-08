package dev.kalle.calendars
import android.app.Activity
import android.app.Instrumentation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.CalendarContract as C
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.io.File
import java.time.*
class AppChecks:Instrumentation(){
 private var passed=0
 private var mode=""
 override fun onCreate(arguments:Bundle?){mode=arguments?.getString("mode")?:"";super.onCreate(arguments);start()}
 override fun onStart(){try{if(mode=="photo-review")photoImportChecks(false)else if(mode=="photo-import")photoImportChecks(true)else if(mode=="selected")selectedChecks()else if(mode=="expansion-scroll")expansionScrollChecks()else if(mode=="page-scroll")pageScrollChecks()else if(mode=="week-timeline")weekTimelineChecks()else if(mode=="views-compact")viewCompactChecks()else if(mode=="views")viewChecks()else if(mode=="cleanup")cleanupChecks()else if(mode=="compact")compactChecks()else if(mode=="permission")permissionChecks()else checks();finish(Activity.RESULT_OK,Bundle().apply{putString("stream","\n$passed native checks passed.\n")})}catch(e:Throwable){capture("failure");finish(Activity.RESULT_CANCELED,Bundle().apply{putString("stream",e.stackTraceToString())})}}
 private fun check(label:String,value:Boolean){require(value){label};passed++;sendStatus(0,Bundle().apply{putString("stream","PASS $label\n")})}
 private fun await(label:String,f:()->Boolean){val until=SystemClock.uptimeMillis()+15000;while(SystemClock.uptimeMillis()<until){if(f())return;SystemClock.sleep(120)};error("Timed out: $label")}
 private fun find(text:String):Node?{if(android.os.Build.VERSION.SDK_INT>=33)uiAutomation.clearCache();fun walk(n:Node?):Node?{if(n==null)return null;if(n.text?.toString()==text||n.contentDescription?.toString()==text)return n;for(i in 0 until n.childCount)walk(n.getChild(i))?.let{return it};return null};return walk(uiAutomation.rootInActiveWindow)}
 private fun findAll(text:String):List<Node>{if(android.os.Build.VERSION.SDK_INT>=33)uiAutomation.clearCache();val out=mutableListOf<Node>();fun walk(n:Node?){if(n==null)return;if(n.text?.toString()==text||n.contentDescription?.toString()==text)out+=n;for(i in 0 until n.childCount)walk(n.getChild(i))};walk(uiAutomation.rootInActiveWindow);return out}
 private fun tapLast(text:String){await(text){findAll(text).isNotEmpty()};var n=findAll(text).lastOrNull();while(n!=null&&!n.isClickable)n=n.parent;require(n?.performAction(Node.ACTION_CLICK)==true){"Cannot tap $text"};waitForIdleSync();SystemClock.sleep(250)}
 private fun tap(text:String){await(text){find(text)!=null};var n=find(text);while(n!=null&&!n.isClickable)n=n.parent;require(n?.performAction(Node.ACTION_CLICK)==true){"Cannot tap $text"};waitForIdleSync();SystemClock.sleep(200)}
 private fun shell(s:String){uiAutomation.executeShellCommand(s).use{android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()}}
 private fun input(label:String,value:String){tap(label);var n=find(label);while(n!=null&&!n.isEditable)n=n.parent;require(n?.performAction(Node.ACTION_SET_TEXT,Bundle().apply{putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)})==true){"Cannot edit $label"};waitForIdleSync();SystemClock.sleep(250)}
 private fun adjustWheel(label:String,value:Float){await(label){find(label)?.rangeInfo!=null};require(find(label)?.performAction(Node.AccessibilityAction.ACTION_SET_PROGRESS.id,Bundle().apply{putFloat(Node.ACTION_ARGUMENT_PROGRESS_VALUE,value)})==true){"Cannot adjust $label"};waitForIdleSync();SystemClock.sleep(250)}
 private fun scroll(){shell("input swipe 220 670 220 250 400");SystemClock.sleep(250)}
 private fun capture(name:String){SystemClock.sleep(300);uiAutomation.takeScreenshot()?.let{b->val dir=File(targetContext.filesDir,"checks").apply{mkdirs()};File(dir,"$name.png").outputStream().use{b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};b.recycle()}}
 private fun launch():MainActivity{shell("cmd statusbar collapse");return startActivitySync(Intent(targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity}
 private fun photoImportChecks(pickers:Boolean){
 fun photoBounds(n:Node)=android.graphics.Rect().also{n.getBoundsInScreen(it)}
 require(android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.FINGERPRINT.contains("generic")){"Photo UI fixtures run only on the task-owned emulator"}
 val view=targetContext.getSharedPreferences("view",0)
 targetContext.getSharedPreferences("photo-models",0).edit().clear().commit()
 targetContext.getSharedPreferences("photo-import",0).edit().clear().commit()
 targetContext.getSharedPreferences("scroll",0).edit().clear().commit()
 view.edit().clear().putString("mode","MONTH_EXPANDED").commit()
 Store(targetContext).change{Book()}
 var a=launch()
 fun loaded():Boolean { val field=a.photoAi.javaClass.getDeclaredField("engine");field.isAccessible=true;return field.get(a.photoAi)!=null }
 await("camera entry"){find("Event from photo")!=null}
 check("Launching Calendar does not load an image model",!loaded()&&!a.photoAi.state.value.preparing&&!a.photoAi.state.value.reading)
 capture("photo-calendar-entry")
 tap("Event from photo");await("model menu row"){find("Choose image model")!=null};tap("Choose image model");await("image settings"){find("Choose model file")!=null};capture("photo-settings")
 check("Settings does not initialize an engine",!loaded())
 if(pickers){
 tap("Choose model file");await("file picker opened"){uiAutomation.rootInActiveWindow?.packageName?.toString()?.contains("documentsui")==true};shell("input keyevent KEYCODE_BACK");await("file picker cancelled"){find("Choose model file")!=null}
 check("Cancelling model-file selection preserves configuration",a.photoAi.models.state.value.selected==null&&!loaded())
 tap("Model folder");await("folder picker opened"){uiAutomation.rootInActiveWindow?.packageName?.toString()?.contains("documentsui")==true};shell("input keyevent KEYCODE_BACK");await("folder picker cancelled"){find("Choose model file")!=null}
 check("Cancelling model-folder selection preserves configuration",a.photoAi.models.state.value.folder==null&&!loaded())
 }else sendStatus(0,Bundle().apply{putString("stream","SKIPPED system picker checks: emulator DocumentsUI/System UI ANRs recorded separately.\n")})
 tap("Back to calendar")
 tap("Event from photo");await("photo choices"){find("Take photo")!=null&&find("Recent images")!=null};capture("photo-source-menu")
 shell("input keyevent KEYCODE_BACK");await("photo menu closed"){find("Take photo")==null}
 check("Dismissing photo actions does not load a model",!loaded())
 val image=File(a.photoAi.photosDirectory,"fixture-letter.jpg")
 val bitmap=android.graphics.Bitmap.createBitmap(640,860,android.graphics.Bitmap.Config.ARGB_8888)
 android.graphics.Canvas(bitmap).apply { drawColor(android.graphics.Color.WHITE);val paint=android.graphics.Paint().apply{color=android.graphics.Color.BLACK;textSize=26f};drawText("Appointment",50f,110f,paint);drawText("17 December 2026, 13:20",50f,170f,paint);drawText("Clinic, entrance 70",50f,225f,paint) }
 image.outputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it)};bitmap.recycle()
 val draft=PhotoEventJson.parse("{\"title\":\"Photo review fixture\",\"start_date\":\"2026-12-17\",\"start_time\":\"13:20\",\"location\":\"Clinic, entrance 70\"}","local",ZoneId.systemDefault().id,image.name)
 runOnMainSync{a.store.edit(draft)}
 check("A local photo result remains an unconfirmed draft",a.store.book.local.isEmpty()&&a.store.book.drafts.single().reviewRequired)
 tap("Photo review fixture");await("review revealed"){find("Save event")?.let{photoBounds(it).bottom<=photoBounds(find("Calendar page")!!).bottom}==true}
 runOnMainSync{a.finish()};waitForIdleSync();view.edit().putString("expanded",draft.id).commit();a=launch()
 await("restored photo editor"){find("Save event")!=null};capture("photo-review-default-duration")
 tap("Expand source photo");capture("photo-source-expanded");tap("Collapse source photo")
 check("Review draft and photo survive reopening",a.store.book.drafts.single().photo==image.name&&image.isFile)
 check("Missing end time defaults to an editable one-hour event",a.store.book.drafts.single().endTime=="14:20"&&generateSequence(find("Save event")){it.parent}.none{!it.isEnabled}&&a.store.book.local.isEmpty())
 tap("End time");tap("30 min");await("chosen duration"){a.store.book.drafts.single().endTime=="13:50"}
 check("Editing a photo draft does not publish it",a.store.book.local.isEmpty())
 tap("End time");await("save after closing time picker"){find("Save event")!=null};capture("photo-review-ready");tap("Save event")
 await("explicit local save"){a.store.book.local.any{it.id==draft.id}&&a.store.book.drafts.none{it.id==draft.id}}
 check("Explicit save promotes only the reviewed event",!a.store.book.local.single().reviewRequired)
 val discard=draft.copy(id=uid(),title="Discard photo fixture")
 runOnMainSync{a.store.edit(discard);a.finish()};waitForIdleSync();targetContext.getSharedPreferences("scroll",0).edit().clear().commit();view.edit().putString("expanded","").commit();a=launch()
 tap("Discard photo fixture")
 await("discard action"){find("Discard")!=null};tap("Discard")
 await("discarded draft"){a.store.book.drafts.none{it.id==discard.id}}
 check("Discard preserves the already saved event",a.store.book.local.single().id==draft.id)
 tap("Event from photo");await("model menu row"){find("Choose image model")!=null};tap("Choose image model");await("settings before reflow"){find("Choose model file")!=null}
 shell("wm size 1280x720");await("settings after reflow"){find("Choose model file")!=null};SystemClock.sleep(900);capture("photo-settings-landscape")
 check("Settings remains usable in a wide viewport",find("Back to calendar")!=null&&find("Choose model file")!=null)
 shell("wm size reset");SystemClock.sleep(700)
 capture("photo-final")
 }
 private fun expansionScrollChecks(){
 val today=LocalDate.now();val prefs=targetContext.getSharedPreferences("view",0);val scrollPrefs=targetContext.getSharedPreferences("scroll",0)
 val fixtures=(0 until 16).map{i->EventDraft(title="Reveal appointment $i",startDate=today.format(dateFormat),endDate=today.format(dateFormat),startTime="%02d:00".format(6+i),endTime="%02d:30".format(6+i))}
 fun bounds(n:Node)=android.graphics.Rect().also{n.getBoundsInScreen(it)}
 fun pageBounds()=bounds(find("Calendar page")!!)
 fun doneBounds():android.graphics.Rect{var n=find("Done")!!;while(!n.isClickable&&n.parent!=null)n=n.parent;return bounds(n)}
 fun position(view:CalendarView)=scrollPrefs.getInt("page-${view.name}-index",0) to scrollPrefs.getInt("page-${view.name}-offset",0)
 for(view in CalendarView.entries){
  Store(targetContext).change{Book(local=fixtures)};prefs.edit().clear().putString("day",today.toString()).putString("month",YearMonth.from(today).toString()).putString("mode",view.name).commit();scrollPrefs.edit().clear().commit()
  val a=launch();await("${view.label} page"){find("Calendar page")!=null};SystemClock.sleep(500)
  if(view!=CalendarView.EVENTS){
   val before=position(view);tap(today.format(longDate)+if(view==CalendarView.WEEK) "" else ", ${fixtures.size} events");SystemClock.sleep(500)
   check("${view.label} day selection does not reveal overflowing events",position(view)==before&&prefs.getString("expanded","")=="")
  }
  val page=pageBounds()
  var candidate=fixtures.lastOrNull{e->find(e.title)?.let{n->val r=bounds(n);r.top>page.centerY()&&r.bottom<page.bottom-12}==true}
  if(candidate==null){require(find("Calendar page")!!.performAction(Node.ACTION_SCROLL_FORWARD));waitForIdleSync();SystemClock.sleep(500);candidate=fixtures.lastOrNull{e->find(e.title)?.let{n->val r=bounds(n);r.top>page.centerY()&&r.bottom<page.bottom-12}==true}}
  val target=requireNotNull(candidate){"No visible lower event in ${view.label}"};val before=position(view)
  tap(target.title);await("${view.label} reveals the full editor"){val title=find(target.title);val done=find("Done");title!=null&&done!=null&&bounds(title).top>=page.top&&bounds(done).bottom<=page.bottom};SystemClock.sleep(600)
  check("${view.label} scrolls an expanded lower event fully into view",position(view)!=before&&bounds(find(target.title)!!).top>=page.top&&bounds(find("Done")!!).bottom<=page.bottom)
  val gap=pageBounds().bottom-doneBounds().bottom
  check("${view.label} scrolls only far enough to reveal the bottom (gap $gap px)",gap in 0..60);capture("expansion-scroll-${view.name.lowercase()}")
  tap("Done");SystemClock.sleep(600)
  // The revealed row stays at the same top when collapsed, so reopening already fits.
  require(find(target.title)!=null);val settled=position(view)
  tap(target.title);await("already fitting editor"){find("Done")!=null};SystemClock.sleep(800)
  check("${view.label} keeps an already fitting event in place",position(view)==settled);tap("Done")
  if(view==CalendarView.WEEK){
   tap("Today, "+today.format(longDate));await("week blocks"){find("Week schedule")!=null}
   tap("Week event: ${fixtures.last().title}, ${today.format(longDate)}, 21:00")
   await("offscreen week editor"){find("Done")!=null&&find(fixtures.last().title)!=null};SystemClock.sleep(800)
   check("Opening an offscreen week block reveals its editor with minimal scrolling",pageBounds().bottom-doneBounds().bottom in 0..60&&bounds(find(fixtures.last().title)!!).top>=pageBounds().top);capture("expansion-scroll-week-block")
  }
  runOnMainSync{a.finish()};waitForIdleSync()
 }
 }
 private fun pageScrollChecks(){
 val today=LocalDate.now();val prefs=targetContext.getSharedPreferences("view",0);val scrollPrefs=targetContext.getSharedPreferences("scroll",0)
 val fixtures=(0 until 22).map{index->EventDraft(title="Busy day appointment ${index.toString().padStart(2,'0')}",startDate=today.format(dateFormat),startTime="%02d:%02d".format(6+index/2,if(index%2==0)0 else 30),endTime="%02d:%02d".format(7+index/2,if(index%2==0)0 else 30))}
 Store(targetContext).change{Book(local=fixtures)};prefs.edit().clear().putString("day",today.toString()).putString("month",YearMonth.from(today).toString()).putString("mode","WEEK").commit();scrollPrefs.edit().clear().commit()
 var a=launch();await("scrolling page"){find("Calendar page")!=null}
 fun scrollPage(forward:Boolean){require(find("Calendar page")?.performAction(if(forward)Node.ACTION_SCROLL_FORWARD else Node.ACTION_SCROLL_BACKWARD)==true){"Page cannot scroll"};waitForIdleSync();SystemClock.sleep(250)}
 fun scrollCount(n:Node?):Int=if(n==null)0 else(if(n.isScrollable)1 else 0)+(0 until n.childCount).sumOf{scrollCount(n.getChild(it))}
 fun heading(view:CalendarView)=when(view){CalendarView.WEEK->"Next week";CalendarView.EVENTS->"Upcoming";else->"Next month"}
 val todayControl="Today, "+today.format(longDate)
 for(view in listOf(CalendarView.WEEK,CalendarView.MONTH_EXPANDED,CalendarView.MONTH_COMPACT,CalendarView.EVENTS)){
  if(prefs.getString("mode","")!=view.name){tap("Calendar view");tap(view.label)}
  await("${view.label} starts at its calendar"){find(heading(view))!=null}
  check("${view.label} uses one scrolling page",scrollCount(uiAutomation.rootInActiveWindow)==1)
  scrollPage(true);scrollPage(true)
  await("${view.label} scrolls its heading offscreen"){find(heading(view))==null}
  check("${view.label} lets events fill the screen",find("Calendar view")!=null&&findAll("On this device").size>=3);capture("page-scroll-${view.name.lowercase()}")
  if(view==CalendarView.WEEK){
   val position=scrollPrefs.getInt("page-WEEK-index",0)
   runOnMainSync{a.finish()};waitForIdleSync();a=launch();await("restored long day"){find("Calendar page")!=null&&findAll("On this device").size>=3}
   check("A scrolled long day restores after reopening",position>2&&scrollPrefs.getInt("page-WEEK-index",0)==position&&find("Next week")==null)
  }
  tap(todayControl);await("${view.label} returns to today and the top"){find(heading(view))!=null}
  check("${view.label} has a reachable return to the top",prefs.getString("day","")==today.toString())
  if(view==CalendarView.WEEK||view==CalendarView.EVENTS){
   tap("+ Event");input("Event title","Created from ${view.label}");await("new row revealed"){find("Start time")!=null}
   check("${view.label} reveals the new editor in the shared page",a.store.book.local.last().startDate==today.format(dateFormat)&&scrollPrefs.getInt("page-${view.name}-index",0)>0);capture("page-scroll-create-${view.name.lowercase()}")
   shell("input keyevent 4");tap("Done");tap(todayControl);await("return after creation"){find(heading(view))!=null}
  }
 }
 runOnMainSync{a.finish()};waitForIdleSync()
 prefs.edit().putString("mode","MONTH_COMPACT").commit();scrollPrefs.edit().remove("page-MONTH_COMPACT-index").remove("page-MONTH_COMPACT-offset").putInt("agenda-index",3).putInt("agenda-offset",0).commit()
 a=launch();await("migrated agenda location"){find("Calendar page")!=null&&scrollPrefs.getInt("page-MONTH_COMPACT-index",0)==5}
 check("Previous agenda scroll accounts for the two new header items",find("Next month")==null&&findAll("On this device").isNotEmpty())
 }
 private fun weekTimelineChecks(){
 val monday=LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));val prefs=targetContext.getSharedPreferences("view",0)
 fun event(title:String,day:Int,start:String,end:String)=EventDraft(title=title,startDate=monday.plusDays(day.toLong()).format(dateFormat),startTime=start,endTime=end)
 val morning=event("Morning planning",0,"08:30","10:00")
 val evening=event("Dinner with friends",4,"18:00","20:00")
 val fixtures=listOf(morning,event("Afternoon workshop",0,"14:00","16:00"),event("Design review",1,"09:00","11:00"),event("Client call",1,"09:30","10:30"),evening,event("Team retreat",2,"09:00","10:00").copy(allDay=true,endDate=monday.plusDays(3).format(dateFormat)),event("Sunday gathering",6,"09:00","10:00").copy(allDay=true),event("Family fika",6,"09:00","10:00").copy(allDay=true),event("Local holiday",6,"09:00","10:00").copy(allDay=true))
 Store(targetContext).change{Book(local=fixtures)};prefs.edit().clear().putString("day",monday.toString()).putString("month",YearMonth.from(monday).toString()).putString("mode","WEEK").commit();targetContext.getSharedPreferences("scroll",0).edit().clear().commit()
 val a=launch();await("week timetable"){find("Week schedule")!=null}
 check("Closed view picker shows its icon with an accessible view name",find("Week view")==null&&find("Calendar view")?.stateDescription?.toString()=="Week view")
 val bounds=android.graphics.Rect();find("Week schedule")!!.getBoundsInScreen(bounds);check("Week uses the expanded calendar area",bounds.height()>500);capture("week-timeline-morning")
 val description="Week event: Morning planning, ${monday.format(longDate)}, 8:30"
 await("morning appointment"){find(description)!=null};tap(description);await("selected week event"){prefs.getString("expanded","")==morning.id}
 check("Tapping a time block opens its existing inline agenda row",prefs.getString("day","")==monday.toString());capture("week-timeline-editor");shell("input keyevent 4");find("Calendar page")?.performAction(Node.ACTION_SCROLL_BACKWARD);waitForIdleSync();SystemClock.sleep(300)
 fun scrollable(n:Node?):Boolean{if(n==null)return false;if(n.isScrollable)return true;return(0 until n.childCount).any{scrollable(n.getChild(it))}}
 val eveningDescription="Week event: Dinner with friends, ${monday.plusDays(4).format(longDate)}, 18:00"
 await("evening appointment without scrolling"){find(eveningDescription)!=null&&find("21")!=null}
 val eveningBounds=android.graphics.Rect();find(eveningDescription)!!.getBoundsInScreen(eveningBounds)
 check("The full week and evening events fit without internal scrolling",!scrollable(find("Week schedule"))&&bounds.contains(eveningBounds))
 fun hourY(hour:String):Int{val r=android.graphics.Rect();find(hour)!!.getBoundsInScreen(r);return r.top}
 check("Hourly markers have equal vertical spacing",kotlin.math.abs((hourY("08")-hourY("07"))-(hourY("09")-hourY("08")))<=2);capture("week-fit-full")
 runOnMainSync{a.store.change{it.copy(local=fixtures+event("Early shift",0,"04:15","05:30")+event("Late return",4,"22:30","23:00"))}}
 await("extended hours"){find("04")!=null&&find("24")!=null};check("Early and late events extend the visible range",!scrollable(find("Week schedule")));capture("week-fit-extended")
 runOnMainSync{a.store.change{it.copy(local=fixtures)}}
 await("standard hours restored"){find("06")!=null&&find("21")!=null}
 tap("Calendar view");await("named choices"){CalendarView.entries.all{find(it.label)!=null}};check("The icon menu exposes all four named choices",true);capture("week-timeline-icons")
 tap("Month compact");await("compact mode"){prefs.getString("mode","")=="MONTH_COMPACT"};check("Changing an icon choice keeps the selected date",prefs.getString("day","")==monday.toString())
 tap("Calendar view");tap("Week view");await("week restored"){find("Week schedule")!=null};check("Returning to Week restores week navigation",find("Next week")!=null);capture("week-timeline-final")
 tap("+ Event");input("Event title","New week appointment")
 await("week keyboard accommodation"){find("Start time")!=null&&find("Week schedule")==null}
 check("Typing keeps Week selected and leaves room for its inline editor",prefs.getString("mode","")=="WEEK"&&a.store.book.local.last().startDate==monday.format(dateFormat));capture("week-timeline-keyboard");shell("input keyevent 4")
 }
 private fun viewCompactChecks(){
 val today=LocalDate.now();val next=today.plusWeeks(1);val prefs=targetContext.getSharedPreferences("view",0)
 Store(targetContext).change{Book(local=listOf(EventDraft(title="A long appointment title for next week",startDate=next.format(dateFormat),endDate=next.format(dateFormat))))}
 prefs.edit().clear().putString("day",next.toString()).putString("month",YearMonth.from(next).toString()).putString("mode","MONTH_EXPANDED").commit();targetContext.getSharedPreferences("scroll",0).edit().clear().commit()
 val a=launch();await("compact header"){find("Calendar view")!=null};capture("views-compact-header")
 tap("Calendar view");await("compact choices"){CalendarView.entries.all{find(it.label)!=null}};check("All view choices remain reachable at narrow width and larger text",true);capture("views-compact-menu")
 tap("Week view");await("compact week"){find("Next week")!=null};check("Narrow week navigation remains reachable",find("Previous week")!=null);capture("views-compact-week")
 tap("Calendar view");tap("Event view");await("compact upcoming"){find("Upcoming")!=null};tap("+ Event");input("Event title","Compact upcoming draft");await("new compact draft"){a.store.book.local.any{it.title=="Compact upcoming draft"}}
 check("Narrow event creation retains its context and header",a.store.book.local.last().startDate==today.format(dateFormat)&&find("Calendar view")!=null);capture("views-compact-keyboard");shell("input keyevent 4")
 }
 private fun viewChecks(){
 val today=LocalDate.now();val prefs=targetContext.getSharedPreferences("view",0)
 fun event(title:String,day:LocalDate,end:LocalDate=day,allDay:Boolean=false)=EventDraft(title=title,startDate=day.format(dateFormat),endDate=end.format(dateFormat),allDay=allDay)
 val fixtures=listOf(event("Past appointment",today.minusDays(2)),event("Coastal trip",today.minusDays(1),today.plusDays(2),true),event("Lunch with Mira",today),event("Museum visit",today.plusDays(5)),event("Next year appointment",today.plusYears(1)))
 Store(targetContext).change{Book(local=fixtures)}
 prefs.edit().clear().putString("day",today.toString()).putString("month",YearMonth.from(today).toString()).putBoolean("titles",false).commit()
 targetContext.getSharedPreferences("scroll",0).edit().clear().commit()
 val a=launch();await("legacy compact view"){find("Calendar view")!=null&&prefs.getString("mode","")=="MONTH_COMPACT"}
 check("Previous compact preference migrates to the header dropdown",find("Calendar view")!=null);capture("views-compact")
 tap("Calendar view");await("four view choices"){CalendarView.entries.all{find(it.label)!=null}};check("Dropdown offers all four views",true);capture("views-menu");tapLast("Month expanded")
 await("expanded month"){prefs.getString("mode","")=="MONTH_EXPANDED"&&find("Calendar view")!=null};check("Expanded month replaces the old toggle",find("Compact month")==null);capture("views-expanded")
 tap("Calendar view");tap("Week view");await("week navigation"){find("Previous week")!=null&&find("Next week")!=null&&find("Next month")==null};check("Week view has week navigation",true);capture("views-week")
 tap("Next week");await("next week selection"){prefs.getString("day","")==today.plusWeeks(1).toString()};check("Next week moves selection by seven days",true);tap("Previous week")
 tap("Calendar view");tap("Event view");await("upcoming list"){find("Upcoming")!=null}
 await("today's events"){find("Lunch with Mira")!=null&&find("Next month")==null};check("Event view starts today and omits the month grid and past events",find("Past appointment")==null)
 check("Ongoing multi-day event appears under today",findAll("Coastal trip").size==1);capture("views-events")
 tap("Lunch with Mira");await("inline event editor"){find("Start time")!=null};check("Upcoming events use the existing inline editor",true);tap("Done")
 tap("+ Event");input("Event title","New upcoming appointment");check("Event-view creation inherits today",a.store.book.local.last().startDate==today.format(dateFormat));capture("views-keyboard");shell("input keyevent 4");tap("Done")
 // Reach distant offline events without a fixed month cutoff.
 repeat(4){shell("input swipe 700 1500 700 400 350");SystemClock.sleep(150)}
 await("distant local event"){find("Next year appointment")!=null};check("Event view includes later years and skips empty dates",find("Next year appointment")!=null);capture("views-later")
 runOnMainSync{a.finish()};waitForIdleSync();val b=launch();await("restored view"){find("Calendar view")!=null&&prefs.getString("mode","")=="EVENTS"};check("View and upcoming scroll restore",find("Next year appointment")!=null)
 // Query only an isolated LOCAL calendar. Exercise a later provider range and its refresh contract.
 val account="calendars-app-checks";val calUri=C.Calendars.CONTENT_URI.buildUpon().appendQueryParameter(C.CALLER_IS_SYNCADAPTER,"true").appendQueryParameter(C.Calendars.ACCOUNT_NAME,account).appendQueryParameter(C.Calendars.ACCOUNT_TYPE,"LOCAL").build()
 val values=ContentValues().apply{put(C.Calendars.ACCOUNT_NAME,account);put(C.Calendars.ACCOUNT_TYPE,"LOCAL");put(C.Calendars.NAME,"isolated-view-checks");put(C.Calendars.CALENDAR_DISPLAY_NAME,"Isolated checks");put(C.Calendars.CALENDAR_COLOR,0xFFAAC8FF.toInt());put(C.Calendars.CALENDAR_ACCESS_LEVEL,C.Calendars.CAL_ACCESS_OWNER);put(C.Calendars.OWNER_ACCOUNT,account);put(C.Calendars.SYNC_EVENTS,1);put(C.Calendars.VISIBLE,1);put(C.Calendars.CALENDAR_TIME_ZONE,"Europe/Budapest")}
 val calendar=ContentUris.parseId(targetContext.contentResolver.insert(calUri,values)!!)
 try{
 val later=event("Later provider appointment",today.plusMonths(5)).copy(source=calendar.toString());var written=false
 runOnMainSync{b.device.refresh(YearMonth.from(today),today.plusMonths(3))};await("isolated source"){b.device.sources.any{it.id==calendar.toString()}}
 runOnMainSync{b.device.write(later,month=YearMonth.from(today)){written=true}};await("later provider insert"){written&&!b.device.reading}
 check("Initial provider window does not query indefinitely",b.device.events.none{it.title==later.title})
 runOnMainSync{b.device.refresh(YearMonth.from(today),today.plusMonths(6))};await("later provider occurrence"){b.device.events.any{it.title==later.title}}
 check("Provider range includes events beyond the browsed month",true)
 runOnMainSync{b.device.refresh(YearMonth.from(today))};await("retained provider range"){!b.device.reading};check("Foreground and write refresh retain the upcoming range",b.device.events.any{it.title==later.title})
 }finally{targetContext.contentResolver.delete(ContentUris.withAppendedId(calUri,calendar),null,null)}
 }
 private fun selectedChecks(){
 val today=LocalDate.now();val month=YearMonth.from(today);val date=today.format(dateFormat)
 val original=EventDraft(title="Museum visit",startDate=date,endDate=date,startTime="09:17",endTime="10:23",location="East entrance",notes="Bring pass")
 Store(targetContext).change{Book(local=listOf(original))}
 targetContext.getSharedPreferences("view",0).edit().clear().putString("day",today.toString()).putString("month",month.toString()).putString("mode","MONTH_COMPACT").commit()
 targetContext.getSharedPreferences("scroll",0).edit().clear().commit();targetContext.getSharedPreferences("provider-writes",0).edit().clear().commit()
 val a=launch();await("fixture event"){find("Museum visit")!=null};tap("Museum visit");await("inline editor"){find("Start time")!=null}
 tap("Start time");await("adjustable wheels"){find("Hour")?.rangeInfo!=null&&find("Minute")?.rangeInfo!=null}
 check("Whole minute wheel announces the retained odd minute",find("Minute")?.stateDescription?.toString()=="17")
 fun adjust(label:String,value:Float){val node=find(label)?:error("No $label wheel");require(node.performAction(Node.AccessibilityAction.ACTION_SET_PROGRESS.id,Bundle().apply{putFloat(Node.ACTION_ARGUMENT_PROGRESS_VALUE,value)}))}
 adjust("Hour",10f);await("adjusted start"){a.store.book.local.first().startTime=="10:17"}
 check("Accessible adjustment shifts the entire span",a.store.book.local.first().endTime=="11:23")
 // The odd-minute choice is between 15 and 20 in the actual 5-minute-plus-original list.
 adjust("Minute",5f);await("actual minute choice"){a.store.book.local.first().startTime=="10:20"}
 check("Wheel progress uses permitted value indices",find("Minute")?.stateDescription?.toString()=="20")
 tap("Start time");repeat(2){scroll()};tap("Undo edit")
 await("time undo"){a.store.book.local.first().startTime!="10:20"}
 if(a.store.book.local.first().startTime!="09:17")tap("Undo edit")
 await("grouped time undo"){a.store.book.local.first().startTime=="09:17"}
 check("Event-local Undo restores both endpoints",a.store.book.local.first().endTime=="10:23")
 tap("Event options");tap("Copy event");await("independent copy"){a.store.book.local.size==2}
 check("Copy retains content with a new identity",a.store.book.local.last().let{it.id!=original.id&&it.copy(id=original.id)==original})
 var copyTitle=findAll("Museum visit").lastOrNull();while(copyTitle!=null&&!copyTitle.isEditable)copyTitle=copyTitle.parent
 require(copyTitle?.performAction(Node.ACTION_SET_TEXT,Bundle().apply{putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Museum copy")})==true){"Cannot edit copy title"}
 waitForIdleSync();shell("input keyevent 4");await("copy title"){a.store.book.local.last().title=="Museum copy"}
 check("Editing the copy leaves the original intact",a.store.book.local.first()==original);capture("selected-copy-editor")
 repeat(2){scroll()};tap("Done");tap("Calendar view");tap("Search events");await("search field"){find("Search events")!=null}
 input("Search events","pass");await("notes matches"){find("Museum visit")!=null&&find("Museum copy")!=null}
 check("Search uses existing rows for matching notes",true);capture("selected-search-keyboard")
 input("pass","unmatchedword");await("no matching results"){find("No matches in this date range and selected calendars")!=null}
 check("Empty search states its bounded context",true);shell("input keyevent 4");tap("Close search")
 await("restored view"){find("Next month")!=null};check("Closing search restores calendar browsing",true)
 // Isolated LOCAL provider only. A newer edit is installed before the async insert can return.
 val account="calendars-app-checks";val calUri=C.Calendars.CONTENT_URI.buildUpon().appendQueryParameter(C.CALLER_IS_SYNCADAPTER,"true").appendQueryParameter(C.Calendars.ACCOUNT_NAME,account).appendQueryParameter(C.Calendars.ACCOUNT_TYPE,"LOCAL").build()
 val values=ContentValues().apply{put(C.Calendars.ACCOUNT_NAME,account);put(C.Calendars.ACCOUNT_TYPE,"LOCAL");put(C.Calendars.NAME,"selected-checks");put(C.Calendars.CALENDAR_DISPLAY_NAME,"Isolated checks");put(C.Calendars.CALENDAR_COLOR,0xFFAAC8FF.toInt());put(C.Calendars.CALENDAR_ACCESS_LEVEL,C.Calendars.CAL_ACCESS_OWNER);put(C.Calendars.OWNER_ACCOUNT,account);put(C.Calendars.SYNC_EVENTS,1);put(C.Calendars.VISIBLE,1);put(C.Calendars.CALENDAR_TIME_ZONE,"UTC")}
 val calendar=ContentUris.parseId(targetContext.contentResolver.insert(calUri,values)!!);val source=calendar.toString()
 try{
 runOnMainSync{a.device.refresh(month)};await("source read"){!a.device.reading&&a.device.sources.any{it.id==source}}
 check("Successful read records covering dates",a.device.covers(today))
 val submitted=original.copy(id=uid(),source=source,title="Submitted version",zone=ZoneId.systemDefault().id)
 var receipt:EventDraft?=null
 runOnMainSync{
  a.store.edit(submitted)
  a.device.write(submitted,month=month){saved->a.store.change{it.acceptWritten(submitted,saved)};receipt=saved}
  a.store.edit(submitted.copy(title="Newer version",notes="Typed while pending"))
 }
 await("pending insert receipt"){receipt!=null&&!a.device.writing}
 val newer=a.store.book.drafts.single()
 check("Pending insert preserves new edits and UI identity",newer.title=="Newer version"&&newer.id==submitted.id&&newer.providerId==receipt!!.providerId)
 var updated=false
 runOnMainSync{a.device.write(newer,month=month){saved->a.store.change{it.acceptWritten(newer,saved)};updated=true}}
 await("update rather than duplicate"){updated&&!a.device.reading}
 targetContext.contentResolver.query(C.Events.CONTENT_URI,arrayOf(C.Events._ID),C.Events.CALENDAR_ID+" = ?",arrayOf(source),null)!!.use{check("Second save updates the inserted event",it.count==1)}
 // Simulate process interruption after a committed provider write, using its durable journal.
 val saved=receipt!!;val journal=targetContext.getSharedPreferences("provider-writes",0)
 journal.edit().putString(newer.id,org.json.JSONObject().put("event",Codec.event(newer)).put("delete",false).toString()).commit()
 var recovered:DeviceCalendars?=null;var reconciled=false
 runOnMainSync{recovered=DeviceCalendars(targetContext);recovered!!.reconcile(newer.id,month){reconciled=true}}
 await("reconciled accepted update"){reconciled&&!recovered!!.writing}
 check("Interrupted write is reconciled by reading its event",recovered!!.writeProblems.isEmpty());runOnMainSync{recovered!!.close()}
 val unsaved=newer.copy(title="Not saved")
 journal.edit().putString(unsaved.id,org.json.JSONObject().put("event",Codec.event(unsaved)).put("delete",false).toString()).commit()
 runOnMainSync{recovered=DeviceCalendars(targetContext);recovered!!.reconcile(unsaved.id,month){error("Must not report this draft as saved")}}
 await("different provider content"){!recovered!!.writing&&recovered!!.writeProblems[unsaved.id]?.uncertain==false}
 check("Successful refresh does not erase unsaved write failure",recovered!!.writeProblems[unsaved.id]!=null)
 runOnMainSync{recovered!!.close()}
 val unknown=submitted.copy(id=uid(),title="Unknown insertion")
 journal.edit().putString(unknown.id,org.json.JSONObject().put("event",Codec.event(unknown)).put("delete",false).toString()).commit()
 runOnMainSync{recovered=DeviceCalendars(targetContext);recovered!!.reconcile(unknown.id,month){error("Must not invent an insertion receipt")}}
 await("unknown insert remains blocked"){!recovered!!.writing}
 check("Unconfirmed insert cannot be retried as another Add",recovered!!.writeProblems[unknown.id]?.uncertain==true)
 runOnMainSync{recovered!!.close()};journal.edit().clear().commit()
 // A failed preflight write belongs to its event and survives a successful covering refresh.
 val missing=newer.copy(id=uid(),source="999999999",title="Unavailable source")
 runOnMainSync{a.device.write(missing,month=month){error("Unavailable source must not write")}}
 await("event-owned write failure"){a.device.writeProblems[missing.id]!=null&&!a.device.writing}
 runOnMainSync{a.device.refresh(month)};await("refresh after failed write"){!a.device.reading}
 check("Read success cannot claim a failed edit was saved",a.device.error==null&&a.device.writeProblems[missing.id]!=null)
 var unread=false
 runOnMainSync{a.device.refresh(month.plusYears(2));unread=!a.device.covers(today.plusYears(2))}
 check("Unread dates are not treated as successfully empty",unread)
 }finally{targetContext.contentResolver.delete(ContentUris.withAppendedId(calUri,calendar),null,null);targetContext.getSharedPreferences("provider-writes",0).edit().clear().commit()}
 runOnMainSync{a.finish()}
 }
 private fun checks(){
 val day=LocalDate.of(2026,11,29);Store(targetContext).change{Book()};targetContext.getSharedPreferences("view",0).edit().clear().putString("day",day.toString()).putString("month","2026-11").commit();targetContext.getSharedPreferences("scroll",0).edit().clear().commit()
 val activity=launch();await("month"){find("November 2026")!=null};check("Month has Monday-first geometry and ISO week labels",find("Wk")!=null&&find("Monday 26 October 2026")!=null);capture("01-month")
 tap("Next month");check("Month navigation changes the rendered month",find("December 2026")!=null);tap("Previous month");tap("+ Event");input("Event title","Local lunch");shell("input keyevent 4");await("local draft"){activity.store.book.local.any{it.title=="Local lunch"}};check("Creation inherits selected date",activity.store.book.local.last().startDate=="29.11.2026");capture("02-local-editor")
 tap("Start time");adjustWheel("Hour",10f);await("start wheel"){Store(targetContext).book.local.last().startTime=="10:00"};check("Start wheel keeps the event's length",Store(targetContext).book.local.last().endTime=="11:00")
 tap("End time");tap("1 h 30");await("length preset"){Store(targetContext).book.local.last().endTime=="11:30"};check("Length presets set the end",Store(targetContext).book.local.last().problem()==null);capture("03-time-picker")
 tap("Start date");capture("03-date-picker");tapLast("Tuesday 1 December 2026");check("Picked start date carries the end date along",Store(targetContext).book.local.last().let{it.startDate=="01.12.2026"&&it.endDate=="01.12.2026"})
 tap("Start date");tapLast("Previous month");tapLast("Sunday 29 November 2026");check("Date picker returns to the selected day",Store(targetContext).book.local.last().startDate=="29.11.2026");scroll();capture("03-local-fields")
 check("Local event saved without a save action",Store(targetContext).book.local.last().title=="Local lunch")
 runOnMainSync{activity.finish()};waitForIdleSync();val a=launch();check("Local event and inline editor restore",a.store.book.local.size==1)
 // Only this isolated LOCAL provider calendar is created or changed.
 val account="calendars-app-checks";val calUri=C.Calendars.CONTENT_URI.buildUpon().appendQueryParameter(C.CALLER_IS_SYNCADAPTER,"true").appendQueryParameter(C.Calendars.ACCOUNT_NAME,account).appendQueryParameter(C.Calendars.ACCOUNT_TYPE,"LOCAL").build()
 val values=ContentValues().apply{put(C.Calendars.ACCOUNT_NAME,account);put(C.Calendars.ACCOUNT_TYPE,"LOCAL");put(C.Calendars.NAME,"isolated-checks");put(C.Calendars.CALENDAR_DISPLAY_NAME,"Isolated checks");put(C.Calendars.CALENDAR_COLOR,0xFFAAC8FF.toInt());put(C.Calendars.CALENDAR_ACCESS_LEVEL,C.Calendars.CAL_ACCESS_OWNER);put(C.Calendars.OWNER_ACCOUNT,account);put(C.Calendars.SYNC_EVENTS,1);put(C.Calendars.VISIBLE,1);put(C.Calendars.CALENDAR_TIME_ZONE,"Europe/Budapest")}
 val calendar=ContentUris.parseId(targetContext.contentResolver.insert(calUri,values)!!);val source=calendar.toString()
 runOnMainSync{a.device.refresh(YearMonth.of(2026,11))};await("fixture calendar"){a.device.sources.any{it.id==source}}
 check("Calendar Provider sources are real writable sources",a.device.sources.first{it.id==source}.writable)
 val draft=EventDraft(source=source,title="Provider check",startDate="29.11.2026",endDate="29.11.2026",startTime="14:00",endTime="15:00",zone="Europe/Budapest")
 var written=false;runOnMainSync{a.device.write(draft,month=YearMonth.of(2026,11)){written=true}};await("provider write"){written};await("provider read"){a.device.events.any{it.title==draft.title}};val saved=a.device.events.first{it.title==draft.title};check("Provider insert round-trips real instances",saved.startTime==Instant.ofEpochMilli(draft.bounds().first).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormat)&&saved.providerId!=null)
 var updated=false;runOnMainSync{a.device.write(saved.copy(title="Updated provider check"),month=YearMonth.of(2026,11)){updated=true}};await("provider update"){updated};await("provider updated read"){a.device.events.any{it.title=="Updated provider check"}};check("Provider explicit update persists",true)
 val recur=ContentValues().apply{put(C.Events.CALENDAR_ID,calendar);put(C.Events.TITLE,"Daily isolated");put(C.Events.DTSTART,day.atTime(8,0).atZone(ZoneId.of("Europe/Budapest")).toInstant().toEpochMilli());put(C.Events.DURATION,"PT1800S");put(C.Events.EVENT_TIMEZONE,"Europe/Budapest");put(C.Events.RRULE,"FREQ=DAILY;COUNT=3")};targetContext.contentResolver.insert(C.Events.CONTENT_URI,recur)
 runOnMainSync{a.device.refresh(YearMonth.of(2026,11))};await("recurrence expansion"){a.device.events.count{it.title=="Daily isolated"}==3};check("Recurring instances expand and retain safe editing marker",a.device.events.filter{it.title=="Daily isolated"}.all{it.recurring})
 runOnMainSync{a.store.change{it.copy(selected=it.selected+source)}};shell("input keyevent 4");shell("input swipe 220 300 220 1200 400");SystemClock.sleep(250);capture("04-provider-agenda")
 var deleted=false;runOnMainSync{a.device.write(saved,true,YearMonth.of(2026,11)){deleted=true}};await("provider delete"){deleted};check("Explicit provider delete succeeds",true)

 runOnMainSync{a.store.change{it.copy(destination=source)}}
 repeat(3){shell("input swipe 850 800 850 2100 400");SystemClock.sleep(150)}
 tap("+ Event");input("Event title","UI provider added");shell("input keyevent 4");SystemClock.sleep(300)
 check("Provider typing retains an unsent draft",a.store.book.drafts.any{it.title=="UI provider added"}&&a.device.events.none{it.title=="UI provider added"})
 repeat(5){scroll()};capture("05-provider-unsent")
 tap("Add to Isolated checks");await("explicit UI provider insert"){a.device.events.any{it.title=="UI provider added"}}
 check("Explicit Add writes the selected provider destination",a.device.events.first{it.title=="UI provider added"}.source==source&&a.store.book.drafts.none{it.title=="UI provider added"})
 var allDayWritten=false;val allDay=EventDraft(source=source,title="All-day isolated",startDate="28.11.2026",endDate="30.11.2026",allDay=true)
 runOnMainSync{a.device.write(allDay,month=YearMonth.of(2026,11)){allDayWritten=true}};await("all-day write"){allDayWritten};await("all-day read"){a.device.events.any{it.title==allDay.title}}
 check("Provider all-day UTC boundaries retain inclusive dates",a.device.events.first{it.title==allDay.title}.let{it.allDay&&it.startDate=="28.11.2026"&&it.endDate=="30.11.2026"})
 targetContext.contentResolver.delete(ContentUris.withAppendedId(calUri,calendar),null,null)
 check("Calendar selections persist",Store(targetContext).book.selected.contains(source))
 }

 private fun cleanupChecks(){
 Store(targetContext).change{Book()};targetContext.getSharedPreferences("view",0).edit().clear().putString("day","2026-11-29").putString("month","2026-11").commit();targetContext.getSharedPreferences("scroll",0).edit().clear().commit();val a=launch();tap("+ Event");input("Event title","First cleanup appointment");shell("input keyevent 4");repeat(2){scroll()}
 check("Blank optional fields stay behind local controls",find("+ Location")!=null&&find("Location")==null&&find("Saved on this device")==null)
 tap("+ Location");input("Location","East entrance");shell("input keyevent 4");check("Revealed location edits persist",Store(targetContext).book.local.first().location=="East entrance");repeat(2){scroll()};capture("cleanup-local-actions")
 tap("+ Event");input("Event title","Second cleanup appointment");shell("input keyevent 4");check("Consecutive creation keeps selected day and destination",a.store.book.local.size==2&&a.store.book.local.last().let{it.startDate=="29.11.2026"&&it.source=="local"})
 repeat(3){scroll()};tap("Event options");tap("Delete event");await("local deletion"){a.store.book.local.size==1};tap("Undo");check("Contextual deletion retains local Undo",a.store.book.local.size==2);capture("cleanup-repeated-events")
 }
 private fun compactChecks(){val e=EventDraft(title="Visit the contemporary art museum",startDate="29.11.2026",endDate="30.11.2026",location="Main entrance",notes="Bring the museum pass.");Store(targetContext).change{Book(local=listOf(e))};targetContext.getSharedPreferences("view",0).edit().clear().putString("day","2026-11-29").putString("month","2026-11").putString("expanded",e.id).commit();targetContext.getSharedPreferences("scroll",0).edit().clear().putInt("agenda-index",2).commit();val a=launch();await("compact start time"){find("Start time")!=null};tap("Start time");adjustWheel("Hour",10f);await("compact wheel"){Store(targetContext).book.local.first().startTime=="10:00"};capture("compact-time-picker");check("Compact time keeps the multi-day length",a.store.book.local.first().let{it.endDate=="30.11.2026"&&it.endTime=="11:00"&&it.problem()==null});tap("End date");capture("compact-dates")}
 private fun permissionChecks(){Store(targetContext).change{Book(local=listOf(EventDraft(title="Offline appointment",startDate="29.11.2026",endDate="29.11.2026")))};targetContext.getSharedPreferences("view",0).edit().clear().putString("day","2026-11-29").putString("month","2026-11").commit();targetContext.getSharedPreferences("scroll",0).edit().clear().commit();val a=launch();tap("Calendars");await("permission recovery"){find("Calendar permission settings")!=null};check("Denied calendar permission preserves local events and exposes recovery",!a.device.permission&&a.store.book.local.first().title=="Offline appointment");capture("permission-sources")}
}
