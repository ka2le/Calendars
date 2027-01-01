import {setLanguage,ui,weekdays,message} from './language.js';
import './style.css';
import './layers.css';
import {layerNames,layerColor,slotName,layerOf,availableSlots,peerKeys,readLayers,foodSuggestions} from './layers.js';
import {filterMenu,markerRow,layerRow,layerIcon,mealMenu,suggestions,monthWeather,weatherLabel,weekRain,hourMenu} from './layer-controls.js';
import {Temporal} from '@js-temporal/polyfill';
import {KEY,localSource,initialState,newEvent,destination,today,zone,date,plus,monday,monthStart,monthMove,isoWeek,dateLabel,problem,calendarProblem,agendaOrder,windowFor,removalLabel,movedFrom,onDay,displayDay,weekBlocks,parseBackup,mergeBackup,fromGoogle} from './model.js';
import {importIcs,exportIcs} from './ics.js';
import {GoogleCalendar} from './google.js';
import {icon,viewLabels,pickerTime,pickerDate,friendly,changedTime,withLength,lengthLabel,datePicker,timePicker,monthWeekLayout,onColor} from './controls.js';

const root=document.querySelector('#app');
let state=initialState(),rawBackup='',storageError='',locked=false;
try{const raw=localStorage.getItem(KEY);if(raw){const saved=JSON.parse(raw);parseBackup(raw);date(saved.day);date(saved.month);state={...state,...saved};if(!['month','compact','week','agenda'].includes(state.view))state.view='month';state.selected=Array.isArray(state.selected)?state.selected:['local'];}}
catch(e){try{rawBackup=localStorage.getItem(KEY)||'';}catch{}storageError=`Calendar storage could not be opened: ${e.message}. The original is retained. Download it before recovery.`;locked=true;}
function localize(){
 setLanguage(state.language);
 document.documentElement.lang=ui('en','sv');
 document.title=ui('Calendars','Kalendrar');
}
localize();
if(state.lastOpened&&state.lastOpened!==today()){
 Object.assign(state,{day:today(),month:monthStart(today()),expanded:'',scrolls:{},searchPage:0,searchOpen:false});
}
state.lastOpened=today();
state.filters=Array.isArray(state.filters)?state.filters.filter(name=>Object.hasOwn(layerNames(),name)):[];
if(!Number.isSafeInteger(state.searchPage)||Math.abs(state.searchPage)>999)state.searchPage=0;
let hiddenLayers=null,newLocal='',inspection=null,undoLabel='',fallbackKey='',recipes=[],recipeGeneration=0;
let layers=readLayers(state.filters,key=>localStorage.getItem(key));
async function loadRecipes(){
 const generation=++recipeGeneration;
 if(!state.filters.includes('meals')){recipes=[];return;}
 try{
  const result=await foodSuggestions();
  if(generation!==recipeGeneration)return;
  recipes=result;
  const list=root.querySelector('.suggestions');
  if(list)list.innerHTML=suggestions(recipes,find(state.expanded)?.title||'');
 }catch(error){
  if(generation!==recipeGeneration)return;
  recipes=[];layers.issues.meals=ui('Could not read Food','Kunde inte läsa Food')+' · '+error.message;
  if(root.querySelector('#filter-menu[open]'))render();
 }
}
function reloadLayers(){
 layers=readLayers(state.filters,key=>localStorage.getItem(key));loadRecipes();
}
function setFilters(next,target){
 state.filters=next;
 if(!next.includes('meals')&&find(state.expanded)?.slot)state.expanded='';
 reloadLayers();save();render();
 const menu=root.querySelector('#filter-menu');
 menu.open=true;
 (menu.querySelector(target)||menu.querySelector('summary')).focus({preventScroll:true});
}
window.addEventListener('storage',event=>{
 if(state.filters.some(name=>peerKeys[name]?.includes(event.key)||(!event.key&&peerKeys[name]))){reloadLayers();render();}
});
document.addEventListener('visibilitychange',()=>{
 if(!document.hidden&&state.filters.length){reloadLayers();render();}
});
let sourcesOpen=false,searchOpen=state.searchOpen??!!state.query,notice='',undo=null,confirmDelete='',busy='',errors={},rangeDays=Number.isInteger(state.rangeDays)&&state.rangeDays>=92?state.rangeDays:92;
let picking='',pickerMonth='',optionalFields=new Set(),fullscreenError='';
const editHistory=new Map();
const google=new GoogleCalendar(()=>{if(google.sources.length){const known=state.knownSources||[];const discovered=google.sources.filter(s=>!known.includes(s.id));if(discovered.length){state.selected=[...new Set([...state.selected,...discovered.filter(s=>s.selected!==false).map(s=>s.id)])];state.knownSources=[...new Set([...known,...discovered.map(s=>s.id)])];save();}}render();});
const esc=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const attr=(s)=>esc(s);
function storageWarning(){
 if(!storageError)return '';
 return esc(message(storageError))+
  (rawBackup?`<button data-action="raw-backup">${ui('Download original storage','Hämta ursprungliga data')}</button>`:'')+
  `<button data-action="retry-store">${locked?ui('Retry opening local events','Försök öppna lokala händelser igen'):ui('Retry saving','Försök spara igen')}</button>`;
}
function save(){if(locked)return false;try{localStorage.setItem(KEY,JSON.stringify(state));storageError='';return true;}catch(e){storageError=`Changes could not be stored on this browser: ${e.message}. Export a backup before leaving.`;const warning=document.querySelector('#storage-warning');
 if(warning){warning.className='message error';warning.innerHTML=storageWarning();}return false;}}
const sources=()=>[localSource,...google.sources];
const source=id=>sources().find(s=>s.id===id);
const sourceName=id=>source(id)?.name||(id==='google-default'?ui('Choose calendar','Välj kalender'):ui('Unavailable Google calendar','Otillgänglig Google-kalender'));
const color=id=>/^#[\da-f]{6}$/i.test(source(id)?.color||'')?source(id).color:'#65708a';
function events(){const drafts=new Map(state.drafts.map(e=>[e.id,e]));return [...state.events,...google.events.map(e=>drafts.get(e.id)||e),...state.drafts.filter(e=>!google.events.some(g=>g.id===e.id))].filter((e,i,a)=>a.findIndex(v=>v.id===e.id)===i);}
const visible=()=>events().filter(e=>!e.reviewRequired&&(e.slot?state.filters.includes('meals'):
 (state.selected.includes(e.source)||e.id===state.expanded||state.drafts.some(d=>d.id===e.id)))).concat(layers.events);
