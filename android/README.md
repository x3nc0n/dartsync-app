# DartSync for Android

Requires Android 8.0 or newer.

## Build and install

You need JDK 17 and the Android SDK. Set `ANDROID_HOME`, or create `local.properties` with `sdk.dir=...`. Run these in `android/`:

```bash
./gradlew testDebugUnitTest lintDebug assemblePreview   # Windows: .\gradlew.bat
adb install -r app/build/outputs/apk/preview/app-preview.apk
```

`preview` is optimised like a release, signed with your local debug key, and installs as `io.github.x3nc0n.dartsync.preview`.

The separate `webhost` module serves the web version from the device; see [`../web/README.md`](../web/README.md). It is only part of the build when `web/out` exists, so the F-Droid build does not include it.

## First connection

1. Turn on Bluetooth and power the board.
2. Tap **Connect board** and allow *Nearby devices*. Android 11 and older ask for location instead, and need location switched on to find the board.

The app remembers the board and reconnects on its own.

## Venue server

To share players and stats between boards, run the [venue server](../web/server/README.md) and pair under **Settings → Venue server**. Plain HTTP is allowed for servers on your own network, as are certificate authorities you've installed on the device.

## Release builds

`./gradlew assembleRelease` produces an unsigned APK. To sign it, create `keystore.properties` in `android/` (it is git-ignored):

```properties
storeFile=release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

Keep the keystore and passwords somewhere safe and out of git. Losing them means existing installs cannot be updated.

For each release, raise `versionCode` and `versionName` in `app/build.gradle.kts`, add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` at the repository root, and tag the commit `v<versionName>`.

## Publishing on F-Droid

The store listing is in [`../fastlane`](../fastlane) and a draft recipe is in [`../fdroid`](../fdroid). Nothing has been submitted. Before you do:

- The main F-Droid repository generally expects a project to have some months of public development. Check the current [inclusion policy](https://f-droid.org/docs/Inclusion_Policy/).
- This app was written by an AI agent. Disclose that, and check the current rules on AI-written apps. IzzyOnDroid's policy rejects them, and F-Droid's own position was still being discussed.
- Tag `v1.0.0` on `main` so the recipe has something to build.
- Test with a real board first.

## Layout

```
app/src/main/kotlin/io/github/x3nc0n/dartsync
  core    game rules, no Android code
  data    profiles, stats, history, backup and venue sync
  ble     Granboard Bluetooth link
  sound   synthesised effects and spoken caller
  ui      Compose screens and the dartboard
```
