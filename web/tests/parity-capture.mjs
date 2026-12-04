import {chromium} from '@playwright/test';
import {mkdir, writeFile} from 'node:fs/promises';
import {initialState,newEvent,KEY} from '../src/model.js';
const out='../verification/web-parity';
await mkdir(out,{recursive:true});
const browser=await chromium.launch({headless:true});
try {
 const context=await browser.newContext({viewport:{width:412,height:860},deviceScaleFactor:1,timezoneId:'Europe/Budapest'});
 const page=await context.newPage();
 await page.goto(process.env.CALENDAR_QA_URL||'http://127.0.0.1:5187/');
 const state=initialState();state.day='2026-12-04';state.month='2026-12-01';state.preference='local';
 state.events=[{...newEvent(state.day,'local'),id:'reference-walk',title:'Park walk',startTime:'09:00',endTime:'10:00',location:'City park'},{...newEvent(state.day,'local'),id:'reference-reading',title:'Reading hour',startTime:'14:00',endTime:'15:00'}];
 state.events.push({...newEvent('2026-12-05','local'),id:'reference-outing',title:'Weekend outing',endDate:'2026-12-06',allDay:true});
 await writeFile(out+'/web-fixture.json',JSON.stringify(state,null,2));
 const prefix=process.env.CALENDAR_CAPTURE_PREFIX||'working';
 await page.addInitScript(({KEY,state})=>localStorage.setItem(KEY,JSON.stringify(state)),{KEY,state});await page.reload();await page.screenshot({path:out+`/web-${prefix}-month.png`});
 await page.locator('[data-action="expand"]').first().click();await page.screenshot({path:out+`/web-${prefix}-editor.png`});
 console.log('Isolated Chromium baseline captured');
} finally {await browser.close();}
