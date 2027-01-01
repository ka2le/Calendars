# Calendars

## Android 0.3.1

Overlay workouts, meal plans, alarms, meditation, weather and device time alongside the agenda. Choose the sources you want and transfer calendar data from the updated settings.

[Download the latest release](https://github.com/ka2le/Calendars/releases/latest)

### Earlier release — 8 December 2026

On-device photo-to-event drafts with explicit review, model selection, editable extraction prompt, recipient context, and sensible missing-time defaults. The destination-calendar policy is included in source. See [verified 0.1.2 source and APK notes](RELEASE-2026-12-08.md).

[Open Calendars in your browser](https://ka2le.github.io/Calendars/) — month, week and agenda views, local event editing and portable backups. Google browser sign-in needs OAuth configuration; see [web setup](web/README.md).

A native Android calendar with expanded month, compact month, week and upcoming event views. Use the private offline calendar immediately, or connect calendars already synced through Android. The launcher icon shows the current date against a scene that changes with the month.

[Download Calendars for Android 9 or later](https://github.com/ka2le/Calendars/releases/latest/download/Calendars.apk)

## Month view

Select a date to see its agenda. Tap an event to edit its title, date, time or location. All-day and multi-day events appear as bars across the month. The screenshot uses fictional events.

<img src="docs/screenshots/month.png" alt="Expanded month and agenda in the Calendars Android app" width="320">

## Seasonal launcher icons

![The twelve seasonal launcher icons](docs/screenshots/seasonal-icons.jpg)

## Installation and calendar access

Download the APK, open it and allow installation from your browser if Android asks. The offline calendar works without calendar permissions. To show synced events, grant calendar access and select the calendars you want to display. Changes to a device calendar require an explicit confirmation in the app.

## Build

Open the project in Android Studio with Android SDK 36 and JDK 17 or 21. On Windows, build.ps1 runs the unit tests and builds the release APK in dist. Local builds use their own signing key.

## Latest update — 4 December 2026

Version 0.1.1 (Android version code 2) includes Google-first new-event destinations, remembered explicit calendar choices and visible local fallback. Existing events and drafts keep their destination.

[Download the latest APK](https://github.com/ka2le/Calendars/releases/latest/download/Calendars.apk) · [Changes and verification](docs/RELEASE-2026-12-04.md)
