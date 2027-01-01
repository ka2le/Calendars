import {test} from 'node:test';
import assert from 'node:assert/strict';
import {amountLabel,availableSlots,forecastDays,readLayers} from '../src/layers.js';
import {calendarProblem,displayDay,fromGoogle,initialState,mergeBackup,movedFrom,newEvent,onDay,parseBackup,problem,removalLabel,windowFor,zone} from '../src/model.js';
import {monthWeekLayout} from '../src/controls.js';
const walk={...newEvent('2027-01-08','local'),startTime:'23:00',endTime:'01:00',endDate:'2027-01-09'};
test('untitled local slots can span midnight without relaxing provider writes',()=>{
 assert.equal(calendarProblem(walk),null);
 assert.ok(problem(walk));assert.ok(calendarProblem({...walk,reviewRequired:true}));
 assert.ok(onDay(walk,'2027-01-09'));
 assert.equal(monthWeekLayout([walk],'2027-01-04',2).placed[0].last,5);
 assert.equal(removalLabel(walk,[],true),'Event draft');
 assert.equal(removalLabel(walk,[{...walk,id:'b',startTime:'23:30'}],false),'8 Jan 23:00 · Untitled event');
});
test('window paging is reversible and does not drop overnight matches',()=>{
 const first=windowFor('month','2026-12-01',92),later=windowFor('month','2026-12-01',92,1);
 assert.equal(first.end,'2027-01-10');assert.equal(later.start,'2027-01-11');
 const train={...walk,startDate:first.end,endDate:later.start};
 assert.ok(onDay(train,first.end)&&onDay(train,later.start));
});
test('only actual moved Google occurrences carry an original slot',()=>{
 const g={id:'1',recurringEventId:'original',start:{date:'2027-01-21'},end:{date:'2027-01-22'},originalStartTime:{date:'2027-01-20'}};
 assert.match(movedFrom(fromGoogle(g,{id:'work'})),/20 Jan/);
 assert.equal(movedFrom(fromGoogle({...g,originalStartTime:g.start},{id:'work'})),'');
 assert.equal(movedFrom(fromGoogle({...g,recurringEventId:null},{id:'work'})),'');
});
test('peer access is opt-in and one unavailable peer cannot discard another',()=>{
 const seen=[];
 const read=key=>{seen.push(key);if(key.includes('breath'))return JSON.stringify({days:{'2027-01-11':{seconds:600,completed:2}}});return '{';};
 assert.deepEqual(readLayers([],read).events,[]);assert.deepEqual(seen,[]);
 const layers=readLayers(['meditation','workouts'],read);
 assert.equal(seen.length,2);assert.equal(layers.events[0].minutes,10);
 assert.ok(layers.events[0].allDay);assert.ok(layers.issues.workouts);
 assert.equal(layers.weather,null);
});
test('meal slots survive JSON transfer and do not overwrite an existing lunch',()=>{
 const meal={...walk,slot:'lunch',title:'Soup'},state=initialState();
 const imported=parseBackup(JSON.stringify({version:1,events:[meal],drafts:[]}));
 assert.equal(mergeBackup(state,imported),1);
 assert.deepEqual(availableSlots(state.events,displayDay(meal)),['dinner']);
 assert.equal(mergeBackup(state,{events:[{...meal,title:'Pasta'}],drafts:[]}),1);
 assert.equal(state.events.filter(e=>e.slot==='lunch').length,1);assert.equal(state.events.length,2);
});
function samples(start,count){
 const epoch=Date.parse(start)/1000;
 return Array.from({length:count},(_,i)=>({t:epoch+i*3600,temperature:2,code:0,amount:i===0?10:1}));
}
test('forecast counts the actual 23 and 25 hour local days and reads the ending sample',()=>{
 const spring=forecastDays(samples('2027-03-27T23:00Z',24),'Europe/Stockholm')['2027-03-28'];
 assert.ok(spring.complete);assert.equal(spring.total,23);assert.equal(spring.hours[2],null);
 const autumn=forecastDays(samples('2027-10-30T22:00Z',26),'Europe/Stockholm')['2027-10-31'];
 assert.ok(autumn.complete);assert.equal(autumn.total,25);assert.equal(autumn.hours[2],2);
});
test('fractional offsets split rain at local midnight and incomplete totals stay marked',()=>{
 const days=forecastDays(samples('2027-01-05T18:00Z',2),'Asia/Kolkata');
 assert.equal(days['2027-01-05'].total,.5);assert.equal(days['2027-01-06'].total,.5);
 assert.equal(amountLabel(days['2027-01-06']),'≥0.5');
 assert.equal(amountLabel({...days['2027-01-06'],total:0}),'');
});
test('Cloudbreak cached forecasts expire independently of filter state',()=>{
 const hours=samples('2027-01-05T18:00Z',12),now=hours[0].t;
 const read=key=>key.endsWith('history')?JSON.stringify({'59.8586,17.6389':[{fetched:now,hours}]}):null;
 assert.equal(readLayers(['weather'],read,now).weather.place,'Uppsala');
 assert.equal(readLayers(['weather'],read,now+10801).weather,null);
});
