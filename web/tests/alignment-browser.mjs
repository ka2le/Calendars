// Bounded host alignment check, using a fresh task-owned browser context.
import {chromium} from '@playwright/test';
import {mkdir} from 'node:fs/promises';
import assert from 'node:assert/strict';
import {initialState,newEvent} from '../src/model.js';
const out='../verification/web-parity/alignment';await mkdir(out,{recursive:true});
const browser=await chromium.launch({headless:true});
try{
 const page=await browser.newPage({viewport:{width:412,height:860},timezoneId:'Europe/Budapest'});
 const state={...initialState(),day:'2026-12-04',month:'2026-12-01',preference:'local'};
 state.events=[{...newEvent(state.day,'local'),id:'walk',title:'Park walk',startTime:'09:00',endTime:'10:00'},{...newEvent('2026-12-03','local'),id:'trip',title:'Museum visit',endDate:'2026-12-07',allDay:true}];
 await page.addInitScript(s=>localStorage.setItem('ka2le.calendars.web.v1',JSON.stringify(s)),state);await page.goto('http://127.0.0.1:5187/');
 await page.locator('.month-span').first().waitFor();assert.equal(await page.locator('.month-span.solid').count(),2);await page.screenshot({path:out+'/month.png'});
 const view=async name=>{await page.getByLabel('Calendar view',{exact:true}).click();await page.getByRole('button',{name,exact:true}).click();};
 await view('Month compact');await page.screenshot({path:out+'/compact.png'});assert.equal(await page.locator('.month.compact .month-span').count(),2);
 await view('Week view');assert.equal(await page.locator('.week-all-day').count(),1);await page.screenshot({path:out+'/week.png'});
 await page.locator('.week-event').first().click();await page.getByRole('textbox',{name:'Event title',exact:true}).waitFor();
 await page.getByRole('button',{name:'Start time',exact:true}).click();assert.equal(await page.locator(':focus').getAttribute('data-picker'),'startTime');await page.getByRole('spinbutton',{name:'Hour',exact:true}).focus();await page.keyboard.press('ArrowDown');assert.equal(await page.locator(':focus').getAttribute('data-wheel'),'Hour');
 await page.screenshot({path:out+'/wheel.png'});await page.keyboard.press('Escape');assert.equal(await page.locator(':focus').getAttribute('data-picker'),'startTime');
 await page.getByRole('button',{name:'Start date',exact:true}).click();await page.getByRole('button',{name:'Next picker month',exact:true}).click();assert.equal(await page.locator(':focus').getAttribute('data-step'),'1');await page.keyboard.press('Escape');
 await page.getByLabel('Calendar view',{exact:true}).click();await page.getByRole('button',{name:'Fullscreen',exact:true}).click();await page.waitForFunction(()=>!!document.fullscreenElement);assert.equal(await page.locator('#view-menu').evaluate(e=>e.open),false);await page.getByLabel('Calendar view',{exact:true}).click();await page.getByRole('button',{name:'Exit fullscreen',exact:true}).click();await page.waitForFunction(()=>!document.fullscreenElement);
 await page.setViewportSize({width:860,height:412});await page.screenshot({path:out+'/landscape.png'});assert.equal(await page.getByRole('textbox',{name:'Event title',exact:true}).inputValue(),'Park walk');assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 console.log('Alignment: month spans/compact bars, week selection and all-day spans, picker keyboard focus, fullscreen menu dismissal and orientation checked in isolated Chromium.');
}finally{await browser.close();}
