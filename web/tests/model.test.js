import {test} from 'node:test';
import assert from 'node:assert/strict';
import {destination,localSource,newEvent,problem,googleBody,fromGoogle,weekBlocks,parseBackup,initialState,mergeBackup,monday,isoWeek,onDay,zone,instant} from '../src/model.js';
import {importIcs,exportIcs} from '../src/ics.js';
const primary={id:'primary@example.test',name:'Main',google:true,primary:true,writable:true};
const secondary={id:'second@example.test',name:'Other',google:true,writable:true};
test('new events prefer a verified writable Google primary without altering explicit choices',()=>{
 assert.equal(destination(null,[localSource,primary,secondary]).id,primary.id);
 assert.equal(destination('local',[localSource,primary]).id,'local');
 assert.equal(destination(secondary.id,[localSource,primary,secondary]).id,secondary.id);
 assert.deepEqual(destination('missing',[localSource,primary]),{id:'missing',unavailable:true});
});
test('automatic destination falls back locally with notice for absent or ambiguous Google accounts',()=>{
 assert.deepEqual(destination(null,[localSource]),{id:'local',fallback:true,ambiguous:false});
 assert.equal(destination(null,[{...primary,writable:false},localSource]).id,'local');
 assert.equal(destination(null,[{...primary,primary:false},secondary]).ambiguous,true);
 assert.equal(destination(null,[secondary]).id,secondary.id);
 assert.equal(newEvent('2026-12-04').source,'google-default');
});
const event={...newEvent('2026-12-04','local'),title:'Planning',startTime:'09:00',endTime:'10:00',zone:'Europe/Budapest'};
test('Monday-first weeks keep ISO year boundaries',()=>{assert.equal(monday('2021-01-01'),'2020-12-28');assert.equal(isoWeek('2021-01-01'),53);});
test('all-day multi-day uses exclusive Google UTC-free date boundary',()=>{
 const e={...event,allDay:true,startDate:'2026-03-28',endDate:'2026-03-30'};
 assert.deepEqual(googleBody(e).end,{date:'2026-03-31'});assert.equal(onDay(e,'2026-03-30'),true);assert.equal(onDay(e,'2026-03-31'),false);
 const back=fromGoogle({id:'x',summary:e.title,start:{date:'2026-03-28'},end:{date:'2026-03-31'}},primary);assert.equal(back.endDate,'2026-03-30');
});
test('zones retain actual instants and DST gaps/overlaps are rejected',()=>{
 assert.equal(googleBody(event).start.dateTime,'2026-12-04T08:00:00Z');
 const gap={...event,startDate:'2026-03-29',endDate:'2026-03-29',startTime:'02:30',endTime:'04:00'};assert.ok(problem(gap));
 assert.ok(problem({...gap,startDate:'2026-10-25',endDate:'2026-10-25'}));
 assert.ok(problem({...event,endTime:'08:00'}));assert.ok(problem({...event,title:''}));
});
test('week overlap lanes remain linear and overnight clips to days',()=>{
 const a={...event,zone:zone(),startDate:'2026-12-01',endDate:'2026-12-01'},b={...event,zone:zone(),id:'b',startDate:'2026-12-01',endDate:'2026-12-01',startTime:'09:30',endTime:'11:00'};
 const blocks=weekBlocks([a,b],'2026-11-30');assert.equal(blocks.length,2);assert.equal(blocks[0].lanes,2);assert.notEqual(blocks[0].lane,blocks[1].lane);assert.equal(blocks[0].start,540);
});
test('JSON merge preserves unfinished drafts, detects invalid files and keeps conflicting IDs',()=>{
 const state=initialState(),draft={...event,title:''};const backup=parseBackup(JSON.stringify({...state,events:[draft]}));assert.equal(mergeBackup(state,backup),1);assert.equal(mergeBackup(state,backup),0);
 assert.equal(mergeBackup(state,{events:[{...draft,title:'Different'}],drafts:[]}),1);assert.equal(state.events.length,2);assert.notEqual(state.events[0].id,state.events[1].id);
 assert.throws(()=>parseBackup('{"version":1,"events":[{}],"drafts":[]}'));
 const original={...initialState(),events:[event]};assert.equal(mergeBackup(original,parseBackup(JSON.stringify(original))),0);
});
test('Android backup imports dates and never retains provider ownership',()=>{
 const e={...event,startDate:'04.12.2026',endDate:'04.12.2026'};const imported=parseBackup(JSON.stringify({version:1,local:[e],drafts:[{...e,source:'42',provider:123}]}));
 assert.equal(imported.events[0].startDate,'2026-12-04');assert.equal(imported.drafts[0].source,'google-default');assert.equal(imported.drafts[0].remoteId,undefined);
});
test('portable ICS round-trips real local data and reports unsupported recurring records',()=>{
 const imported=importIcs(exportIcs([{...event,title:'A, B; C',notes:'Line 1\nLine 2'}]));assert.equal(imported.events[0].title,'A, B; C');assert.equal(imported.events[0].notes,'Line 1\nLine 2');assert.equal(instant(imported.events[0]).toString(),instant(event).toString());
 const repeat=importIcs('BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART:20261204T090000Z\nRRULE:FREQ=DAILY\nEND:VEVENT\nEND:VCALENDAR');assert.equal(repeat.skipped,1);assert.equal(repeat.events.length,0);
});
