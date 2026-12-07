# Building and testing Rest Life

## Unit tests (no phone, no emulator)

```
./gradlew :app:testDebugUnitTest
```

73 tests cover rest finding, step samples, the week, the store, backups, CSV, motion, the smart alarm and auto bed.

The computer page:

```
npm ci && npm test
```

## Debug APK and the emulator check

```
./gradlew :app:assembleDebug
emulator -avd <name> -no-window -no-audio -no-boot-anim &
./scripts/emulator-test.sh app/build/outputs/apk/debug/app-debug.apk
```

The emulator runs silent (no window, no audio), and the script also sets media and alarm volume to 0. It installs the app, checks the only internet permission is the optional one for Report a bug, walks through set-up, feeds screen history and step readings through the debug hook, checks a carried phone isn't counted, deletes a rest, round-trips a backup, runs bed mode with the emulator's motion sensor, rings and snoozes the gentle alarm, starts bed mode by itself, checks the background job, then runs 3,000 random taps (`MONKEY=5000` for more) and checks the crash log. `REBOOT=1` also checks bed mode comes back after a restart.

## Release

```
./gradlew :app:assembleRelease
```

Signing happens on the build computer with the Victis key, which never goes in this repo. No keystore, password or `local.properties` is ever committed.

## Permissions

| Permission | Why |
| --- | --- |
| `PACKAGE_USAGE_STATS` | Optional, turned on in Settings: screen on/off times |
| `ACTIVITY_RECOGNITION` | Optional pocket check with the step counter |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_HEALTH`, `HIGH_SAMPLING_RATE_SENSORS` | Bed mode |
| `POST_NOTIFICATIONS` | Bed mode notification and the alarm |
| `RECEIVE_BOOT_COMPLETED` | Keep checking for rests after a restart; resume bed mode |
| `VIBRATE`, `WAKE_LOCK`, `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` (Android 12 and older), `USE_FULL_SCREEN_INTENT` | The gentle alarm |
| `INTERNET` | Optional: only to send a bug report the person writes |
| `ACCESS_NETWORK_STATE` | Lets a bug report written offline send once the phone is back online |

No `REQUEST_INSTALL_PACKAGES`.

## Computer page

`web/` is static: copy `index.html`, `app.js`, `rest.js` and the icons anywhere. The Victis Dev tab serves it with no sign-in inside it.
