import {Temporal} from '@js-temporal/polyfill';
import {date,displayDay,plus,zone} from './model.js';
import {ui,locale} from './language.js';

export const peerKeys={
 workouts:['sir-kg.web.book.v1'],
 meditation:['one-breath.meditation.v1'],
 weather:['cloudbreak.web.v1.places','cloudbreak.web.v1.history']
};
export const layerNames=()=>({
 meals:ui('Meals','Måltider'),workouts:ui('Workouts','Träningspass'),
 meditation:ui('Meditation','Meditation'),weather:ui('Weather','Väder')
});
export const slotName=slot=>slot==='lunch'?'Lunch':ui('Dinner','Middag');
export const layerColor={meals:'#bd4c08',workouts:'#214fa3',meditation:'#006c63',weather:'#438fc1'};
export const layerOf=e=>e.slot?'meals':e.layer;
export const availableSlots=(events,day)=>['lunch','dinner'].filter(slot=>!events.some(e=>e.slot===slot&&displayDay(e)===day));
const hour=3600000;
const clock=value=>value.toPlainTime().toString().slice(0,5);
const local=ms=>Temporal.Instant.fromEpochMilliseconds(ms).toZonedDateTimeISO(zone());
const dayOf=z=>z.toPlainDate().toString();

function workouts(data) {
 if(!Array.isArray(data?.sessions))return [];
 return data.sessions.flatMap(s=>{
  if(!Number.isSafeInteger(s?.started)||!Number.isSafeInteger(s.ended)||s.ended<=s.started||typeof s.id!=='string')return [];
  const start=local(s.started),end=local(Math.ceil(s.ended/60000)*60000);
  return [{id:'workout-'+s.id,source:'overlay',layer:'workouts',zone:zone(),title:typeof s.name==='string'?s.name:'',
   startDate:dayOf(start),startTime:clock(start),endDate:dayOf(end),endTime:clock(end),
   allDay:false,minutes:Math.floor((s.ended-s.started)/60000)}];
 });
}

// The web journal stores only daily totals. Never guess a time for a practice.
function meditation(data) {
 return Object.entries(data?.days??{}).flatMap(([day,d])=>{
  const count=(d?.completed??0)+(d?.registered??0);
  if(!Number.isSafeInteger(count)||count<0||!Number.isFinite(d?.seconds)||d.seconds<0||(!count&&!d.seconds))return [];
  try{if(date(day).toString()!==day)return [];}catch{return [];}
  return [{id:'meditation-'+day,source:'overlay',layer:'meditation',title:layerNames().meditation,
   allDay:true,startDate:day,endDate:day,startTime:'',endTime:'',count,minutes:Math.floor(d.seconds/60),tracked:!!d.seconds}];
 });
}

function condition(code,amount,snow) {
 if([95,96,97,99].includes(code))return 'storm';
 if(snow>0||[71,73,75,77,85,86].includes(code))return 'snow';
 if(amount>0||[51,53,55,56,57,61,63,65,66,67,80,81,82].includes(code))return 'rain';
 return ({0:'clear',1:'clear',2:'partly',3:'cloud',45:'fog',48:'fog'})[code]??'unknown';
}
function representative(samples) {
 const ordered=[...samples].sort((a,b)=>Math.abs(a.hour-12)-Math.abs(b.hour-12));
 const daylight=ordered.filter(h=>h.hour>=7&&h.hour<=18),pool=daylight.length?daylight:ordered;
 const frequencies=new Map();
 for(const h of pool)frequencies.set(h.condition,(frequencies.get(h.condition)||0)+1);
 return ordered.find(h=>h.condition==='storm')||ordered.find(h=>['rain','snow'].includes(h.condition))||
  pool.find(h=>frequencies.get(h.condition)===Math.max(...frequencies.values()));
}

