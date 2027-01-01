import {locale,ui} from './language.js';
import { Temporal } from '@js-temporal/polyfill';
export const KEY = 'ka2le.calendars.web.v1';
export const localSource = {id:'local', get name(){return ui('On this browser','I den här webbläsaren');}, color:'#4fae57', writable:true};
export const zone = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
export const today = () => Temporal.Now.plainDateISO().toString();
export const date = d => Temporal.PlainDate.from(d);
export const plus = (d,n) => date(d).add({days:n}).toString();
export const monthStart = d => date(d).with({day:1}).toString();
export const monday = d => plus(d,1-date(d).dayOfWeek);
export const monthMove = (d,n) => date(d).add({months:n}).toString();
export const isoWeek = d => date(d).weekOfYear;
export const dateLabel = (d,opts={day:'numeric',month:'long'}) => date(d).toLocaleString(locale(),opts);
export function newEvent(day,source='google-default',now=Temporal.Now.plainDateTimeISO()) {
 const start=now.toPlainDate().toString()===day&&now.hour<23?Temporal.PlainDateTime.from(`${day}T${String(now.hour).padStart(2,'0')}:00`).add({hours:1}):Temporal.PlainDateTime.from(`${day}T09:00`),end=start.add({hours:1});
 return {id:crypto.randomUUID(),source,title:'',startDate:start.toPlainDate().toString(),endDate:end.toPlainDate().toString(),startTime:start.toPlainTime().toString({smallestUnit:'minute'}),endTime:end.toPlainTime().toString({smallestUnit:'minute'}),allDay:false,zone:zone(),location:'',notes:''};
}
export function destination(preference,sources,selected=[]) {
 if(preference!==null && preference!==undefined) return {id:preference,unavailable:!sources.some(s=>s.id===preference&&s.writable)};
 const writable=sources.filter(s=>s.google&&s.writable);
 const visible=writable.filter(s=>selected.includes(s.id));
 for(const pool of [visible.filter(s=>s.primary),writable.filter(s=>s.primary),visible,writable]){
  if(pool.length===1)return {id:pool[0].id};
 }
 return {id:'local',fallback:true,ambiguous:writable.length>1};
}
export function instant(e,end=false) {
 const d=end?e.endDate:e.startDate, t=end?e.endTime:e.startTime;
 return Temporal.PlainDateTime.from(`${d}T${t}`).toZonedDateTime(e.zone,{disambiguation:'reject'}).toInstant();
}
export function problem(e) {
 return !e.title.trim()?'Enter an event title.':intervalProblem(e);
}
// Untitled local slots block real time. Provider writes and pending reviews still need a title.
export function calendarProblem(e) {
 return e.source==='local'&&!e.reviewRequired&&!e.remoteId?intervalProblem(e):problem(e);
}
export function intervalProblem(e) {
 try {
  if(!/^\d{4}-\d{2}-\d{2}$/.test(e.startDate)||!/^\d{4}-\d{2}-\d{2}$/.test(e.endDate))return 'Choose valid start and end dates.';
  const a=date(e.startDate),b=date(e.endDate);
  if(e.allDay)return Temporal.PlainDate.compare(a,b)>0?'End date must be on or after start.':null;
  if(!e.startTime)return 'Choose a start time.';
  if(!e.endTime)return 'Choose an end time.';
  if(Temporal.Instant.compare(instant(e),instant(e,true))>=0)return 'End must be later than start.';
  return null;
 }catch{return 'Check dates, times and time zone. Clock-change gaps or repeated times need an unambiguous time.';}
}
export function onDay(e,d) {
 try {
  if(e.allDay)return e.startDate<=d&&e.endDate>=d;
  if(calendarProblem(e))return e.startDate===d;
  const a=date(d).toZonedDateTime(zone()).toInstant(),b=date(plus(d,1)).toZonedDateTime(zone()).toInstant();
  return Temporal.Instant.compare(instant(e),b)<0&&Temporal.Instant.compare(instant(e,true),a)>0;
 }catch{return e.startDate===d;}
}
export function displayDay(e) {
 try{return e.allDay?e.startDate:instant(e).toZonedDateTimeISO(zone()).toPlainDate().toString();}catch{return e.startDate;}
}
export function googleBody(e) {
 if(problem(e))throw Error(problem(e));
 return {summary:e.title,location:e.location,description:e.notes,start:e.allDay?{date:e.startDate}:{dateTime:instant(e).toString(),timeZone:e.zone},end:e.allDay?{date:plus(e.endDate,1)}:{dateTime:instant(e,true).toString(),timeZone:e.zone}};
}
export function fromGoogle(g,s) {
 const allDay=!!g.start?.date, z=g.start?.timeZone||s.timeZone||zone();
 const a=allDay?null:Temporal.Instant.from(g.start.dateTime).toZonedDateTimeISO(z),b=allDay?null:Temporal.Instant.from(g.end.dateTime).toZonedDateTimeISO(z);
 return {id:`google:${s.id}:${g.id}`,source:s.id,remoteId:g.id,etag:g.etag,recurring:!!g.recurringEventId||!!g.recurrence,link:g.htmlLink,originalStart:g.recurringEventId?g.originalStartTime:undefined,title:g.summary||'',allDay,zone:z,startDate:allDay?g.start.date:a.toPlainDate().toString(),endDate:allDay?plus(g.end.date,-1):b.toPlainDate().toString(),startTime:allDay?'09:00':a.toPlainTime().toString().slice(0,5),endTime:allDay?'10:00':b.toPlainTime().toString().slice(0,5),location:g.location||'',notes:g.description||''};
}
export function weekBlocks(events,start) {
 const blocks=[];
 for(let day=0;day<7;day++) for(const e of events) {
  const d=plus(start,day);if(e.allDay||intervalProblem(e)||!onDay(e,d))continue;
  const a=instant(e).toZonedDateTimeISO(zone()),b=instant(e,true).toZonedDateTimeISO(zone());
  blocks.push({event:e,day,start:a.toPlainDate().toString()<d?0:a.hour*60+a.minute,end:b.toPlainDate().toString()>d?1440:b.hour*60+b.minute,lane:0,lanes:1});
 }
 for(let day=0;day<7;day++) {
  const items=blocks.filter(b=>b.day===day).sort((a,b)=>a.start-b.start||b.end-a.end);let group=[],maxEnd=-1;
  function finish(){let ends=[];for(const b of group){let lane=ends.findIndex(t=>t<=b.start);if(lane<0)lane=ends.length;ends[lane]=b.end;b.lane=lane;}for(const b of group)b.lanes=ends.length;group=[];}
  for(const b of items){if(b.start>=maxEnd){finish();maxEnd=-1;}group.push(b);maxEnd=Math.max(maxEnd,b.end);}finish();
 }
 return blocks;
}
export function initialState(){return {version:1,events:[],drafts:[],selected:['local'],preference:null,day:today(),month:monthStart(today()),view:'month',expanded:'',query:'',scrolls:{}};}
function safeEvent(raw) {
 const strings=['id','source','title','startDate','endDate','startTime','endTime','zone','location','notes'];
 if(!raw||strings.some(k=>typeof raw[k]!=='string')||typeof raw.allDay!=='boolean')throw Error('Invalid event in backup.');
 if(strings.some(k=>raw[k].length>100000)||raw.id.length>500||raw.source.length>500)throw Error('Event is too large.');
 const e=Object.fromEntries(strings.map(k=>[k,raw[k]]));e.allDay=raw.allDay;
 if(e.source==='local'&&!raw.reviewRequired&&!raw.remoteId&&!raw.createId&&!e.allDay&&['lunch','dinner'].includes(raw.slot))e.slot=raw.slot;
 for(const k of ['remoteId','etag','createId'])if(typeof raw[k]==='string')e[k]=raw[k];
 e.recurring=!!raw.recurring;
 // Android's unconfirmed photo drafts can lack even a date. Keep the review
 // gate and warnings, never import private device image paths.
 if(raw.reviewRequired===true){
  e.reviewRequired=true;
  if(typeof raw.photoWarnings==='string')e.photoWarnings=raw.photoWarnings;
 }
 return e;
}
export function parseBackup(raw) {
 const data=JSON.parse(raw);if(data.version!==1)throw Error('Unsupported calendar backup version.');
 // Android backups use dd.MM.yyyy; import provider records as unsent drafts, never as completed writes.
 const android=Array.isArray(data.local),conv=e=>android?{...e,source:e.source==='local'?'local':'google-default',startDate:e.startDate.split('.').reverse().join('-'),endDate:e.endDate.split('.').reverse().join('-'),remoteId:undefined,etag:undefined,createId:undefined}:e;
 const events=android?data.local:data.events,drafts=data.drafts;
 if(!Array.isArray(events)||!Array.isArray(drafts)||events.length+drafts.length>20000)throw Error('Invalid or oversized calendar backup.');
 const local=events.map(conv).map(safeEvent).filter(e=>e.source==='local');
 return {events:local.filter(e=>!e.reviewRequired),drafts:[...drafts.map(conv).map(safeEvent),...local.filter(e=>e.reviewRequired)]};
}
export function mergeBackup(state,imported) {
 let count=0;
 for(const key of ['events','drafts'])for(const e of imported[key]){
  const existing=[...state.events,...state.drafts].find(v=>v.id===e.id);
  if(existing&&JSON.stringify(safeEvent(existing))===JSON.stringify(safeEvent(e)))continue;
  // A conflicting meal must not replace the original or occupy the same slot twice.
  const next={...e,id:existing?crypto.randomUUID():e.id};
  if(next.slot&&state.events.some(v=>v.slot===next.slot&&displayDay(v)===displayDay(next)))delete next.slot;
  state[key].push(next);count++;
 }
 return count;
}

