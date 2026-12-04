import './style.css';
import {Temporal} from '@js-temporal/polyfill';
import {KEY,localSource,initialState,newEvent,destination,today,zone,date,plus,monday,monthStart,monthMove,isoWeek,dateLabel,problem,onDay,displayDay,weekBlocks,parseBackup,mergeBackup,fromGoogle} from './model.js';
import {importIcs,exportIcs} from './ics.js';
import {GoogleCalendar} from './google.js';

const root=document.querySelector('#app');
let state=initialState(),rawBackup='',storageError='',locked=false;
try{const raw=localStorage.getItem(KEY);if(raw){const saved=JSON.parse(raw);parseBackup(raw);date(saved.day);date(saved.month);state={...state,...saved};if(!['month','compact','week','agenda'].includes(state.view))state.view='month';state.selected=Array.isArray(state.selected)?state.selected:['local'];}}
catch(e){try{rawBackup=localStorage.getItem(KEY)||'';}catch{}storageError=`Calendar storage could not be opened: ${e.message}. The original is retained. Download it before recovery.`;locked=true;}
let sourcesOpen=false,searchOpen=!!state.query,notice='',undo=null,confirmDelete='',busy='',errors={},rangeDays=92;
const google=new GoogleCalendar(()=>{if(google.sources.length){const known=state.knownSources||[];const discovered=google.sources.filter(s=>!known.includes(s.id));if(discovered.length){state.selected=[...new Set([...state.selected,...discovered.filter(s=>s.selected!==false).map(s=>s.id)])];state.knownSources=[...new Set([...known,...discovered.map(s=>s.id)])];save();}}render();});
const esc=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const attr=(s)=>esc(s);
function save(){if(locked)return false;try{localStorage.setItem(KEY,JSON.stringify(state));storageError='';return true;}catch(e){storageError=`Changes could not be stored on this browser: ${e.message}. Export a backup before leaving.`;document.querySelector('#storage-warning')?.replaceChildren(document.createTextNode(storageError));return false;}}
const sources=()=>[localSource,...google.sources];
const source=id=>sources().find(s=>s.id===id);
const sourceName=id=>source(id)?.name||(id==='google-default'?'Google Calendar (choose a connected calendar)':'Unavailable Google calendar');
const color=id=>/^#[\da-f]{6}$/i.test(source(id)?.color||'')?source(id).color:'#65708a';
function events(){const drafts=new Map(state.drafts.map(e=>[e.id,e]));return [...state.events,...google.events.map(e=>drafts.get(e.id)||e),...state.drafts.filter(e=>!google.events.some(g=>g.id===e.id))].filter((e,i,a)=>a.findIndex(v=>v.id===e.id)===i);}
const visible=()=>events().filter(e=>state.selected.includes(e.source)||e.id===state.expanded||state.drafts.some(d=>d.id===e.id));
const find=id=>events().find(e=>e.id===id);
function update(e){if(e.source==='local'&&!e.remoteId){state.events=state.events.filter(v=>v.id!==e.id).concat(e);state.drafts=state.drafts.filter(v=>v.id!==e.id);}else{state.events=state.events.filter(v=>v.id!==e.id);state.drafts=state.drafts.filter(v=>v.id!==e.id).concat(e);}save();}
function range(){const start=state.view==='agenda'?today():monday(monthStart(state.month));return {start,end:state.view==='agenda'?plus(today(),rangeDays):plus(start,48)};}
function refresh(){google.refresh(range());}
function retainScroll(){state.scrolls[state.view]=window.scrollY;save();}
function changeView(view){retainScroll();state.view=view;save();render();window.scrollTo(0,state.scrolls[view]||0);if(google.connected)refresh();}
function navigate(n){retainScroll();if(state.view==='week'){state.day=plus(state.day,n*7);state.month=monthStart(state.day);}else{state.month=monthStart(monthMove(state.month,n));state.day=state.month;}save();render();window.scrollTo(0,0);if(google.connected)refresh();}
function selectDay(d){state.day=d;state.month=monthStart(d);state.expanded='';save();render();}
function collapseEvent(){const id=state.expanded;state.expanded='';save();render();root.querySelector(`[data-event="${CSS.escape(id)}"] .event-summary`)?.focus({preventScroll:true});}
function add(day=state.view==='agenda'?today():state.day){if(locked)return;const d=destination(state.preference,sources()),e=newEvent(day,d.id);update(e);state.expanded=e.id;save();render();requestAnimationFrame(()=>{const row=document.querySelector(`[data-event="${CSS.escape(e.id)}"]`);row?.scrollIntoView({block:'nearest'});row?.querySelector('[data-field="title"]')?.focus({preventScroll:true});});}
function download(content,name,type='application/json'){const a=document.createElement('a'),url=URL.createObjectURL(new Blob([content],{type}));a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);}
function backup(){download(JSON.stringify({...state,exportedAt:new Date().toISOString()},null,2),`calendars-${today()}.json`);}
function dateInput(e,field,label,type='date'){return `<label>${label}<input data-field="${field}" type="${type}" aria-label="${label}" value="${attr(e[field])}" ${e.createId?'disabled':''}></label>`;}
function options(e){let list=sources().filter(s=>s.writable);if(!list.some(s=>s.id===e.source))list=[{id:e.source,name:sourceName(e.source)},...list];return list.map(s=>`<option value="${attr(s.id)}" ${e.source===s.id?'selected':''}>${esc(s.name)}</option>`).join('');}
function eventRow(e){
 const expanded=e.id===state.expanded,s=source(e.source),pending=state.drafts.some(d=>d.id===e.id),readonly=e.recurring||!!s&&!s.writable,unavailable=!s||!google.connected;
 const chooseDestination=!readonly&&!e.remoteId&&(sources().filter(s=>s.writable).length>1||!s);
 let html=`<article class="event" data-event="${attr(e.id)}" style="--source:${color(e.source)}">`;
 if(!expanded)return html+`<button class="event-summary" data-action="expand" data-id="${attr(e.id)}" aria-expanded="false"><span class="time">${e.allDay?'All day':esc(e.startTime)}${e.allDay?'':`<small>${esc(e.endTime)}</small>`}</span><span><strong>${esc(e.title||'Untitled event')}</strong><span class="meta">${esc(sourceName(e.source))}${pending?' · unsent draft':''}${e.recurring?' · repeats':''}${s&&!s.writable?' · read-only':''}</span>${e.startDate!==e.endDate?`<span class="meta">${esc(e.startDate)} → ${esc(e.endDate)}</span>`:''}${e.location?`<span class="meta">${esc(e.location)}</span>`:''}</span></button></article>`;
 html+=`<div class="event-head">${chooseDestination?`<select class="source-name source-picker" data-field="source" aria-label="Event destination" ${e.createId?'disabled':''}>${options(e)}</select>`:`<span class="source-name">${esc(sourceName(e.source))}${pending?' · unsent draft':''}</span>`}<button data-action="collapse" aria-label="Collapse event">Close</button></div>`;
 if(readonly){html+=`<div class="read-only"><h3>${esc(e.title||'Untitled event')}</h3><p>${esc(e.startDate)}${e.startDate!==e.endDate?` → ${esc(e.endDate)}`:''} · ${e.allDay?'All day':`${esc(e.startTime)}–${esc(e.endTime)} · ${esc(e.zone)}`}</p>${e.location?`<p>${esc(e.location)}</p>`:''}${e.notes?`<p style="white-space:pre-wrap">${esc(e.notes)}</p>`:''}<p>${e.recurring?'Repeating events are shown as occurrences. Edit their series or occurrence in Google Calendar.':'This source is read-only.'}</p>${/^https:\/\/(?:calendar\.google\.com\/|www\.google\.com\/calendar\/)/.test(e.link||'')?`<a href="${attr(e.link)}" target="_blank" rel="noopener noreferrer">Open in Google Calendar ↗</a>`:''}</div>`;return html+'</article>';}
 html+=`<div class="editor"><input class="event-title" data-field="title" aria-label="Event title" placeholder="Event title" value="${attr(e.title)}" ${e.createId?'disabled':''}><div class="times"><div class="endpoint">${dateInput(e,'startDate','Start date')}${e.allDay?'':dateInput(e,'startTime','Start time','time')}</div><span aria-hidden="true">→</span><div class="endpoint">${dateInput(e,'endDate','End date')}${e.allDay?'':dateInput(e,'endTime','End time','time')}</div><label class="check"><input type="checkbox" data-field="allDay" ${e.allDay?'checked':''} ${e.createId?'disabled':''}>All day</label></div>`;
 const validation=problem(e),visibleValidation=validation&&validation!=='Enter an event title.'?validation:'';
 html+=`<p class="inline-validation" data-validation role="status" ${visibleValidation?'':'hidden'}>${esc(visibleValidation)}</p>`;
 html+=`<details class="optional" ${e.location||e.notes?'open':''}><summary>Location, notes${e.allDay?'':' & time zone'}</summary><label>Location<input data-field="location" value="${attr(e.location)}" ${e.createId?'disabled':''}></label><label>Notes<textarea data-field="notes" rows="2" ${e.createId?'disabled':''}>${esc(e.notes)}</textarea></label>${e.allDay?'':`<label>Time zone<input data-field="zone" value="${attr(e.zone)}" placeholder="Europe/Budapest" ${e.createId?'disabled':''}></label><small>24-hour time in this zone. Calendar positions use ${esc(zone())}.</small>`}</details>`;
 if(e.source!=='local'&&unavailable)html+=`<div class="message">${e.source==='google-default'?'New events prefer Google Calendar. Connect and choose a writable calendar, or explicitly keep this event on this browser.':`The original Google calendar is not available. Connect again; your edits stay here.`}${google.clientId?'<button data-action="connect">Connect Google</button>':` <a href="#google-setup" data-action="setup">Google setup</a>`}${!e.remoteId?'<button data-action="keep-local">Use on this browser</button>':''}</div>`;
 if(e.source==='google-default'&&google.connected)html+=`<div class="message">Choose a calendar above. ${destination(null,sources()).id!=='google-default'?'<button data-action="use-google-default">Use primary Google calendar</button>':'More than one writable calendar is available; choose the intended calendar.'}</div>`;
 if(errors[e.id])html+=`<div class="message error" role="alert">${esc(errors[e.id])}</div>`;
 html+=`<div class="actions">`;
 if(pending&&e.source!=='google-default')html+=`<button class="primary" data-action="send" ${busy||!google.connected||!s?.writable?'disabled':''}>${busy===e.id?'Working…':e.createId?'Check Google outcome':`${e.remoteId?'Update':'Add to'} ${esc(sourceName(e.source))}`}</button>`;
 if(e.source==='local')html+='<button data-action="duplicate">Duplicate</button>';
 if(pending&&e.remoteId)html+='<button data-action="discard">Discard unsent edits</button>';
 if(!e.createId)html+=`<button class="danger" data-action="remove">${e.remoteId?'Delete from Google':'Remove'}</button>`;
 html+='<button data-action="another">+ Another event</button></div>';
 if(e.createId)html+='<div class="message">An earlier Google add may have succeeded. Check its outcome before editing or removing this draft. This reuses the same event ID and will not add a duplicate.</div>';
 if(confirmDelete===e.id)html+=`<div class="message">Delete “${esc(e.title)}” from ${esc(sourceName(e.source))}? <button data-action="confirm-remove">Delete event</button><button data-action="cancel-remove">Keep event</button></div>`;
 return html+'</div></article>';
}
function monthHtml(list){
 const first=monday(state.month),last=plus(monthMove(state.month,1),-1),count=date(last).since(date(first)).days>=35?42:35;
 let html=`<section class="month ${state.view==='compact'?'compact':''}" aria-label="Month calendar"><div class="month-grid"><span></span>${['Mon','Tue','Wed','Thu','Fri','Sat','Sun'].map(s=>`<span class="weekday">${s}</span>`).join('')}`;
 for(let i=0;i<count;i++){const d=plus(first,i),on=list.filter(e=>onDay(e,d));if(i%7===0)html+=`<span class="weeknum" aria-label="ISO week ${isoWeek(d)}">${isoWeek(d)}</span>`;
  html+=`<button class="day ${d===state.day?'chosen':''} ${d===today()?'today-date':''} ${monthStart(d)!==state.month?'outside':''}" data-action="day" data-day="${d}" aria-label="${attr(dateLabel(d,{weekday:'long',day:'numeric',month:'long',year:'numeric'}))}${on.length?`, ${on.length} events`:''}" aria-pressed="${d===state.day}"><span class="number">${date(d).day}</span>`;
  if(state.view==='compact')html+=`<span class="dots">${on.slice(0,5).map(e=>`<i class="dot" style="--source:${color(e.source)}"></i>`).join('')}${on.length>5?'<small>+</small>':''}</span>`;
  else html+=on.slice(0,2).map(e=>`<span class="preview" style="--source:${color(e.source)}">${e.startDate<d?'↳ ':''}${esc(e.title||'Untitled')}</span>`).join('')+(on.length>2?`<small>+${on.length-2}</small>`:'');
  html+='</button>';
 }return html+'</div></section>';
}
function weekHtml(list){
 const start=monday(state.day),blocks=weekBlocks(list,start),min=Math.min(360,...blocks.map(b=>Math.floor(b.start/60)*60)),max=Math.max(1260,...blocks.map(b=>Math.ceil(b.end/60)*60));const height=Math.max(250,Math.min(460,window.innerHeight-290));
 let html=`<section class="week" aria-label="Week timetable"><div class="week-days"><small class="weekday">W${isoWeek(start)}</small>${Array.from({length:7},(_,i)=>{const d=plus(start,i);return `<button data-action="day" data-day="${d}" aria-pressed="${d===state.day}"><small>${dateLabel(d,{weekday:'short'})}</small>${date(d).day}</button>`;}).join('')}</div><div class="all-days"><span></span>`;
 for(let i=0;i<7;i++)html+=`<div>${list.filter(e=>e.allDay&&onDay(e,plus(start,i))).map(e=>`<button style="--source:${color(e.source)}" data-action="week-event" data-id="${attr(e.id)}" data-day="${plus(start,i)}">${esc(e.title||'Untitled')}</button>`).join('')}</div>`;
 html+=`</div><div class="week-body" style="--height:${height}px">`;
 for(let m=min;m<=max;m+=60)html+=`<div class="hour" style="top:${(m-min)/(max-min)*100}%"><span>${String(m/60).padStart(2,'0')}:00</span></div>`;
 for(const b of blocks){const e=b.event;html+=`<button class="week-event" style="--source:${color(e.source)};top:${(b.start-min)/(max-min)*100}%;height:${Math.max(1,(b.end-b.start)/(max-min)*100)}%;left:${(b.day+b.lane/b.lanes)/7*100}%;width:calc(${100/7/b.lanes}% - 2px)" data-action="week-event" data-id="${attr(e.id)}" data-day="${plus(start,b.day)}" aria-label="${attr(`${e.title}, ${plus(start,b.day)}, ${e.startTime} to ${e.endTime}`)}">${esc(e.title||'Untitled')}</button>`;}
 return html+'</div></section>';
}
function sourcePanel(){return `<section class="sources" aria-label="Calendars and backup">${sources().map(s=>`<div class="source-row"><label><input type="checkbox" data-source="${attr(s.id)}" ${state.selected.includes(s.id)?'checked':''}><i class="dot" style="--source:${color(s.id)}"></i>${esc(s.name)}${s.writable?'':' (read-only)'}</label></div>`).join('')}<label class="source-row">New events <select id="new-destination" aria-label="Default new-event destination"><option value="" ${state.preference===null?'selected':''}>Google Calendar · automatic</option>${sources().filter(s=>s.writable).map(s=>`<option value="${attr(s.id)}" ${state.preference===s.id?'selected':''}>${esc(s.name)}</option>`).join('')}${state.preference&&!source(state.preference)?`<option selected value="${attr(state.preference)}">Unavailable Google calendar</option>`:''}</select></label><div class="connection"><div class="actions">${google.clientId?`<button data-action="connect">${google.connected?'Reconnect Google':'Connect Google'}</button>`:''}${google.connected?'<button data-action="refresh">Refresh Google</button><button data-action="disconnect">Disconnect</button>':''}</div><p class="quiet" role="status">${esc(google.status)}</p><details class="setup" id="google-setup"><summary>Google setup & privacy</summary><p>${google.clientId?'A web OAuth client ID is configured. Google consent may still require an approved test user or verification.':'Google sign-in is not configured. Local events and file import work now.'} This site uses Google’s account popup and Calendar API directly. Access tokens stay in memory and expire; reconnect after a reload or expiry. Local events and unsent edits stay in this browser. No automatic phone or cross-device sync.</p><ol><li>Enable Google Calendar API in your Google Cloud project.</li><li>Create a Web application OAuth client. Add <code>https://ka2le.github.io</code> as an authorized JavaScript origin (no path). For local development add <code>http://localhost:5173</code> and <code>http://127.0.0.1:5173</code>.</li><li>Configure consent for Calendar events and calendar-list read access. Add test users if the app is in Testing.</li><li>Put only the public client ID in <code>web/public/config.json</code> and redeploy. Never add a client secret or tokens.</li></ol><p><a href="https://developers.google.com/identity/oauth2/web/guides/use-token-model" target="_blank" rel="noopener noreferrer">Google’s browser token guide ↗</a> · <a href="./privacy.html" target="_blank" rel="noopener">Privacy</a></p></details></div><div class="actions"><button data-action="backup">Export backup</button><label class="backup-label">Import JSON / .ics<input id="import-file" type="file" accept=".json,.ics,application/json,text/calendar" hidden></label><button data-action="export-ics">Export local .ics</button></div><p class="quiet">Backups include local events and unsent drafts. Import merges without replacing your calendar. Repeating .ics series are skipped; Google repeats are read from Google.</p></section>`;}
function agendaHtml(list){
 let html='<section class="agenda" aria-label="Agenda">';
 const query=state.query.trim().toLocaleLowerCase();if(query)list=list.filter(e=>[e.title,e.notes,e.location,sourceName(e.source)].join(' ').toLocaleLowerCase().includes(query)||e.id===state.expanded);
 if(state.view==='agenda'||query){const start=state.view==='agenda'?today():range().start,end=state.view==='agenda'?plus(today(),rangeDays):range().end;
  const rows=list.filter(e=>e.id===state.expanded||(displayDay(e)<=end&&(displayDay(e)>=start||onDay(e,start)))).sort((a,b)=>displayDay(a).localeCompare(displayDay(b))||a.startTime.localeCompare(b.startTime));
  html+=`<div class="day-heading"><h2>${query?'Search results':'Upcoming events'}</h2><button class="add" data-action="add">+ Event</button></div>`;
  let heading='';for(const e of rows){const d=displayDay(e)<start?start:displayDay(e);if(d!==heading){heading=d;html+=`<div class="day-heading"><h3>${esc(dateLabel(d,{weekday:'long',day:'numeric',month:'long',year:'numeric'}))}</h3><button data-action="add-date" data-day="${attr(d)}" aria-label="Add event on ${attr(d)}">+ Event</button></div>`;}html+=eventRow(e);}
  if(!rows.length)html+=`<p class="empty">${query?'No matching events in this date range.':'No upcoming events in this date range. Add an event or import your calendar.'}</p>`;
  html+=`<p class="quiet">${esc(start)} → ${esc(end)}${google.connected&&!google.coverage?' · Google results have not loaded.':''}</p>${state.view==='agenda'?'<button class="load-more" data-action="later">Load 3 more months</button>':''}`;
 }else{html+=`<div class="day-heading"><h2>${esc(dateLabel(state.day,{weekday:'long',day:'numeric',month:'long'}))}</h2><button class="add" data-action="add">+ Event</button></div>`;const rows=list.filter(e=>onDay(e,state.day)||e.id===state.expanded).sort((a,b)=>Number(b.allDay)-Number(a.allDay)||a.startTime.localeCompare(b.startTime));html+=rows.length?rows.map(eventRow).join(''):'<p class="empty">No events on this day. Add an event, connect Google or import a calendar.</p>';}
 return html+'</section>';
}
function render(){
 const focus=document.activeElement,focusId=focus?.closest('[data-event]')?.dataset.event,field=focus?.dataset.field,selection=typeof focus?.selectionStart==='number'?[focus.selectionStart,focus.selectionEnd]:null,scroll=window.scrollY;
 const list=visible(),currentTitle=state.view==='week'?`${dateLabel(monday(state.day))} – ${dateLabel(plus(monday(state.day),6),{day:'numeric',month:'long',year:'numeric'})}`:dateLabel(state.month,{month:'long',year:'numeric'});
 root.innerHTML=`<div class="shell"><header class="top"><button data-action="sources" aria-expanded="${sourcesOpen}">Calendars</button><button class="today" data-action="today">Today</button><span class="spacer"></span><div class="tools"><button data-action="search" aria-expanded="${searchOpen}" aria-label="Search events">Search</button><select id="view" aria-label="Calendar view"><option value="month" ${state.view==='month'?'selected':''}>Month expanded</option><option value="compact" ${state.view==='compact'?'selected':''}>Month compact</option><option value="week" ${state.view==='week'?'selected':''}>Week</option><option value="agenda" ${state.view==='agenda'?'selected':''}>Events</option></select><details id="display-menu"><summary>Display</summary><div class="popover"><button data-action="fullscreen" aria-pressed="${!!document.fullscreenElement}">${document.fullscreenElement?'Exit fullscreen':'Enter fullscreen'}</button><p id="fullscreen-label">${document.fullscreenEnabled?'Tap or press Enter on the button. Press Esc or choose Exit fullscreen to leave.':'Fullscreen is unavailable in this browser. You can use the browser’s fullscreen or Add to Home Screen where supported.'}</p><p id="fullscreen-error" role="status"></p></div></details></div></header><div id="storage-warning" class="${storageError?'message error':''}" role="alert">${esc(storageError)}${rawBackup?'<button data-action="raw-backup">Download original storage</button>':''}</div>${notice?`<div class="notice" role="status"><span>${esc(notice)}</span>${undo?'<button data-action="undo">Undo</button>':''}<button data-action="dismiss-notice">Dismiss</button></div>`:''}${sourcesOpen?sourcePanel():''}${searchOpen?`<div class="search"><input id="search" type="search" placeholder="Search events in this date range" aria-label="Search events in this date range" value="${attr(state.query)}"><button data-action="close-search">Close</button></div>`:''}${state.view!=='agenda'&&!state.query?`<div class="nav"><h1>${esc(currentTitle)}</h1><button data-action="previous" aria-label="Previous ${state.view==='week'?'week':'month'}">‹</button><button data-action="next" aria-label="Next ${state.view==='week'?'week':'month'}">›</button></div>${state.view==='week'?weekHtml(list):monthHtml(list)}`:''}${google.loading?'<div class="notice" role="status">Reading Google calendars…</div>':''}${google.connected&&!google.loading&&(!google.coverage||google.status.startsWith('Google calendars:'))?`<div class="message error">${esc(google.status)} <button data-action="refresh">Retry Google refresh</button></div>`:''}${agendaHtml(list)}<footer class="footer"><button data-action="backup">Export backup</button><a href="./privacy.html" target="_blank" rel="noopener">Privacy</a>${!google.clientId?'<button data-action="setup">Google not configured</button>':''}</footer></div>`;
 if(focusId&&field){const target=root.querySelector(`[data-event="${CSS.escape(focusId)}"] [data-field="${field}"]`);target?.focus({preventScroll:true});if(selection&&target?.setSelectionRange)try{target.setSelectionRange(...selection);}catch{}}
 window.scrollTo(0,scroll);
}
function removeLocal(e){state.events=state.events.filter(v=>v.id!==e.id);state.drafts=state.drafts.filter(v=>v.id!==e.id);state.expanded='';undo=e;notice=`${e.title||'Event draft'} removed.`;save();render();}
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
 if(action==='setup'){ev.preventDefault();sourcesOpen=true;render();const details=document.querySelector('#google-setup');if(details){details.open=true;details.scrollIntoView({block:'nearest'});}return;}
 if(action==='add')add();else if(action==='add-date')add(control.dataset.day);else if(action==='another')add(e.startDate);else if(action==='sources'){sourcesOpen=!sourcesOpen;render();}
 else if(action==='today'){state.day=today();state.month=monthStart(today());save();render();window.scrollTo(0,0);if(google.connected)refresh();}
 else if(action==='previous')navigate(-1);else if(action==='next')navigate(1);else if(action==='day')selectDay(control.dataset.day);
 else if(action==='expand'||action==='week-event'){if(action==='week-event')state.day=control.dataset.day;state.expanded=e.id;save();render();if(action==='week-event')document.querySelector(`[data-event="${CSS.escape(e.id)}"]`)?.scrollIntoView({block:'nearest'});}
 else if(action==='collapse')collapseEvent();
 else if(action==='search'){searchOpen=!searchOpen;if(!searchOpen)state.query='';save();render();document.querySelector('#search')?.focus();}
 else if(action==='close-search'){searchOpen=false;state.query='';save();render();}
 else if(action==='connect'){google.range=range();await google.signIn();}
 else if(action==='disconnect')google.disconnect();else if(action==='refresh')refresh();
 else if(action==='keep-local'){if(e.remoteId)return;state.preference='local';update({...e,source:'local'});render();}
 else if(action==='use-google-default'){const d=destination(null,sources());if(d.id==='google-default')return;state.preference=null;state.selected=[...new Set([...state.selected,d.id])];update({...e,source:d.id});render();}
 else if(action==='send')send(e);
 else if(action==='remove'){if(e.remoteId){confirmDelete=e.id;render();}else removeLocal(e);}
 else if(action==='cancel-remove'){confirmDelete='';render();}
 else if(action==='confirm-remove'){if(busy)return;busy=e.id;render();try{await google.remove(e);google.events=google.events.filter(v=>v.id!==e.id);state.drafts=state.drafts.filter(v=>v.id!==e.id);state.expanded='';confirmDelete='';notice='Google accepted the deletion.';save();}catch(error){errors[e.id]=error.message;}finally{busy='';render();}}
 else if(action==='discard'){state.drafts=state.drafts.filter(v=>v.id!==e.id);save();render();}
 else if(action==='duplicate'){const copy={...e,id:crypto.randomUUID(),title:e.title?`${e.title} (copy)`:''};update(copy);state.expanded=copy.id;save();render();}
 else if(action==='undo'&&undo){const restored=undo;undo=null;notice='Event restored.';update(restored);state.expanded=restored.id;save();render();}
 else if(action==='dismiss-notice'){notice='';undo=null;render();}
 else if(action==='backup')backup();else if(action==='raw-backup')download(rawBackup,'calendars-original-storage.json');
 else if(action==='export-ics'){const valid=state.events.filter(e=>!problem(e));download(exportIcs(valid),`calendars-${today()}.ics`,'text/calendar');notice=`Exported ${valid.length} local events. Incomplete drafts remain in JSON backups.`;render();}
 else if(action==='later'){rangeDays+=92;render();if(google.connected)refresh();}
 else if(action==='fullscreen'){
  try{if(document.fullscreenElement)await document.exitFullscreen();else if(document.fullscreenEnabled)await document.documentElement.requestFullscreen();else throw Error('Fullscreen is unavailable in this browser.');}
  catch(error){document.querySelector('#fullscreen-error').textContent=error.message;}
 }
});
root.addEventListener('input',ev=>{
 const input=ev.target;
 if(input.id==='search'){const caret=input.selectionStart;state.query=input.value;save();render();const q=document.querySelector('#search');q.focus({preventScroll:true});q.setSelectionRange(caret,caret);return;}
 const field=input.dataset.field;if(!field)return;
 const old=find(input.closest('[data-event]').dataset.event);if(!old||old.createId)return;
 const e={...old,[field]:field==='allDay'?input.checked:input.value};
 if(field==='startDate'&&old.startDate===old.endDate)e.endDate=e.startDate;
 if(field==='source'){if(e.remoteId)return;state.preference=e.source;state.selected=[...new Set([...state.selected,e.source])];}
 update(e);delete errors[e.id];if(field==='source'||field==='allDay'||field==='startDate')render();else{const validation=problem(e),message=validation&&validation!=='Enter an event title.'?validation:'';const feedback=input.closest('.event').querySelector('[data-validation]');if(feedback){feedback.textContent=message;feedback.hidden=!message;}}
});
root.addEventListener('change',async ev=>{
 const input=ev.target;
 if(input.id==='view')changeView(input.value);
 if(input.dataset.source){const id=input.dataset.source;state.selected=input.checked?[...new Set([...state.selected,id])]:state.selected.filter(v=>v!==id);save();render();}
 if(input.id==='new-destination'){state.preference=input.value||null;save();render();}
 if(input.id==='import-file'){
  const file=input.files[0];if(!file)return;
  try{if(file.size>15_000_000)throw Error('Choose a calendar file smaller than 15 MB.');if(locked)throw Error('Original browser storage must be recovered before merging. Download it and use a separate browser profile to import.');const raw=await file.text(),imported=file.name.toLowerCase().endsWith('.ics')?importIcs(raw):parseBackup(raw);const count=mergeBackup(state,imported);state.selected=[...new Set([...state.selected,'local'])];save();notice=`Imported ${count} events or drafts.${imported.skipped?` Skipped ${imported.skipped} repeating or unsupported .ics records.`:''}`;sourcesOpen=false;render();}
  catch(error){notice=`Import: ${error.message}`;render();}
 }
});
root.addEventListener('keydown',ev=>{if(ev.key==='Enter'&&ev.target.dataset.field==='title'&&!ev.shiftKey){ev.preventDefault();const e=find(ev.target.closest('[data-event]').dataset.event);if(e.source==='local')add(e.startDate);else ev.target.closest('.editor').querySelector('[data-field="startDate"]')?.focus();}});
document.addEventListener('keydown',ev=>{if(ev.key==='Escape'){if(confirmDelete){confirmDelete='';render();}else if(document.querySelector('#display-menu')?.open){document.querySelector('#display-menu').open=false;}else if(searchOpen){searchOpen=false;state.query='';save();render();}else if(sourcesOpen){sourcesOpen=false;render();}else if(state.expanded)collapseEvent();}});
document.addEventListener('fullscreenchange',()=>{render();const menu=document.querySelector('#display-menu');if(menu)menu.open=true;});
let scrollTimer;window.addEventListener('scroll',()=>{clearTimeout(scrollTimer);scrollTimer=setTimeout(()=>{state.scrolls[state.view]=window.scrollY;save();},180);},{passive:true});
window.addEventListener('pagehide',()=>{state.scrolls[state.view]=window.scrollY;save();});
let resizeTimer;window.addEventListener('resize',()=>{clearTimeout(resizeTimer);resizeTimer=setTimeout(()=>{if(state.view==='week')render();},180);});
render();requestAnimationFrame(()=>window.scrollTo(0,state.scrolls[state.view]||0));google.configure();
