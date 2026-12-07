# Rest Life privacy

The internet permission is optional and is only ever used to send a bug report you write. Nothing else in the app goes online, and your data stays on your phone. Nothing it knows can leave your phone, except a backup or spreadsheet file you choose to save somewhere yourself, or a bug report you write and send.

## What it reads

- **Screen on and off times** from Android's usage record, only if you turn on Usage access. It reads screen on, screen off, shut down and start up events. It does not read which apps you used, for how long, or anything inside them.
- **The step counter**, only if you allow Physical activity (the pocket check). Readings are kept for 3 days and only used to tell a carried phone from a resting one. They are never put in a backup.
- **Motion, light and nearness sensors**, only while bed mode is on or while it checks whether to start by itself.

## What it keeps

On the phone only: the screen on/off times of the last week, your rests (the newest 120), bed mode nights (the newest 60), the rests you deleted (so they aren't found again), and your settings. Android's own cloud backup is turned off for Rest Life.

## The computer page

The page in `web/` opens a backup you choose and keeps it in that browser's local storage. It sends nothing anywhere except a bug report you write and send, and loads nothing from outside.

## Report a bug

Report a bug sends your words, the app version and the Android version to the Victis bug intake (bugs.victis.systems), only when you tap Send. Nothing else is sent: no name, email, location or anything that identifies you or your phone. With no connection, the report waits on the phone and sends by itself once you are back online.

## Links

The three Learn more links are YouTube searches. They open in your browser or YouTube app only when you tap them; Rest Life itself never contacts YouTube.
