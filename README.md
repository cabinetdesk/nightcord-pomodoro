# Nightcord Pomodoro

A fan-made pomodoro timer where Nightcord at 25:00 keeps you company on call. Unofficial: Nightcord at 25:00 and Project SEKAI belong to SEGA, Colorful Palette and Crypton Future Media.

## Install on Android

Open the newest release under **Releases**, download the `.apk` on your phone and open it. The first time, Android asks you to allow installs from your browser. After that, the app tells you when a new version is ready.

## Windows

Download `NightcordPomodoro-Setup-….exe` from the newest release and run it. Windows may say it protected your PC because the installer isn't signed: click **More info → Run anyway**. The app updates itself from new releases.

## Browser

Use it online at https://cabinetdesk.github.io/nightcord-pomodoro/ or download `NightcordPomodoro.html` from a release and open it in any browser.

## How it's built

- `src/index.html` is the whole timer (the same page as the web version).
- `native/native.js` connects it to Android: notifications, vibration, backups and update checks.
- `scripts/build.mjs` builds `www/` with bundled fonts, then Capacitor packs it into the Android app in `android/`.
- `desktop/` wraps the same files in Electron for the Windows app.
- Every push to `main` builds the Android app, the Windows installer and the HTML file on GitHub Actions, publishes them as a release, and updates the browser version on GitHub Pages.

## Sounds

The rain and wind recordings come from the open-source [Moodist](https://github.com/remvze/moodist) app and are licensed under CC0 or the [Pixabay Content License](https://pixabay.com/service/license-summary/).
