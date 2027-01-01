import {test} from 'node:test';
import assert from 'node:assert/strict';
import {setLanguage,weekdays,message} from '../src/language.js';
import {localSource,dateLabel,destination,newEvent,parseBackup,initialState,mergeBackup,problem} from '../src/model.js';
import {changedTime,pickerDate,pickerTime,lengthLabel,viewLabels} from '../src/controls.js';
import {exportIcs} from '../src/ics.js';

test('interface selection localizes dates, views, validation and source labels without changing content',()=>{
 const event={...newEvent('2026-12-12','local'),title:'Today',notes:'Notes',allDay:true,endDate:'2026-12-14'};
 const raw=JSON.stringify(event);
 try{
  setLanguage('sv');
  assert.equal(weekdays().join(''),'MTOTFLS');
  assert.equal(viewLabels().agenda,'Händelser');
  assert.equal(localSource.name,'I den här webbläsaren');
  assert.equal(lengthLabel(event),'3 dagar');
  assert.equal(dateLabel(event.startDate,{weekday:'long'}),'lördag');
  assert.equal(message(problem({...event,title:''})),'Ange en titel för händelsen.');
  assert.equal(message('raw external detail'),'raw external detail');
  assert.match(exportIcs([event]),/SUMMARY:Today\r\n/);
  assert.equal(JSON.stringify(event),raw);
 }finally{setLanguage('en');}
 assert.equal(lengthLabel(event),'3 days');
 assert.equal(localSource.name,'On this browser');
});

test('visible Google choices break ties without overriding an explicit destination',()=>{
 const a={id:'a',google:true,writable:true,primary:true},b={...a,id:'b'};
 assert.equal(destination(null,[a,b],['b']).id,'b');
 assert.deepEqual(destination(null,[a,b],[]),{id:'local',fallback:true,ambiguous:true});
 assert.equal(destination(null,[{...a,primary:false},{...b,primary:false}],['a']).id,'a');
 assert.equal(destination('local',[a,b,localSource],['a']).id,'local');
 assert.deepEqual(destination('missing',[a,b],['a']),{id:'missing',unavailable:true});
});

test('Android review stays pending across merges without a private image path or write ID',()=>{
 const input={...newEvent('2026-12-12','local'),title:'Check time',startDate:'',endDate:'',startTime:'',endTime:'',
  reviewRequired:true,photo:'device-only.jpg',photoWarnings:'Verify time',createId:'device-only'};
 const imported=parseBackup(JSON.stringify({version:1,local:[],drafts:[input]}));
 const state=initialState();
 assert.equal(mergeBackup(state,imported),1);
 assert.equal(mergeBackup(state,imported),0);
 const [draft]=parseBackup(JSON.stringify(state)).drafts;
 assert.equal(state.events.length,0);
 assert.equal(draft.reviewRequired,true);
 assert.equal(draft.photoWarnings,'Verify time');
 assert.equal(draft.photo,undefined);
 assert.equal(draft.createId,undefined);
 assert.ok(problem(draft));
 assert.equal(pickerDate(draft.startDate,'2026-12-12'),'2026-12-01');
 assert.equal(pickerTime(draft.startTime),'09:00');
 const dated=changedTime(draft,'startDate','2026-12-12');
 assert.equal(dated.endDate,dated.startDate);
 assert.ok(problem(dated));
 assert.equal(problem({...dated,startTime:'11:15',endTime:'12:00'}),null);
});
