import {test} from 'node:test';
import assert from 'node:assert/strict';
import {Temporal} from '@js-temporal/polyfill';
import {newEvent} from '../src/model.js';
import {monthWeekLayout} from '../src/controls.js';
const now=Temporal.PlainDateTime.from('2026-12-04T11:37');
test('creation inherits the native next-hour today context, with 09:00 for other dates/late night',()=>{
 assert.equal(newEvent('2026-12-04','local',now).startTime,'12:00');
 assert.equal(newEvent('2026-12-05','local',now).startTime,'09:00');
 assert.equal(newEvent('2026-12-04','local',Temporal.PlainDateTime.from('2026-12-04T23:10')).startTime,'09:00');
});
test('month lays a multi-day event once ahead of single events and reports per-day overflow',()=>{
 const trip={...newEvent('2026-12-03','local',now),id:'trip',title:'Trip',allDay:true,endDate:'2026-12-07'},single={...newEvent('2026-12-04','local',now),id:'walk',title:'Walk'};
 const layout=monthWeekLayout([single,trip],'2026-11-30',1);
 assert.equal(layout.placed.length,1);assert.equal(layout.placed[0].event.id,'trip');assert.equal(layout.placed[0].first,3);assert.equal(layout.placed[0].last,6);assert.equal(layout.placed[0].opensRight,true);assert.equal(layout.hidden[4],1);
 const compact=monthWeekLayout([single,trip],'2026-11-30',2,false);assert.equal(compact.placed.length,1);assert.equal(compact.counts[4],2);
});
