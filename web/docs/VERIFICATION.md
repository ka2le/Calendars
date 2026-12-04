# Calendar web verification — 4 December 2026

## Follow-up Android matching pass

The current UI and verification are described in [ANDROID_PARITY.md](ANDROID_PARITY.md).18 focused checks and the current isolated browser workflow pass. A fresh task-owned Android36 emulator ran the rebuilt APK; native navigation, editors/pickers, real keyboard entry, contextual creation, Delete/Undo and relaunch persistence were exercised. Fourteen original Android references and web comparisons are indexed at `E:/Codex/App UI Reference/calendars/README.md`. Separate new alignment and cleanup agents completed bounded passes. The owner performed the final current-native/web comparison. Existing storage/import/export and Google-first destination policy are retained; Google browser OAuth remains unconfigured.

The sections below retain the original implementation's historical evidence; its Display menu and older editing details were superseded by this matching pass.

## Focused model and integration contracts

`npm test`: 12 checks passed. Covers Google-first creation/explicit destination preservation/unavailable ambiguity, Monday/ISO boundaries, all-day exclusive Google dates, timezone/DST validation, week overlap lanes, JSON conflict-safe merge, Android-format import, portable ICS with unsupported recurrence reporting, stable-ID Google add reconciliation, disconnect cleanup, and original-calendar/ETag update/delete behavior. Google requests are intercepted at the client contract; no real account or writes are used.

## Rendered ordinary workflow

`node tests/browser.mjs` passed in an isolated Chromium profile at `http://127.0.0.1:5187/`, then against the final production build at `http://127.0.0.1:5189/Calendars/`. Actual rendered UI checks: contextual creation, explicit local recovery from unresolved Google default, inline edits and reopen, persistence/reload, successive additions, week timetable, 390×844 mobile and 844×390 orientation transition retaining active draft, no horizontal overflow, fullscreen enter/exit with browser state, local delete/Undo, real file backup export/import into another profile, search persistence and no uncaught browser errors. Synthetic QA data exists only in ignored `.qa/`; no sample calendar data is bundled or published.

Independent host alignment and cleanup implemented by separate agents. Alignment followed working Android creation/source-header/timeline/collapse/focus contracts. Screenshots of actual isolated workflow were inspected. The Codex in-app browser was unavailable; checks used an isolated automated Chromium profile and generated screenshots rather than the user's tabs. Live touch hardware, Safari/iOS, and live Google OAuth are not verified.

## Google configuration boundary

No legitimate browser OAuth client ID was found in the Android or public project configuration. Sign-in remains explicitly **not configured**. The client implements GIS browser token consent and direct Calendar REST/CORS, calendar pagination, bounded recurring reads, explicit writes, original-source/ETag protections and stable-ID creation reconciliation. See `../README.md` for exact origin/API/OAuth configuration. No client secret, token, personal app data, backend or proxy is deployed.

## Public deployment

The production build uses `/Calendars/` for every asset path and publishes only `web/dist/` through `.github/workflows/calendar-web-pages.yml`. The existing repository is public; no former Pages site existed. Deployment URL: https://ka2le.github.io/Calendars/.

Implementation commit `3adbe676c381348c506cd71c42ea973e975da92a` deployed successfully in [Pages run 47297754694](https://github.com/ka2le/Calendars/actions/runs/47297754694). The first run exposed two test assumptions about the runner time zone; both were corrected to test actual instants/display-zone behavior and all 12 checks passed in UTC and Europe/Budapest. Live HTTP verification returned 200 for the app, JS/CSS, all three fonts, icon, privacy page and config. `CALENDAR_QA_URL=https://ka2le.github.io/Calendars/ node tests/browser.mjs` then passed the full isolated rendered workflow listed above, including local persistence, portable backup transfer, mobile/orientation transitions and fullscreen. No Google account or personal calendar was used. The live config intentionally has an empty Google client ID.

## Android change (kept in original checkout)

Separate narrow Android policy changes identify writable Google calendars by `com.google` account type and primary metadata, retain explicit choices, preserve event sources and provide visible recovery. Ten destination-policy checks and production/test Kotlin compilation passed. No emulator, APK build or personal calendar write. See the private checkout's `verification/google-destination-policy.md`; Android files are excluded from the web publication.