const find=id=>events().find(e=>e.id===id);
function summaryEnd(e){try{return e.allDay?e.endDate:Temporal.PlainDateTime.from(`${e.endDate}T${e.endTime}`).toZonedDateTime(e.zone).toInstant().subtract({nanoseconds:1}).toZonedDateTimeISO(zone()).toPlainDate().toString();}catch{return e.endDate;}}
function update(e){if(e.source==='local'&&!e.remoteId&&!e.reviewRequired){state.events=state.events.filter(v=>v.id!==e.id).concat(e);state.drafts=state.drafts.filter(v=>v.id!==e.id);}else{state.events=state.events.filter(v=>v.id!==e.id);state.drafts=state.drafts.filter(v=>v.id!==e.id).concat(e);}save();}
function range(){return windowFor(state.view,monthStart(state.month),rangeDays,searchOpen?state.searchPage:0);}
function scrollKey(){return searchOpen?'search-'+state.view:state.view;}
function toggleSearch(open){
 retainScroll();searchOpen=state.searchOpen=open;state.searchPage=0;inspection=null;
 save();render();window.scrollTo(0,state.scrolls[scrollKey()]||0);
 root.querySelector(open?'#search':'#view-menu>summary')?.focus({preventScroll:true});
 if(google.connected)refresh();
}
function refresh(){google.refresh(range());}
function retainScroll(){state.scrolls[scrollKey()]=window.scrollY;save();}
function changeView(view){retainScroll();state.view=view;if(view==='week'&&monthStart(state.day)!==state.month){state.day=state.month;state.expanded='';}save();render();window.scrollTo(0,state.scrolls[view]||0);if(google.connected)refresh();}
function navigate(n){retainScroll();if(state.view==='week'){state.day=plus(state.day,n*7);state.month=monthStart(state.day);state.expanded='';}else state.month=monthStart(monthMove(state.month,n));save();render();if(google.connected)refresh();}
function selectDay(d){
 const old=state.month;
 state.day=d;state.month=monthStart(d);state.expanded='';picking='';inspection=null;save();render();
 if(google.connected&&old!==state.month)refresh();
}
function collapseEvent(){
 const id=state.expanded,restore=inspection?.id===id&&Math.abs(window.scrollY-inspection.after)<2?inspection.before:null;
 inspection=null;state.expanded='';picking='';optionalFields.clear();save();render();
 if(restore!==null)window.scrollTo(0,restore);
 root.querySelector(`[data-event="${CSS.escape(id)}"] .event-summary`)?.focus({preventScroll:true});
}
function add(day=state.view==='agenda'?today():state.day,slot=''){
 if(locked)return;
 const d=destination(state.preference,sources(),state.selected),e=newEvent(day,slot?'local':d.id);
 if(slot){
  if(!availableSlots(state.events,day).includes(slot))return;
  Object.assign(e,{slot,startTime:slot==='lunch'?'12:30':'19:00',endTime:slot==='lunch'?'13:30':'20:00',endDate:day});
 }else if(source(d.id))state.selected=[...new Set([...state.selected,d.id])];
 if(!slot&&d.fallback){
  const key=JSON.stringify([google.connected,...google.sources.map(s=>[s.id,s.writable,s.primary]).sort()]);
  if(key!==state.acknowledgedFallback){
   fallbackKey=key;undo=null;
   notice=()=>d.ambiguous?ui('Several Google calendars. This browser only.','Flera Google-kalendrar. Bara i den här webbläsaren.'):
    ui('No writable Google calendar. This browser only.','Ingen skrivbar Google-kalender. Bara i den här webbläsaren.');
  }
 }
 newLocal=e.source==='local'?e.id:'';picking='';pickerMonth='';optionalFields.clear();
 update(e);state.expanded=e.id;save();render();
 requestAnimationFrame(()=>{
  const row=root.querySelector(`[data-event="${CSS.escape(e.id)}"]`);
  row?.scrollIntoView({block:'nearest'});row?.querySelector('[data-field="title"]')?.focus({preventScroll:true});
 });
}
function download(content,name,type='application/json'){const a=document.createElement('a'),url=URL.createObjectURL(new Blob([content],{type}));a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);}
function backup(){const {events,drafts,version}=state,book={events,drafts,version};download(JSON.stringify({...book,exportedAt:new Date().toISOString()},null,2),`calendars-${today()}.json`);}
function options(e){let list=sources().filter(s=>s.writable);if(!list.some(s=>s.id===e.source))list=[{id:e.source,name:sourceName(e.source)},...list];return list.map(s=>`<option value="${attr(s.id)}" ${e.source===s.id?'selected':''}>${esc(s.name)}</option>`).join('');}
function localActions(e){
 if(e.reviewRequired)return `<button data-action="remove">${ui('Discard','Förkasta')}</button><button class="primary" data-action="approve" ${problem(e)?'disabled':''}>${ui('Save event','Spara händelse')}</button>`;
 return `${editHistory.has(e.id)?`<button data-action="undo-edit">${ui('Undo edit','Ångra redigering')}</button>`:''}
 ${e.id===newLocal&&!e.slot?`<button data-action="remove">${ui('Discard','Förkasta')}</button>`:''}
 ${!e.slot&&!problem(e)?`<button data-action="another">${ui('+ Event','+ Händelse')}</button>`:''}
 <button class="done" data-action="collapse">${e.id===newLocal&&!e.slot?ui('Keep slot','Behåll tid'):ui('Done','Klar')}</button>`;
}
function eventRow(e){
 if(layerOf(e)&&(!e.slot||e.id!==state.expanded))return layerRow(e);
 if(e.slot)return mealEditor(e);
 const expanded=e.id===state.expanded,s=source(e.source),pending=state.drafts.some(d=>d.id===e.id),readonly=e.recurring||!!s&&!s.writable,unavailable=!s||!google.connected;
 const original=movedFrom(e),firstDay=displayDay(e),lastDay=summaryEnd(e),span=e.startDate!==e.endDate&&firstDay!==lastDay?`${friendly(firstDay)} – ${friendly(lastDay)}`:'';
 const lockedEdit=e.createId||busy===e.id;
 const destinationPill=!readonly&&!e.remoteId&&!busy&&!e.createId,chooseDestination=destinationPill&&(sources().filter(s=>s.writable).length>1||!s);
 let html=`<article class="event" data-event="${attr(e.id)}" style="--source:${color(e.source)}">`;
 if(!expanded)return html+`<button class="event-summary" data-action="expand" data-id="${attr(e.id)}" aria-expanded="false"><span class="time ${e.allDay?'all-day-time':''}">${e.allDay?ui('All day','Hela dagen'):esc(e.startTime)}${e.allDay?'':`<small>${esc(e.endTime)}</small>`}</span><span><strong>${esc(e.title.trim()||ui('Untitled event','Namnlös händelse'))}</strong><span class="meta">${esc(sourceName(e.source))}${e.reviewRequired?ui(' · review before saving',' · granska före sparande'):pending?ui(' · unsent draft',' · oskickat utkast'):''}${e.recurring?ui(' · repeats',' · återkommande'):''}${s&&!s.writable?ui(' · read-only',' · skrivskyddad'):''}</span>${span?`<span class="meta span-dates">${esc(span)}</span>`:''}${e.location?`<span class="meta location-summary">${esc(e.location)}</span>`:''}</span></button></article>`;
 html+=`<div class="event-head">${chooseDestination?`<select class="source-name source-picker" data-field="source" aria-label="${ui('Event destination','Händelsens kalender')}">${options(e)}</select>`:`<span class="source-name ${destinationPill?'destination-pill':''}"><i class="dot"></i>${esc(sourceName(e.source))}${pending&&!destinationPill&&!e.reviewRequired?ui(' · unsent draft',' · oskickat utkast'):''}</span>`}${!readonly&&!lockedEdit?`<details class="event-menu"><summary aria-label="${ui('Event options','Händelsealternativ')}">${icon('more')}</summary><div class="popover">${e.source==='local'&&!e.reviewRequired?`<button data-action="duplicate">${ui('Copy event','Kopiera händelse')}</button>`:''}${!e.allDay&&!optionalFields.has('zone')&&e.zone===zone()?`<button data-action="optional" data-field-name="zone">${ui('Time zone','Tidszon')}</button>`:''}${!e.createId?`<button class="danger" data-action="remove">${e.remoteId?ui('Delete from Google','Ta bort från Google'):e.source==='local'&&!e.reviewRequired?ui('Delete event','Ta bort händelse'):ui('Delete draft','Ta bort utkast')}</button>`:''}</div></details>`:''}${e.source!=='local'||e.reviewRequired||readonly?`<button data-action="collapse" aria-label="${ui('Collapse event','Fäll ihop händelsen')}">${icon('up')}</button>`:''}</div>`;
 if(readonly){html+=`<div class="read-only"><h3>${esc(e.title.trim()||ui('Untitled event','Namnlös händelse'))}</h3><p>${esc(e.startDate)}${e.startDate!==e.endDate?` → ${esc(e.endDate)}`:''} · ${e.allDay?ui('All day','Hela dagen'):`${esc(e.startTime)}–${esc(e.endTime)} · ${esc(e.zone)}`}</p>${original?`<p>${ui('Moved from','Flyttad från')} ${esc(original)}</p>`:''}${e.location?`<p>${esc(e.location)}</p>`:''}${e.notes?`<p style="white-space:pre-wrap">${esc(e.notes)}</p>`:''}<p>${e.recurring?ui('Repeating events are shown as occurrences. Edit their series or occurrence in Google Calendar.','Återkommande händelser visas som enskilda tillfällen. Redigera serien eller tillfället i Google Kalender.'):ui('This source is read-only.','Kalendern är skrivskyddad.')}</p>${/^https:\/\/(?:calendar\.google\.com\/|www\.google\.com\/calendar\/)/.test(e.link||'')?`<a href="${attr(e.link)}" target="_blank" rel="noopener noreferrer">${ui('Open in Google Calendar ↗','Öppna i Google Kalender ↗')}</a>`:''}</div>`;return html+'</article>';}
 if(e.reviewRequired)html+=`<div class="review">${ui('Review before saving','Granska före sparande')}${e.photoWarnings?`<p>${esc(e.photoWarnings)}</p>`:''}</div>`;
 html+=`<div class="editor"><fieldset class="editable-fields" ${lockedEdit?'disabled':''}><input class="event-title" data-field="title" aria-label="${ui('Event title','Händelsens titel')}" placeholder="${ui('Event title','Händelsens titel')}" value="${attr(e.title)}" ${e.createId?'disabled':''}><div class="timeline">`;
 for(const [index,endpoint] of ['start','end'].entries()){
  html+=`<div class="stop ${endpoint}"><button class="date-chip" data-action="picker" data-picker="${endpoint}Date" aria-label="${endpoint==='start'?ui('Start date','Startdatum'):ui('End date','Slutdatum')}" aria-expanded="${picking===endpoint+'Date'}">${esc(friendly(e[endpoint+'Date']))}</button>${e.allDay?'':`<button class="time-chip" data-action="picker" data-picker="${endpoint}Time" aria-label="${endpoint==='start'?ui('Start time','Starttid'):ui('End time','Sluttid')}" aria-expanded="${picking===endpoint+'Time'}">${esc(e[endpoint+'Time']||ui('Choose time','Välj tid'))}</button>`}${index?`<small class="duration">${esc(lengthLabel(e))}</small>`:''}</div>`;
  if(picking.startsWith(endpoint))html+=`<div class="picker-stop ${endpoint}">${picking.endsWith('Date')?datePicker(e,picking,pickerMonth||pickerDate(e[picking],state.day)):timePicker(e,picking)}</div>`;
 }
 html+='</div>';
 const validation=calendarProblem(e),visibleValidation=validation&&(e.reviewRequired||validation!=='Enter an event title.')?validation:'';
 html+=`<p class="inline-validation" data-validation role="status" ${visibleValidation?'':'hidden'}>${esc(message(visibleValidation))}</p>`;
 html+=`<div class="chips"><button data-action="all-day" role="checkbox" aria-checked="${e.allDay}">${e.allDay?'✓ ':''}${ui('All day','Hela dagen')}</button>${['location','notes'].filter(f=>!e[f]&&!optionalFields.has(f)).map(f=>`<button data-action="optional" data-field-name="${f}">+ ${f==='notes'?ui('Notes','Anteckningar'):ui('Location','Plats')}</button>`).join('')}</div>`;
 for(const f of ['location','notes','zone'])if((f!=='zone'&&e[f])||optionalFields.has(f)||(f==='zone'&&!e.allDay&&e.zone!==zone()))html+=f==='notes'?`<textarea class="soft-field" data-field="notes" aria-label="${ui('Notes','Anteckningar')}" placeholder="${ui('Notes','Anteckningar')}" rows="2">${esc(e.notes)}</textarea>`:`<input class="soft-field" data-field="${f}" aria-label="${f==='zone'?ui('Time zone','Tidszon'):ui('Location','Plats')}" placeholder="${f==='zone'?ui('Time zone','Tidszon'):ui('Location','Plats')}" value="${attr(e[f])}">`;
 html+='</fieldset>';
 if(e.source!=='local'&&unavailable&&!(e.source==='google-default'&&google.connected))html+=`<div class="message">${e.source==='google-default'?(google.clientId?ui('Connect and choose a writable calendar, or keep this event on this browser.','Anslut och välj en kalender som går att redigera eller spara händelsen i webbläsaren.'):ui('Google sign-in is not configured. This draft stays here until you choose a calendar.','Inloggning med Google är inte konfigurerad. Utkastet finns kvar här tills du väljer en kalender.')):ui('The original Google calendar is unavailable. Reconnect to keep this destination. Your edits stay here.','Den ursprungliga Google-kalendern är otillgänglig. Anslut igen för att behålla den. Ändringarna finns kvar här.')}${google.clientId?`<button data-action="connect">${ui('Connect Google','Anslut Google')}</button>`:` <a href="#google-setup" data-action="setup">${ui('Google setup','Google-inställningar')}</a>`}${!e.remoteId&&!lockedEdit?`<button data-action="keep-local">${ui('Use on this browser','Spara i webbläsaren')}</button>`:''}</div>`;
 if(e.source==='google-default'&&google.connected){
  const choice=destination(null,sources(),state.selected);
  html+=`<div class="message">${ui('Choose a calendar above.','Välj en kalender ovan.')} ${!choice.fallback?`<button data-action="use-google-default">${ui('Use','Använd')} ${esc(sourceName(choice.id))}</button>`:choice.ambiguous?'':ui('No writable Google calendar is available.','Det finns ingen Google-kalender som går att redigera.')}</div>`;
 }
 if(errors[e.id])html+=`<div class="message error" role="alert">${esc(message(errors[e.id]))}</div>`;
 html+=`<div class="actions">`;
 if(pending&&e.source!=='google-default'&&e.source!=='local')html+=`<button class="primary" data-action="send" ${busy||!google.connected||!s?.writable?'disabled':''}>${busy===e.id?ui('Working…','Arbetar…'):e.createId?ui('Check Google outcome','Kontrollera resultatet hos Google'):`${e.remoteId?ui('Update','Uppdatera'):ui('Add to','Lägg till i')} ${esc(sourceName(e.source))}`}</button>`;

 if(pending&&e.remoteId&&!lockedEdit)html+=`<button data-action="discard">${ui('Discard unsent edits','Förkasta oskickade ändringar')}</button>`;
 if(e.source==='local')html+=localActions(e);
 html+='</div>';
 if(e.createId)html+=`<div class="message">${ui('An earlier Google add may have succeeded. Check its outcome before editing or removing this draft. This reuses the same event ID and will not add a duplicate.','Händelsen kan redan ha lagts till hos Google. Kontrollera resultatet innan du redigerar eller tar bort utkastet. Samma händelse-ID används för att undvika dubbletter.')}</div>`;
 if(confirmDelete===e.id)html+=`<div class="message">${ui('Delete','Ta bort')} “${esc(e.title)}” ${ui('from','från')} ${esc(sourceName(e.source))}? <button data-action="confirm-remove">${ui('Delete event','Ta bort händelse')}</button><button data-action="cancel-remove">${ui('Keep event','Behåll händelse')}</button></div>`;
 return html+'</div></article>';
}
function mealEditor(e){
 const issue=errors[e.id]||calendarProblem(e);
 return `<article class="event meal-editor" data-event="${attr(e.id)}" style="--source:${layerColor.meals}">
 <div class="event-head">${layerIcon('meals')}<strong>${slotName(e.slot)}</strong>
 <button data-action="remove" class="danger">${ui('Remove meal','Ta bort måltid')}</button></div>
 <div class="editor"><input class="event-title" data-field="title" value="${attr(e.title)}" aria-label="${ui('Meal','Måltid')}" placeholder="${recipes.length?ui('Find or write a meal','Sök eller skriv en måltid'):ui('Write my own','Skriv eget')}">
 <div class="stop"><button class="date-chip" data-action="picker" data-picker="startDate" aria-label="${ui('Meal date','Måltidsdatum')}" aria-expanded="${picking==='startDate'}">${esc(friendly(e.startDate))}</button>
 <button class="time-chip" data-action="picker" data-picker="startTime" aria-label="${ui('Meal time','Måltidstid')}" aria-expanded="${picking==='startTime'}">${esc(e.startTime)} – ${esc(e.endTime)}</button></div>
 ${picking==='startDate'?datePicker(e,picking,pickerMonth):picking==='startTime'?timePicker(e,picking):''}
 <p class="inline-validation" data-validation role="status" ${issue?'':'hidden'}>${esc(message(issue))}</p>
 <div class="suggestions">${!e.title?suggestions(recipes,''):''}</div><div class="actions">${localActions(e)}</div></div></article>`;
}
function monthHtml(list){
 const projections=list.filter(layerOf);
 list=list.filter(e=>!layerOf(e)&&state.selected.includes(e.source));
 const first=monday(state.month),last=plus(monthMove(state.month,1),-1),count=date(last).since(date(first)).days>=35?42:35;
 const viewport=window.visualViewport?.height||window.innerHeight,keyboard=window.innerHeight-viewport>160,oneWeek=keyboard||viewport-60<(state.filters.length?390:(count/7)*(state.view==='compact'?56:46)+96+72+72);
 const space=viewport-60-96-72-170-(projections.length?18*(count/7):0)-(layers.weather?36:0);
 const lanes=state.view==='compact'?0:oneWeek?4:Math.max(1,Math.min(4,Math.floor((space/(count/7)-30)/16)));
 let html=`<div class="month ${lanes?'':'compact'}" style="--lanes:${lanes}" aria-label="${ui('Month calendar','Månadskalender')}"><div class="month-weekdays"><span class="weekday">${ui('Wk','V.')}</span>${weekdays().map(s=>`<span class="weekday">${s}</span>`).join('')}</div>`;
 let starts=Array.from({length:count/7},(_,i)=>plus(first,i*7));if(oneWeek)starts=starts.filter(d=>d===monday(state.day));if(!starts.length)starts=[first];
 for(const start of starts){
  const layout=monthWeekLayout(list,start,lanes||2,!!lanes),barred=new Set(layout.placed.map(p=>p.event.id));
  const occurrences=monthWeekLayout(projections,start,0).spans;
  const markers=Array.from({length:7},(_,i)=>{
   const d=plus(start,i);
   return [...new Set(occurrences.filter(s=>s.first<=d&&s.last>=d).map(s=>layerOf(s.event)))];
  });
  const markerSpace=18*Math.ceil(Math.max(...markers.map(names=>names.length))/2);
  const weather=Array.from({length:7},(_,i)=>lanes&&layers.weather?.days[plus(start,i)]);
  html+=`<div class="month-row" style="--markers:${markerSpace}px;--forecast:${weather.some(Boolean)?18:0}px"><span class="weeknum" aria-label="${ui('ISO week','ISO-vecka')} ${isoWeek(start)}">${isoWeek(start)}</span><div class="week-strip">`;
  for(let i=0;i<7;i++){
   const d=plus(start,i),dots=layout.spans.filter(s=>!barred.has(s.event.id)&&s.first<=d&&s.last>=d);
   html+=`<button class="day ${d===state.day?'chosen':''} ${d===today()?'today-date':''} ${monthStart(d)!==state.month?'outside':''}" data-action="day" data-day="${d}" aria-label="${attr(dateLabel(d,{weekday:'long',day:'numeric',month:'long',year:'numeric'}))}${[...markers[i].map(m=>layerNames()[m]),weatherLabel(weather[i])].filter(Boolean).map(s=>', '+attr(s)).join('')}${layout.counts[i]?`, ${layout.counts[i]} ${layout.counts[i]===1?ui('event','händelse'):ui('events','händelser')}`:''}" aria-pressed="${d===state.day}"><span class="number">${date(d).day}</span>${monthWeather(weather[i])}${!lanes?`<span class="dots">${dots.slice(0,4).map(s=>`<i class="dot" style="--source:${color(s.event.source)}"></i>`).join('')}</span>`:layout.hidden[i]?`<small class="more-count">+${layout.hidden[i]}</small>`:''}${markerRow(markers[i])}</button>`;
  }
  for(const p of layout.placed){const c=color(p.event.source),solid=p.event.allDay||p.multi;html+=`<span aria-hidden="true" class="month-span ${solid?'solid':''} ${p.opensLeft?'opens-left':''} ${p.opensRight?'opens-right':''}" style="--source:${c};--mark:${onColor(c)};--first:${p.first};--span:${p.last-p.first+1};--lane:${p.lane}">${lanes?esc(p.event.title.trim()||ui('Untitled','Utan titel')):''}</span>`;}
  html+='</div></div>';
 }
 return html+'</div>';
}
function weekHtml(list){
 list=list.filter(e=>layerOf(e)||state.selected.includes(e.source));
 const start=monday(state.day);
 const weather=Array.from({length:7},(_,i)=>layers.weather?.days[plus(start,i)]);
 const wetHours=weather.flatMap(day=>day?.hours.flatMap((mm,h)=>mm?[h*60]:[])||[]);
 const hasWeather=weather.some(Boolean);
 const blocks=weekBlocks(list.map(e=>e.title.trim()?e:{...e,title:ui('Untitled','Utan titel')}),start),min=Math.min(360,...wetHours,...blocks.map(b=>Math.floor(b.start/60)*60)),max=Math.max(1260,Math.min(1440,Math.floor((Math.max(1200,...wetHours.map(h=>h+60),...blocks.map(b=>b.end))+119)/60)*60));
 const viewport=window.visualViewport?.height||window.innerHeight,typing=window.innerHeight-viewport>160,height=typing?118:Math.max(160,viewport-284),bodyHeight=height-(hasWeather?60:42);
 const allDay=monthWeekLayout(list.filter(e=>e.allDay&&!layerOf(e)),start,list.filter(e=>e.allDay).length).placed,rows=Math.max(0,...allDay.map(p=>p.lane+1)),laneHeight=rows?Math.min(32,bodyHeight*.3/rows):0,allDayHeight=rows*laneHeight,axisHeight=Math.max(1,bodyHeight-allDayHeight-16),labelStep=Math.max(1,Math.ceil(17/(axisHeight/(max-min)*60)));
 let html=`<section class="week week-schedule ${hasWeather?'has-weather':''}" aria-label="${ui('Week timetable','Veckoschema')}" style="--week-height:${height}px;--stage-height:${bodyHeight}px;--all-day-height:${allDayHeight}px"><div class="week-days"><small class="weekday">${ui('Wk','V.')}<br>${isoWeek(start)}</small>${Array.from({length:7},(_,i)=>{const d=plus(start,i);return `<button data-action="day" data-day="${d}" aria-label="${dateLabel(d,{weekday:'long',day:'numeric',month:'long',year:'numeric'})}${weather[i]?', '+attr(weatherLabel(weather[i])):''}${list.some(e=>e.layer==='meditation'&&e.startDate===d)?', '+layerNames().meditation:''}" aria-pressed="${d===state.day}"><small>${weekdays()[i]}</small><span class="week-number ${d===today()?'today-date':''}">${date(d).day}</span>${monthWeather(weather[i])}${list.some(e=>e.layer==='meditation'&&e.startDate===d)?layerIcon('meditation'):''}</button>`;}).join('')}</div><div class="week-stage">`;
 for(let i=0;i<7;i++)html+=`<button class="week-column ${plus(start,i)===state.day?'chosen':''}" style="--column:${i}" data-action="day" data-day="${plus(start,i)}" aria-label="${ui('Select','Välj')} ${dateLabel(plus(start,i),{weekday:'long',day:'numeric',month:'long',year:'numeric'})}"></button>`;
 if(rows){html+=`<small class="all-day-axis">${ui('All<br>day','Hela<br>dagen')}</small>`;for(const p of allDay){const e=p.event,c=color(e.source);html+=`<button class="week-all-day" style="--source:${c};color:${onColor(c)};--first:${p.first};--span:${p.last-p.first+1};top:${p.lane*laneHeight+2}px;height:${Math.max(1,laneHeight-4)}px" data-lane="${p.lane}" data-action="week-event" data-id="${attr(e.id)}" data-day="${plus(start,p.first)}" aria-label="${attr(e.title)}, ${ui('all day','hela dagen')}">${esc(e.title||ui('Untitled','Utan titel'))}</button>`;}}
 html+=`<div class="week-body" style="height:${axisHeight}px">`;
 html+=weather.map((day,i)=>weekRain(day,i,min,max)).join('');
 for(let m=min;m<=max;m+=60){const hour=m/60,show=hour===min/60||hour===max/60||((hour-min/60)%labelStep===0&&max/60-hour>=labelStep);html+=`<div class="hour" style="top:${(m-min)/(max-min)*100}%">${show?`<span>${String(hour).padStart(2,'0')}</span>`:''}</div>`;}
 for(const b of blocks){const e=b.event,contentHeight=(b.end-b.start)/(max-min)*axisHeight-6,clockHeight=b.lanes>1?22:11,showClock=contentHeight>=clockHeight+12,titleLines=Math.max(0,Math.min(4,Math.floor((contentHeight-(showClock?clockHeight:0))/12)));html+=`<button class="week-event ${layerOf(e)?'week-layer':''}" style="--source:${layerColor[layerOf(e)]||color(e.source)};top:${(b.start-min)/(max-min)*100}%;height:calc(${(b.end-b.start)/(max-min)*100}% - 2px);left:calc(${(b.day+b.lane/b.lanes)/7*100}% + 1px);width:calc(${100/7/b.lanes}% - 2px);--title-lines:${titleLines}" data-action="week-event" data-id="${attr(e.id)}" data-day="${plus(start,b.day)}" data-start="${b.start}" data-end="${b.end}" aria-label="${attr(`${e.title}, ${plus(start,b.day)}, ${e.startTime} ${ui('to','till')} ${e.endTime}`)}">${layerOf(e)?layerIcon(layerOf(e)):showClock?`<small>${String(Math.floor(b.start/60)).padStart(2,'0')}:${b.lanes>1?'<br>':''}${String(b.start%60).padStart(2,'0')}</small>`:''}${titleLines&&(!layerOf(e)||contentHeight>34)?`<span>${esc(e.title||ui('Untitled','Utan titel'))}</span>`:''}</button>`;}
 return html+'</div></div></section>';
}
// A tap just beside a short, crowded appointment reveals the matching agenda
// rows. An actual hit always opens the chosen event directly.
function revealCrowdedHour(control,ev){
 if(!ev.detail||!control.classList.contains('week-column'))return false;
 const day=control.dataset.day,body=root.querySelector('.week-body').getBoundingClientRect();
 if(ev.clientY<body.top||ev.clientY>body.bottom)return false;
 const blocks=[...root.querySelectorAll(`.week-event[data-day="${day}"]`)];
 let nearest=null,distance=7;
 for(const block of blocks){
  const r=block.getBoundingClientRect();
  if(r.height>12||ev.clientX<r.left-2||ev.clientX>r.right+2)continue;
  const delta=Math.max(0,r.top-ev.clientY,ev.clientY-r.bottom);
  if(delta<=6&&delta<distance){nearest=block;distance=delta;}
 }
 if(!nearest)return false;
 const hour=Math.floor(Number(nearest.dataset.start)/60)*60;
 const nearby=blocks.filter(b=>Number(b.dataset.start)<hour+60&&Number(b.dataset.end)>hour);
 if(nearby.length<2)return false;
 const starts=nearby.filter(b=>Number(b.dataset.start)>=hour);
 const ids=(starts.length>=2?starts:nearby).map(b=>b.dataset.id);
 selectDay(day);
 root.querySelector(`[data-event="${CSS.escape(ids[0])}"]`)?.scrollIntoView({block:'start'});
 return true;
}
function sourcePanel(){
 const list=sources(),groups=[['Offline',list.filter(s=>!s.google)],[ui('Google calendars','Google-kalendrar'),list.filter(s=>s.google)]];
 return `<section class="sources" aria-label="${ui('Calendars and backup','Kalendrar och säkerhetskopiering')}">
 ${groups.filter(([,group])=>group.length).map(([name,group])=>`<h3 class="source-group">${name}</h3>${group.map(s=>`<div class="source-row" style="--source:${color(s.id)}"><label><input type="checkbox" data-source="${attr(s.id)}" ${state.selected.includes(s.id)?'checked':''}><span>${esc(s.name)}${s.writable?'':`<small>${ui('Read-only','Skrivskyddad')}</small>`}</span></label></div>`).join('')}`).join('')}
 <label class="destination-setting">${ui('New events','Nya händelser')}
 <select id="new-destination" aria-label="${ui('Default new-event destination','Förvald kalender för nya händelser')}">
 <option value="" ${state.preference===null?'selected':''}>${ui('Google Calendar · automatic','Google Kalender · automatiskt')}</option>
 ${list.filter(s=>s.writable).map(s=>`<option value="${attr(s.id)}" ${state.preference===s.id?'selected':''}>${esc(s.name)}</option>`).join('')}
 ${state.preference&&!source(state.preference)?`<option selected value="${attr(state.preference)}">${sourceName(state.preference)}</option>`:''}</select></label>
 <div class="connection"><div class="actions">
 ${google.clientId?`<button data-action="connect">${google.connected?ui('Reconnect Google','Återanslut Google'):ui('Connect Google','Anslut Google')}</button>`:''}
 ${google.connected?`<button data-action="refresh">${ui('Refresh Google','Uppdatera Google')}</button><button data-action="disconnect">${ui('Disconnect','Koppla från')}</button>`:''}</div>
 <p class="quiet" role="status">${esc(message(google.status))}</p>
 <details class="setup" id="google-setup"><summary>${ui('Google calendar settings','Inställningar för Google Kalender')}${icon('up')}</summary>
 <p>${ui('Google connects directly from this browser. Reconnect after reloading or when access expires. Local events and unsent drafts stay here. There is no automatic phone sync.','Google ansluts direkt från webbläsaren. Anslut igen när sidan har laddats om eller åtkomsten har gått ut. Lokala händelser och oskickade utkast finns kvar här. Ingen automatisk synkronisering med telefonen görs.')}</p>
 <p><a href="https://github.com/ka2le/Calendars/blob/main/web/README.md#google-setup-not-configured-in-this-checkout" target="_blank" rel="noopener noreferrer">${ui('Google setup instructions ↗','Konfigurera Google ↗')}</a> · <a href="./privacy.html" target="_blank" rel="noopener">${ui('Privacy','Integritet')}</a></p></details></div>
 <div class="actions"><button data-action="backup">${ui('Export backup','Exportera säkerhetskopia')}</button>
 <button data-action="import">${ui('Import JSON / .ics','Importera JSON / .ics')}</button><input id="import-file" type="file" accept=".json,.ics,application/json,text/calendar" hidden>
 <button data-action="export-ics">${ui('Export local .ics','Exportera lokal .ics')}</button></div>
 <p class="quiet">${ui('Import merges with existing events. Repeating ICS series are skipped.','Importerade händelser läggs till i kalendern. Återkommande serier i .ics-filer hoppas över.')}</p>
 <details class="language" id="language"><summary>${ui('App language','Appspråk')}<span>${ui('English','Svenska')}</span>${icon('up')}</summary>
 <div role="radiogroup" aria-label="${ui('App language','Appspråk')}">
 ${[['en','English'],['sv','Svenska']].map(([tag,label])=>`<label lang="${tag}"><input type="radio" name="language" value="${tag}" ${document.documentElement.lang===tag?'checked':''}>${label}</label>`).join('')}</div></details>
 </section>`;
}
function friendlyHeading(day){
 try{return dateLabel(day,{weekday:'long',day:'numeric',month:'long',year:'numeric'});}
 catch{return day||ui('Choose date','Välj datum');}
}
function agendaHtml(list){
 let html=`<section class="agenda" aria-label="${ui('Agenda','Dagordning')}">`;
 const reviews=state.drafts.filter(e=>e.reviewRequired).map(eventRow).join('');
 const query=state.query.trim().toLocaleLowerCase();
 const matches=e=>!query||[e.title,e.notes,e.location,e.slot?slotName(e.slot):e.layer?layerNames()[e.layer]:sourceName(e.source)].join(' ').toLocaleLowerCase().includes(query);
 if(state.view==='agenda'||searchOpen){
  const {start,end}=range(),open=list.find(e=>e.id===state.expanded);
  const rows=list.filter(e=>{
   if(searchOpen&&((!layerOf(e)&&!state.selected.includes(e.source))||!matches(e)))return false;
   if(!searchOpen&&e.id===state.expanded)return true;
   const unlimited=!searchOpen&&(e.source==='local'||layerOf(e));
   return (unlimited||displayDay(e)<=end)&&(displayDay(e)>=start||onDay(e,start));
  }).sort((a,b)=>displayDay(a).localeCompare(displayDay(b))||agendaOrder(a,b));
  const outside=searchOpen&&open&&!rows.includes(open);
  if(!searchOpen)html+=`<div class="day-heading"><h2>${ui('Upcoming','Kommande')}</h2><button class="add" data-action="add">${ui('+ Event','+ Händelse')}</button></div>`;
  else {
   const names=[...sources().filter(s=>state.selected.includes(s.id)).map(s=>s.name),...state.filters.filter(s=>s!=='weather').map(s=>layerNames()[s])];
   const options={day:'numeric',month:'short',year:'numeric'};
   html+=`<div class="search-range"><button data-action="page" data-step="-1" aria-label="${ui('Earlier dates','Tidigare datum')}">‹</button>
    <div>${esc(dateLabel(start,options))} – ${esc(dateLabel(end,options))}<small>${esc(names.join(', '))}</small></div>
    <button data-action="page" data-step="1" aria-label="${ui('Later dates','Senare datum')}">›</button></div>`;
  }
  html+=reviews;
  let heading='';
  for(const e of rows){
   const d=displayDay(e)<start?start:displayDay(e);
   if(d!==heading){
    heading=d;html+=`<div class="upcoming-date ${d===today()?'is-today':''}"><h3>${d===today()?ui('Today · ','I dag · '):''}${esc(friendlyHeading(d))}</h3></div>`;
   }
   html+=eventRow(e);
  }
  if(!rows.length&&(!reviews||searchOpen))html+=`<p class="empty">${!state.selected.length&&!state.filters.some(f=>f!=='weather')?ui('Choose calendars to show.','Välj vilka kalendrar som ska visas.'):searchOpen?ui('No matches in this date range and selected calendars','Inga träffar för valda datum och kalendrar'):ui('No upcoming events in the searched dates','Inga kommande händelser under perioden')}</p>`;
  if(outside)html+=`<div class="upcoming-date outside-results"><h3>${ui('Open event · outside results','Öppen händelse · utanför sökresultatet')}</h3></div>`+eventRow(open);
  if(!searchOpen&&state.view==='agenda'&&google.connected&&google.sources.some(s=>state.selected.includes(s.id)))html+=`<p class="quiet">${ui('Google events through','Google-händelser till och med')} ${esc(dateLabel(end))}${!google.coverage?ui(' · Google results have not loaded.',' · Google-resultaten har inte lästs in.'):''}</p><button class="load-more" data-action="later">${ui('Show later events','Visa senare händelser')}</button>`;
 }else{
  const slots=state.filters.includes('meals')?availableSlots(state.events,state.day):[];
  const relative=state.day===today()?ui('Today, ','I dag, '):state.day===plus(today(),1)?ui('Tomorrow, ','I morgon, '):state.day===plus(today(),-1)?ui('Yesterday, ','I går, '):'';
  html+=`<div class="day-heading"><div><p class="day-relative">${relative}${esc(dateLabel(state.day,{weekday:'long'}))}</p>
   <h2>${esc(dateLabel(state.day,{day:'numeric',month:'long',...(date(state.day).year!==date(today()).year?{year:'numeric'}:{})}))}</h2>
   ${state.view==='week'||state.view==='month'?hourMenu(layers.weather,state.day):''}</div>
   ${mealMenu(slots)}<button class="add" data-action="add">${ui('+ Event','+ Händelse')}</button></div>`;
  const rows=list.filter(e=>onDay(e,state.day)||e.id===state.expanded).sort(agendaOrder);
  html+=reviews+(rows.length?rows.map(eventRow).join(''):reviews?'':`<p class="empty">${ui('No events','Inga händelser')}</p>`);
 }
 return html+'</section>';
}
// Only the sources panel replaces the working page. Keep the actual caller
// (including a draft's setup link) and its scroll position across Back/Done.
history.scrollRestoration='manual';
let caller='sources',callerScroll=state.scrolls[scrollKey()]||0;
function showSources(origin,record=true){
 if(!sourcesOpen){callerScroll=window.scrollY;retainScroll();}
 caller=origin;
 if(record)history.pushState({calendarsPanel:origin},'');
 sourcesOpen=true;render();window.scrollTo(0,0);
 const setup=root.querySelector('#google-setup');
 if(origin!=='sources'){setup.open=true;setup.querySelector('summary').focus();}
 else root.querySelector('.calendars-toggle').focus({preventScroll:true});
}
function returnToCalendar(){
 sourcesOpen=false;render();window.scrollTo(0,callerScroll);
 const target=caller==='sources'?'.calendars-toggle':caller==='draft'?'.event [data-action="setup"]':'.connection-card [data-action="setup"]';
 (root.querySelector(target)||root.querySelector('.calendars-toggle')).focus({preventScroll:true});
}
function closeSources(){
 if(history.state?.calendarsPanel)history.back();else returnToCalendar();
}
window.addEventListener('popstate',ev=>{
 if(ev.state?.calendarsPanel)showSources(ev.state.calendarsPanel,false);
 else if(sourcesOpen)returnToCalendar();
});
function render(){
 if(state.expanded!==newLocal)newLocal='';
 const openPanels=Array.from(root.querySelectorAll('.sources details[open],#filter-menu[open]'),el=>el.id);
 const focus=document.activeElement,focusId=focus?.closest('[data-event]')?.dataset.event,field=focus?.dataset.field,focusWheel=focus?.closest('[data-wheel]')?.dataset.wheel,selection=typeof focus?.selectionStart==='number'?[focus.selectionStart,focus.selectionEnd]:null,scroll=window.scrollY;
 const labels=viewLabels(),list=visible(),currentTitle=state.view==='week'?`${dateLabel(monday(state.day),{day:'numeric',month:'short'})} – ${dateLabel(plus(monday(state.day),6),{day:'numeric',month:'short'})} ${date(plus(monday(state.day),6)).year}`:dateLabel(state.month,{month:'long',year:'numeric'});
 root.innerHTML=`<div class="shell"><header class="top"><button class="calendars-toggle" data-action="sources" aria-expanded="${sourcesOpen}">${!sourcesOpen?`<span class="color-stack">${sources().filter(s=>state.selected.includes(s.id)).slice(0,4).map(s=>`<i style="background:${color(s.id)}"></i>`).join('')}</span>`:''}${sourcesOpen?ui('Done','Klar'):ui('Calendars','Kalendrar')}</button><span class="spacer"></span>${!sourcesOpen?filterMenu(state.filters,hiddenLayers,layers):''}<button class="today" data-action="today" aria-label="${ui('Go to today','Gå till i dag')}" ${state.day===today()&&state.month===monthStart(today())&&scroll<1?'hidden':''}>${date(today()).day}<span class="hint">${ui('Today','I dag')}</span></button>${!sourcesOpen?(searchOpen?`<button data-action="close-search">${ui('Close','Stäng')}</button>`:`<details id="view-menu"><summary aria-label="${ui('Calendar view','Kalendervy')}" title="${labels[state.view]}">${icon(state.view)}<span class="hint">${labels[state.view]}</span></summary><div class="popover">${Object.entries(labels).map(([v,label])=>`<button data-action="view" data-view="${v}" aria-pressed="${v===state.view}">${icon(v)}${label}</button>`).join('')}<button data-action="search">${ui('Search events','Sök händelser')}</button><button data-action="fullscreen" aria-pressed="${!!document.fullscreenElement}">${icon('fullscreen')}<span>${document.fullscreenElement?ui('Exit fullscreen','Avsluta helskärm'):ui('Fullscreen','Helskärm')}</span></button><p id="fullscreen-error" role="status">${esc(message(fullscreenError))}</p></div></details>`):''}</header><div id="storage-warning" class="${storageError?'message error':''}" role="alert">${storageWarning()}</div>${notice?`<div class="notice" role="status"><span>${esc(undo?`${undoLabel} ${ui('removed.','har tagits bort.')}`:typeof notice==='function'?notice():message(notice))}</span>${undo?`<button data-action="undo">${ui('Undo','Ångra')}</button>`:''}<button data-action="dismiss-notice">${ui('Dismiss','Stäng')}</button></div>`:''}${sourcesOpen?sourcePanel():`${searchOpen?`<div class="search"><input id="search" type="search" placeholder="${ui('Title, location or notes','Titel, plats eller anteckningar')}" aria-label="${ui('Search events','Sök händelser')}" value="${attr(state.query)}"></div>`:''}${state.view!=='agenda'&&!searchOpen?`<section class="calendar-card"><div class="nav"><h1>${esc(currentTitle)}</h1><button data-action="previous" aria-label="${state.view==='week'?ui('Previous week','Föregående vecka'):ui('Previous month','Föregående månad')}">‹</button><button data-action="next" aria-label="${state.view==='week'?ui('Next week','Nästa vecka'):ui('Next month','Nästa månad')}">›</button></div>${state.view==='week'?weekHtml(list):monthHtml(list)}</section>`:''}${google.loading?`<div class="notice" role="status">${ui('Reading Google calendars…','Läser in Google-kalendrar…')}</div>`:''}${google.connected&&!google.loading&&(!google.coverage||google.status.startsWith('Google calendars:'))?`<div class="message error">${esc(message(google.status))} <button data-action="refresh">${ui('Retry Google refresh','Försök uppdatera Google igen')}</button></div>`:''}${agendaHtml(list)}${!google.connected?`<div class="connection-card"><h3>${ui('Google calendars','Google-kalendrar')}</h3><p>${google.clientId?ui('Connect Google Calendar. Local events work offline.','Anslut Google Kalender. Lokala händelser fungerar offline.'):ui('Google sign-in is not configured. Local events work offline.','Inloggning med Google är inte konfigurerad. Lokala händelser fungerar offline.')}</p><button data-action="${google.clientId?'connect':'setup'}">${google.clientId?ui('Connect Google','Anslut Google'):ui('Google calendar settings','Inställningar för Google Kalender')}</button></div>`:''}`}</div>`;
 for(const id of openPanels){const panel=document.getElementById(id);if(panel)panel.open=true;}
 root.querySelector('.calendar-card')?.classList.toggle('week-card',state.view==='week');
 root.querySelector('.day-relative')?.classList.toggle('is-today',state.day===today());
 root.querySelector('.notice')?.classList.toggle('undo-notice',!!undo);
 const todayTile=root.querySelector('.today'),now=date(today()),months=['jan','feb','mar','apr','may','jun','jul','aug','sep','oct','nov','dec'],base=import.meta.env.BASE_URL;
 if(todayTile){todayTile.innerHTML=`<img alt="" src="${base}today-scenes/cal-bg-${String(now.month).padStart(2,'0')}-${months[now.month-1]}.svg"><img alt="" src="${base}today-dates/cal-date-${String(now.day).padStart(2,'0')}.svg"><span class="hint">${ui('Today','I dag')}</span>`;todayTile.hidden=sourcesOpen||(state.day===today()&&state.month===monthStart(today())&&scroll<1);}
 if(state.view!=='week'){const title=root.querySelector('.nav h1');if(title)title.innerHTML=`${esc(dateLabel(state.month,{month:'long'}))} <span class="month-year">${date(state.month).year}</span>`;}
 if(focusId&&field){const target=root.querySelector(`[data-event="${CSS.escape(focusId)}"] [data-field="${field}"]`);target?.focus({preventScroll:true});if(selection&&target?.setSelectionRange)try{target.setSelectionRange(...selection);}catch{}}
 else if(focusWheel)root.querySelector(`[data-wheel="${focusWheel}"]`)?.focus({preventScroll:true});
 else if(focus?.id==='search'){
  const target=root.querySelector('#search');target?.focus({preventScroll:true});if(selection)target?.setSelectionRange(...selection);
 }else if(focus?.closest('#filter-menu')){
  const target=focus.dataset.layer?`[data-layer="${focus.dataset.layer}"]`:'#filter-menu summary';
  root.querySelector(target)?.focus({preventScroll:true});
 }else if(sourcesOpen&&focus?.closest('.sources')){
  const target=focus.name==='language'?`[name="language"][value="${focus.value}"]`:focus.dataset.source?`[data-source="${CSS.escape(focus.dataset.source)}"]`:focus.id?'#'+focus.id:focus.closest('details')?'#'+focus.closest('details').id+'>summary':focus.dataset.action?`[data-action="${focus.dataset.action}"]`:'';
  if(target)root.querySelector(target)?.focus({preventScroll:true});
 }
 window.scrollTo(0,scroll);
 root.querySelectorAll('.wheel').forEach(w=>{const values=w.dataset.values.split(',').map(Number);w.scrollTop=values.indexOf(Number(w.getAttribute('aria-valuenow')))*40;w.addEventListener('scrollend',()=>{const v=values[Math.round(w.scrollTop/40)];if(v!==undefined&&v!==Number(w.getAttribute('aria-valuenow')))pickTime(w.dataset.wheel,v);});});
}
function removeLocal(e){
 const peers=[...root.querySelectorAll('.agenda [data-event]')].map(row=>find(row.dataset.event)).filter(Boolean);
 undoLabel=removalLabel(e,peers,e.id===newLocal);
 fallbackKey='';
 state.events=state.events.filter(v=>v.id!==e.id);state.drafts=state.drafts.filter(v=>v.id!==e.id);state.expanded='';undo=e;notice=`${e.title||ui('Event draft','Händelseutkast')} removed.`;save();render();setTimeout(()=>{if(undo?.id===e.id){undo=null;notice='';render();}},10000);}