// Cloudbreak web stores accumulated precipitation at the END of the preceding hour.
// Split its UTC intervals across local hours, including half-hour offsets and DST days.
export function forecastDays(hours,tz=zone()) {
 const byStart=new Map(hours.filter(h=>Number.isSafeInteger(h?.t)).map(h=>[h.t,h])),days={};
 for(const [t,h] of [...byStart].sort(([a],[b])=>a-b)){
  if(!Number.isFinite(h.temperature))continue;
  const next=byStart.get(t+3600),amount=Number.isFinite(next?.amount)&&next.amount>=0?next.amount:null;
  for(let time=t*1000;time<(t+3600)*1000;){
   const z=Temporal.Instant.fromEpochMilliseconds(time).toZonedDateTimeISO(tz);
   const length=Math.min((t+3600)*1000-time,hour-(z.minute*60+z.second)*1000);
   const day=days[dayOf(z)]??={samples:[],hours:Array(24).fill(null),coverage:0,total:0};
   const mm=amount===null?null:amount*length/hour;
   day.samples.push({time:clock(z),hour:z.hour,temperature:Math.round(h.temperature),condition:condition(h.code,amount,next?.snow),mm});
   if(mm!==null){
    day.hours[z.hour]=(day.hours[z.hour]??0)+mm;
    day.coverage+=length;day.total+=mm;
   }
   time+=length;
  }
 }
 for(const [key,day] of Object.entries(days)){
  day.complete=day.coverage===date(plus(key,1)).toZonedDateTime(tz).epochMilliseconds-date(key).toZonedDateTime(tz).epochMilliseconds;
  day.sample=representative(day.samples);
 }
 return days;
}
export function amountLabel(day){
 if(!day.coverage||!day.complete&&!day.total)return '';
 const places=day.total>=10?0:1,scale=10**places;
 const number=new Intl.NumberFormat(locale(),{maximumFractionDigits:places,useGrouping:false});
 if(day.total>0&&day.total<.1)return day.complete?'<'+number.format(.1):'>0';
 return (day.complete?'':'≥')+number.format(day.complete?day.total:Math.floor(day.total*scale)/scale);
}
function forecast(places,history,now){
 // Cloudbreak's initial place is Uppsala until its first explicit selection.
 const p=!places?{name:'Uppsala',lat:59.8586,lon:17.6389}:places.selected==='current'?places.current:places.places.find(p=>p.id===places.selected);
 if(!Number.isFinite(p?.lat)||!Number.isFinite(p?.lon))return null;
 const latest=history?.[p.lat.toFixed(4)+','+p.lon.toFixed(4)]?.at(-1);
 if(!Number.isFinite(latest?.fetched)||!Array.isArray(latest.hours)||latest.hours.length>300)return null;
 if(now-latest.fetched>10800||!latest.hours.some(h=>h?.t>now))return {stale:true};
 return {place:places?.selected==='current'?ui('Current location','Aktuell plats'):p.name,days:forecastDays(latest.hours),fetched:latest.fetched};
}

// Only enabled layers may access peer storage. Projections are in memory, never
// part of an event book, remote write or backup.
export function readLayers(enabled,read,now=Date.now()/1000){
 const result={events:[],weather:null,issues:{}};
 for(const layer of enabled){
  if(!Object.hasOwn(peerKeys,layer))continue;
  try{
   const data=peerKeys[layer].map(key=>JSON.parse(read(key)||'null'));
   if(layer==='weather'){
    const weather=forecast(...data,now);
    if(weather?.stale)result.issues.weather=ui('Refresh the saved forecast','Uppdatera den sparade prognosen');
    else if(!weather||!Object.keys(weather.days).length)result.issues.weather=ui('No saved forecast','Ingen sparad prognos');
    else result.weather=weather;
   }else{
    const rows=layer==='workouts'?workouts(data[0]):meditation(data[0]);
    if(!rows.length)result.issues[layer]=ui('No sessions here yet','Inga pass här än');
    result.events.push(...rows);
   }
  }catch(error){result.issues[layer]=ui('Could not read','Kunde inte läsa')+' · '+error.message;}
 }
 return result;
}

const request=req=>new Promise((resolve,reject)=>{
 req.onsuccess=()=>resolve(req.result);
 req.onerror=()=>reject(req.error);
});
export async function foodSuggestions(){
 // Don't create an empty Food notebook when Food has never run here.
 if(!globalThis.indexedDB)return [];
 const open=indexedDB.open('food.notebook');
 let missing=false;
 open.onupgradeneeded=()=>{missing=true;open.transaction.abort();};
 const db=await request(open).catch(error=>{if(!missing)throw error;});
 if(!db)return [];
 try{
  const book=await request(db.transaction('local','readonly').objectStore('local').get('book'));
  return (book?.meals?.sections??[]).flatMap(section=>section.items)
   .filter(row=>!row.checked&&!row.meta?.disabled&&typeof row.text==='string'&&row.text.trim())
   .map(row=>row.text.trim());
 }finally{db.close();}
}
