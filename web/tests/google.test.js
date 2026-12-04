import {test} from 'node:test';
import assert from 'node:assert/strict';
import {GoogleCalendar} from '../src/google.js';
import {newEvent} from '../src/model.js';
test('disconnect clears transient reads/token without retaining a loading state',()=>{const api=new GoogleCalendar(()=>{});api.token='test-only';api.expires=Date.now()+10000;api.loading=true;api.sources=[{id:'a'}];api.events=[{}];api.disconnect();assert.equal(api.connected,false);assert.equal(api.loading,false);assert.deepEqual(api.sources,[]);assert.deepEqual(api.events,[]);});
test('Google creation first reconciles a stable ID; retry cannot blindly create duplicates',async()=>{
 const api=new GoogleCalendar(()=>{}),e={...newEvent('2026-12-04','calendar'),title:'Contract check',createId:'abcdef012345',zone:'UTC'};api.sources=[{id:'calendar',writable:true}];const calls=[];
 api.request=async(path,options)=>{calls.push({path,options});if(!options)throw Object.assign(Error('Missing'),{status:404});return {id:e.createId};};
 await api.write(e);assert.equal(calls.length,2);assert.equal(calls[1].options.method,'POST');assert.equal(JSON.parse(calls[1].options.body).id,e.createId);
 calls.length=0;api.request=async(path,options)=>{calls.push({path,options});return {id:e.createId};};await api.write(e);assert.equal(calls.length,1);assert.equal(calls[0].options,undefined);
});
test('Google updates/deletes keep original destination and use ETag concurrency checks',async()=>{
 const api=new GoogleCalendar(()=>{}),e={...newEvent('2026-12-04','original'),title:'Contract check',remoteId:'remote',etag:'"v2"',zone:'UTC'};api.sources=[{id:'original',writable:true}];const calls=[];api.request=async(path,options)=>{calls.push({path,options});return {};};await api.write(e);await api.remove(e);
 assert.equal(calls[0].path,'calendars/original/events/remote');assert.equal(calls[0].options.headers['If-Match'],'"v2"');assert.equal(calls[1].options.method,'DELETE');
 await assert.rejects(api.write({...e,recurring:true}));await assert.rejects(api.write({...e,source:'missing'}));
});
