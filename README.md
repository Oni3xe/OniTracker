# OniTracker

A private, local-first calendar and task list for Android with a cyberpunk HUD look.

OniTracker is part of the **Oni suite**, a set of Android apps built on [ChromeKit](https://github.com/Oni3xe/ChromeKit), so it shares its look and themes with OniLauncher and the other Oni apps.

<p align="center"><img src="docs/screenshots/timeline.webp" alt="OniTracker timeline" width="260"></p>

## Features

- **Four views**: Timeline, Daily, Monthly and Tasks. Tap a day in the month to open it.
- **Events** with title, location, notes, all-day, time zone and a repeat rule.
- **Importance flags**: normal, special, important or critical, each with its own colour.
- **Tasks** with notes, a flag and an optional due date. Local only, no notifications.
- **Search** across events, with a live countdown to each one.
- **Opt-in phone calendar sync**: pick which Google, Exchange or other calendars to sync, two ways. Everything is off by default, and turning a calendar off never deletes anything from it.
- **iCalendar import and export** (`.ics`) through the system file picker or a share. See [docs/ICS-IMPORT.md](docs/ICS-IMPORT.md).
- **Themes, glass, shadow and button styles** in Settings, or follow the theme of OniLauncher.

Not yet: recurrence expansion, reminders and CalDAV.

## Privacy

- No internet permission. No ads, analytics or crash reporting.
- The only permissions are `READ_CALENDAR` and `WRITE_CALENDAR`, asked for only when you open **Sync & backup**.
- Events and tasks stay in the app's private database. Phone calendars are only read or written when you turn them on.
- Device-to-device transfer is supported. Cloud backup is off by default and, when you turn it on, only runs over end-to-end encrypted backup.

## Install

Download the latest APK from the [GitHub releases page](https://github.com/Oni3xe/OniTracker/releases/latest). F-Droid and Play Store releases are planned.

Runs on Android 8.0+ (minSdk 26).

## Build

Requirements: JDK 21 and Android SDK platform 37.

```bash
git clone --recurse-submodules https://github.com/Oni3xe/OniTracker.git
cd OniTracker
./gradlew assembleDebug         # APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest     # unit tests
./gradlew lintDebug             # lint
```

Already cloned without submodules? Run `git submodule update --init`.

### ChromeKit

[ChromeKit](https://github.com/Oni3xe/ChromeKit) is a git submodule at `chromekit/`, pinned to v1.6.0. It provides the design tokens, themes, fonts and shared HUD components. The token files listed in [`chromekit.json`](chromekit.json) are generated, so don't edit them by hand:

```bash
python3 chromekit/tools/gen_tokens.py --config chromekit.json --root .            # regenerate
python3 chromekit/tools/gen_tokens.py --config chromekit.json --root . --check    # verify
python3 chromekit/tools/check_standard.py --config chromekit.json --root .        # design rules
```

## License

OniTracker is free software under the [GNU General Public License v3.0](LICENSE).

The Rajdhani and JetBrains Mono fonts are under the SIL Open Font License 1.1 (see `third_party/`).

The OniTracker name and logo are not covered by the licence. If you publish a fork, please give it a different name and icon.