function editEvent(e){
 const old=find(e.id);
 if(!old||JSON.stringify(e)===JSON.stringify(old))return;
 if(e.slot&&state.events.some(v=>v.id!==e.id&&v.slot===e.slot&&displayDay(v)===displayDay(e))){
  errors[e.id]=ui('A meal is already planned for this slot. Choose another date.','Den här måltiden är redan planerad. Välj ett annat datum.');return;
 }
 delete errors[e.id];newLocal='';inspection=null;
 if(old.source==='local'&&e.source==='local'&&!old.remoteId){
  const fields=['title','location','notes','zone','allDay'].filter(field=>old[field]!==e[field]);
  if(old.startDate!==e.startDate||old.startTime!==e.startTime)fields.push('start');else if(old.endDate!==e.endDate||old.endTime!==e.endTime)fields.push('end');
  const key=fields.join(','),at=Date.now(),history=editHistory.get(e.id)||[],last=history.at(-1);
  if(last&&last.fields===key&&at-last.at>=0&&at-last.at<=900)last.at=at;
  else history.push({before:{...old},fields:key,at});
  editHistory.set(e.id,history.slice(-50));
 }
 update(e);
}
function pickTime(part,value){const e=find(state.expanded);if(!e||!picking.endsWith('Time')||e.createId)return;const t=pickerTime(e[picking]).split(':');t[part==='Hour'?0:1]=String(value).padStart(2,'0');editEvent(changedTime(e,picking,t.join(':')));render();root.querySelector(`[data-wheel="${part}"]`)?.focus({preventScroll:true});}
async function send(e){
 if(problem(e)){errors[e.id]=problem(e);render();return;}
 if(busy)return;busy=e.id;
 if(!e.remoteId&&!e.createId){e={...e,createId:crypto.randomUUID().replaceAll('-','').toLowerCase()};update(e);if(storageError){busy='';errors[e.id]='Store the stable write ID before sending. Export a backup and free browser storage first.';render();return;}}
 const sent={...e};delete errors[e.id];render();
 try{const g=await google.write(sent),s=source(e.source);state.drafts=state.drafts.filter(v=>v.id!==e.id);google.events=google.events.filter(v=>v.id!==e.id&&v.remoteId!==g.id).concat(fromGoogle(g,s));state.expanded=`google:${s.id}:${g.id}`;notice='Google accepted the event.';save();}
 catch(error){errors[e.id]=error.message;}
 finally{busy='';render();}
}
root.addEventListener('click',async ev=>{
 const control=ev.target.closest('[data-action]');if(!control)return;const action=control.dataset.action,e=find(control.closest('[data-event]')?.dataset.event||control.dataset.id);
 if(action==='retry-store'){
  if(locked)location.reload();else {save();render();}return;
 }
 if(action==='hide-layers'){
  hiddenLayers={names:state.filters,scroll:window.scrollY};
  setFilters([],'[data-action="undo-layers"]');return;
 }
 if(action==='undo-layers'&&hiddenLayers){
  const {names,scroll}=hiddenLayers;hiddenLayers=null;
  setFilters(names,'[data-action="hide-layers"]');window.scrollTo(0,scroll);return;
 }
 if(action==='plan-meal'){add(state.day,control.dataset.slot);return;}
 if(action==='recipe'&&e?.slot){
  editEvent({...e,title:control.textContent});collapseEvent();return;
 }
 if(action==='page'){
  state.searchPage+=Number(control.dataset.step);inspection=null;save();render();window.scrollTo(0,0);
  root.querySelector(`[data-action="page"][data-step="${control.dataset.step}"]`)?.focus({preventScroll:true});
  if(google.connected)refresh();return;
 }
 if(action==='setup'){ev.preventDefault();showSources(e?'draft':'setup');return;}
 if(action==='add')add();else if(action==='add-date')add(control.dataset.day);else if(action==='another')add(e.startDate);else if(action==='sources'){if(sourcesOpen)closeSources();else showSources('sources');}
 else if(action==='view'){picking='';changeView(control.dataset.view);document.querySelector('#view-menu>summary')?.focus({preventScroll:true});}
 else if(action==='picker'){if(e.createId)return;const picker=control.dataset.picker;picking=picking===picker?'':picker;pickerMonth=picking.endsWith('Date')?pickerDate(e[picking],state.day):'';document.activeElement?.blur();render();root.querySelector(`[data-picker="${picker}"]`)?.focus({preventScroll:true});}
 else if(action==='picker-month'){pickerMonth=monthStart(monthMove(pickerMonth,Number(control.dataset.step)));render();root.querySelector(`[data-action="picker-month"][data-step="${control.dataset.step}"]`)?.focus({preventScroll:true});}
 else if(action==='pick-date'){const picker=picking;editEvent(changedTime(e,picker,control.dataset.day));picking='';render();root.querySelector(`[data-picker="${picker}"]`)?.focus({preventScroll:true});}
 else if(action==='pick-time')pickTime(control.dataset.part,Number(control.dataset.value));
 else if(action==='length'){editEvent(withLength(e,Number(control.dataset.minutes)));render();root.querySelector(`[data-action="length"][data-minutes="${control.dataset.minutes}"]`)?.focus({preventScroll:true});}
 else if(action==='all-day'){editEvent({...e,allDay:!e.allDay});picking='';render();}
 else if(action==='optional'){optionalFields.add(control.dataset.fieldName);render();root.querySelector(`[data-field="${control.dataset.fieldName}"]`)?.focus({preventScroll:true});}
 else if(action==='undo-edit'){const history=editHistory.get(e.id);if(history?.length){update(history.pop().before);if(!history.length)editHistory.delete(e.id);render();}}
 else if(action==='today'){state.searchPage=0;state.day=today();state.expanded='';picking='';state.month=monthStart(today());save();render();window.scrollTo(0,0);if(google.connected)refresh();}
 else if(action==='previous')navigate(-1);else if(action==='next')navigate(1);else if(action==='day'&&!revealCrowdedHour(control,ev))selectDay(control.dataset.day);
 else if(action==='expand'||action==='week-event'){
  picking='';optionalFields.clear();
  const inspect=(searchOpen||state.view==='agenda')&&!state.expanded;
  const before=window.scrollY;
  if(action==='week-event'){state.day=control.dataset.day;state.month=monthStart(state.day);}
  state.expanded=e?.id||'';save();render();
  const id=control.dataset.id||e?.id;
  root.querySelector(`[data-event="${CSS.escape(id)}"]`)?.scrollIntoView({block:'nearest'});
  inspection=inspect?{id,before,after:window.scrollY}:null;
 }
 else if(action==='collapse')collapseEvent();
 else if(action==='search')toggleSearch(true);
 else if(action==='close-search')toggleSearch(false);
 else if(action==='connect'){google.range=range();await google.signIn();}
 else if(action==='disconnect'){delete state.acknowledgedFallback;save();google.disconnect();}else if(action==='refresh')refresh();
 else if(action==='keep-local'){if(e.remoteId||e.createId)return;state.preference='local';state.selected=[...new Set([...state.selected,'local'])];update({...e,source:'local'});render();}
 else if(action==='use-google-default'){const d=destination(null,sources(),state.selected);if(d.fallback)return;state.preference=null;state.selected=[...new Set([...state.selected,d.id])];update({...e,source:d.id});render();}
 else if(action==='approve'&&e.reviewRequired&&e.source==='local'&&!problem(e)){
  const {reviewRequired,photoWarnings,...approved}=e;
  editHistory.delete(e.id);state.expanded='';state.selected=[...new Set([...state.selected,'local'])];
  update(approved);notice='Event saved on this browser.';render();
 }
 else if(action==='send')send(e);
 else if(action==='remove'&&!e.createId){if(e.remoteId){confirmDelete=e.id;render();}else removeLocal(e);}
 else if(action==='cancel-remove'){confirmDelete='';render();}
 else if(action==='confirm-remove'){if(busy)return;busy=e.id;render();try{await google.remove(e);google.events=google.events.filter(v=>v.id!==e.id);state.drafts=state.drafts.filter(v=>v.id!==e.id);state.expanded='';confirmDelete='';notice='Google accepted the deletion.';save();}catch(error){errors[e.id]=error.message;}finally{busy='';render();}}
 else if(action==='discard'){state.drafts=state.drafts.filter(v=>v.id!==e.id);save();render();}
 else if(action==='duplicate'){const copy={...e,id:crypto.randomUUID()};picking='';pickerMonth='';optionalFields.clear();update(copy);state.expanded=copy.id;save();render();requestAnimationFrame(()=>root.querySelector(`[data-event="${CSS.escape(copy.id)}"] [data-field="title"]`)?.focus({preventScroll:true}));}
 else if(action==='undo'&&undo){
  const restored=undo;undo=null;notice='';
  if(restored.slot&&!availableSlots(state.events,displayDay(restored)).includes(restored.slot)){
   delete restored.slot;
   notice=()=>ui('The meal slot is occupied. Restored as a local event.','Måltiden är upptagen. Återställd som lokal händelse.');
  }
  update(restored);state.expanded=restored.id;save();render();
 }
 else if(action==='dismiss-notice'){
  if(fallbackKey){state.acknowledgedFallback=fallbackKey;fallbackKey='';save();}
  notice='';undo=null;render();
 }
 else if(action==='import')root.querySelector('#import-file').click();
 else if(action==='backup')backup();else if(action==='raw-backup')download(rawBackup,'calendars-original-storage.json');
 else if(action==='export-ics'){const valid=state.events.filter(e=>!e.reviewRequired&&!problem(e));download(exportIcs(valid),`calendars-${today()}.ics`,'text/calendar');notice=()=>ui(`Exported ${valid.length} local events. Incomplete drafts remain in JSON backups.`,`Exporterade ${valid.length} lokala händelser. Ofullständiga utkast finns kvar i JSON-säkerhetskopior.`);render();}
 else if(action==='later'){rangeDays+=92;state.rangeDays=rangeDays;save();render();if(google.connected)refresh();}
 else if(action==='fullscreen'){
  document.querySelector('#view-menu').open=false;
  try{if(document.fullscreenElement)await document.exitFullscreen();else if(document.fullscreenEnabled)await document.documentElement.requestFullscreen();else throw Error('Fullscreen is unavailable in this browser.');}
  catch(error){fullscreenError=error.message;const menu=document.querySelector('#view-menu');if(menu)menu.open=true;const feedback=document.querySelector('#fullscreen-error');if(feedback)feedback.textContent=message(fullscreenError);}
  document.querySelector('#view-menu>summary')?.focus({preventScroll:true});
 }
});
root.addEventListener('input',ev=>{
 const input=ev.target;
 if(input.id==='search'){inspection=null;const caret=input.selectionStart;state.query=input.value;save();render();const q=document.querySelector('#search');q.focus({preventScroll:true});q.setSelectionRange(caret,caret);return;}
 const field=input.dataset.field;if(!field)return;
 const old=find(input.closest('[data-event]').dataset.event);if(!old||old.createId||old.id===busy)return;
 const e=changedTime(old,field,field==='allDay'?input.checked:input.value);
 if(field==='source'){if(e.remoteId)return;if(fallbackKey){fallbackKey='';notice='';}delete state.acknowledgedFallback;state.preference=e.source;state.selected=[...new Set([...state.selected,e.source])];}
 editEvent(e);delete errors[e.id];if(field==='source'||field==='allDay'||field==='startDate'||(e.remoteId&&!input.closest('.event').querySelector('[data-action="send"]')))render();else{const row=input.closest('.event');if(e.source==='local')row.querySelector('.actions').innerHTML=localActions(e);
  if(e.slot&&field==='title')row.querySelector('.suggestions').innerHTML=suggestions(recipes,e.title);
  if(searchOpen&&['title','location','notes'].includes(field)){
   const current=!!row.previousElementSibling?.classList.contains('outside-results');
   const {start,end}=range();
   const match=[e.title,e.location,e.notes,e.slot?slotName(e.slot):sourceName(e.source)].join(' ').toLocaleLowerCase().includes(state.query.trim().toLocaleLowerCase());
   if(current===(match&&displayDay(e)<=end&&(displayDay(e)>=start||onDay(e,start)))){
    render();root.querySelector(`[data-event="${CSS.escape(e.id)}"]`)?.scrollIntoView({block:'nearest'});return;
   }
  }
  const validation=calendarProblem(e),text=validation&&(e.reviewRequired||validation!=='Enter an event title.')?message(validation):'';
  const feedback=row.querySelector('[data-validation]');if(feedback){feedback.textContent=text;feedback.hidden=!text;}}
});
root.addEventListener('change',async ev=>{
 const input=ev.target;
 if(input.dataset.layer){
  const layer=input.dataset.layer;hiddenLayers=null;
  setFilters(input.checked?[...state.filters,layer]:state.filters.filter(v=>v!==layer),`[data-layer="${layer}"]`);return;
 }
 if(input.name==='language'){state.language=input.value;localize();reloadLayers();save();render();return;}
 if(input.id==='view')changeView(input.value);
 if(input.dataset.source){const id=input.dataset.source;state.selected=input.checked?[...new Set([...state.selected,id])]:state.selected.filter(v=>v!==id);save();render();}
 if(input.id==='new-destination'){
  state.preference=input.value||null;
  if(fallbackKey){fallbackKey='';notice='';}
  delete state.acknowledgedFallback;save();render();
 }
 if(input.id==='import-file'){
  const file=input.files[0];if(!file)return;
  try{if(file.size>15_000_000)throw Error('Choose a calendar file smaller than 15 MB.');if(locked)throw Error('Original browser storage must be recovered before merging. Download it and use a separate browser profile to import.');const raw=await file.text(),imported=file.name.toLowerCase().endsWith('.ics')?importIcs(raw):parseBackup(raw);const count=mergeBackup(state,imported);
   const mealsHidden=imported.events.some(e=>e.slot)&&!state.filters.includes('meals');
   state.selected=[...new Set([...state.selected,'local'])];save();fallbackKey='';undo=null;notice=()=>ui(`Imported ${count} events or drafts.`,`Importerade ${count} händelser eller utkast.`)+(mealsHidden?ui(' Enable Meals in Filters to see meal plans.',' Aktivera Måltider i Filter för att se planerade måltider.'):'')+(imported.skipped?ui(` Skipped ${imported.skipped} repeating or unsupported .ics records.`,` Hoppade över ${imported.skipped} återkommande eller inkompatibla .ics-poster.`):'');if(sourcesOpen)closeSources();else render();}
  catch(error){notice=()=>`Import: ${message(error.message)}`;render();}
 }
});
root.addEventListener('toggle',event=>{
 const menu=event.target;
 if(!menu.open||!menu.matches('.hours-menu,.meal-menu,.event-menu'))return;
 const bounds=menu.querySelector('summary').getBoundingClientRect();
 const panel=menu.querySelector('.popover'),below=innerHeight-bounds.bottom-12,above=bounds.top-72;
 const upward=below<panel.offsetHeight&&above>below;
 menu.classList.toggle('above',upward);
 panel.style.maxHeight=Math.max(100,Math.min(340,upward?above:below))+'px';
},true);
root.addEventListener('keydown',ev=>{
 if(ev.key==='Enter'&&ev.target.dataset.field==='title'&&!ev.shiftKey){ev.preventDefault();ev.target.blur();}
 const wheel=ev.target.closest('[data-wheel]');if(wheel&&['ArrowUp','ArrowDown','Home','End'].includes(ev.key)){ev.preventDefault();const values=wheel.dataset.values.split(',').map(Number),index=values.indexOf(Number(wheel.getAttribute('aria-valuenow'))),next=ev.key==='Home'?0:ev.key==='End'?values.length-1:Math.max(0,Math.min(values.length-1,index+(ev.key==='ArrowDown'?1:-1)));pickTime(wheel.dataset.wheel,values[next]);root.querySelector(`[data-wheel="${wheel.dataset.wheel}"]`)?.focus({preventScroll:true});}
});
document.addEventListener('keydown',ev=>{if(ev.key==='Escape'){if(document.fullscreenElement)return;const open=root.querySelector('details[open]');if(sourcesOpen&&!open)closeSources();else if(!sourcesOpen&&confirmDelete){confirmDelete='';render();}else if(open){open.open=false;open.querySelector('summary')?.focus();}else if(picking){const picker=picking;picking='';render();root.querySelector(`[data-picker="${picker}"]`)?.focus({preventScroll:true});}else if(newLocal&&newLocal===state.expanded&&!storageError)removeLocal(find(newLocal));else if(state.expanded)collapseEvent();else if(searchOpen)toggleSearch(false);}});
document.addEventListener('fullscreenchange',()=>{fullscreenError='';const action=root.querySelector('[data-action="fullscreen"]');if(action){action.setAttribute('aria-pressed',String(!!document.fullscreenElement));action.querySelector('span').textContent=document.fullscreenElement?ui('Exit fullscreen','Avsluta helskärm'):ui('Fullscreen','Helskärm');}const error=root.querySelector('#fullscreen-error');if(error)error.textContent='';});
document.addEventListener('click',ev=>{root.querySelectorAll('#view-menu[open],#filter-menu[open],.event-menu[open],.meal-menu[open],.hours-menu[open]').forEach(menu=>{if(ev.target.isConnected&&!menu.contains(ev.target))menu.open=false;});});
let summaryDrag=null;
root.addEventListener('pointerdown',ev=>{
 const row=ev.target.closest('.event-summary');
 summaryDrag=row?{row,x:ev.clientX,y:ev.clientY}:null;
});
root.addEventListener('click',ev=>{
 const drag=summaryDrag;summaryDrag=null;
 if(!ev.detail||!drag?.row.contains(ev.target))return;
 const distance=Math.abs(ev.clientX-drag.x);
 if(distance>9&&distance>Math.abs(ev.clientY-drag.y))ev.stopImmediatePropagation();
},true);
let swipeStart;root.addEventListener('pointerdown',ev=>{if(ev.target.closest('.calendar-card')&&!ev.target.closest('input,textarea'))swipeStart={x:ev.clientX,y:ev.clientY};});root.addEventListener('pointerup',ev=>{if(swipeStart){const dx=ev.clientX-swipeStart.x,dy=ev.clientY-swipeStart.y;swipeStart=null;if(Math.abs(dx)>56&&Math.abs(dx)>Math.abs(dy)*1.5)navigate(dx>0?-1:1);}});
let scrollTimer;window.addEventListener('scroll',()=>{clearTimeout(scrollTimer);scrollTimer=setTimeout(()=>{if(sourcesOpen)return;state.scrolls[scrollKey()]=window.scrollY;save();const tile=root.querySelector('.today');if(tile)tile.hidden=sourcesOpen||(state.day===today()&&state.month===monthStart(today())&&window.scrollY<1);},180);},{passive:true});
window.addEventListener('pagehide',()=>{if(sourcesOpen)return;state.scrolls[scrollKey()]=window.scrollY;save();});
// Recompute the hour interval and labels along with the lane heights after
// rotation. Replacing just the timetable keeps input focus and drafts intact.
let resizeTimer;
function resizeCalendar(){
 inspection=null;
 clearTimeout(resizeTimer);
 resizeTimer=setTimeout(()=>{
  const schedule=root.querySelector('.week-schedule');
  if(schedule){
   const focused=schedule.contains(document.activeElement)?[...schedule.querySelectorAll('button')].indexOf(document.activeElement):-1;
   schedule.outerHTML=weekHtml(visible());
   if(focused>=0)root.querySelectorAll('.week-schedule button')[focused]?.focus({preventScroll:true});
  }else if(root.querySelector('.calendar-card'))render();
 },180);
}
window.addEventListener('resize',resizeCalendar);
window.visualViewport?.addEventListener('resize',resizeCalendar);
if(history.state?.calendarsPanel){
 sourcesOpen=true;showSources(history.state.calendarsPanel,false);
}else{
 render();requestAnimationFrame(()=>{if(!sourcesOpen)window.scrollTo(0,state.scrolls[scrollKey()]||0);});
}
loadRecipes();save();google.configure();
