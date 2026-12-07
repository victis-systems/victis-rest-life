# Rest Life

Rest Life works out how long you rested from when your phone's screen was off and the phone sat still. Nothing to wear, no home screen to switch, no internet needed. A Victis Life app for Android, built for F-Droid. Apache 2.0.

- **Rests from screen-off time.** With Usage access on, Rest Life copies the screen on/off events from Android's own usage record (never which apps were used) and finds every screen-off stretch of 3 hours or more (2 to 6, your choice). Brief looks at the phone under 3 minutes don't split a rest.
- **Pocket check.** Optional. Step counter readings taken around each rest tell a phone carried in a pocket (over 150 steps an hour) from real rest.
- **Fix, add, delete.** A rest you set always wins over one worked out. A deleted rest is never found again.
- **Your week.** Hours each day against your goal, the average, how steady bedtime was, and how far short of the goal the week fell.
- **Bed mode and a gentle alarm.** The same motion tracking, smart alarm and auto bed mode as the Victis Launcher, plus a soft chime made in code.
- **Backup and spreadsheet.** Plain text backup (`victis-restlife-backup 1`) and a CSV of rests. The computer page in `web/` opens and saves the same backup.

## Layout

| Folder | What |
| --- | --- |
| `app/` | The Android app. Kotlin, Android framework only (no AndroidX, no Google libraries). |
| `app/src/main/java/.../core/` | Plain Kotlin logic with no Android in it: rest finding, step samples, the week, motion, smart alarm, auto bed. Tested on a computer. |
| `app/src/debug/` | A test hook for the emulator. Debug builds only. |
| `web/` | The computer page: `index.html`, `app.js`, `rest.js`, `victis-report-bug.js` (the Report a bug kit). No build step, system fonts; the only network call is Report a bug. |
| `tests/` | Node tests for the computer page (logic and a jsdom walk-through). |
| `scripts/emulator-test.sh` | The emulator check: install, permissions, rests, pocket check, delete, backup, bed mode, alarm, auto bed, background check, random-tap crash test. |
| `fastlane/` | The F-Droid listing. Nothing in it ships. |

## Build and test

See [BUILD.md](BUILD.md).

## Privacy

See [PRIVACY.md](PRIVACY.md). Short version: The internet permission is optional and is only ever used to send a bug report you write. Nothing else in the app goes online, and your data stays on your phone. Report a bug sends your words, the app version and the Android version to the Victis bug intake (bugs.victis.systems), only when you tap Send.

Note: possible F-Droid upload.
