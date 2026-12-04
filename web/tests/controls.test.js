import {test} from 'node:test';
import assert from 'node:assert/strict';
import {newEvent} from '../src/model.js';
import {changedTime,withLength,lengthLabel} from '../src/controls.js';
const event=()=>({...newEvent('2026-12-04','local'),title:'Park walk',startTime:'09:00',endTime:'10:00'});
test('moving the start date carries a multi-day end by the same number of days',()=>{
 const next=changedTime({...event(),endDate:'2026-12-06'},'startDate','2026-12-31');assert.equal(next.endDate,'2027-01-02');
});
test('moving the start time retains length across midnight',()=>{
 const next=changedTime(event(),'startTime','23:30');assert.equal(next.endDate,'2026-12-05');assert.equal(next.endTime,'00:30');assert.equal(lengthLabel(next),'1 h');
});
test('an earlier end time on the same day means the next day',()=>{
 const next=changedTime({...event(),startTime:'22:00',endTime:'23:00'},'endTime','01:00');assert.equal(next.endDate,'2026-12-05');assert.equal(lengthLabel(next),'3 h');
});
test('duration presets retain the start and calculate an exact end',()=>{
 const next=withLength({...event(),startTime:'23:45'},90);assert.equal(next.endTime,'01:15');assert.equal(next.endDate,'2026-12-05');assert.equal(lengthLabel(next),'1 h 30 min');
});
