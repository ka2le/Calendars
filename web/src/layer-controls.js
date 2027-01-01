import {ui,locale} from './language.js';
import {escape as esc,icon} from './controls.js';
import {layerColor,layerNames,layerOf,amountLabel,slotName} from './layers.js';

const peers={meals:['Food','Food'],workouts:['Sir KG','Sir-KG'],meditation:['One Breath','One-Breath'],weather:['Cloudbreak','Cloudbreak']};
const shapes={
 meals:'<circle cx="16" cy="16" r="15" fill="#bd4c08"/><path d="M11 7v18M7 7v7l4 2 4-2V7m7 9v9" stroke-width="2.4"/><path d="M23 6q-5 2-5 12h5Z" fill="white"/>',
 workouts:'<rect x="1" y="1" width="30" height="30" rx="6" fill="#214fa3"/><path transform="rotate(-32 16 16)" stroke-width="3" d="M4 16h24M9 9v14M23 9v14M5 13v6M27 13v6"/>',
 meditation:'<circle cx="16" cy="16" r="15" fill="#006c63"/><circle cx="16" cy="16" r="2.6" fill="white"/>'+Array.from({length:10},(_,i)=>`<path transform="rotate(${i*36} 16 16)" stroke="${i%2?'#92e6dc':'white'}" stroke-width="2.2" d="M16 11V${i%2?7:5}"/>`).join(''),
 weather:'<circle cx="11" cy="11" r="9" fill="#ffc83d" stroke="none"/><path d="M10 14a9 9 0 0 1 18 2a6 6 0 0 1-3 11H9a6.5 6.5 0 0 1 1-13" fill="#438fc1" stroke="none"/>'
};
export const layerIcon=layer=>`<svg class="layer-icon" viewBox="0 0 32 32" width="30" height="30" stroke="white" fill="none" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${shapes[layer]}</svg>`;
export function filterMenu(enabled,undo,layers){
 const title=ui('Filters','Filter');
 const rows=Object.entries(layerNames()).map(([layer,label])=>{
  const [name,path]=peers[layer],on=enabled.includes(layer),issue=on&&layers.issues[layer];
  const hint=layer==='meals'?ui('Suggestions from Food','Förslag från Food'):layer==='meditation'?ui('One Breath · daily totals','One Breath · per dag'):layer==='weather'&&layers.weather?layers.weather.place:name;
  return `<label>${layerIcon(layer)}<span>${label}<small>${esc(hint)}</small></span><input aria-label="${label}" type="checkbox" data-layer="${layer}" ${on?'checked':''}></label>
  ${issue?`<p class="peer-issue">${esc(issue)} · <a href="https://ka2le.github.io/${path}/" target="_blank" rel="noopener noreferrer">${ui('Open','Öppna')} ${name} ↗</a></p>`:''}`;
 }).join('');
 return `<details id="filter-menu" class="${enabled.length?'active':''}"><summary aria-label="${title}">
 <svg width="26" height="26" viewBox="0 0 32 32" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" aria-hidden="true"><path d="M4 7h3m6 0h15M4 16h15m6 0h3M4 25h6m6 0h12"/><circle cx="10" cy="7" r="3"/><circle cx="22" cy="16" r="3"/><circle cx="13" cy="25" r="3"/></svg><span class="hint">${title}</span></summary>
 <div class="popover"><div class="filter-head"><strong>${title}</strong>${enabled.length?`<button data-action="hide-layers">${ui('Hide all','Dölj alla')}</button>`:undo?`<button data-action="undo-layers">${ui('Undo','Ångra')}</button>`:''}</div>
 <small>${ui('Use data from these apps in this browser','Använd data från dessa appar i den här webbläsaren')}</small>${rows}</div></details>`;
}

export function markerRow(names) {
 return names.length?`<span class="markers">${names.map(layerIcon).join('')}</span>`:'';
}
export function layerRow(e) {
 const layer=layerOf(e),meal=!!e.slot,tag=meal?'button':'div';
 const duration=e.minutes?e.minutes+' min':e.tracked||layer==='workouts'?'&lt;1 min':'';
 const sessions=e.count?e.count+' '+(e.count===1?ui('session','pass'):ui('sessions','pass')):'';
 const caption=meal?slotName(e.slot):[peers[layer][0],sessions,duration].filter(Boolean).join(' · ');
 return `<article class="event overlay ${layer}" data-event="${esc(e.id)}" style="--source:${layerColor[layer]}">
 <${tag} class="event-summary" ${meal?'data-action="expand" aria-expanded="false"':''}>
 <span class="time">${e.allDay?'':esc(e.startTime)}${meal?`<small>${esc(e.endTime)}</small>`:''}</span>
 <span>${layerIcon(layer)}<span><strong>${esc(e.title||layerNames()[layer])}</strong><span class="meta">${caption}</span></span></span>
 </${tag}></article>`;
}
export function mealMenu(slots){
 if(!slots.length)return '';
 const label=ui('Plan meal','Planera måltid');
 return `<details class="meal-menu"><summary aria-label="${label}">${layerIcon('meals')}<span class="hint">${label}</span></summary>
 <div class="popover">${slots.map(slot=>`<button data-action="plan-meal" data-slot="${slot}">${slotName(slot)}</button>`).join('')}</div></details>`;
}
export function suggestions(titles,query){
 const matches=titles.filter(t=>t.toLocaleLowerCase().includes(query.trim().toLocaleLowerCase())).slice(0,4);
 return matches.length?`<small>${ui('Suggestions from Food','Förslag från Food')}</small>${matches.map(t=>`<button data-action="recipe">${esc(t)}</button>`).join('')}`:'';
}

