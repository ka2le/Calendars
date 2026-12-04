# Calendar web verification — 4 December 2026

## Focused model and integration contracts

`npm test`: 12 checks passed. Covers Google-first creation/explicit destination preservation/unavailable ambiguity, Monday/ISO boundaries, all-day exclusive Google dates, timezone/DST validation, week overlap lanes, JSON conflict-safe merge, Android-format import, portable ICS with unsupported recurrence reporting, stable-ID Google add reconciliation, disconnect cleanup, and original-calendar/ETag update/delete behavior. Google requests are intercepted at the client contract; no real account or writes are used.

## Rendered ordinary workflow

`node tests/browser.mjs` passed in an isolated Chromium profile at `http://127.0.0.1:5187/`, then against the final production build at `http://127.0.0.1:5189/Calendars/`. Actual rendered UI checks: contextual creation, explicit local recovery from unresolved Google default, inline edits and reopen, persistence/reload, successive additions, week timetable, 390×844 mobile and 844×390 orientation transition retaining active draft, no horizontal overflow, fullscreen enter/exit with browser state, local delete/Undo, real file backup export/import into another profile, search persistence and no uncaught browser errors. Synthetic QA data exists only in ignored `.qa/`; no sample calendar data is bundled or published.

Independent host alignment and cleanup implemented by separate agents. Alignment followed working Android creation/source-header/timeline/collapse/focus contracts. Screenshots of actual isolated workflow were inspected. The Codex in-app browser was unavailable; checks used an isolated automated Chromium profile and generated screenshots rather than the user's tabs. Live touch hardware, Safari/iOS, and live Google OAuth are not verified.

## Google configuration boundary

No legitimate browser OAuth client ID was found in the Android or public project configuration. Sign-in remains explicitly **not configured**. The client implements GIS browser token consent and direct Calendar REST/CORS, calendar pagination, bounded recurring reads, explicit writes, original-source/ETag protections and stable-ID creation reconciliation. See `../README.md` for exact origin/API/OAuth configuration. No client secret, token, personal app data, backend or proxy is deployed.

## Public deployment

The production build uses `/Calendars/` for every asset path and publishes only `web/dist/` through `.github/workflows/calendar-web-pages.yml`. The existing repository is public; no former Pages site existed. Deployment URL: https://ka2le.github.io/Calendars/. Final deployment commit/run and remote verification are recorded below after publishing.

## Android change (kept in original checkout)

Separate narrow Android policy changes identify writable Google calendars by `com.google` account type and primary metadata, retain explicit choices, preserve event sources and provide visible recovery. Ten destination-policy checks and production/test Kotlin compilation passed. No emulator, APK build or personal calendar write. See the private checkout's `verification/google-destination-policy.md`; Android files are excluded from the web publication.
