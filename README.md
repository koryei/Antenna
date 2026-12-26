# Antenna

A minimal, D-pad-first Fire TV client for a Stalker/Ministra portal.

**Status:** Phase 1 (playback proof). Next: Phase 2 (live TV experience), Phase 3 (movies and series).

## Build

Needs JDK 17+ and the Android SDK with platform 37.1.

    ./gradlew testDebugUnitTest assembleRelease

The APK is `app/build/outputs/apk/release/app-release.apk`. To sign with a stable key, put a
`keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) in the project
root; both it and the keystore are ignored by git. Without it the machine's debug key is used.

## Install

    adb connect <stick-ip>:5555
    adb install -r app-release.apk
    adb logcat -s Antenna

## Settings and privacy

Portal URL, MAC and device IDs are typed on the device and stored encrypted (AES-GCM, Android
Keystore key). Nothing is built into the app. Logs go through one redacting logger.

## Portal URL

`…/c/`, `…/stalker_portal/` and `…/ministra/` become `…/server/load.php`. A URL ending in
`.php` (for example `…/portal.php`) is used exactly as typed.

## Request identity: assumptions

The default User-Agent, X-User-Agent, cookie and query parameters are the values commonly seen
for a MAG250. They were **not** captured from StbEmu. All are editable under
Settings → Advanced request identity (`IdentityDefaults` in the source).

## Scope notes

- `minSdk` is 25 (Fire OS 6) until the stick's version is confirmed.
- Audio uses the device's decoders. The Media3 FFmpeg extension is not included.
- No watchdog/keep-alive requests are sent to the portal.
