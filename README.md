<div align="center">

# FrameShift

**Rotate your Android home and lock screen wallpapers from a photo folder or Google Photos — on your schedule, without draining your battery.**

[![CI](https://github.com/snvishna/FrameShift/actions/workflows/ci.yml/badge.svg)](https://github.com/snvishna/FrameShift/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/snvishna/FrameShift?sort=semver)](https://github.com/snvishna/FrameShift/releases/latest)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

<img src="docs/screenshots/studio.webp" width="23%" alt="Home: live wallpaper preview with Pause and Next photo" />
<img src="docs/screenshots/albums.webp" width="23%" alt="Albums: tap an album to use it, one Add photos button" />
<img src="docs/screenshots/schedule.webp" width="23%" alt="Settings: how often and which screens" />
<img src="docs/screenshots/empty-state.webp" width="23%" alt="First run: Add your photos" />

[**Download**](https://github.com/snvishna/FrameShift/releases/latest) · [Install guide](docs/INSTALL.md) · [Architecture](docs/ARCHITECTURE.md) · [Changelog](CHANGELOG.md)

</div>

## Features

- **Two taps to start.** Choose a folder or pick photos, and your wallpaper starts changing right away. Change how often later in Settings.
- **Auto-syncing folders.** Link any folder on your phone; photos you add later join the rotation automatically. Uses the Storage Access Framework, so FrameShift never asks for broad storage permission.
- **Google Photos.** Pick photos and albums with Android's built-in photo picker (no setup), or the Google Photos Picker API.
- **Home, lock, or both.** Rotate one screen and leave the other untouched, or rotate both with the same or different photos.
- **Any interval** from 5 seconds to a week, with one-tap picks like 1 hour, 12 hours, 1 day and 1 week, with a no-repeat shuffle that shows every photo once before reshuffling.
- **On This Day.** On anniversaries, the rotation switches to photos taken on today's date in earlier years, using the date stored in each photo. Normal rotation resumes the next day.
- **Smart framing.** Landscape photos are shown whole over a blurred backdrop instead of being cropped into a portrait screen; portraits fill the screen, and on-device face detection keeps heads from being cut off.
- **Theme aware.** Optionally softens highlights in dark mode and harmonizes with Material You colors on Android 12+.
- **Battery conscious.** Pauses while the screen is off and under Battery Saver; intervals of 15 minutes or more run on WorkManager with no persistent service.
- **Private by design.** No accounts, analytics or ads. Photos are copied into app-private storage; originals are never modified.

## Install

Download `FrameShift-vX.Y.Z.apk` from the [latest release](https://github.com/snvishna/FrameShift/releases/latest) on your phone and open it. See the [install guide](docs/INSTALL.md) for step-by-step instructions, checksum verification and troubleshooting.

## How it works

```text
 Compose UI (Home · Albums · Settings)
          │ StateFlow / events
   FrameShiftViewModel
          │
 ┌────────┴─────────────────────┐
 │ Data                         │ Wallpaper engine
 │  AlbumRepository (SAF, APIs) │  RotationScheduler ── < 15 min ─▶ foreground timer service
 │  Room · DataStore            │                     └─ ≥ 15 min ─▶ WorkManager
 │  Google Photos Picker API    │  WallpaperRotator (shuffle deck, target isolation)
 └──────────────────────────────┘  WallpaperApplier (decode, frame, tone, apply)
```

Details: [Architecture](docs/ARCHITECTURE.md) · [Specification](docs/SPEC.md) · [Security model](SECURITY.md)

## Building from source

Requirements: **JDK 21** and the Android SDK (platform 36). Android Studio's bundled JDK works.

```bash
./gradlew :app:assembleDebug          # debug APK → app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest      # unit, Robolectric and Compose UI tests
./gradlew :app:lintDebug              # Android lint (fails on new issues)
./gradlew :app:assembleRelease        # minified release APK (unsigned without signing secrets)
```

Debug builds use the application ID `io.github.snvishna.frameshift.debug`, so they install alongside a release build.

### Google Photos Picker API (optional)

The **Google Photos** button uses Android's system photo picker and needs no configuration. The separate *Cloud Picker* mode calls the [Google Photos Picker API](https://developers.google.com/photos/picker) and requires, in a Google Cloud project:

1. The **Photos Picker API** enabled.
2. An **Android OAuth client** for package `io.github.snvishna.frameshift` (or `.debug`) and the SHA-1 of the signing certificate.
3. The scope `https://www.googleapis.com/auth/photospicker.mediaitems.readonly` on the OAuth consent screen.

## Releasing

Push a `vX.Y.Z` tag matching `frameshift.versionName` in `gradle.properties`; GitHub Actions tests, builds, signs and publishes the release. See [Release process](docs/RELEASE_PROCESS.md), including the one-time signing setup.

## Contributing

Issues and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md) first, and report security issues privately as described in [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
