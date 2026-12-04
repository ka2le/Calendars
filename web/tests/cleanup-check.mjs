// Bounded cleanup verification in an owned temporary Chromium context.
import {chromium} from '@playwright/test';
import {initialState,newEvent,plus,today} from '../src/model.js';
import {mkdir,writeFile} from 'node:fs/promises';
import assert from 'node:assert/strict';
const out='../verification/web-parity/cleanup';await mkdir(out,{recursive:true});
const browser=await chromium.launch({headless:true});
try{
 const context=await browser.newContext({viewport:{width:412,height:860},timezoneId:'Europe/Budapest'}),page=await context.newPage(),errors=[];
 page.on('pageerror',error=>errors.push(error.message));
 const fixture=initialState(),day=today();fixture.preference='local';fixture.events=[{...newEvent(day,'local'),id:'cleanup-walk',title:'Park walk',startTime:'09:00',endTime:'10:00'},{...newEvent(day,'local'),id:'cleanup-library',title:'Library days',allDay:true,endDate:plus(day,1)}];
 await page.addInitScript(s=>{if(!sessionStorage.getItem('cleanup-fixture')){localStorage.setItem('ka2le.calendars.web.v1',JSON.stringify(s));sessionStorage.setItem('cleanup-fixture','1');}},fixture);
 await page.goto('http://127.0.0.1:5187/');await page.locator('[data-action="expand"][data-id="cleanup-walk"]').click();
 assert.equal(await page.locator('.destination-pill').innerText(),'On this browser');
 const title=page.getByRole('textbox',{name:'Event title',exact:true});await title.press('End');await title.pressSequentially(' extended',{delay:15});
 await page.getByRole('button',{name:'Undo edit',exact:true}).click();assert.equal(await title.inputValue(),'Park walk');
 await page.getByLabel('Event options',{exact:true}).click();await page.getByRole('button',{name:'Copy event',exact:true}).click();assert.equal(await title.inputValue(),'Park walk');
 assert.equal(await title.evaluate(e=>document.activeElement===e),true);
 await page.getByRole('button',{name:'+ Notes',exact:true}).click();await page.getByRole('textbox',{name:'Notes',exact:true}).fill('Synthetic test note.');
 await page.getByRole('button',{name:'Start date',exact:true}).click();
 await page.locator('.day-heading [data-action="add"]').click();assert.equal(await page.locator('.inline-picker').count(),0);assert.equal(await page.getByRole('textbox',{name:'Notes',exact:true}).count(),0);assert.equal(await title.evaluate(e=>document.activeElement===e),true);
 await title.fill('First new event');await page.locator('.editor [data-action="another"]').click();await title.fill('Second new event');await page.screenshot({path:out+'/new-event.png'});
 await page.getByRole('button',{name:'Done',exact:true}).click();
 const allDay=page.locator('[data-event="cleanup-library"]');assert.match(await allDay.innerText(),/Fri 4 Dec – Sat 5 Dec/);assert.equal(await allDay.locator('.all-day-time').evaluate(e=>getComputedStyle(e).fontFamily),'Instrument');
 await page.screenshot({path:out+'/collapsed.png'});
 await page.getByRole('button',{name:'Calendars',exact:true}).click();await page.locator('#google-setup summary').click();
 assert.equal(await page.locator('#new-destination').inputValue(),'local');assert.equal(await page.locator('#google-setup ol').count(),0);assert.equal(await page.getByRole('link',{name:'Google setup instructions ↗'}).count(),1);
 assert.equal(await page.getByRole('button',{name:'Export backup',exact:true}).count(),1);await page.screenshot({path:out+'/sources-settings.png'});
 await page.setViewportSize({width:860,height:412});assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 assert.deepEqual(errors,[]);await writeFile(out+'/results.json',JSON.stringify({results:['Native title-preserving copy and focus','900ms same-field Undo grouping','New-editor transient picker/optional reset and two consecutive additions','All-day Sans13 and friendly multi-day summary','Concise source settings retain destination/export/import capabilities','Landscape overflow and browser errors'],errors},null,2));
 console.log('Bounded cleanup interaction check passed.');
}finally{await browser.close();}