export function windowFor(view,month,days,page=0) {
 const base=view==='agenda'?today():monday(month),size=view==='agenda'?days+1:42;
 const start=plus(base,page*size);
 return {start,end:plus(start,size-1)};
}
export function agendaOrder(a,b) {
 const start=e=>{try{return e.allDay?Date.parse(e.startDate):instant(e).epochMilliseconds;}catch{return Infinity;}};
 return Number(b.allDay)-Number(a.allDay)||start(a)-start(b)||a.id.localeCompare(b.id);
}
export function movedFrom(e) {
 const original=e.originalStart;
 if(!e.recurring||!original)return '';
 try {
  if(original.date)return e.allDay&&e.startDate===original.date?'':dateLabel(original.date,{weekday:'short',day:'numeric',month:'short',year:'numeric'})+ui(' · all day',' · hela dagen');
  const before=Temporal.Instant.from(original.dateTime),local=before.toZonedDateTimeISO(zone());
  if(!e.allDay&&before.equals(instant(e)))return '';
  const day=local.toPlainDate().toString();
  return (day===displayDay(e)?'':dateLabel(day,{weekday:'short',day:'numeric',month:'short',year:'numeric'})+' ')+local.toPlainTime().toString().slice(0,5);
 }catch{return '';}
}
export function removalLabel(e,peers,fresh) {
 const name=e.title.trim()||(fresh||e.source!=='local'||e.reviewRequired?ui('Event draft','Händelseutkast'):ui('Untitled event','Namnlös händelse'));
 const same=peers.filter(v=>v.id!==e.id&&v.title.trim().toLowerCase()===e.title.trim().toLowerCase());
 if(!same.length)return name;
 let label=e.startDate;
 try{label=dateLabel(e.startDate,{day:'numeric',month:'short',...(same.some(v=>v.startDate.slice(0,4)!==e.startDate.slice(0,4))?{year:'numeric'}:{})});}catch{}
 if(same.some(v=>v.startDate===e.startDate&&(v.allDay!==e.allDay||!e.allDay&&v.startTime!==e.startTime)))label+=' '+(e.allDay?ui('All day','Hela dagen'):e.startTime);
 return label+' · '+name;
}
