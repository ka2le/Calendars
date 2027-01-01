import {chromium} from '@playwright/test';
import {preview} from 'vite';
import assert from 'node:assert/strict';
import {mkdir,readFile} from 'node:fs/promises';
import {initialState,newEvent} from '../src/model.js';

const out=process.env.CALENDAR_QA_OUT||'.qa';
await mkdir(out,{recursive:true});
const server=await preview({base:'/Calendars/',preview:{host:'127.0.0.1',port:0}});
const browser=await chromium.launch({headless:true});
try{
 const page=await browser.newPage({viewport:{width:412,height:900},timezoneId:'Europe/Budapest',deviceScaleFactor:2,isMobile:true,hasTouch:true});
 page.setDefaultTimeout(4200);
 const errors=[];page.on('pageerror',e=>{errors.push(e.message);console.error(e.message);});
 await page.clock.setFixedTime(new Date('2027-01-13T10:00:00+01:00'));
 const fixture=initialState();
 Object.assign(fixture,{day:'2027-01-13',month:'2027-01-01',events:[]});
 const add=(day,title,start='09:00',end='10:00',more={})=>{
  const d='2027-01-'+String(day).padStart(2,'0');
  fixture.events.push({...newEvent(d,'local'),title,startTime:start,endTime:end,...more});
 };
 add(4,'Studio');add(6,'Train');add(8,'Cabin weekend','09:00','10:00',{allDay:true,endDate:'2027-01-10'});
 add(11,'Yoga','08:00','09:30');add(12,'Library','14:00','16:00');add(13,'Sketch','10:00','11:30',{location:'Botanical gardens'});
 add(14,'Piano','16:00','17:30');add(15,'Film','18:00','20:00');add(17,'Hike','11:00','15:00');
 add(20,'Lunch');add(21,'Design workshop','09:00','10:00',{allDay:true,endDate:'2027-01-23'});add(28,'Train');add(30,'Show');
 await page.addInitScript(s=>{
  if(sessionStorage.seeded)return;
  sessionStorage.seeded='1';
  localStorage.setItem('ka2le.calendars.web.v1',JSON.stringify(s));
  const sessions=[6,11,13,16,19,23,26].map(n=>{
   const started=new Date(2027,0,n,15,0).getTime();
   return {id:'workout'+n,name:'Strength training',started,ended:started+3600000};
  });
  localStorage.setItem('sir-kg.web.book.v1',JSON.stringify({version:1,sessions}));
  localStorage.setItem('one-breath.meditation.v1',JSON.stringify({version:1,days:{'2027-01-09':{seconds:600,completed:1},'2027-01-12':{seconds:900,completed:1},'2027-01-14':{seconds:960,completed:2}}}));
  const hours=Array.from({length:145},(_,i)=>({t:new Date(2027,0,11,i).getTime()/1000,temperature:3+Math.round(4*Math.sin((i-6)*Math.PI/12)),code:[0,1,2,3,61,2,3][Math.floor(i/24)],amount:i===44?1.5:i===88?3:i===107?.4:i===108?1.2:0}));
  localStorage.setItem('cloudbreak.web.v1.history',JSON.stringify({'59.8586,17.6389':[{fetched:new Date(2027,0,13,9,0).getTime()/1000,hours}]}));
 },fixture);
 await page.goto(server.resolvedUrls.local[0]);
 const get=q=>page.locator(q),act=action=>get('[data-action="'+action+'"]').first().click();
 const view=async name=>{await get('#view-menu summary').click();await get('[data-view="'+name+'"]').click();};
 const shot=async name=>{await page.evaluate(()=>document.fonts.ready);await page.screenshot({path:out+'/calendars-'+name+'.png'});};
 const saved=()=>page.evaluate(()=>JSON.parse(localStorage.getItem('ka2le.calendars.web.v1')));
 const overflow=async()=>assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 await page.evaluate(()=>new Promise((resolve,reject)=>{
  const open=indexedDB.open('food.notebook',1);open.onupgradeneeded=()=>open.result.createObjectStore('local');
  open.onsuccess=()=>{
   const db=open.result,t=db.transaction('local','readwrite');
   t.objectStore('local').put({meals:{sections:[{items:[{text:'Mushroom risotto'},{text:'Chowder',checked:true}]}]}},'book');
   t.oncomplete=()=>{db.close();resolve();};t.onerror=reject;
  };
 }));
 try{
  assert.equal(await get('.overlay').count(),0);
  await get('#filter-menu summary').click();
  for(const name of ['workouts','weather','meditation','meals'])await get('[data-layer="'+name+'"]').check();
  await shot('filters');
  assert.equal(await get('.workouts').count(),1);
  await act('hide-layers');assert.equal(await get('.overlay').count(),0);await act('undo-layers');
  await page.keyboard.press('Escape');
  await get('.meal-menu summary').click();await get('[data-slot="lunch"]').click();
  assert.equal(await get('[data-action="recipe"]').count(),1);await act('recipe');
  await page.reload();await get('.meals').waitFor();
  assert.equal(await get('.meals strong').innerText(),'Mushroom risotto');
  await overflow();await page.evaluate(()=>window.scrollTo(0,0));await page.waitForTimeout(220);await shot('month');
  await view('week');await page.waitForTimeout(220);await shot('week');
  assert.ok(await get('.week-rain').count()>0);
  await get('.hours-menu summary').click();
  assert.equal(await get('.hours-menu time').count(),24);
  await shot('hours');await page.keyboard.press('Escape');
  await get('.meals .event-summary').click();await get('[data-picker="startTime"]').click();
  await get('[data-part=Hour][data-value="13"]').click();
  assert.equal((await saved()).events.find(e=>e.slot).endTime,'14:30');
  await page.keyboard.press('Escape');await act('remove');await act('undo');
  assert.equal(await get('.event-title').inputValue(),'Mushroom risotto');
  await act('collapse');await view('month');await act('add');
  await page.getByText('Keep slot',{exact:true}).waitFor();await page.keyboard.press('Escape');
  assert.equal((await saved()).events.length,fixture.events.length+1);
  await act('undo');await get('.event-title').fill('Drawing');
  await get('#view-menu summary').click();await act('search');
  await get('#search').fill('nonexistent');
  assert.equal(await get('.outside-results').count(),1);
  assert.match(await get('.empty').innerText(),/No matches/);
  await get('#search').fill('Drawing');assert.equal(await get('.outside-results').count(),0);
  await get('.search-range [data-step="1"]').click();
  assert.equal(await get('.outside-results').count(),1);
  await page.reload();assert.equal(await get('#search').inputValue(),'Drawing');
  await get('.search-range [data-step="-1"]').click();assert.equal(await get('.outside-results').count(),0);
  await act('close-search');await get('[data-picker=startTime]').click();
  for(const [width,height] of [[320,680],[860,412],[1150,860]]){
   await page.setViewportSize({width,height});await page.waitForTimeout(300);
   assert.equal(await get('.event-title').inputValue(),'Drawing');await overflow();await shot(width);
  }
  await act('sources');const ready=page.waitForEvent('download');await act('backup');
  const file=await ready;const raw=await readFile(await file.path(),'utf8');
  assert.ok(!/Strength training|meditation|cloudbreak/i.test(raw));assert.match(raw,/Mushroom risotto/);
  await get('#language summary').click();await get('input[value=sv]').check();await act('sources');
  await page.getByLabel('Filter',{exact:true}).click();
  await page.getByRole('checkbox',{name:'Träningspass'}).waitFor();
  await page.keyboard.press('Escape');
  await page.evaluate(()=>{
   const set=Storage.prototype.setItem;
   Storage.prototype.setItem=function(key,value){
    if(key==='ka2le.calendars.web.v1')throw Error('Storage test');
    return set.call(this,key,value);
   };
   window.restoreStorage=()=>{Storage.prototype.setItem=set;};
  });
  await get('.event-title').fill('Drawing edits');
  await get('[data-action=retry-store]').waitFor();await page.evaluate(()=>window.restoreStorage());
  await act('retry-store');assert.equal(await get('[data-action=retry-store]').count(),0);
  assert.ok((await saved()).events.some(e=>e.title==='Drawing edits'));
  await act('sources');
  await get('#import-file').setInputFiles({name:'clinic.json',mimeType:'application/json',buffer:Buffer.from(JSON.stringify({
   version:1,local:[],drafts:[{...fixture.events[0],source:'local',id:'review',title:'Clinic',startDate:'',endDate:'',reviewRequired:true,photo:'device-only.jpg',photoWarnings:'Check this appointment'}]
  }))});
  await get('[data-event=review] .event-summary').click();
  assert.equal(await get('[data-action=approve]').isDisabled(),true);
  assert.equal((await saved()).drafts[0].photo,undefined);
  assert.deepEqual(errors,[]);
  console.log('Passed layers, meal edits, forecast, search, cancellation, reload, rotation, local backup isolation and Swedish controls.');
 }catch(error){await shot('error');console.error((await get('body').innerText()).slice(0,800));throw error;}
}finally{await browser.close();server.httpServer.close();}
