import {date, plus, instant, zone} from './model.js';
import {Temporal} from '@js-temporal/polyfill';
const escape=s=>s.replaceAll('\\','\\\\').replaceAll('\n','\\n').replaceAll(';','\\;').replaceAll(',','\\,');
const unescape=s=>s.replace(/\\([nN,;\\])/g,(_,x)=>x.toLowerCase()==='n'?'\n':x);
const compact=d=>d.replaceAll('-','').replaceAll(':','').replace(/\.\d+Z$/,'Z');
function fold(line){const enc=new TextEncoder();let lines=[],part='';for(const c of line){if(enc.encode(part+c).length>73){lines.push(part);part=' '+c;}else part+=c;}lines.push(part);return lines.join('\r\n');}
export function exportIcs(events){
 const lines=['BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//ka2le//Calendars Web//EN','CALSCALE:GREGORIAN'];
 for(const e of events){lines.push('BEGIN:VEVENT',`UID:${escape(e.id)}@calendars-web`,`DTSTAMP:${compact(Temporal.Now.instant().toString({smallestUnit:'second'}))}`,`SUMMARY:${escape(e.title)}`);
  if(e.allDay)lines.push(`DTSTART;VALUE=DATE:${compact(e.startDate)}`,`DTEND;VALUE=DATE:${compact(plus(e.endDate,1))}`);
  else lines.push(`DTSTART:${compact(instant(e).toString({smallestUnit:'second'}))}`,`DTEND:${compact(instant(e,true).toString({smallestUnit:'second'}))}`);
  if(e.location)lines.push(`LOCATION:${escape(e.location)}`);if(e.notes)lines.push(`DESCRIPTION:${escape(e.notes)}`);lines.push('END:VEVENT');
 }return [...lines,'END:VCALENDAR',''].map(fold).join('\r\n');
}
export function importIcs(raw){
 if(!raw.includes('BEGIN:VCALENDAR'))throw Error('This is not an iCalendar file.');
 const text=raw.replace(/\r?\n[ \t]/g,''),events=[];let skipped=0;
 for(const section of text.split('BEGIN:VEVENT').slice(1)){
  const block=section.split('END:VEVENT')[0],props={};
  for(const line of block.split(/\r?\n/)){const i=line.indexOf(':');if(i<0)continue;const key=line.slice(0,i),name=key.split(';')[0];props[name]={key,value:line.slice(i+1)};}
  if(props.RRULE||props.RDATE||props.EXDATE||props['RECURRENCE-ID']){skipped++;continue;}
  try{
   const start=props.DTSTART,end=props.DTEND,allDay=start?.value.length===8;
   function parse(p){if(!p)throw Error('Missing date');const v=p.value;const d=`${v.slice(0,4)}-${v.slice(4,6)}-${v.slice(6,8)}`;date(d);if(v.length===8)return {day:d,time:'09:00'};
    const time=`${v.slice(9,11)}:${v.slice(11,13)}:${v.slice(13,15)||'00'}`;
    const tz=p.key.match(/TZID="?([^;"\r]+)"?/)?.[1]||zone();
    const z=v.endsWith('Z')?Temporal.Instant.from(`${d}T${time}Z`).toZonedDateTimeISO(zone()):Temporal.PlainDateTime.from(`${d}T${time}`).toZonedDateTime(tz,{disambiguation:'reject'});
    return {day:z.toPlainDate().toString(),time:z.toPlainTime().toString().slice(0,5),zone:z.timeZoneId};
   }
   const a=parse(start),b=end?parse(end):allDay?{day:plus(a.day,1)}:null;if(!b)throw Error('Missing end');
   events.push({id:crypto.randomUUID(),source:'local',title:unescape(props.SUMMARY?.value||''),startDate:a.day,endDate:allDay?plus(b.day,-1):b.day,startTime:a.time,endTime:b.time||'10:00',allDay,zone:a.zone||zone(),location:unescape(props.LOCATION?.value||''),notes:unescape(props.DESCRIPTION?.value||'')});
  }catch{skipped++;}
 }if(!events.length&&!skipped)throw Error('No calendar events found.');return {events,drafts:[],skipped};
}
