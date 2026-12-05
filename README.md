# Nightcord Pomodoro

A fan-made pomodoro timer where Nightcord at 25:00 keeps you company on call. Unofficial: Nightcord at 25:00 and Project SEKAI belong to SEGA, Colorful Palette and Crypton Future Media.

## Install on Android

Open the newest release under **Releases**, download the `.apk` on your phone and open it. The first time, Android asks you to allow installs from your browser. After that, the app tells you when a new version is ready.

## How it's built

- `src/index.html` is the whole timer (the same page as the web version).
- `native/native.js` connects it to Android: notifications, vibration, backups and update checks.
- `scripts/build.mjs` builds `www/` with bundled fonts, then Capacitor packs it into the Android app in `android/`.
- Every push to `main` builds a signed APK on GitHub Actions and publishes it as a release.
