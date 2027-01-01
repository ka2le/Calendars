import {ui,weekdays} from './language.js';
import {Temporal} from '@js-temporal/polyfill';
import {date,dateLabel,monthStart,monday,plus,monthMove,today,instant,zone,calendarProblem} from './model.js';
export const escape=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
export const viewLabels=()=>({month:ui('Month expanded','Månad, utökad'),compact:ui('Month compact','Månad, kompakt'),week:ui('Week view','Vecka'),agenda:ui('Event view','Händelser')});
export function icon(name){
 let paths='';
 if(name==='agenda')paths='<path d="M9 6.5h13M9 13.5h13M9 20.5h13"/><path stroke-width="3" d="M2 6.5h3M2 13.5h3M2 20.5h3"/>';
 else if(name==='more')paths='<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>';
 else if(name==='fullscreen')paths='<path d="M8 3H3v5m13-5h5v5M3 16v5h5m13-5v5h-5"/>';
 else if(name==='up')paths='<path d="m6 15 6-6 6 6"/>';
 else {paths='<rect x="2" y="4" width="20" height="18" rx="3"/><path d="M2 9h20M7 2v4m10-4v4"/>';
 if(name==='compact')paths+=[0,1].flatMap(r=>[0,1,2].map(c=>`<circle cx="${7+c*5}" cy="${13+r*5}" r=".65"/>`)).join('');
 else if(name==='week')paths+='<path d="M9 9v13m6-13v13M5.5 12v4m6.5 1v3m6.5-7v5"/>';
 else paths+=[0,1,2].flatMap(r=>[0,1,2].map(c=>`<path d="M${5+c*5} ${12+r*3.5}h2"/>`)).join('');}
 return `<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths}</svg>`;
}
export function friendly(d){try{return dateLabel(d,{weekday:'short',day:'numeric',month:'short',...(date(d).year!==date(today()).year?{year:'numeric'}:{})});}catch{return d||ui('Choose date','Välj datum');}}
export function onColor(color){const rgb=color.match(/[\da-f]{2}/gi)?.map(n=>parseInt(n,16)/255)||[0,0,0],v=rgb.map(c=>c<=.04045?c/12.92:((c+.055)/1.055)**2.4);return v[0]*.2126+v[1]*.7152+v[2]*.0722>.55?'#1b2540':'white';}
function spanDays(e){
 try{
  if(e.allDay)return {first:e.startDate,last:e.endDate<e.startDate?e.startDate:e.endDate};
  if(calendarProblem(e))return {first:e.startDate,last:e.startDate};
  return {first:instant(e).toZonedDateTimeISO(zone()).toPlainDate().toString(),last:instant(e,true).subtract({nanoseconds:1}).toZonedDateTimeISO(zone()).toPlainDate().toString()};
 }catch{return {first:e.startDate,last:e.startDate};}
}
// App.kt TitledWeek/CompactWeek share MonthLayout.layoutWeek: long spans occupy lanes first.
export function monthWeekLayout(events,start,lanes,singles=true){
 const finish=plus(start,6),used=Array.from({length:lanes},()=>Array(7).fill(false)),counts=Array(7).fill(0),hidden=Array(7).fill(0),placed=[];
 const spans=events.map(event=>({event,...spanDays(event)})).filter(s=>s.first<=finish&&s.last>=start);
 const column=d=>date(d).since(date(start)).days;
 spans.forEach(s=>{for(let i=column(s.first<start?start:s.first);i<=column(s.last>finish?finish:s.last);i++)counts[i]++;});
 const long=spans.filter(s=>s.first!==s.last).sort((a,b)=>a.first.localeCompare(b.first)||b.last.localeCompare(a.last));
 const short=singles?spans.filter(s=>s.first===s.last).sort((a,b)=>a.first.localeCompare(b.first)||Number(b.event.allDay)-Number(a.event.allDay)||a.event.startTime.localeCompare(b.event.startTime)):[];
 for(const span of [...long,...short]){
  const first=column(span.first<start?start:span.first),last=column(span.last>finish?finish:span.last),lane=used.findIndex(row=>row.slice(first,last+1).every(v=>!v));
  if(lane<0){for(let i=first;i<=last;i++)hidden[i]++;continue;}
  for(let i=first;i<=last;i++)used[lane][i]=true;
  placed.push({...span,first,last,lane,multi:span.first!==span.last,opensLeft:span.first<start,opensRight:span.last>finish});
 }
 return {placed,counts,hidden,spans};
}
export function changedTime(e,field,value){
 const next={...e,[field]:value};
 try{
 if(field==='startDate')next.endDate=plus(e.endDate,date(value).since(date(e.startDate)).days);
 if(field==='startTime'){
 const a=Temporal.PlainDateTime.from(`${e.startDate}T${e.startTime}`),b=Temporal.PlainDateTime.from(`${e.endDate}T${e.endTime}`),length=a.until(b).total('minutes');
 if(length>0){const end=Temporal.PlainDateTime.from(`${e.startDate}T${value}`).add({minutes:length});next.endDate=end.toPlainDate().toString();next.endTime=end.toPlainTime().toString({smallestUnit:'minute'});}
 }
 if(field==='endTime'&&e.startDate===e.endDate&&value<e.startTime)next.endDate=plus(e.endDate,1);
 }catch{if(field==='startDate')next.endDate=value;}return next;
}
export function withLength(e,minutes){const end=Temporal.PlainDateTime.from(`${e.startDate}T${e.startTime}`).add({minutes});return {...e,endDate:end.toPlainDate().toString(),endTime:end.toPlainTime().toString({smallestUnit:'minute'})};}
export function lengthLabel(e){try{if(e.allDay){const n=date(e.endDate).since(date(e.startDate)).days+1;return n>1?`${n} ${ui('days','dagar')}`:'';}const m=Temporal.PlainDateTime.from(`${e.startDate}T${e.startTime}`).until(Temporal.PlainDateTime.from(`${e.endDate}T${e.endTime}`)).total('minutes');return m>0?[m>=1440?`${Math.floor(m/1440)} d`:'',m%1440>=60?`${Math.floor(m%1440/60)} h`:'',m%60?`${m%60} min`:''].filter(Boolean).join(' '):'';}catch{return '';}}
export function datePicker(e,field,shown){
 const start=monday(shown),count=date(plus(monthMove(shown,1),-1)).since(date(start)).days>=35?42:35;
 return `<div class="inline-picker"><div class="picker-heading"><strong>${dateLabel(shown,{month:'long',year:'numeric'})}</strong><button data-action="picker-month" data-step="-1" aria-label="${ui('Previous picker month','Föregående månad i datumväljaren')}">‹</button><button data-action="picker-month" data-step="1" aria-label="${ui('Next picker month','Nästa månad i datumväljaren')}">›</button></div><div class="date-grid">${weekdays().map(s=>`<small>${s}</small>`).join('')}${Array.from({length:count},(_,i)=>{const d=plus(start,i);return `<button class="${monthStart(d)!==shown?'outside':''} ${d===e[field]?'selected':''}" data-action="pick-date" data-day="${d}" aria-label="${dateLabel(d,{weekday:'long',day:'numeric',month:'long',year:'numeric'})}" aria-pressed="${d===e[field]}">${date(d).day}</button>`;}).join('')}</div></div>`;
}
export function pickerTime(raw){
 return /^([01]\d|2[0-3]):[0-5]\d$/.test(raw)?raw:'09:00';
}
export function pickerDate(raw,day){
 try{return monthStart(raw);}catch{return monthStart(day);}
}
export function timePicker(e,field){
 const [h,m]=pickerTime(e[field]).split(':').map(Number),mins=[...new Set([...Array.from({length:12},(_,i)=>i*5),m])].sort((a,b)=>a-b);
 const name=label=>label==='Hour'?ui('Hour','Timme'):ui('Minute','Minut');
 const wheel=(values,selected,label)=>`<div class="wheel" tabindex="0" role="spinbutton" aria-label="${name(label)}" aria-valuemin="0" aria-valuemax="${label==='Hour'?23:59}" aria-valuenow="${selected}" data-wheel="${label}" data-values="${values.join(',')}">${values.map(v=>`<button tabindex="-1" data-action="pick-time" data-part="${label}" data-value="${v}" aria-label="${name(label)} ${v}" class="${v===selected?'selected':''}">${String(v).padStart(2,'0')}</button>`).join('')}</div>`;
 return `<div class="inline-picker time-picker"><div class="wheels">${wheel(Array.from({length:24},(_,i)=>i),h,'Hour')}<span>:</span>${wheel(mins,m,'Minute')}</div>${field==='endTime'&&e.startTime&&e.startDate?`<div class="lengths">${[15,30,60,90,120].map((n,i)=>`<button data-action="length" data-minutes="${n}">${['15 min','30 min','1 h','1 h 30','2 h'][i]}</button>`).join('')}</div>`:''}</div>`;
}
