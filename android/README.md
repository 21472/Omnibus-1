# Omnibus — Android build

A thin native shell (`MainActivity.java`, one WebView) around the actual
app, which lives entirely in [`../webapp/omnibus.html`](../webapp/omnibus.html).
The bus-tracker algorithm itself (event log, state, recipients) is untouched
by this shell — this folder only adds what a browser tab can't give a
packaged app: a launcher icon, runtime location permission for the driver's
live GPS share, and handing external links (OpenStreetMap, "Open in Maps")
off to the system instead of loading them inside the app.

## Why no Gradle / Android Studio

This build environment's egress policy blocks `dl.google.com` and
`maven.google.com`, which is where Gradle would normally fetch the Android
Gradle Plugin and every `androidx.*` dependency from. So this project skips
Gradle entirely and drives the classic command-line tools directly:

`javac` → `d8` (dexer) → `aapt2` (resources + manifest → APK) → add
`classes.dex` → `zipalign` → `apksigner`.

No AndroidX, no Jetpack, no third-party libraries — just the plain
`android.*` framework APIs, which is all a single WebView activity needs.

## Prerequisites

```
sudo apt-get install android-sdk-build-tools android-sdk-platform-tools android-sdk-platform-23
```

These are Debian's own AOSP-derived packages (from Ubuntu's `universe`
archive) and include `aapt`, `aapt2`, `zipalign`, `apksigner`, `adb`, and
`android.jar` for API 23 — none of it comes from Google's servers, so it
installs fine even where `dl.google.com` is blocked.

The dexer (`d8`) isn't packaged by Debian, so `build.sh` fetches a
standalone copy on first run from Google's public R8 releases bucket
(`storage.googleapis.com/r8-releases`, unlike `dl.google.com` this one
isn't behind the Android/Maven-specific block) and caches it in `tools/`.

## Build

```
./build.sh
```

Produces `omnibus.apk` in this folder: signed, zipaligned, and installable.
Install it with `adb install omnibus.apk`, or sideload it onto a phone
directly (enable "install unknown apps" for whatever transferred it).

## Signing

Signed with a debug keystore (`debug.keystore`, generated on first build,
password `omnibus123`) — perfectly installable on a real device or emulator,
but not something to publish to the Play Store as-is. For that you'd
generate a real release key and keep it private, not committed.

## Known limitations of the packaged app

- **Single device only.** The web app's cross-tab sync (`window.storage`)
  doesn't exist inside a plain WebView, so this build falls back to
  `localStorage`, scoped to this one app install. All four roles (Driver /
  Student / Parent / Management) can be explored from one phone with state
  persisting across restarts, but two separate phones each running this
  APK won't see each other's events — that would need a real backend.
- `minSdkVersion 21`, `targetSdkVersion 23` (capped by the Debian-packaged
  `android.jar`, which only goes up to API 23). Installs and runs fine on
  modern Android (the OS enforces a floor of targetSdk ≥ 23 for
  installability, not a ceiling), but isn't using any post-Marshmallow API.
