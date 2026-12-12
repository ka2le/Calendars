# Calendars on GitHub Pages

A static browser version of Calendars. No dedicated server, proxy, app backend, client secret, or service worker. Published at https://ka2le.github.io/Calendars/.

## Use and run

`npm ci`, then `npm run dev`. Production: `npm test` and `npm run build`; the build uses `/Calendars/` as its asset base. Preview with `npm run preview` and open `/Calendars/`.

Monday-first expanded/compact months, ISO weeks, a linear week timetable with overlapping lanes, and upcoming events share an inline agenda. Local edits and incomplete drafts persist as you type. Calendar navigation, view, search, scroll and expanded draft survive reload. JSON backup/import merges real local events and unsent drafts; Android JSON backup dates are accepted. ICS imports non-repeating VEVENTs into the local calendar and reports skipped records. JSON exports retain incomplete drafts; ICS export includes valid local events. Nothing is populated with samples.

**Calendars → App language** offers English and Svenska. The choice applies immediately to views, dates, controls and feedback in this browser. Names, notes, diagnostics and portable data retain their original text. Use **Calendars → New events** to choose a default independently of Google setup. Done or browser Back returns to the previous screen. At wide desktop sizes the agenda sits beside the calendar.

Android backups with pending photo-derived drafts preserve the review requirement and warning text. The imported draft appears above ordinary events even if the date is missing. Fill in the missing fields inline, then explicitly save the local event or discard it. Pending reviews stay in JSON backups and out of .ics exports. The browser does not import device image paths or run the Android photo model.

New events default to Google. The automatic choice prefers a unique selected writable primary, then a unique writable primary, then a single selected writable Google calendar or the only writable one. If unavailable/ambiguous, the draft explicitly asks for a real destination. Choosing “On this browser” is an explicit retained preference. Existing event sources never move. Google writes require an explicit action; local edits autosave. Repeating Google events and read-only sources are displayed with honest restrictions. Edit repeating occurrences/series in Google Calendar. No recurrence authoring, attendees, reminders, Android Provider, launcher widget, background sync or automatic phone sync is provided.

Fullscreen is a single action in the existing Calendar view menu alongside the app's views and search. It tracks actual browser exit and reports unsupported/denied requests locally. All state remains in the same page during resizing. Fonts are copied from the legitimate app assets with their licenses.

## Google setup (not configured in this checkout)

No browser OAuth client ID was found in the app or public project configuration. `public/config.json` deliberately contains an empty string. Sign-in is visibly unconfigured; live Google sync has not been tested or claimed.

1. Use a legitimate Google Cloud project, enable **Google Calendar API**.
2. Configure Google Auth Platform Branding/Audience/Data Access. For personal testing choose External/Testing and add your account as a test user. Wider public availability may require Google's app verification. Use the site privacy page `https://ka2le.github.io/Calendars/privacy.html` where required; configure any domain/branding requirements in Google Cloud.
3. Create an OAuth client of type **Web application**, separate from Android clients. Add the authorized JavaScript origin `https://ka2le.github.io` (no path). Optional local origins: `http://localhost:5173`, `http://127.0.0.1:5173`. The GIS popup token model does not require an app redirect endpoint.
4. Allow scopes `https://www.googleapis.com/auth/calendar.calendarlist.readonly` and `https://www.googleapis.com/auth/calendar.events`.
5. Set `googleClientId` in `web/public/config.json` to the **public web client ID** ending in `.apps.googleusercontent.com`, commit only that public configuration, and redeploy. Do not publish a client secret, API credential JSON, refresh token or access token. This implementation uses authenticated REST calls and does not need an API key.
6. Connect Google from Calendars. If the first click only loads GIS, click Connect again to open the consent window. Choose/approve the account, check real source names and colours, and refresh. Reconnect after reload/expiry; tokens are memory-only. Writes remain explicit. Do not use personal event writes as automated QA.

Google's supported [token model](https://developers.google.com/identity/oauth2/web/guides/use-token-model) and [Calendar JS quickstart](https://developers.google.com/workspace/calendar/api/quickstart/js) describe the browser configuration. This client sends Calendar REST/CORS requests directly to Google. List/event pagination is followed; recurring instances are bounded to the visible window. The upcoming view loads three more months on demand. Previous successful results are labelled incomplete after a refresh failure.

Google creation persists a client-generated stable event ID before sending and checks that ID before retries, so an interrupted request cannot blindly duplicate an event. Uncertain adds lock the draft until reconciliation. Update/delete use the original event/calendar ID and ETag. On an ETag conflict the draft is retained; inspect Google and discard the stale draft before reapplying changes. A refreshed server response does not imply a write to another calendar.

## Deployment and data

The repository's separate web-only Pages workflow builds `web/` and deploys only `web/dist/`. It does not publish Android files or releases. No existing workflows/sites are replaced. Static URLs and navigation work at a repository subpath. No SPA route rewrite or root-scoped cache is used. Change the build base if publishing under another repository name.

Local storage key: `ka2le.calendars.web.v1`. Portable backups include local events and unsent Google drafts, never OAuth tokens. Loaded Google calendars/events are memory-only. Disconnect drops the in-memory token/cache; it does not revoke Google consent. Browser storage is device/profile-local and can be cleared; export backups regularly. Import merges and duplicates conflicting IDs instead of overwriting. Imported files never send Google writes. No paid infrastructure is needed.

## Verification

`npm test` checks destination policy, timezone/DST and exclusive all-day boundaries, week lanes, JSON/Android/ICS import, and Google stable-ID/ETag contracts without a live account. See `docs/VERIFICATION.md` for actual rendered QA and deployment evidence. Browser limitations and OAuth setup are distinct from build success.

The Android matching pass, current-emulator interaction evidence and reusable reference location are documented in [ANDROID_PARITY.md](docs/ANDROID_PARITY.md). Durable originals and their provenance are indexed at `E:/Codex/App UI Reference/calendars/README.md` for future portfolio work.
