# Outcome contract

Recurring job: browse real dates and calendar sources, create/edit events in context, and retain drafts/navigation. Observable result: events appear at their actual dates after reload, or remain visibly unsent until an explicitly requested Google write succeeds.

Sources: user entry, portable JSON/ICS imports and direct Google Calendar REST with browser token OAuth when configured. Never samples. New events prefer Google, while explicit destination choices and all existing event sources are retained. The private Android app needs the same narrow destination policy; it is not part of public web staging.

Essential operations: Monday-first expanded/compact months, ISO weeks with timed overlap lanes, agenda, inline editing, contextual creation, local autosave/delete Undo, source visibility and colours, search, bounded recurring reads, portable backup, fullscreen with touch/keyboard recovery, responsive state retention, repository-path deployment.

Explicit platform boundaries: static GitHub Pages only; no backend/proxy/serverless/daemon. Android Calendar Provider/widgets cannot transfer to a browser. Google web OAuth configuration is currently absent; publish honest local functionality and precise setup rather than inventing credentials. Existing app recurrence authoring, reminders and attendee authoring are outside scope. Live personal calendar writes are excluded from QA.
