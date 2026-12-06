# Rest Life

Rest Life is a free Victis Life app: it works out rest from screen-off time (Usage access) with an optional step-counter pocket check, plus bed mode, a gentle alarm and auto bed mode shared with the Victis Launcher. Native Kotlin, Android framework only. `web/` is the computer page that opens the same backup.

## Rules

- **Android only** for the app; the computer page is plain static HTML/JS.
- **No Google at all.** No Google libraries, services, fonts, sign-in or ML Kit. The one exception is plain YouTube links (Learn more), which stay in every Victis app.
- **No analytics, ads SDKs or tracking.**
- **No internet permission.** Nothing leaves the phone. Don't add one without the owner's explicit approval.
- **Permissive licenses only.** The app is Apache-2.0. No GPL, LGPL or AGPL code or dependencies.
- **Never touch the owner's private personal launcher** (`victis-systems/victis-launcher`). Shared code comes from the public `victis-launcher-android`.
- **Secrets never go in the repo**: keystores, key passwords, `local.properties`, `.env`, API keys. Check staged files before every commit.
- **Built for F-Droid.** Follow `.github/fdroid/F-DROID.md` (master copy in victis-systems).
- **Test on the emulator, silent** (`-no-window -no-audio`). Never wait on a real phone.
- **Never name the developer's past employer** anywhere a user can see it.
- **Repo stays private until after February.**

## Data

SharedPreferences file `restlife`: settings, `screen.log` (a week of screen events), `steps` (3 days of step readings, never backed up), `rests` (`start end edited`), `not_rests`, `nights` (`start` plus one digit a minute). `Store.TYPES` and `web/rest.js` TYPES must match.

## Tests

`./gradlew :app:testDebugUnitTest`, `npm test`, `scripts/emulator-test.sh`. See BUILD.md.
