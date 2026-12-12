// The interface preference never changes the calendar data or the transfer formats.
let swedish=false;
export function setLanguage(tag){swedish=tag==='sv';}
export const ui=(english,svenska)=>swedish?svenska:english;
export const locale=()=>ui('en-GB','sv-SE');
export const weekdays=()=>[...ui('MTWTFSS','MTOTFLS')];

// Only app-owned diagnostics go through this lookup. Keep external details intact.
const messages=new Map([
 ['Enter an event title.','Ange en titel för händelsen.'],
 ['Choose valid start and end dates.','Välj giltiga start- och slutdatum.'],
 ['End date must be on or after start.','Slutdatum får inte vara före startdatum.'],
 ['End must be later than start.','Slutet måste vara efter starten.'],
 ['Check dates, times and time zone. Clock-change gaps or repeated times need an unambiguous time.','Kontrollera datum, tider och tidszon. Välj en entydig tid vid tidsomställning.'],
 ['Choose a start time.','Välj starttid.'],
 ['Choose an end time.','Välj sluttid.'],
 ['Choose a calendar file smaller than 15 MB.','Välj en kalenderfil som är mindre än 15 MB.'],
 ['Original browser storage must be recovered before merging. Download it and use a separate browser profile to import.','Återställ webbläsarens lagring före import. Hämta originalet och importera det i en annan webbläsarprofil.'],
 ['Invalid event in backup.','Ogiltig händelse i säkerhetskopian.'],
 ['Event is too large.','Händelsen är för stor.'],
 ['Unsupported calendar backup version.','Versionen av säkerhetskopian stöds inte.'],
 ['Invalid or oversized calendar backup.','Säkerhetskopian är ogiltig eller för stor.'],
 ['This is not an iCalendar file.','Det här är inte en iCalendar-fil.'],
 ['No calendar events found.','Inga kalenderhändelser hittades.'],
 ['Fullscreen is unavailable in this browser.','Helskärm är inte tillgängligt i den här webbläsaren.'],
 ['Google sign-in is not configured.','Inloggning med Google är inte konfigurerad.'],
 ['Google sign-in is not configured. See Google setup below.','Inloggning med Google är inte konfigurerad. Se Google-inställningarna nedan.'],
 ['Google configuration could not be loaded. Local events still work.','Det gick inte att läsa in Google-inställningarna. Lokala händelser fungerar fortfarande.'],
 ['Loading Google sign-in…','Läser in Google-inloggning…'],
 ['Google sign-in could not load. Check your connection and try again.','Det gick inte att läsa in Google-inloggningen. Kontrollera anslutningen och försök igen.'],
 ['Connected to Google. Loading calendars…','Ansluten till Google. Läser in kalendrar…'],
 ['Google sign-in is ready. Choose Connect Google again to open the account window.','Inloggningen är redo. Välj Anslut Google igen för att öppna kontofönstret.'],
 ['Calendar access was not fully granted. Connect again and allow calendar access.','Kalenderåtkomsten är begränsad. Anslut igen och ge full åtkomst till kalendern.'],
 ['Disconnected. Google drafts remain on this browser.','Frånkopplad. Google-utkasten finns kvar i webbläsaren.'],
 ['Google session expired. Connect again; unsent edits are retained.','Google-sessionen har gått ut. Anslut igen. Oskickade ändringar finns kvar.'],
 ['Google session expired. Connect again.','Google-sessionen har gått ut. Anslut igen.'],
 ['Google could not be reached. Your edits are retained. For an interrupted write, check its outcome before trying again.','Det gick inte att nå Google. Ändringarna finns kvar. Om en skrivning avbröts, kontrollera resultatet innan du försöker igen.'],
 ['This event changed on Google. Refresh and review the current event before sending your draft.','Händelsen har ändrats hos Google. Uppdatera och granska händelsen innan du skickar utkastet.'],
 ['This Google calendar is unavailable or read-only. Connect or choose a writable destination.','Google-kalendern är otillgänglig eller skrivskyddad. Anslut eller välj en kalender som går att redigera.'],
 ['Edit this repeating event in Google Calendar.','Redigera den återkommande händelsen i Google Kalender.'],
 ['A stable write ID is required.','Ett beständigt skriv-ID krävs.'],
 ['Store the stable write ID before sending. Export a backup and free browser storage first.','Spara skriv-ID före sändning. Exportera en säkerhetskopia och frigör utrymme i webbläsaren först.'],
 ['Google accepted the event.','Händelsen har sparats hos Google.'],
 ['Google accepted the deletion.','Händelsen har tagits bort hos Google.'],
 ['Event saved on this browser.','Händelsen har sparats i webbläsaren.']
]);
export function message(text){
 if(!swedish||!text)return text;
 if(messages.has(text))return messages.get(text);
 const failed=text.match(/^Google calendars: (.*) Previously loaded results may be incomplete\.$/s);
 if(failed)return 'Google-kalendrar: '+message(failed[1])+' Tidigare inlästa resultat kan vara ofullständiga.';
 return text
  .replace(/^Google refreshed\. Loaded (.+) to (.+)\.$/,'Google har uppdaterats. Läste in $1 till $2.')
  .replace(/^Google sign-in did not finish (.+)\. Your drafts are retained\.$/,'Google-inloggningen avbröts $1. Dina utkast finns kvar.')
  .replace(/^Google access: /,'Google-åtkomst: ')
  .replace(/^Google returned (\d+)\.$/,'Google svarade med $1.')
  .replace(/^Calendar storage could not be opened: (.*)\. The original is retained\. Download it before recovery\.$/s,'Det gick inte att öppna kalenderlagringen. $1. Originalet finns kvar. Hämta det före återställning.')
  .replace(/^Changes could not be stored on this browser: (.*)\. Export a backup before leaving\.$/s,'Ändringarna kunde inte sparas i webbläsaren. $1. Exportera en säkerhetskopia innan du lämnar sidan.');
}
