# iCalendar import

OniTracker imports `.ics` files, so another app or a planning tool (the examples below use one called Scheduler) can add, edit, and cancel events by handing over a file. Export (MORE → Export) writes the visible events as a `VCALENDAR` through the system document picker. It adds `X-OPSYNC-IMPORTANCE` and `X-OPSYNC-COUNTDOWN` (the countdown bit is kept so a file does not drop it; there is no countdown screen). Import reads those two when they are present and otherwise leaves an existing flag alone.

The phone never needs a storage permission. The file is read through `ContentResolver` from the system picker (`ACTION_OPEN_DOCUMENT`, `text/calendar` plus a `*/*` fallback) or from an `ACTION_VIEW` / `ACTION_SEND` intent (`text/calendar`, `application/ics`, and `.ics` paths).

Nothing is written until the preview is confirmed. Confirm runs in one Room transaction.

## Required shape

A file must contain one `VCALENDAR` and at least one `VEVENT`. Anything else is rejected with a HUD error (`This file has no VCALENDAR.` / `This file has no VEVENT.`).

| Field | Required | Meaning |
| --- | --- | --- |
| `UID` | yes | Identity. Scheduler UIDs end in `@scheduler.oni3xe`. Missing or longer than 512 characters skips that event. |
| `DTSTART` | yes | Start. See the time forms below. |
| `DTEND` | no | End. Wins over `DURATION` when both are present. |
| `DURATION` | no | Used only when `DTEND` is absent (`PT90M`, `P1D`, …). |
| `SUMMARY` | no | Title. Blank becomes `(no title)`. |
| `LOCATION` | no | |
| `DESCRIPTION` | no | Stored as the event notes. |
| `RRULE` | no | Stored verbatim. Must contain `FREQ=` or the event is skipped. Not expanded. |
| `SEQUENCE` | no | Defaults to 0. Not an integer, or negative: the event is skipped. |
| `DTSTAMP`, `LAST-MODIFIED` | no | Revision time. The later of the two is kept. Both missing means revision time 0. |
| `STATUS` | no | `CANCELLED` cancels that event. Other values are ignored. |
| `METHOD` | no | On the calendar. `CANCEL` cancels every `VEVENT` in the file. |
| `X-WR-CALNAME` | no | Import source. Scheduler sends `Scheduler`. Missing means an empty source. |

`VALARM`, `VTODO`, `VJOURNAL`, `VTIMEZONE`, and any other component are ignored. A bad `VEVENT` is skipped; the rest of the file is still imported. Parsing does not throw on malformed input.

Line unfolding (a line that starts with a space or tab continues the previous line, and that leading whitespace is removed), TEXT escapes (`\\`, `\,`, `\;`, `\n` / `\N`), and both `CRLF` and `LF` are accepted.

### Time forms

- `DTSTART:20261120T150000Z` — UTC.
- `DTSTART:20261120T150000` — floating. Read in the device zone and stored with that zone id.
- `DTSTART;TZID=America/Toronto:20261120T100000` — IANA zone via `java.time.ZoneId`. A few Windows names Outlook still writes (`Eastern Standard Time`, and the other names in `IcsParser`) are mapped to IANA first. An unknown zone skips the event. `VTIMEZONE` blocks are not applied.
- `DTSTART;VALUE=DATE:20261120` — all-day. Stored as UTC midnight, end exclusive. A missing end is one day. `DTEND;VALUE=DATE` is the exclusive end.

## Source and ownership

`X-WR-CALNAME` is not authentication. Any file can claim `X-WR-CALNAME:Scheduler`. OniTracker does not check who wrote the file. The preview is the check: before anything is written it lists every event that would be updated or cancelled, with that event's title and start time. Confirm only if that list is the one you expect.

Each imported event stores `X-WR-CALNAME` on `import_source`. An event created in the app has `import_source = null`.

An import may update or cancel a row only when `import_source` equals the file's `X-WR-CALNAME` (trimmed, case-sensitive, capped at 200 characters). A UID collision with a hand-made event, or with a different source, is skipped (`not from this source`). The existing row is not modified and not deleted.

## Update

A same-source UID is updated only when:

- incoming `SEQUENCE` is higher, or
- `SEQUENCE` is equal and `DTSTAMP` / `LAST-MODIFIED` is strictly newer than the stored revision.

A lower `SEQUENCE`, or an equal `SEQUENCE` with a missing, equal, or older stamp, is skipped (`older sequence` or `same or older version`).

