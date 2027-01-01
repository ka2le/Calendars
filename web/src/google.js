import {fromGoogle,googleBody,plus,monthStart,monday,today,date,zone} from './model.js';
const scopes='https://www.googleapis.com/auth/calendar.calendarlist.readonly https://www.googleapis.com/auth/calendar.events';
export class GoogleCalendar {
 constructor(changed){this.changed=changed;this.sources=[];this.events=[];this.token=null;this.expires=0;this.clientId='';this.status='Google sign-in is not configured.';this.loading=false;this.generation=0;}
 async configure(){try{const r=await fetch(`${import.meta.env.BASE_URL}config.json`);if(!r.ok)throw Error();const c=await r.json();this.clientId=typeof c.googleClientId==='string'?c.googleClientId:'';}catch{this.status='Google configuration could not be loaded. Local events still work.';}this.changed();}
 get connected(){return !!this.token&&Date.now()<this.expires;}
 async signIn(){
  if(!this.clientId){this.status='Google sign-in is not configured. See Google setup below.';this.changed();return;}
  try{
   if(!window.google?.accounts?.oauth2){this.status='Loading Google sign-in…';this.changed();await new Promise((resolve,reject)=>{let script=document.querySelector('#google-identity');if(script)script.remove();script=document.createElement('script');script.id='google-identity';script.src='https://accounts.google.com/gsi/client';script.onload=resolve;script.onerror=()=>reject(Error('Google sign-in could not load. Check your connection and try again.'));document.head.append(script);});}
   const client=google.accounts.oauth2.initTokenClient({client_id:this.clientId,scope:scopes,callback:async response=>{
    if(response.error){this.status=`Google access: ${response.error_description||response.error}`;this.changed();return;}
    if(!google.accounts.oauth2.hasGrantedAllScopes(response,...scopes.split(' '))){this.status='Calendar access was not fully granted. Connect again and allow calendar access.';this.changed();return;}
    this.token=response.access_token;this.expires=Date.now()+(Number(response.expires_in)-30)*1000;
    this.status='Connected to Google. Loading calendars…';this.changed();await this.refresh();
   },error_callback:error=>{this.status=`Google sign-in did not finish (${error.type}). Your drafts are retained.`;this.changed();}});
   // Google requires a user gesture. A first click may load GIS; a second click opens its popup.
   if(navigator.userActivation&&!navigator.userActivation.isActive){this.status='Google sign-in is ready. Choose Connect Google again to open the account window.';this.changed();return;}
   client.requestAccessToken({prompt:''});
  }catch(e){this.status=e.message;this.changed();}
 }
 disconnect(){this.token=null;this.expires=0;this.sources=[];this.events=[];this.loading=false;this.generation++;this.status='Disconnected. Google drafts remain on this browser.';this.changed();}
 async request(path,options={}){
  if(!this.connected){this.status='Google session expired. Connect again; unsent edits are retained.';this.changed();throw Error(this.status);}
  let r;try{r=await fetch(`https://www.googleapis.com/calendar/v3/${path}`,{...options,headers:{Authorization:`Bearer ${this.token}`,...(options.body?{'Content-Type':'application/json'}:{}),...options.headers}});}catch{throw Error('Google could not be reached. Your edits are retained. For an interrupted write, check its outcome before trying again.');}
  if(!r.ok){const detail=await r.json().catch(()=>({}));if(r.status===401){this.expires=0;this.status='Google session expired. Connect again.';this.changed();}throw Object.assign(Error(r.status===412?'This event changed on Google. Refresh and review the current event before sending your draft.':detail.error?.message||`Google returned ${r.status}.`),{status:r.status});}
  return r.status===204?null:r.json();
 }
 async all(path){let list=[],pageToken;do{const r=await this.request(`${path}${pageToken?`&pageToken=${encodeURIComponent(pageToken)}`:''}`);list.push(...r.items||[]);pageToken=r.nextPageToken;}while(pageToken);return list;}
 async refresh(range=this.range){
  if(range)this.range=range;
  if(!this.connected)return;
  const generation=++this.generation;this.loading=true;this.changed();
  try{
   const calendars=await this.all('users/me/calendarList?maxResults=250');
   if(generation!==this.generation)return;
   this.sources=calendars.map(c=>({id:c.id,name:c.summaryOverride||c.summary||'Google Calendar',color:c.backgroundColor||'#2f92dd',writable:['owner','writer'].includes(c.accessRole),google:true,primary:!!c.primary,timeZone:c.timeZone,selected:c.selected}));
   const start=this.range?.start||monday(monthStart(today())),end=this.range?.end||plus(today(),92);
   const timeMin=date(start).toZonedDateTime(zone()).toInstant().toString(),timeMax=date(plus(end,1)).toZonedDateTime(zone()).toInstant().toString();
   const events=[];
   for(const s of this.sources){const rows=await this.all(`calendars/${encodeURIComponent(s.id)}/events?singleEvents=true&orderBy=startTime&maxResults=2500&timeMin=${encodeURIComponent(timeMin)}&timeMax=${encodeURIComponent(timeMax)}`);for(const g of rows)if(g.status!=='cancelled'&&g.start&&g.end)events.push(fromGoogle(g,s));}
   if(generation!==this.generation)return;
   this.events=events;this.coverage={start,end};this.status=`Google refreshed. Loaded ${start} to ${end}.`;
  }catch(e){if(generation===this.generation)this.status=`Google calendars: ${e.message} Previously loaded results may be incomplete.`;}
  finally{if(generation===this.generation){this.loading=false;this.changed();}}
 }
 path(e){return `calendars/${encodeURIComponent(e.source)}/events`;}
 async write(e){
  if(!this.sources.some(s=>s.id===e.source&&s.writable))throw Error('This Google calendar is unavailable or read-only. Connect or choose a writable destination.');
  if(e.recurring)throw Error('Edit this repeating event in Google Calendar.');
  const body=googleBody(e);
  if(e.remoteId)return this.request(`${this.path(e)}/${encodeURIComponent(e.remoteId)}`,{method:'PATCH',headers:{'If-Match':e.etag||'*'},body:JSON.stringify(body)});
  // Persisted before request: a retry uses the same ID and checks it, preventing duplicate creations.
  if(!e.createId)throw Error('A stable write ID is required.');
  try{const found=await this.request(`${this.path(e)}/${e.createId}`);if(found)return found;}catch(error){if(error.status!==404)throw error;}
  try{return await this.request(this.path(e),{method:'POST',body:JSON.stringify({...body,id:e.createId})});}
  catch(error){if(error.status===409)return this.request(`${this.path(e)}/${e.createId}`);throw error;}
 }
 async remove(e){return this.request(`${this.path(e)}/${encodeURIComponent(e.remoteId)}`,{method:'DELETE',headers:{'If-Match':e.etag||'*'}});}
}