const cloud='<path fill="#56738c" d="M6 17a4.5 4.5 0 0 1 0-9 6.4 6.4 0 0 1 12 0 4.5 4.5 0 0 1 0 9Z"/>';
const sun='<circle cx="12" cy="12" r="5" fill="#eb9518"/>'+Array.from({length:8},(_,i)=>`<path transform="rotate(${i*45} 12 12)" stroke="#eb9518" stroke-width="2.3" d="M12 4V2"/>`).join('');
const weatherShapes={
 clear:sun,cloud,partly:`<g transform="translate(7 0) scale(.7)">${sun}</g><g transform="translate(0 5) scale(.9)">${cloud}</g>`,
 fog:'<path stroke="#56738c" stroke-width="3" d="M6 7h12M3 12h18M6 17h12"/>',
 storm:cloud+'<path d="M12 10l-5 8h4l-2 6 9-10h-4l2-4Z" fill="#eb9518"/>',
 rain:cloud+'<path stroke="#087ad1" stroke-width="2.4" d="M7 18l-2 3M12 19l-2 3M18 18l-2 3"/>',
 snow:cloud+'<g fill="#087ad1"><circle cx="6" cy="20" r="1.9"/><circle cx="12" cy="22" r="1.9"/><circle cx="18" cy="20" r="1.9"/></g>',
 unknown:'<circle cx="12" cy="12" r="5" stroke="#56738c" stroke-width="2"/>'
};
function weatherSymbol(sample){
 return `<svg width="18" height="18" aria-hidden="true" fill="none" stroke-linecap="round" viewBox="0 0 24 24">${weatherShapes[sample.condition]}</svg>`;
}
function summary(sample) {
 const names={clear:ui('Clear','Klart'),cloud:ui('Cloudy','Molnigt'),partly:ui('Partly cloudy','Halvklart'),rain:ui('Rain','Regn'),snow:ui('Snow','Snö'),storm:ui('Storm','Åska'),fog:ui('Fog','Dimma')};
 return sample.temperature+'° '+(names[sample.condition]||'');
}
export const weatherLabel=day=>day?[summary(day.sample),amountLabel(day)?amountLabel(day)+' mm':''].filter(Boolean).join(', '):'';
export function monthWeather(day){
 if(!day)return '';
 const amount=amountLabel(day);
 return `<span class="forecast">${weatherSymbol(day.sample)}${amount?`<span style="--wet:${Math.min(1,Math.sqrt(day.total/15))*100}%">${esc(amount)}</span>`:''}</span>`;
}
const rainShade=mm=>`rgb(8 122 209 / ${.12+.43*Math.min(1,Math.sqrt(mm/4))})`;
export function weekRain(day,index,min,max){
 return day?.hours.map((mm,hour)=>{
  const t=hour*60;
  if(!mm||t<min||t>=max)return '';
  return `<span class="week-rain" style="left:${100*index/7}%;top:${100*(t-min)/(max-min)}%;height:${6000/(max-min)}%;background:${rainShade(mm)}"></span>`;
 }).join('')||'';
}
export function hourMenu(weather,date){
 const day=weather?.days[date];if(!day)return '';
 const amount=amountLabel(day),number=new Intl.NumberFormat(locale(),{maximumFractionDigits:2});
 return `<details class="hours-menu"><summary aria-label="${ui('Hourly forecast','Timprognos')} · ${esc(weather.place)} · ${esc(weatherLabel(day))}">${weatherSymbol(day.sample)}${amount?esc(amount)+' mm':summary(day.sample)}${icon('up')}</summary>
 <div class="popover"><strong>${esc(weather.place)}</strong>${day.samples.map(h=>`<div style="background:${h.mm?rainShade(h.mm):'transparent'}"><time>${h.time}</time>${weatherSymbol(h)}<span>${summary(h)}</span>${h.mm!==null?number.format(h.mm)+' mm':''}</div>`).join('')}
 <a href="https://open-meteo.com/" target="_blank" rel="noopener noreferrer">Open-Meteo</a> · Cloudbreak</div></details>`;
}