The update keeps the local id and, if the event was synced to a phone calendar, marks it dirty so the existing write-through pushes it. New events are local-only until a calendar is chosen in the form.

## Cancel

`METHOD:CANCEL` (the whole file) or `STATUS:CANCELLED` (that event) removes a known same-source UID.

- A cancel whose `SEQUENCE` is lower than the stored one is skipped.
- An unknown UID is skipped (`unknown uid`).
- A UID that is not from this source is skipped.
- A system-linked event becomes a tombstone (`deleted`, `dirty`) and is removed from the phone calendar by the same path as a delete in the app. If that write fails, the tombstone stays and is retried.
- A local-only event is deleted immediately. There is no phone copy to update.

## Local edits win

Saving an imported event in the app sets `hand_edited`. If a later import would change that row (a newer update with different content, or a cancel), the local content is kept and the row is flagged `needsReview`. The timeline shows that as `! REVIEW`, the same mark used for a restore conflict. The preview counts it as skipped, reason `local edit kept`.

A stale file (older `SEQUENCE`) does not raise `[REVIEW]`.

## Preview

The screen shows `NEW`, `UPD`, `DEL`, and `SKIP` counts, then each row. An update or cancel row names the existing event by title and start time, because the source name can be spoofed. Skip rows include the reason. Dismiss stops a parse that is still running. Confirm is disabled when the file would not write anything. Confirm applies the file against the database as it is at that moment, in one transaction.

Only `content://` URIs are read. A `file://` URI, or any other scheme, is rejected and shown as an error. Nothing in the app's private storage is opened.

## Limits

| Limit | Value |
| --- | --- |
| File size | 1 MB. Larger files are rejected and not parsed. |
| Events | 500 `VEVENT`s. More than that rejects the file. |
| UID | 512 characters. Longer skips the event. |
| Title, location | 2,000 characters, then truncated. |
| Notes | 8,000 characters, then truncated. |
| RRULE | 512 characters, then truncated. |
| Source name | 200 characters, then truncated. |

## Example

`X-WR-CALNAME:Scheduler` and `@scheduler.oni3xe` UIDs. This file is what Scheduler sends when one event is new, one previously imported event has a higher `SEQUENCE`, and one previously imported event is cancelled. `METHOD` stays `PUBLISH` because `METHOD:CANCEL` would cancel every event in the file; a single cancel uses `STATUS:CANCELLED`.

On an empty database the new and updated UIDs are both created, and the cancel is skipped (`unknown uid`). After those two exist, importing the file again updates the higher `SEQUENCE` and cancels the third.

```ics
BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//Oni3xe//Scheduler//EN
METHOD:PUBLISH
X-WR-CALNAME:Scheduler
BEGIN:VEVENT
UID:plan-create@scheduler.oni3xe
DTSTAMP:20261121T120000Z
SEQUENCE:0
DTSTART;TZID=America/Toronto:20261121T090000
DTEND;TZID=America/Toronto:20261121T100000
SUMMARY:Draft the brief
LOCATION:Desk
DESCRIPTION:First version from Scheduler.
END:VEVENT
BEGIN:VEVENT
UID:plan-update@scheduler.oni3xe
DTSTAMP:20261121T150000Z
SEQUENCE:2
DTSTART;TZID=America/Toronto:20261121T130000
DTEND;TZID=America/Toronto:20261121T140000
SUMMARY:Review the brief
DESCRIPTION:SEQUENCE 2 replaces SEQUENCE 0 or 1.
RRULE:FREQ=WEEKLY;BYDAY=MO
END:VEVENT
BEGIN:VEVENT
UID:plan-cancel@scheduler.oni3xe
DTSTAMP:20261121T160000Z
SEQUENCE:3
DTSTART;VALUE=DATE:20261122
DTEND;VALUE=DATE:20261123
SUMMARY:Old hold
STATUS:CANCELLED
END:VEVENT
END:VCALENDAR
```

A whole-file cancel, once those UIDs are already imported from `Scheduler`:

```ics
BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//Oni3xe//Scheduler//EN
METHOD:CANCEL
X-WR-CALNAME:Scheduler
BEGIN:VEVENT
UID:plan-update@scheduler.oni3xe
DTSTAMP:20261121T180000Z
SEQUENCE:3
DTSTART;TZID=America/Toronto:20261121T130000
DTEND;TZID=America/Toronto:20261121T140000
SUMMARY:Review the brief
END:VEVENT
END:VCALENDAR
```
