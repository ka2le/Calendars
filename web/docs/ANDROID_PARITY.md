# Android-to-web matching — 4 December 2026

Android is the authority for this pass. The independent alignment and cleanup passes preserved the existing static web scope, data format/key, portable JSON/ICS transfers and Google-first destination policy. No Android source changes belong to this website correction.

The website now uses the app's Calendars/Done source panel, view-icon menu, rounded month scene, continuous multi-day month bars, compact bars/dots, week axis and selection, schedule rows and inline event editor. Dates open a local month; times open hour/minute wheels with end-duration presets. Moving a start carries the end. Optional fields, copy/delete, grouped Undo, Done and repeated creation follow the app's working contracts. Native month/date artwork is reused for Today.

Fullscreen is the sole extra UI action, placed once in the existing global view/options menu. It uses actual browser state, supports keyboard/touch access, dismisses the menu like other actions, and reveals a rejected/unsupported request in that menu. Enter/exit does not rebuild the editor. Escape/browser exit is observed through `fullscreenchange`.

## Web checks

18 focused contract checks pass. The owner's isolated Chromium workflow passed title/notes editing, picker changes, duration preservation, Done/reopen/reload, Delete/Undo, four views, source-panel dismissal, portrait/landscape/desktop retention, real fullscreen entry/exit, external API exit, simulated denial, JSON export/import into a fresh browser context, contextual creation and Enter dismissing the title keyboard without creating another event. Independent agents also checked the affected month/week geometry, grouped Undo, copy/focus and repeated additions in fresh contexts.

`npm run build` succeeds with the `/Calendars/` base. Run `npm run dev -- --port 5187`, then `node tests/browser.mjs` for the isolated workflow. Test screenshots/results go to `../verification/web-parity/` and use synthetic events only.

## Android checks and references

The current debug APK was rebuilt from the existing dirty Android UI sources using the installed JDK21 and Gradle wrapper. Package `dev.kalle.calendars`, version `0.1.0` / `1`; SHA256 `566D6BCA29105A3F8782B83F4EB368DC0A7E20B6F965B00D5B875496D30BBF1F`. Source base `8f83d83cf1664a38e39ac231b2fed48d7ed83dd1`; the app has substantial pre-existing uncommitted UI work. Relevant source hashes are recorded separately rather than pretending the base commit alone identifies this UI.

The owner inspected this actual APK on a fresh `CalendarsWebParity` AVD, Android API36 Google APIs, dedicated `emulator-5588`, 1080×2400 at420dpi, portrait, font scale1.0, light theme, Europe/Budapest. The shared OS-exclusive lease was acquired before boot and released only after the owned emulator stopped. Fourteen inspected full-resolution original PNGs are saved in the durable reference library. No personal phone/account/browser or other task's emulator was operated.

Native interactions exercised: expanded/compact month, week and agenda; view and event menus; source-panel replacement/dismissal; inline date/time pickers; moving09:00 to10:00 carried the end10:00 to11:00; title keyboard entry and Done/reopen; contextual new event; local Delete/Undo; application relaunch retained the restored event; next/previous month showed January2027 then December2026. Generic local events were loaded only into the task-owned emulator. Google/device writes were not made.

The final native/web comparison corrected Fredoka's actual file-default300 weight, Today heading colours, contextual Undo snackbar behavior and upcoming/search framing. Local-only upcoming events remain available beyond the provider fetch window, matching the app. The owner's rendered browser workflow and production build pass after those corrections.

Durable reference index: `E:/Codex/App UI Reference/calendars/README.md`. Read that index and its state/provenance notes before future portfolio reuse. The shared root index and other apps' directories are outside this task's edit scope.

## Limits

Google browser OAuth remains unconfigured because no legitimate Web client ID is available. Live consent, account reads and writes were not tested. No personal calendar writes, phone control or personal-browser access were used. Static Pages cannot reuse Android Calendar Provider, widgets or phone account sync. Existing exclusions remain; Safari/iOS and physical touch hardware are unverified. Headless Chromium verifies actual fullscreen API transitions; a synthetic Escape key is not treated as proof of browser-chrome exit.
